package com.ai.aiwriting.novel.chat.controller;

import com.ai.aiwriting.ai.exception.AiErrorCode;
import com.ai.aiwriting.novel.chat.pojo.vo.ChatEvent;
import com.ai.aiwriting.novel.chat.pojo.vo.ChatRequest;
import com.ai.aiwriting.novel.chat.service.ChatService;
import com.ai.aiwriting.novel.chat.service.ConversationService;
import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.ErrorCode;
import com.ai.aiwriting.common.BaseController;
import lombok.RequiredArgsConstructor;
import com.ai.aiwriting.common.response.Result;
import com.ai.aiwriting.novel.chat.pojo.vo.ConversationView;
import com.ai.aiwriting.novel.chat.pojo.vo.ConversationDetail;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

/**
 * 小说会话的 HTTP 入口，将当前登录用户身份传给会话服务或单轮对话服务。
 * 流式回复通过 SSE 发送状态、正文与结束事件，检测到连接断开时取消对话订阅。
 */
@RestController
@RequestMapping("/api/novel/novels/{novelId}/conversations")
@RequiredArgsConstructor
public class ChatController extends BaseController {
    private final ChatService chatService;
    private final ConversationService conversationService;

    @GetMapping
    public Result<List<ConversationView>> list(@PathVariable Long novelId) {
        return Result.success(conversationService.list(currentUserId(), novelId));
    }

    @PostMapping
    public Result<ConversationView> create(@PathVariable Long novelId) {
        return Result.success(conversationService.create(currentUserId(), novelId));
    }

    @GetMapping("/{conversationId}")
    public Result<ConversationDetail> detail(@PathVariable Long novelId, @PathVariable Long conversationId) {
        return Result.success(conversationService.detail(currentUserId(), novelId, conversationId));
    }

    @PostMapping(value = "/{conversationId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable Long novelId, @PathVariable Long conversationId,
                                @RequestBody ChatRequest request) {
        Long userId = currentUserId();
        Flux<ChatEvent> source = chatService.stream(userId, novelId, conversationId, request);
        SseEmitter emitter = new SseEmitter(190000L);
        Disposable.Swap subscription = Disposables.swap();
        emitter.onCompletion(subscription::dispose);
        emitter.onTimeout(subscription::dispose);
        emitter.onError(error -> subscription.dispose());
        Flux<Optional<ChatEvent>> stream = source.publish(events -> Flux.merge(events.map(Optional::of),
                Flux.interval(Duration.ofSeconds(10)).takeUntilOther(events.then())
                        .map(tick -> Optional.<ChatEvent>empty())));
        subscription.update(stream.subscribe(incoming -> {
            try {
                if (incoming.isEmpty()) {
                    emitter.send(SseEmitter.event().comment("keep-alive"));
                    return;
                }
                ChatEvent event = incoming.get();
                if (event.type() == ChatEvent.Type.STATUS) {
                    emitter.send(SseEmitter.event().name("status").data(Map.of("phase", event.value())));
                } else {
                    emitter.send(SseEmitter.event().name("delta").data(Map.of("text", event.value())));
                }
            } catch (IOException | IllegalStateException exception) {
                subscription.dispose();
                emitter.completeWithError(exception);
            }
        }, error -> {
            ErrorCode code = error instanceof BizException business ? business.getErrorCode() : AiErrorCode.AI_CALL_FAILED;
            try {
                emitter.send(SseEmitter.event().name("error").data(Map.of("code", code.getCode(), "msg", code.getMessage())));
                emitter.complete();
            } catch (IOException | IllegalStateException exception) {
                emitter.completeWithError(exception);
            }
        }, () -> {
            try {
                emitter.send(SseEmitter.event().name("done").data(Map.of()));
                emitter.complete();
            } catch (IOException | IllegalStateException exception) {
                emitter.completeWithError(exception);
            }
        }));
        return emitter;
    }
}
