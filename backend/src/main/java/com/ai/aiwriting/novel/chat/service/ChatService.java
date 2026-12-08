package com.ai.aiwriting.novel.chat.service;

import com.ai.aiwriting.ai.api.AiFeature;
import com.ai.aiwriting.ai.api.ModelCallContext;
import com.ai.aiwriting.ai.exception.AiErrorCode;
import com.ai.aiwriting.ai.model.DefaultAiModelGateway;
import com.ai.aiwriting.ai.model.EmbeddingModel;
import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.chat.agent.NovelChatAgent;
import com.ai.aiwriting.novel.chat.mapper.ConversationMapper;
import com.ai.aiwriting.novel.chat.mapper.MessageMapper;
import com.ai.aiwriting.novel.chat.tool.NovelOutlineTools;
import com.ai.aiwriting.novel.common.exception.ChatErrorCode;
import com.ai.aiwriting.novel.chat.pojo.enums.MessageRole;
import com.ai.aiwriting.novel.chat.pojo.enums.MessageStatus;
import com.ai.aiwriting.novel.chat.pojo.po.AiConversation;
import com.ai.aiwriting.novel.chat.pojo.po.AiMessage;
import com.ai.aiwriting.novel.chat.pojo.vo.ChatRequest;
import com.ai.aiwriting.novel.chat.pojo.vo.ChatEvent;
import io.agentscope.core.model.Model;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static com.ai.aiwriting.ai.capability.ChatCapability.MAX_CHAT_REPLY_LENGTH;

/**
 * 管理单轮对话的请求、历史上下文和消息状态。开始时校验模型与会话归属，
 * 只将已完成的历史轮次加入上下文，并在同一事务中保存用户原文和待生成回复。
 * Agent 执行期间负责整轮超时和取消收尾。完成时校验最终正文与已发送内容一致并保存，
 * 失败或取消时保留已经发送的正文，并将未完成的回复标记为失败。
 */
@Service
public class ChatService {
    private static final Logger LOGGER = LoggerFactory.getLogger(ChatService.class);
    /**
     * 发给模型的消息轮次上限
     * 每轮历史对话包含一条用户消息和一条助手回复。
     * */
    private static final int MAX_HISTORY_ROUNDS = 20;
    /**
     * 单条消息的长度上限，用于校验本次输入和每条历史消息。
     * */
    private static final int MAX_MESSAGE_LENGTH = 8_000;
    /**
     * 发送给模型的上下文总长度上限，包括历史消息和本次输入。
     */
    private static final int MAX_CONTEXT_LENGTH = 64_000;

    /** 本轮从检索到模型流结束的总时限。超时后中止本轮生成。 */
    private static final Duration TURN_TIMEOUT = Duration.ofMinutes(3);

    private final DefaultAiModelGateway gateway;
    private final ConversationMapper conversationMapper;
    private final MessageMapper messageMapper;
    private final ConversationService conversationService;
    private final NovelChatAgent agent;
    private final TransactionTemplate transactions;

    public ChatService(DefaultAiModelGateway gateway, ConversationMapper conversationMapper,
                       MessageMapper messageMapper, ConversationService conversationService,
                       NovelChatAgent agent,
                       PlatformTransactionManager transactionManager) {
        this.gateway = gateway;
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.conversationService = conversationService;
        this.agent = agent;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public Flux<ChatEvent> stream(Long userId, Long novelId, Long conversationId, ChatRequest request) {
        if (request == null) throw new BizException(CommonErrorCode.PARAM_INVALID);
        Long outlineId = NovelOutlineTools.parseId(request.outlineId());
        if (request.outlineId() != null && outlineId == null) throw new BizException(CommonErrorCode.PARAM_INVALID);
        Model model = gateway.model(request.provider(), request.modelName(),
                new ModelCallContext(userId.toString(), AiFeature.CHAT, true));
        EmbeddingModel embedding = request.embedding() == null ? null : gateway.embedding(request.embedding());
        Pending pending = begin(userId, novelId, conversationId, request.content(), request.modelName());
        long started = System.nanoTime();
        StringBuffer output = new StringBuffer();
        AtomicReference<String> finalAnswer = new AtomicReference<>();
        AtomicBoolean saved = new AtomicBoolean();
        return Flux.defer(() -> agent.stream(model, userId, novelId, conversationId, pending.context(), outlineId, embedding))
                .takeUntilOther(Mono.delay(TURN_TIMEOUT).flatMap(ignored ->
                        Mono.error(new BizException(AiErrorCode.AI_CALL_FAILED))))
                .publishOn(Schedulers.boundedElastic())
                .<ChatEvent>handle((event, sink) -> {
                    if (event.type() == ChatEvent.Type.FINAL) finalAnswer.set(event.value());
                    else {
                        if (event.type() == ChatEvent.Type.DELTA) appendOutput(output, event.value(), started, conversationId);
                        sink.next(event);
                    }
                })
                .concatWith(Mono.defer(() -> {
                    String answer = finalAnswer.get();
                    String sent = output.toString();
                    if (answer == null || answer.isBlank() || answer.length() > MAX_CHAT_REPLY_LENGTH || !answer.startsWith(sent)) {
                        throw new BizException(AiErrorCode.AI_CALL_FAILED);
                    }
                    if (!finish(pending, answer, true)) throw new BizException(AiErrorCode.AI_CALL_FAILED);
                    saved.set(true);
                    String rest = answer.substring(sent.length());
                    if (rest.isEmpty()) return Mono.empty();
                    appendOutput(output, rest, started, conversationId);
                    return Mono.just(new ChatEvent(ChatEvent.Type.DELTA, rest));
                }))
                .doOnError(error -> {
                    LOGGER.warn("Novel chat failed. conversationId={}, reason={}", conversationId,
                            error.getClass().getSimpleName());
                    fail(pending, output.toString());
                })
                .doOnCancel(() -> {
                    if (!saved.get()) {
                        LOGGER.info("Novel chat cancelled. conversationId={}", conversationId);
                        Schedulers.boundedElastic().schedule(() -> fail(pending, output.toString()));
                    }
                })
                .doFinally(signal -> LOGGER.info("Novel chat ended. conversationId={}, elapsedMs={}, result={}",
                        conversationId, Duration.ofNanos(System.nanoTime() - started).toMillis(),
                        saved.get() ? "completed" : signal));
    }

    private void fail(Pending pending, String output) {
        try {
            finish(pending, output, false);
        } catch (Exception error) {
            LOGGER.error("Failed to save unsuccessful chat reply. assistantId={}, reason={}",
                    pending.assistantId(), error.getClass().getSimpleName());
        }
    }

    private static void appendOutput(StringBuffer output, String text, long started, Long conversationId) {
        if (output.length() + text.length() > MAX_CHAT_REPLY_LENGTH) throw new BizException(AiErrorCode.AI_CALL_FAILED);
        if (output.isEmpty()) {
            LOGGER.info("Novel chat first text. conversationId={}, elapsedMs={}",
                    conversationId, Duration.ofNanos(System.nanoTime() - started).toMillis());
        }
        output.append(text);
    }

    public record Pending(Long conversationId, Long assistantId, List<AiMessage> context) {}

    public Pending begin(Long userId, Long novelId, Long id, String content, String model) {
        return transactions.execute(status -> {
            if (content == null || content.isBlank() || content.length() > MAX_MESSAGE_LENGTH)
                throw new BizException(CommonErrorCode.PARAM_INVALID);

            AiConversation conversation = conversationService.lockAndRecover(userId, novelId, id, true);
            List<AiMessage> history = conversationService.history(id);
            if (history.stream().anyMatch(message -> message.getStatus() == MessageStatus.GENERATING))
                throw new BizException(ChatErrorCode.GENERATING);
            // 用户信息
            Map<Long, AiMessage> users = new HashMap<>();
            // 上下文容器
            List<AiMessage> context = new ArrayList<>();
            for (AiMessage message : history) {
                if (message.getRole() == MessageRole.USER) users.put(message.getId(), message);
                else if (message.getStatus() == MessageStatus.COMPLETED
                        && users.containsKey(message.getParentMessageId())) {
                    context.add(users.get(message.getParentMessageId()));
                    context.add(message);
                }
            }

            if (context.size() > MAX_HISTORY_ROUNDS * 2
                    || context.stream().anyMatch(message -> message.getContent().length() > MAX_MESSAGE_LENGTH)
                    || context.stream().mapToInt(message -> message.getContent().length())
                        .sum() + content.length() > MAX_CONTEXT_LENGTH)
                throw new BizException(ChatErrorCode.CONTEXT_LIMIT);

            AiMessage userMessage = new AiMessage(
                    id, MessageRole.USER, content, MessageStatus.COMPLETED, null, null);
            messageMapper.insert(userMessage);

            AiMessage assistantMessage = new AiMessage(id, MessageRole.ASSISTANT, "",
                    MessageStatus.GENERATING, userMessage.getId(), model);
            messageMapper.insert(assistantMessage);

            context.add(userMessage);
            if (history.isEmpty()) {
                int end = content.offsetByCodePoints(0, Math.min(100, content.codePointCount(0, content.length())));
                conversation.setTitle(content.substring(0, end));
            }
            conversation.setLastMessageAt(LocalDateTime.now());
            conversation.setUpdateAt(LocalDateTime.now());
            conversationMapper.updateById(conversation);
            return new Pending(id, assistantMessage.getId(), context);
        });
    }


    public boolean finish(Pending pending, String output, boolean success) {
        return Boolean.TRUE.equals(transactions.execute(status -> {
            // 将回复收尾、下一次请求和超时记录恢复串行化，避免并发更新同一会话。
            Long conversationId = conversationMapper.lockForFinish(pending.conversationId());
            if (conversationId == null || messageMapper.finish(pending.assistantId(), output, success ? 1 : 2) != 1) {
                return false;
            }
            conversationMapper.updateReplyTime(conversationId, LocalDateTime.now());
            return true;
        }));
    }
}
