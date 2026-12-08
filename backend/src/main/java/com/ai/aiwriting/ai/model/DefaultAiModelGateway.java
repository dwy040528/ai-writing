package com.ai.aiwriting.ai.model;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.api.ModelCallContext;
import com.ai.aiwriting.ai.capability.ChatCapability;
import com.ai.aiwriting.ai.capability.EmbeddingCapability;
import com.ai.aiwriting.ai.exception.AiErrorCode;
import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import io.agentscope.core.message.Msg;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ToolSchema;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * 按请求选择供应商和模型。聊天模型绑定调用上下文后供直接调用及 AgentScope 使用，
 * 向量化按请求指定的模型路由。模型目录在客户端查询时从适配器汇总。
 */
@Component
@RequiredArgsConstructor
public final class DefaultAiModelGateway {
    private final AiModelProviderRegistry registry;

    public List<AiModelOption> listModels() {
        return listModels(ChatCapability.class, ChatCapability::chatModelNames);
    }

    public List<AiModelOption> listEmbeddingModels() {
        return listModels(EmbeddingCapability.class, EmbeddingCapability::embeddingModelNames);
    }

    private <T> List<AiModelOption> listModels(Class<T> capability, Function<T, Set<String>> names) {
        return registry.adaptersWith(capability)
                .flatMap(adapter -> names.apply(capability.cast(adapter)).stream()
                        .map(name -> new AiModelOption(adapter.provider(), name)))
                .toList();
    }

    /** 获取当前请求的模型，由 AgentScope 按原有类型处理模型调用异常。 */
    public Model model(String provider, String modelName, ModelCallContext context) {
        if (context == null || !StringUtils.hasText(context.userId()) || context.feature() == null
                || !StringUtils.hasText(modelName)) {
            throw new BizException(CommonErrorCode.PARAM_INVALID);
        }
        ChatCapability capability = registry.requireCapability(provider, ChatCapability.class);
        if (!capability.supportsChatModel(modelName)) throw new BizException(AiErrorCode.AI_MODEL_NOT_SUPPORTED);
        return capability.bind(modelName, context);
    }

    /** 直接调用使用同一模型绑定，并将供应商异常转换为项目业务错误。 */
    public Flux<ChatResponse> stream(String provider, String modelName, ModelCallContext context,
                                     List<Msg> messages, List<ToolSchema> tools, GenerateOptions options) {
        if (messages == null || messages.isEmpty()) throw new BizException(CommonErrorCode.PARAM_INVALID);
        return model(provider, modelName, context).stream(messages, tools, options)
                .onErrorMap(error -> error instanceof Exception && !(error instanceof BizException),
                        error -> new BizException(AiErrorCode.AI_CALL_FAILED, error));
    }

    /** 校验供应商和模型，并绑定后续向量化调用。 */
    public EmbeddingModel embedding(AiModelOption model) {
        if (model == null || !StringUtils.hasText(model.modelName())) throw new BizException(CommonErrorCode.PARAM_INVALID);
        EmbeddingCapability capability = registry.requireCapability(model.provider(), EmbeddingCapability.class);
        if (!capability.supportsEmbeddingModel(model.modelName())) throw new BizException(AiErrorCode.AI_MODEL_NOT_SUPPORTED);
        return new EmbeddingModel(model, capability);
    }
}
