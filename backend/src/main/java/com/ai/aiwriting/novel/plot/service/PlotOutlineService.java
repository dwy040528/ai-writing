package com.ai.aiwriting.novel.plot.service;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.model.DefaultAiModelGateway;
import com.ai.aiwriting.ai.model.EmbeddingModel;
import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.ai.aiwriting.novel.common.exception.PlotErrorCode;
import com.ai.aiwriting.novel.plot.mapper.PlotOutlineIndexTaskMapper;
import com.ai.aiwriting.novel.plot.mapper.PlotOutlineMapper;
import com.ai.aiwriting.novel.plot.pojo.dto.CreatePlotOutlineRequest;
import com.ai.aiwriting.novel.plot.pojo.dto.UpdatePlotOutlineRequest;
import com.ai.aiwriting.novel.plot.pojo.enums.PlotOutlineType;
import com.ai.aiwriting.novel.plot.pojo.po.PlotOutline;
import com.ai.aiwriting.novel.plot.pojo.vo.PlotOutlineView;
import com.ai.aiwriting.novel.project.service.NovelService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 管理小说大纲的创建、读取和保存，以 MySQL 为正文和版本的事实来源。
 * 保存时校验层级或版本。正文非空且请求指定嵌入模型时，在同一事务中登记索引任务。
 * 聊天直读复用这里的归属校验，可直接读取当前有效版本，无需等待向量索引生成。
 */
@Service
@RequiredArgsConstructor
public class PlotOutlineService {
    private static final int MAX_CONTENT_BYTES = 1_000_000;
    private final PlotOutlineMapper outlines;
    private final NovelService novels;
    private final PlotOutlineIndexTaskMapper indexTasks;
    private final DefaultAiModelGateway gateway;

    public List<PlotOutlineView> list(Long userId, Long novelId) {
        novels.ownedNovel(userId, novelId, false);
        return outlines.selectList(activeForNovel(novelId)
                        .orderByAsc(PlotOutline::getSortOrder, PlotOutline::getId))
                .stream().map(PlotOutlineView::from).toList();
    }

    /** 优先按 ID 读取，其次按标题或作品级大纲查找。最多返回两项，以便调用方判断匹配是否唯一。 */
    public List<PlotOutlineView> readCurrent(Long userId, Long novelId, Long outlineId, String title) {
        novels.ownedNovel(userId, novelId, false);
        if (outlineId != null) return List.of(PlotOutlineView.from(requireActiveOutline(novelId, outlineId, false)));
        return outlines.selectList(activeForNovel(novelId)
                        .eq(title != null, PlotOutline::getTitle, title)
                        .eq(title == null, PlotOutline::getType, PlotOutlineType.NOVEL)
                        .last("LIMIT 2"))
                .stream().map(PlotOutlineView::from).toList();
    }

    @Transactional
    public PlotOutlineView create(Long userId, Long novelId, CreatePlotOutlineRequest request) {
        novels.ownedNovel(userId, novelId, true);
        String content = request.content() == null ? "" : request.content();
        validateContentSize(content);
        if (request.parentId() != null) {
            if (request.type() != PlotOutlineType.CHAPTER
                    || requireActiveOutline(novelId, request.parentId(), false).getType() != PlotOutlineType.VOLUME) {
                throw new BizException(CommonErrorCode.PARAM_INVALID);
            }
        }

        PlotOutline last = outlines.selectOne(Wrappers.<PlotOutline>lambdaQuery()
                .eq(PlotOutline::getNovelId, novelId).select(PlotOutline::getSortOrder)
                .orderByDesc(PlotOutline::getSortOrder, PlotOutline::getId).last("LIMIT 1"));
        PlotOutline outline = new PlotOutline();
        outline.setNovelId(novelId);
        outline.setType(request.type());
        outline.setParentId(request.parentId());
        outline.setTitle(request.title().trim());
        outline.setContent(content);
        outline.setSortOrder(last == null || last.getSortOrder() == null ? 0 : last.getSortOrder() + 1);
        outline.setVersion(1);
        outline.setStatus(ContentStatus.NORMAL);
        outline.setCreateTime(LocalDateTime.now());
        if (outlines.insert(outline) != 1) throw new BizException(CommonErrorCode.INTERNAL_ERROR);
        if (!content.isBlank() && request.embedding() != null) scheduleIndex(userId, outline, request.embedding());
        return PlotOutlineView.from(outline);
    }

    @Transactional
    public PlotOutlineView update(Long userId, Long novelId, Long outlineId, UpdatePlotOutlineRequest request) {
        novels.ownedNovel(userId, novelId, true);
        PlotOutline current = requireActiveOutline(novelId, outlineId, false);
        validateContentSize(request.content());
        String title = request.title().trim();
        if (!Objects.equals(current.getVersion(), request.version())) {
            throw new BizException(PlotErrorCode.VERSION_CONFLICT);
        }
        if (title.equals(current.getTitle()) && request.content().equals(Objects.toString(current.getContent(), ""))) {
            return PlotOutlineView.from(current);
        }
        int version = request.version() + 1;
        int updated = outlines.update(Wrappers.<PlotOutline>lambdaUpdate()
                .eq(PlotOutline::getNovelId, novelId)
                .eq(PlotOutline::getId, outlineId)
                .eq(PlotOutline::getStatus, ContentStatus.NORMAL)
                .eq(PlotOutline::getVersion, request.version())
                .set(PlotOutline::getTitle, title)
                .set(PlotOutline::getContent, request.content())
                .set(PlotOutline::getVersion, version)
                .set(PlotOutline::getUpdateTime, LocalDateTime.now()));
        if (updated != 1) throw new BizException(PlotErrorCode.VERSION_CONFLICT);

        current.setTitle(title);
        current.setContent(request.content());
        current.setVersion(version);
        if (request.content().isBlank() || request.embedding() == null) {
            indexTasks.cancel(outlineId);
        } else {
            scheduleIndex(userId, current, request.embedding());
        }
        return PlotOutlineView.from(current);
    }

    private void scheduleIndex(Long userId, PlotOutline outline, AiModelOption requestedModel) {
        EmbeddingModel model = gateway.embedding(requestedModel);
        indexTasks.schedule(outline.getId(), outline.getNovelId(), userId, outline.getVersion(),
                LocalDateTime.now(ZoneOffset.UTC).plusSeconds(2), model.option());
    }

    public PlotOutline requireActiveOutline(Long novelId, Long outlineId, boolean lock) {
        PlotOutline outline = outlines.selectOne(activeForNovel(novelId)
                .eq(PlotOutline::getId, outlineId)
                .last(lock, "FOR UPDATE"));
        if (outline == null) throw new BizException(CommonErrorCode.NOT_FOUND);
        return outline;
    }

    List<Long> inactiveOutlineIds(Long novelId) {
        return outlines.selectList(Wrappers.<PlotOutline>lambdaQuery()
                        .select(PlotOutline::getId)
                        .eq(PlotOutline::getNovelId, novelId)
                        .ne(PlotOutline::getStatus, ContentStatus.NORMAL))
                .stream().map(PlotOutline::getId).toList();
    }

    List<PlotOutline> activeOutlines(Long novelId, Set<Long> ids) {
        return outlines.selectList(activeForNovel(novelId).in(PlotOutline::getId, ids));
    }

    boolean hasSearchableOutline(Long novelId) {
        return outlines.exists(activeForNovel(novelId).ne(PlotOutline::getContent, ""));
    }

    private LambdaQueryWrapper<PlotOutline> activeForNovel(Long novelId) {
        return Wrappers.<PlotOutline>lambdaQuery()
                .eq(PlotOutline::getNovelId, novelId)
                .eq(PlotOutline::getStatus, ContentStatus.NORMAL);
    }

    private void validateContentSize(String content) {
        if (content.getBytes(StandardCharsets.UTF_8).length > MAX_CONTENT_BYTES) {
            throw new BizException(CommonErrorCode.PARAM_INVALID);
        }
    }
}
