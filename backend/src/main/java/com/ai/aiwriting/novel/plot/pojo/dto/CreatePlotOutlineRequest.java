package com.ai.aiwriting.novel.plot.pojo.dto;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.novel.plot.pojo.enums.PlotOutlineType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreatePlotOutlineRequest(
        @NotNull(message = "请选择大纲层级") PlotOutlineType type,
        @NotBlank(message = "请输入大纲标题") @Size(max = 50, message = "大纲标题最多50字") String title,
        String content,
        Long parentId,
        AiModelOption embedding
) {}
