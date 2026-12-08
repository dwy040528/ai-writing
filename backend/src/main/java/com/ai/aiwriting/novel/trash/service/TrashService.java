package com.ai.aiwriting.novel.trash.service;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.ai.aiwriting.novel.project.pojo.po.Novel;
import com.ai.aiwriting.novel.project.service.NovelCoverStorage;
import com.ai.aiwriting.novel.project.service.NovelService;
import com.ai.aiwriting.novel.trash.mapper.TrashMapper;
import com.ai.aiwriting.novel.trash.pojo.dto.RestoreRequest.Item;
import com.ai.aiwriting.novel.trash.pojo.po.TrashBatch;
import com.ai.aiwriting.novel.trash.pojo.vo.TrashItem;
import com.ai.aiwriting.novel.trash.pojo.vo.TrashResource;
import com.ai.aiwriting.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 协调小说资源的移入、还原与彻底删除，按事务维护批次和资源状态。 */
@Service
@RequiredArgsConstructor
public class TrashService {
    private static final Set<String> CONTENT_TYPES = Set.of("volume", "chapter", "outline", "character", "conversation");

    private final TrashMapper trash;
    private final NovelService novels;
    private final UserService users;
    private final NovelCoverStorage covers;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void remove(Long userId, Long novelId, String type, Long id) {
        novels.ownedNovel(userId, novelId, true);
        TrashBatch batch = new TrashBatch();
        batch.setUserId(userId);
        batch.setRootType(type);
        batch.setRootId(id);
        batch.setTrashedAt(LocalDateTime.now());
        if (trash.insert(batch) != 1) throw new BizException(CommonErrorCode.INTERNAL_ERROR);
        Long batchId = batch.getId();
        switch (type) {
            case "novel" -> {
                if (!Objects.equals(id, novelId)) throw new BizException(CommonErrorCode.NOT_FOUND);
                requireChanged(trash.trashNovel(novelId, batchId));
                trash.trashVolumes(novelId, null, batchId);
                trash.trashChapters(novelId, null, null, batchId, batch.getTrashedAt());
                trash.trashOutlines(novelId, null, null, batchId);
                trash.pauseOutlineTasks(novelId, batchId, LocalDateTime.now(ZoneOffset.UTC));
                trash.trashCharacters(novelId, null, batchId, batch.getTrashedAt());
                trash.trashConversations(userId, novelId, null, batchId);
                recount(novelId);
            }
            case "volume" -> {
                requireChanged(trash.trashVolumes(novelId, id, batchId));
                trash.trashChapters(novelId, id, null, batchId, batch.getTrashedAt());
                recount(novelId);
            }
            case "chapter" -> {
                requireChanged(trash.trashChapters(novelId, null, id, batchId, batch.getTrashedAt()));
                recount(novelId);
            }
            case "outline" -> {
                requireChanged(trash.trashOutlines(novelId, id, null, batchId));
                trash.trashOutlines(novelId, null, id, batchId);
                trash.pauseOutlineTasks(novelId, batchId, LocalDateTime.now(ZoneOffset.UTC));
            }
            case "character" -> requireChanged(trash.trashCharacters(novelId, id, batchId, batch.getTrashedAt()));
            case "conversation" -> requireChanged(trash.trashConversations(userId, novelId, id, batchId));
            default -> throw new BizException(CommonErrorCode.PARAM_INVALID);
        }
    }

    public List<TrashItem> listNovels(Long userId) {
        users.getProfile(userId);
        return trash.listNovels(userId).stream().map(TrashItem::from).toList();
    }

    @Transactional(readOnly = true)
    public List<TrashItem> listContents(Long userId, Long novelId) {
        novels.ownedNovel(userId, novelId, false);
        return trash.listContents(userId, novelId, null).stream().map(TrashItem::from).toList();
    }

    /** 还原书架入口。随书移入的内容留在书内回收站，可按需还原。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void restoreNovel(Long userId, Long novelId) {
        lockTrashedNovel(userId, novelId);
        requireChanged(trash.restoreNovel(novelId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void restoreContents(Long userId, Long novelId, List<Item> items) {
        if (items.isEmpty() || items.stream().anyMatch(item -> !CONTENT_TYPES.contains(item.type()))) {
            throw new BizException(CommonErrorCode.PARAM_INVALID);
        }
        novels.ownedNovel(userId, novelId, true);
        List<Item> selection = items.stream().distinct().toList();
        List<TrashResource> resources = matchingContents(userId, novelId, selection);
        LocalDateTime now = LocalDateTime.now();

        // 卷与无上级的大纲先还原，子项随后检查原上级是否可用。
        List<TrashResource> ordered = resources.stream()
                .sorted(Comparator.comparing(resource -> resource.getParentId() != null)).toList();
        for (TrashResource resource : ordered) {
            Long id = resource.getId();
            Long parentId = resource.getParentId();
            int changed = switch (resource.getType()) {
                case "volume" -> trash.restoreVolume(novelId, id);
                case "chapter" -> trash.restoreChapter(novelId, id,
                        parentId == null ? null : trash.activeVolume(novelId, parentId));
                case "outline" -> trash.restoreOutline(novelId, id,
                        parentId == null ? null : trash.activeOutlineParent(novelId, parentId));
                case "character" -> trash.restoreCharacter(novelId, id, now);
                case "conversation" -> trash.restoreConversation(userId, novelId, id);
                default -> throw new BizException(CommonErrorCode.INTERNAL_ERROR);
            };
            requireChanged(changed);
        }
        if (selection.stream().anyMatch(item -> "volume".equals(item.type()) || "chapter".equals(item.type()))) {
            recount(novelId);
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void purgeContents(Long userId, Long novelId, List<Item> items) {
        if (items.isEmpty() || items.stream().anyMatch(item -> !"character".equals(item.type()))) {
            throw new BizException(CommonErrorCode.PARAM_INVALID);
        }
        novels.ownedNovel(userId, novelId, true);
        List<Item> selection = items.stream().distinct().toList();
        matchingContents(userId, novelId, selection);
        List<Long> ids = selection.stream().map(Item::id).toList();
        if (trash.purgeCharacters(novelId, ids) != ids.size()) throw new BizException(CommonErrorCode.NOT_FOUND);
        trash.purgeCharacterBatches(userId, ids);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void purgeNovel(Long userId, Long novelId) {
        Novel novel = lockTrashedNovel(userId, novelId);
        // 先用资源记录定位所属批次，再按数据库外键顺序删除子记录和小说。
        trash.purgeNovelBatches(userId, novelId);
        trash.purgeNovelMessages(novelId);
        trash.purgeNovelConversations(novelId);
        trash.purgeNovelChapters(novelId);
        trash.purgeNovelVolumes(novelId);
        trash.purgeNovelOutlineTasks(novelId);
        trash.purgeNovelOutlines(novelId);
        trash.purgeNovelCharacters(novelId);
        requireChanged(trash.purgeNovel(userId, novelId));

        // 数据库提交后再删封面，避免事务回滚后小说引用的文件已经丢失。
        if (novel.getCoverUrl() != null) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    covers.delete(novel.getCoverUrl());
                }
            });
        }
    }

    private Novel lockTrashedNovel(Long userId, Long novelId) {
        users.getProfile(userId);
        Novel novel = trash.lockNovel(userId, novelId);
        if (novel == null || novel.getStatus() != ContentStatus.TRASHED
                || novel.getTrashBatchId() == null) throw new BizException(CommonErrorCode.NOT_FOUND);
        return novel;
    }

    private List<TrashResource> matchingContents(Long userId, Long novelId, List<Item> selection) {
        List<TrashResource> resources = trash.listContents(userId, novelId, selection);
        if (resources.size() != selection.size()) throw new BizException(CommonErrorCode.NOT_FOUND);
        return resources;
    }

    private void recount(Long novelId) {
        trash.recountVolumes(novelId);
        trash.recountNovel(novelId);
    }

    private void requireChanged(int affected) {
        if (affected != 1) throw new BizException(CommonErrorCode.NOT_FOUND);
    }
}
