package com.ai.aiwriting.novel.chapter.pojo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateVolumeRequest(
        @NotBlank(message = "请输入卷名称")
        @Size(max = 25, message = "卷名称最多25字")
        String name
) {}
