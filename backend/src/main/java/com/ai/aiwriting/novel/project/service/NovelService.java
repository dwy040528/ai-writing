package com.ai.aiwriting.novel.project.service;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.ai.aiwriting.novel.project.mapper.NovelMapper;
import com.ai.aiwriting.novel.project.pojo.dto.CreateNovelRequest;
import com.ai.aiwriting.novel.project.pojo.dto.UpdateNovelRequest;
import com.ai.aiwriting.novel.project.pojo.po.Novel;
import com.ai.aiwriting.novel.project.pojo.vo.NovelView;
import com.ai.aiwriting.user.service.UserService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NovelService {
    private final NovelMapper novels;
    private final UserService users;
    private final NovelCoverStorage covers;

    public List<NovelView> list(Long userId) {
        users.getProfile(userId);
        return novels.selectActiveNovels(userId)
                .stream().map(NovelView::from).toList();
    }

    public NovelView detail(Long userId, Long id) {
        return NovelView.from(ownedNovel(userId, id, false));
    }

    // 加锁查询必须在调用方的写事务中执行，确保锁覆盖后续业务更新。
    public Novel ownedNovel(Long userId, Long novelId, boolean lock) {
        users.getProfile(userId);
        Novel novel = novels.selectOwnedNovel(userId, novelId, lock);
        if (novel == null) throw new BizException(CommonErrorCode.NOT_FOUND);
        return novel;
    }

    public void increaseChapterCount(Novel novel) {
        novel.setTotalChapterCount(novel.getTotalChapterCount() + 1);
        if (novels.updateById(novel) != 1) throw new BizException(CommonErrorCode.INTERNAL_ERROR);
    }

    public void adjustWordCount(Novel novel, int delta) {
        novel.setTotalWordCount(novel.getTotalWordCount() + delta);
        if (novels.updateById(novel) != 1) throw new BizException(CommonErrorCode.INTERNAL_ERROR);
    }

    public void adjustVolumeCount(Novel novel, int delta) {
        novel.setTotalVolumeCount(novel.getTotalVolumeCount() + delta);
        if (novels.updateById(novel) != 1) throw new BizException(CommonErrorCode.INTERNAL_ERROR);
    }

    @Transactional
    public NovelView create(Long userId, CreateNovelRequest request, MultipartFile cover) {
        users.getProfile(userId);
        String coverUrl = covers.save(cover);
        try {
            if (coverUrl != null && TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) covers.delete(coverUrl);
                    }
                });
            }
            Novel novel = new Novel();
            novel.setName(request.name().trim());
            novel.setGenre(request.genre().trim());
            novel.setDescription(request.description() == null ? null : request.description().trim());
            novel.setCoverUrl(coverUrl);
            novel.setUserId(userId);
            novel.setStatus(ContentStatus.NORMAL);
            novel.setTotalWordCount(0L);
            novel.setTotalChapterCount(0);
            novel.setTotalVolumeCount(0);
            novel.setCreateTime(LocalDateTime.now());
            if (novels.insert(novel) != 1) throw new BizException(CommonErrorCode.INTERNAL_ERROR);
            return NovelView.from(novel);
        } catch (RuntimeException exception) {
            covers.delete(coverUrl);
            throw exception;
        }
    }

    @Transactional
    public NovelView update(Long userId, Long id, UpdateNovelRequest request, MultipartFile cover) {
        Novel novel = ownedNovel(userId, id, true);
        if (request.removeCover() && cover != null) throw new BizException(CommonErrorCode.PARAM_INVALID);
        String oldCover = novel.getCoverUrl();
        String newCover = cover == null ? null : covers.save(cover);
        String nextCover = request.removeCover() ? null : newCover == null ? oldCover : newCover;
        try {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) covers.delete(newCover);
                        else if (!java.util.Objects.equals(oldCover, nextCover)) covers.delete(oldCover);
                    }
                });
            }
            novel.setName(request.name().trim());
            novel.setGenre(request.genre().trim());
            novel.setDescription(request.description() == null ? null : request.description().trim());
            novel.setCoverUrl(nextCover);
            novel.setUpdateTime(LocalDateTime.now());
            int updated = novels.update(null, Wrappers.<Novel>lambdaUpdate().eq(Novel::getId, id)
                    .eq(Novel::getUserId, userId).eq(Novel::getStatus, ContentStatus.NORMAL)
                    .set(Novel::getName, novel.getName()).set(Novel::getGenre, novel.getGenre())
                    .set(Novel::getDescription, novel.getDescription()).set(Novel::getCoverUrl, nextCover)
                    .set(Novel::getUpdateTime, novel.getUpdateTime()));
            if (updated != 1) throw new BizException(CommonErrorCode.INTERNAL_ERROR);
            return NovelView.from(novel);
        } catch (RuntimeException exception) {
            covers.delete(newCover);
            throw exception;
        }
    }

    public Path cover(Long userId, String filename) {
        users.getProfile(userId);
        String url = covers.url(filename);
        Long count = novels.selectCount(Wrappers.<Novel>lambdaQuery()
                .eq(Novel::getCoverUrl, url)
                .eq(Novel::getUserId, userId)
                .eq(Novel::getStatus, ContentStatus.NORMAL));
        Path path = covers.path(filename);
        if (count == null || count == 0 || !Files.isRegularFile(path))
            throw new BizException(CommonErrorCode.NOT_FOUND);
        return path;
    }
}
