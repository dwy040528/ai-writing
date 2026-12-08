package com.ai.aiwriting.novel.plot.service;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.model.EmbeddingModel;
import com.ai.aiwriting.ai.vector.QdrantVectorStore;
import com.ai.aiwriting.novel.plot.index.OutlineChunks;
import com.ai.aiwriting.novel.plot.mapper.PlotOutlineIndexTaskMapper;
import com.ai.aiwriting.novel.plot.pojo.po.PlotOutline;
import com.ai.aiwriting.novel.project.service.NovelService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.ai.aiwriting.novel.plot.index.OutlineChunks.SOURCE_TYPE;

/**
 * 为小说对话提供大纲语义检索。校验小说归属并向量化查询，在 Qdrant 取候选前排除当前小说的非正常大纲。
 * 以 MySQL 中的大纲状态、版本和内容摘要复核候选，再从已复核的原文中提取段落。
 * 向调用方返回资料及相应状态，区分命中、无匹配、索引待更新、过期候选和资料不可用。
 */
@Service
@RequiredArgsConstructor
public class NovelRetrievalService {
    private static final Logger LOGGER = LoggerFactory.getLogger(NovelRetrievalService.class);
    private static final int CANDIDATE_LIMIT = 12;
    private static final int PASSAGE_LIMIT = 5;
    private static final double MIN_SCORE = 0.5;

    private final QdrantVectorStore vectorStore;
    private final PlotOutlineService outlines;
    private final PlotOutlineIndexTaskMapper indexTasks;
    private final NovelService novels;

    public SearchResult retrieve(Long userId, Long novelId, String question, long deadline, EmbeddingModel embedding)
            throws TimeoutException {
        novels.ownedNovel(userId, novelId, false);
        checkDeadline(deadline);
        float[] vector = embedding.embedQuery(question);
        checkDeadline(deadline);
        AiModelOption selection = embedding.option();
        Map<String, Object> scope = Map.of("user_id", userId, "novel_id", novelId, "source_type", SOURCE_TYPE);
        List<Long> inactiveIds = outlines.inactiveOutlineIds(novelId);
        Map<String, List<Long>> exclusions = inactiveIds.isEmpty() ? Map.of() : Map.of("source_id", inactiveIds);
        Set<OutlineReference> references = new LinkedHashSet<>();
        QdrantVectorStore.SearchResult search = vectorStore.search(selection, vector, scope, exclusions,
                CANDIDATE_LIMIT, MIN_SCORE);
        checkDeadline(deadline);
        int rejected = 0;
        for (JsonNode payload : search.payloads()) {
            JsonNode indexedUser = payload.path("user_id");
            JsonNode indexedNovel = payload.path("novel_id");
            if (!indexedUser.isIntegralNumber() || !indexedUser.canConvertToLong() || indexedUser.asLong() != userId
                    || !indexedNovel.isIntegralNumber() || !indexedNovel.canConvertToLong()
                    || indexedNovel.asLong() != novelId
                    || !SOURCE_TYPE.equals(payload.path("source_type").asString())) {
                rejected++;
                continue;
            }

            JsonNode id = payload.path("source_id");
            JsonNode version = payload.path("source_version");
            JsonNode index = payload.path("chunk_index");
            JsonNode hash = payload.path("source_hash");
            if (id.isIntegralNumber() && id.canConvertToLong() && version.isIntegralNumber()
                    && version.canConvertToInt() && index.isIntegralNumber() && index.canConvertToInt()
                    && index.asInt() >= 0 && hash.isString()) {
                references.add(new OutlineReference(id.asLong(), version.asInt(), hash.asString(), index.asInt()));
            } else {
                rejected++;
            }
        }
        if (rejected > 0) LOGGER.warn("Rejected {} invalid outline index candidates. novelId={}", rejected, novelId);
        if (references.isEmpty()) {
            if (indexTasks.hasPending(userId, novelId, selection)) return new SearchResult(Status.INDEX_PENDING, List.of());
            checkDeadline(deadline);
            if (rejected > 0 || !search.collectionPresent() && outlines.hasSearchableOutline(novelId)) {
                return new SearchResult(Status.UNAVAILABLE, List.of());
            }
            return new SearchResult(Status.NO_MATCH, List.of());
        }

        Set<Long> ids = references.stream().map(OutlineReference::outlineId).collect(Collectors.toSet());
        Map<Long, PlotOutline> active = outlines.activeOutlines(novelId, ids).stream()
                .collect(Collectors.toMap(PlotOutline::getId, Function.identity()));
        Map<Long, OutlineChunks> chunksByOutline = new HashMap<>();
        List<Passage> passages = new ArrayList<>();
        int stale = 0;
        for (OutlineReference reference : references) {
            checkDeadline(deadline);
            PlotOutline outline = active.get(reference.outlineId());
            if (outline == null || outline.getVersion() != reference.version()) {
                stale++;
                continue;
            }

            OutlineChunks chunks = chunksByOutline.computeIfAbsent(reference.outlineId(), id -> OutlineChunks.from(outline));
            int index = reference.index();
            if (!chunks.hash().equals(reference.hash()) || index >= chunks.passages().size()) {
                stale++;
                continue;
            }

            String text = chunks.passages().get(index);
            if (text.isBlank()) continue;
            passages.add(new Passage(outline.getId().toString(), chunks.title(), outline.getVersion(), index + 1, text));
            if (passages.size() == PASSAGE_LIMIT) break;
        }
        if (stale > 0) LOGGER.info("Rejected {} stale outline index candidates. novelId={}", stale, novelId);
        if (!passages.isEmpty()) return new SearchResult(Status.AVAILABLE, List.copyOf(passages));
        if (stale > 0) return new SearchResult(Status.STALE_INDEX, List.of());
        return new SearchResult(indexTasks.hasPending(userId, novelId, selection) ? Status.INDEX_PENDING : Status.NO_MATCH, List.of());
    }

    private static void checkDeadline(long deadline) throws TimeoutException {
        if (Thread.currentThread().isInterrupted() || deadline - System.nanoTime() <= 0) {
            throw new TimeoutException("Outline retrieval deadline elapsed");
        }
    }

    private record OutlineReference(long outlineId, int version, String hash, int index) {}

    public enum Status { AVAILABLE, NO_MATCH, INDEX_PENDING, STALE_INDEX, UNAVAILABLE }

    public record SearchResult(Status status, List<Passage> passages) {}

    public record Passage(String outlineId, String title, int version, int paragraph, String text) {}
}
