package com.ai.aiwriting.novel.chapter.pojo.vo;

import com.ai.aiwriting.novel.chapter.pojo.po.Volume;

public record VolumeView(String id, String name, int chapterCount) {
    public static VolumeView from(Volume volume) {
        return new VolumeView(volume.getId().toString(),
                volume.getName(),
                volume.getTotalChapterCount());
    }
}
