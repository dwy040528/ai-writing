package com.ai.aiwriting.novel.plot.service;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.model.DefaultAiModelGateway;
import com.ai.aiwriting.ai.model.EmbeddingModel;
import com.ai.aiwriting.ai.vector.QdrantVectorStore;
import com.ai.aiwriting.ai.vector.QdrantVectorStore.Point;
import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.novel.common.exception.PlotErrorCode;
import com.ai.aiwriting.novel.plot.index.OutlineChunks;
import com.ai.aiwriting.novel.plot.pojo.po.PlotOutline;
import com.ai.aiwriting.novel.project.service.NovelService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static com.ai.aiwriting.novel.plot.index.OutlineChunks.SOURCE_TYPE;

/**
 * 为用户拥有的小说中的有效大纲建立或更新向量索引。
 * 读取当前有效版本并分段，通过模型网关按指定的嵌入模型批量生成向量。
 * 写入 Qdrant 前再次校验来源版本和内容，确认后按用户、小说与大纲范围替换旧向量点。
 */
@Service
@RequiredArgsConstructor
public class PlotOutlineIndexService {
    private static final int EMBEDDING_BATCH_SIZE = 8;
    private final NovelService novels;
    private final PlotOutlineService outlines;
    private final DefaultAiModelGateway gateway;
    private final QdrantVectorStore vectorStore;
    private final TransactionTemplate transactions;

    public void index(Long userId, Long novelId, Long outlineId, AiModelOption embedding) {
        index(userId, novelId, outlineId, null, embedding);
    }

    void index(Long userId, Long novelId, Long outlineId, Integer expectedVersion, AiModelOption selection) {
        novels.ownedNovel(userId, novelId, false);
        PlotOutline outline = outlines.requireActiveOutline(novelId, outlineId, false);
        if (expectedVersion != null && !expectedVersion.equals(outline.getVersion())) {
            throw new BizException(PlotErrorCode.OUTLINE_CHANGED);
        }
        EmbeddingModel embedding = gateway.embedding(selection);
        OutlineChunks chunks = OutlineChunks.from(outline);
        Map<String, Object> scope = Map.of(
                "user_id", userId,
                "novel_id", novelId,
                "source_type", SOURCE_TYPE,
                "source_id", outlineId);
        List<Point> points = buildPoints(userId, outline, chunks, scope, embedding);

        transactions.executeWithoutResult(status -> {
            // 向量生成期间允许编辑，在写入索引前锁定并核对来源。
            novels.ownedNovel(userId, novelId, true);
            PlotOutline current = outlines.requireActiveOutline(novelId, outlineId, true);
            if (!Objects.equals(outline.getVersion(), current.getVersion())
                    || outline.getType() != current.getType()
                    || !Objects.equals(outline.getTitle(), current.getTitle())
                    || !Objects.equals(outline.getContent(), current.getContent())) {
                throw new BizException(PlotErrorCode.OUTLINE_CHANGED);
            }
            vectorStore.replace(embedding.option(), scope, points);
        });
    }

    private List<Point> buildPoints(Long userId, PlotOutline outline, OutlineChunks chunks,
                                    Map<String, Object> scope, EmbeddingModel embedding) {
        int count = chunks.passages().size();
        List<Point> points = new ArrayList<>(count);
        String revision = SOURCE_TYPE + ":" + userId + ":" + outline.getNovelId() + ":" + outline.getId()
                + ":" + outline.getVersion() + ":" + chunks.hash();
        for (int start = 0; start < count; start += EMBEDDING_BATCH_SIZE) {
            int end = Math.min(start + EMBEDDING_BATCH_SIZE, count);
            List<String> texts = new ArrayList<>(end - start);
            for (int index = start; index < end; index++) texts.add(chunks.embeddingText(index));
            List<float[]> vectors = embedding.embed(texts);
            for (int index = start; index < end; index++) {
                String key = revision + ":" + index;
                UUID id = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
                Map<String, Object> payload = new HashMap<>(scope);
                payload.put("outline_type", outline.getType().name());
                payload.put("source_version", outline.getVersion());
                payload.put("source_hash", chunks.hash());
                payload.put("chunk_index", index);
                points.add(new Point(id, vectors.get(index - start), payload));
            }
        }
        return points;
    }
}
