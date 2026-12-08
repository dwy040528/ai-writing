package com.ai.aiwriting.novel.chapter.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateChapterRequest(
        @NotBlank @Size(max = 50)
        String title,
        @NotNull
        String content,
        @NotNull
        Integer revision,
        ChapterLayout layout
) {
    public UpdateChapterRequest(String title, String content, Integer revision) {
        this(title, content, revision, null);
    }
}
