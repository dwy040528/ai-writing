package com.ai.aiwriting.novel.chat.tool;

import com.ai.aiwriting.ai.exception.AiErrorCode;
import com.ai.aiwriting.ai.model.EmbeddingModel;
import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.plot.pojo.vo.PlotOutlineView;
import com.ai.aiwriting.novel.plot.service.NovelRetrievalService;
import com.ai.aiwriting.novel.plot.service.PlotOutlineService;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 为小说对话提供大纲语义检索、指定大纲直读和显式引用读取。
 * 从服务端运行上下文取得用户与小说范围，交由大纲业务服务校验归属并读取资料。
 * 此处统一控制本轮资料查询的时间和工具调用次数，将结果状态和截断标记返回给 Agent。
 */
@Component
@RequiredArgsConstructor
public class NovelOutlineTools {
    private static final Logger LOGGER = LoggerFactory.getLogger(NovelOutlineTools.class);
    private static final int MAX_TOOL_CALLS = 2;
    private static final int MAX_RESULT_LENGTH = 6_000;
    private static final String NOVEL_OUTLINE = "作品级大纲";
    private static final Duration LOOKUP_BUDGET = Duration.ofSeconds(15);

    private final NovelRetrievalService retrieval;
    private final PlotOutlineService outlines;
    private final JsonMapper json;

    @Tool(name = "search_outline", readOnly = true,
            description = "语义检索当前小说最新已保存的大纲片段，用于查找已有剧情、人物或设定。")
    public Mono<ToolResultBlock> search(
            @ToolParam(name = "query", description = "结合近期对话补全指代，传入可独立理解的检索问题。") String query,
            RuntimeContext context) {
        Scope scope = context.get(Scope.class);
        return lookup(scope, "search_outline", true, deadline -> {
            if (scope.embedding == null) return status("embedding_not_selected");
            if (query == null || query.isBlank() || query.length() > 1000) return status("invalid_query");
            NovelRetrievalService.SearchResult result =
                    retrieval.retrieve(scope.userId, scope.novelId, query.strip(), deadline, scope.embedding);
            ObjectNode output = status(result.status().name().toLowerCase(Locale.ROOT));
            if (result.passages().isEmpty()) return output;
            ArrayNode passages = output.putArray("passages");
            for (NovelRetrievalService.Passage passage : result.passages()) {
                passages.add(json.valueToTree(passage));
                if (json.writeValueAsString(output).length() > MAX_RESULT_LENGTH - 24) {
                    passages.remove(passages.size() - 1);
                    output.put("truncated", true);
                    break;
                }
            }
            return passages.isEmpty() ? status("output_limit") : output;
        }).map(this::toolResult);
    }

    @Tool(name = "read_outline", readOnly = true,
            description = "直接读取当前小说中某份大纲最新已保存的内容，无需等待索引。须提供 ID 或准确标题。")
    public Mono<ToolResultBlock> read(
            @ToolParam(name = "outlineId", required = false, description = "已知的大纲 ID，例如检索结果中的 outlineId。") String id,
            @ToolParam(name = "title", required = false, description = "需要读取的准确标题。泛指全书大纲时传入‘作品级大纲’。") String title,
            RuntimeContext context) {
        Scope scope = context.get(Scope.class);
        Long outlineId = parseId(id);
        return lookup(scope, "read_outline", true, deadline -> {
            if (id != null && outlineId == null || id == null && title == null
                    || title != null && (id != null || title.isBlank() || title.length() > 50)) {
                return status("invalid_selector");
            }
            String targetTitle = title == null ? null : title.strip();
            boolean wholeNovel = NOVEL_OUTLINE.equals(targetTitle);
            ObjectNode reference = scope.explicit;
            if (reference != null && (reference.path("outlineId").asString().equals(id)
                    || reference.path("title").asString().equals(targetTitle)
                    || wholeNovel && "NOVEL".equals(reference.path("type").asString()))) {
                return status("available").put("outlineId", reference.path("outlineId").asString())
                        .put("version", reference.path("version").asInt()).put("reuseExplicitReference", true);
            }
            return readCurrent(scope, outlineId, wholeNovel ? null : targetTitle);
        }).map(this::toolResult);
    }

    public Mono<ObjectNode> readReference(Scope scope, Long outlineId) {
        return lookup(scope, "explicit_outline", false, deadline -> readCurrent(scope, outlineId, null))
                .doOnNext(result -> {
                    if (available(result)) scope.explicit = result;
                });
    }

    private ObjectNode readCurrent(Scope scope, Long id, String title) {
        List<PlotOutlineView> matches = outlines.readCurrent(scope.userId, scope.novelId, id, title);
        if (matches.isEmpty()) return status("no_match");
        if (matches.size() > 1) return status("ambiguous_outline");
        return formatOutline(matches.get(0));
    }

    private ObjectNode formatOutline(PlotOutlineView outline) {
        ObjectNode result = status("available").put("outlineId", outline.id()).put("title", outline.title())
                .put("type", outline.type().name()).put("version", outline.version());
        String content = outline.content();
        int low = 0;
        int high = Math.min(content.length(), MAX_RESULT_LENGTH);
        while (low < high) {
            int middle = (low + high + 1) / 2;
            setContent(result, content, middle);
            if (json.writeValueAsString(result).length() <= MAX_RESULT_LENGTH) low = middle;
            else high = middle - 1;
        }
        setContent(result, content, low);
        return result;
    }

    private static void setContent(ObjectNode result, String content, int end) {
        if (end > 0 && end < content.length() && Character.isHighSurrogate(content.charAt(end - 1))) end--;
        result.put("content", content.substring(0, end)).put("truncated", end < content.length());
    }

    private Mono<ObjectNode> lookup(Scope scope, String name, boolean agentTool, Lookup operation) {
        return Mono.defer(() -> {
            if (scope == null) return Mono.just(status("missing_scope"));
            // 显式读取与工具调用累计资料查询用时，工具次数只统计模型发起的调用。
            long started = System.nanoTime();
            long remaining = scope.remainingNanos.get();
            Mono<ObjectNode> result;
            if (remaining <= 0) {
                result = Mono.just(status("timeout"));
            } else if (agentTool && scope.toolCalls.getAndUpdate(calls -> calls < MAX_TOOL_CALLS ? calls + 1 : calls)
                    >= MAX_TOOL_CALLS) {
                result = Mono.just(status("lookup_limit"));
            } else {
                long deadline = started + remaining;
                result = Mono.fromCallable(() -> {
                            if (deadline - System.nanoTime() <= 0) return status("timeout");
                            try {
                                return operation.run(deadline);
                            } catch (Exception error) {
                                return lookupFailure(error);
                            }
                        })
                        .subscribeOn(Schedulers.boundedElastic()).timeout(Duration.ofNanos(remaining))
                        .onErrorResume(Exception.class, error -> Mono.just(lookupFailure(error)))
                        .doOnNext(outcome -> scope.remainingNanos.addAndGet(started - System.nanoTime()));
            }
            return result.doOnNext(outcome -> log(scope, name, started, outcome.path("status").asString()))
                    .doOnCancel(() -> log(scope, name, started, "cancelled"));
        });
    }

    private ObjectNode lookupFailure(Exception error) {
        if (error instanceof TimeoutException) return status("timeout");
        if (error instanceof InterruptedException) return status("cancelled");
        if (error instanceof BizException business) {
            if (business.getErrorCode() == CommonErrorCode.NOT_FOUND) return status("not_accessible");
            if (business.getErrorCode() == AiErrorCode.EMBEDDING_FAILED) return status("embedding_failed");
            if (business.getErrorCode() == AiErrorCode.VECTOR_SEARCH_FAILED) return status("vector_search_failed");
        }
        LOGGER.warn("Outline lookup failed. reason={}", error.getClass().getSimpleName());
        return status("lookup_failed");
    }

    public static Long parseId(String value) {
        if (value == null) return null;
        try {
            long id = Long.parseLong(value);
            return id > 0 && Long.toString(id).equals(value) ? id : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    public static boolean available(ObjectNode result) {
        return "available".equals(result.path("status").asString());
    }

    private ObjectNode status(String value) {
        return json.createObjectNode().put("status", value);
    }

    private ToolResultBlock toolResult(ObjectNode result) {
        String text = json.writeValueAsString(result);
        ToolResultBlock block = ToolResultBlock.text(text);
        if (available(result) || "no_match".equals(result.path("status").asString())) return block;
        return block.withState(ToolResultState.ERROR);
    }

    private static void log(Scope scope, String name, long started, String status) {
        LOGGER.info("Outline lookup. novelId={}, conversationId={}, tool={}, toolCalls={}, elapsedMs={}, status={}",
                scope.novelId, scope.conversationId, name, scope.toolCalls.get(),
                Duration.ofNanos(System.nanoTime() - started).toMillis(), status);
    }

    public static final class Scope {
        private final Long userId;
        private final Long novelId;
        private final Long conversationId;
        private final EmbeddingModel embedding;
        private final AtomicLong remainingNanos = new AtomicLong(LOOKUP_BUDGET.toNanos());
        private final AtomicInteger toolCalls = new AtomicInteger();
        private volatile ObjectNode explicit;

        public Scope(Long userId, Long novelId, Long conversationId, EmbeddingModel embedding) {
            this.userId = userId;
            this.novelId = novelId;
            this.conversationId = conversationId;
            this.embedding = embedding;
        }

        public boolean canLookup() {
            return toolCalls.get() < MAX_TOOL_CALLS && remainingNanos.get() > 0;
        }
    }

    @FunctionalInterface
    private interface Lookup {
        ObjectNode run(long deadline) throws Exception;
    }
}
