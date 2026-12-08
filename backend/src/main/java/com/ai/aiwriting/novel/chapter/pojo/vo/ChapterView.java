package com.ai.aiwriting.novel.chapter.pojo.vo;

import com.ai.aiwriting.novel.chapter.pojo.po.Chapter;
import com.ai.aiwriting.novel.chapter.pojo.dto.ChapterLayout;

public record ChapterView(String id, String title, String content, int wordCount, int revision, String volumeId, ChapterLayout layout) {
    public ChapterView(String id, String title, String content, int wordCount, int revision, String volumeId) {
        this(id, title, content, wordCount, revision, volumeId, null);
    }

    public static ChapterView from(Chapter chapter) {
        return new ChapterView(chapter.getId().toString(),
                chapter.getTitle(),
                chapter.getContent() == null ? "" : chapter.getContent(),
                chapter.getWordCount(),
                chapter.getRevision(),
                chapter.getVolumeId() == null ? null : chapter.getVolumeId().toString(), chapter.getLayout());
    }
}
