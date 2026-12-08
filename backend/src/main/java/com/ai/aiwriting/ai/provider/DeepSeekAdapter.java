package com.ai.aiwriting.ai.provider;

import com.ai.aiwriting.ai.api.ModelCallContext;
import com.ai.aiwriting.ai.capability.ChatCapability;
import com.ai.aiwriting.ai.config.AiProperties;
import com.ai.aiwriting.ai.exception.AiErrorCode;
import com.ai.aiwriting.common.exception.BizException;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ToolSchema;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import io.agentscope.extensions.model.openai.compat.deepseek.DeepSeekFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * DeepSeek 供应商适配器，负责为配置中的聊天模型创建客户端并应用 DeepSeek 消息格式。
 * 每次模型调用都会按用户和业务场景注入隔离标识。工具对话采用非思考模式，
 * 并在转发响应时检查结束标记和工具调用 ID。
 */
@Component
public final class DeepSeekAdapter extends AiProviderAdapter implements ChatCapability {
    private static final Logger LOGGER = LoggerFactory.getLogger(DeepSeekAdapter.class);
    private static final Duration MODEL_IDLE_TIMEOUT = Duration.ofSeconds(60);
    private final Map<String, Model> models;

    public DeepSeekAdapter(AiProperties properties) {
        super("deepseek", properties);
        AiProperties.ProviderConfig config = config();
        List<String> modelNames = config.models();
        if (modelNames == null || modelNames.isEmpty()) {
            throw new IllegalStateException("Provider 未配置可用模型: " + provider());
        }

        Map<String, Model> registered = new LinkedHashMap<>();
        for (String modelName : modelNames) {
            if (registered.containsKey(modelName)) {
                throw new IllegalStateException("重复的模型: " + modelName);
            }
            registered.put(modelName, createModel(modelName, config));
        }
        this.models = Collections.unmodifiableMap(registered);
    }

    @Override
    public Set<String> chatModelNames() {
        return models.keySet();
    }

    @Override
    public Model bind(String modelName, ModelCallContext context) {
        Model delegate = models.get(modelName);
        if (delegate == null) throw new BizException(AiErrorCode.AI_MODEL_NOT_SUPPORTED);
        return new Model() {
            @Override
            public Flux<ChatResponse> stream(List<Msg> messages, List<ToolSchema> tools, GenerateOptions options) {
                return Flux.defer(() -> {
                    long started = System.nanoTime();
                    Flux<ChatResponse> replies = Flux.defer(() ->
                            streamModel(delegate, context, messages, tools, options));
                    if (context.toolCalling()) {
                        // 每次订阅单独计数，同一 Agent 轮次内的多次模型调用各自执行限制。
                        int[] length = {0};
                        replies = replies.timeout(MODEL_IDLE_TIMEOUT).doOnNext(reply -> {
                            if (reply.getContent() != null) {
                                for (ContentBlock block : reply.getContent()) {
                                    if (block instanceof TextBlock text) length[0] += text.getText().length();
                                }
                            }
                            if (length[0] > MAX_CHAT_REPLY_LENGTH) {
                                throw new IllegalStateException("模型回复超过单条消息长度上限");
                            }
                        });
                    }
                    return replies.doOnError(error -> LOGGER.warn("AI model call failed. provider={}, model={}, reason={}",
                                    provider(), modelName, error.getClass().getSimpleName()))
                            .doFinally(signal -> LOGGER.info("AI model call. provider={}, model={}, elapsedMs={}, result={}",
                                    provider(), modelName, Duration.ofNanos(System.nanoTime() - started).toMillis(), signal));
                });
            }

            // AgentScope 根据这些声明选择结构化输出方式和分配上下文预算。
            @Override public String getModelName() { return delegate.getModelName(); }
            @Override public boolean supportsNativeStructuredOutput() { return delegate.supportsNativeStructuredOutput(); }
            @Override public boolean supportsNativeStructuredOutputWithTools() {
                return delegate.supportsNativeStructuredOutputWithTools();
            }
            @Override public int getContextWindowSize() { return delegate.getContextWindowSize(); }
        };
    }

    private Flux<ChatResponse> streamModel(Model model, ModelCallContext context, List<Msg> messages,
                                           List<ToolSchema> tools, GenerateOptions options) {
        Flux<ChatResponse> replies = model.stream(messages, tools, prepareOptions(context, options));
        if (!context.toolCalling()) return replies;

        // 用结束标记区分正常结束与中途断流。工具回合至少要收到一个调用 ID。
        boolean[] receivedTool = {false};
        boolean[] finished = {false};
        return replies.doOnNext(reply -> {
            if (!receivedTool[0] && reply.getContent() != null) {
                receivedTool[0] = reply.getContent().stream().anyMatch(block -> block instanceof ToolUseBlock tool
                        && tool.getId() != null && !tool.getId().isBlank());
            }
            String reason = reply.getFinishReason();
            if (reason != null && !reason.isBlank()) {
                if (!("stop".equals(reason) || "tool_calls".equals(reason) && receivedTool[0])) {
                    throw new IllegalStateException("DeepSeek 模型轮次未完整结束");
                }
                finished[0] = true;
            }
        }).concatWith(Mono.defer(() -> finished[0] ? Mono.empty()
                : Mono.error(new IllegalStateException("DeepSeek 响应缺少结束标记"))));
    }

    private static Model createModel(
            String modelName,
            AiProperties.ProviderConfig config
    ) {
        return OpenAIChatModel.builder()
                .apiKey(config.apiKey())
                .baseUrl(config.baseUrl())
                .modelName(modelName)
                .formatter(new DeepSeekFormatter())
                .nativeStructuredOutput(false)
                .nativeStructuredOutputWithTools(false)
                .build();
    }

    private GenerateOptions prepareOptions(
            ModelCallContext context,
            GenerateOptions options
    ) {
        GenerateOptions.Builder isolated = GenerateOptions.builder().additionalBodyParam("user_id", buildUserId(context));
        if (context.toolCalling()) {
            isolated.additionalBodyParam("thinking", Map.of("type", "disabled"));
        }
        // 服务端选项优先，确保 Agent 后续推理使用同一个 user_id 和工具对话策略。
        return GenerateOptions.mergeOptions(isolated.build(), options);
    }

    /**
     * 按用户和业务场景生成 DeepSeek 的限流标识。
     * <a href="https://api-docs.deepseek.com/zh-cn/quick_start/rate_limit">文档详情</a>
     */
    private String buildUserId(ModelCallContext context) {
        return "u_"
                + context.userId()
                + "_"
                + context.feature()
                .name()
                .toLowerCase(Locale.ROOT);
    }
}
