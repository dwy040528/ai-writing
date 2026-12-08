package com.ai.aiwriting.novel.project.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateNovelRequest(
        @NotBlank(message = "请输入书名")
        @Size(max = 25, message = "书名最多25字")
        String name,
        @NotBlank(message = "请输入类型")
        @Size(max = 15, message = "类型最多15字")
        String genre,
        @Size(max = 500, message = "简介最多500字")
        String description) {
}
