package com.ai.aiwriting.novel.chapter.service;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.ai.aiwriting.novel.chapter.mapper.VolumeMapper;
import com.ai.aiwriting.novel.chapter.pojo.dto.CreateVolumeRequest;
import com.ai.aiwriting.novel.chapter.pojo.po.Volume;
import com.ai.aiwriting.novel.chapter.pojo.vo.VolumeView;
import com.ai.aiwriting.novel.project.pojo.po.Novel;
import com.ai.aiwriting.novel.project.service.NovelService;
import com.ai.aiwriting.novel.trash.service.TrashService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class VolumeService {
    private final NovelService novels;
    private final VolumeMapper volumes;
    private final TrashService trash;

    /**
     * 校验卷属于当前小说且处于正常状态。
     * */
    Volume volume(Long novelId, Long volumeId) {
        Volume volume = volumes.selectOne(Wrappers.<Volume>lambdaQuery()
                .eq(Volume::getNovelId, novelId)
                .eq(Volume::getId, volumeId)
                .eq(Volume::getStatus, ContentStatus.NORMAL));
        if (volume == null) throw new BizException(CommonErrorCode.NOT_FOUND);
        return volume;
    }

    // 调用方持有小说行锁，并在同一写事务中完成章节创建和计数更新。
    void increaseChapterCount(Volume volume) {
        volume.setTotalChapterCount(volume.getTotalChapterCount() + 1);
        if (volumes.updateById(volume) != 1) throw new BizException(CommonErrorCode.INTERNAL_ERROR);
    }

    public List<VolumeView> list(Long userId, Long novelId) {
        novels.ownedNovel(userId, novelId, false);
        return volumes.selectActiveVolumes(novelId)
                .stream().map(VolumeView::from).toList();
    }

    @Transactional
    public VolumeView create(Long userId, Long novelId, CreateVolumeRequest request) {
        Novel novel = novels.ownedNovel(userId, novelId, true);
        Volume volume = new Volume();
        volume.setNovelId(novelId);
        volume.setName(request.name().trim());
        volume.setStatus(ContentStatus.NORMAL);
        volume.setTotalChapterCount(0);
        volume.setCreateTime(LocalDateTime.now());
        if (volumes.insert(volume) != 1) throw new BizException(CommonErrorCode.INTERNAL_ERROR);
        novels.adjustVolumeCount(novel, 1);
        return VolumeView.from(volume);
    }

    @Transactional
    public void remove(Long userId, Long novelId, Long volumeId) {
        trash.remove(userId, novelId, "volume", volumeId);
    }
}
