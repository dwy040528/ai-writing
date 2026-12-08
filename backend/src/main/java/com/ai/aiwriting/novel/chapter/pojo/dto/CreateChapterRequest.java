package com.ai.aiwriting.novel.chapter.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateChapterRequest(
        @NotBlank(message = "请输入章节名称")
        @Size(max = 50, message = "章节名称最多50字")
        String title,
        Long volumeId
) {}
