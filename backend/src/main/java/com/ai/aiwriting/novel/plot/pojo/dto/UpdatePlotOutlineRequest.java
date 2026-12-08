package com.ai.aiwriting.novel.plot.pojo.dto;

import com.ai.aiwriting.ai.api.AiModelOption;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record UpdatePlotOutlineRequest(
        @NotBlank(message = "请输入大纲标题") @Size(max = 50, message = "大纲标题最多50字") String title,
        @NotNull String content,
        @NotNull @Positive Integer version,
        AiModelOption embedding
) {}
