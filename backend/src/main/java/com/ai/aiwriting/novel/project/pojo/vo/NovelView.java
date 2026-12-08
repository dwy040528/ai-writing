package com.ai.aiwriting.novel.project.pojo.vo;

import com.ai.aiwriting.novel.project.pojo.po.Novel;
import java.time.LocalDateTime;

public record NovelView(
        String id,
        String name,
        String genre,
        String description,
        String coverUrl,
        Long totalWordCount,
        Integer totalChapterCount,
        Integer totalVolumeCount,
        LocalDateTime createTime,
        LocalDateTime updateTime) {
    public static NovelView from(Novel novel) {
        return new NovelView(
                novel.getId().toString(),
                novel.getName(),
                novel.getGenre(),
                novel.getDescription(),
                novel.getCoverUrl(),
                novel.getTotalWordCount(),
                novel.getTotalChapterCount(),
                novel.getTotalVolumeCount(),
                novel.getCreateTime(),
                novel.getUpdateTime());
    }
}
