package com.ai.aiwriting.novel.plot.pojo.vo;

import com.ai.aiwriting.novel.plot.pojo.enums.PlotOutlineType;
import com.ai.aiwriting.novel.plot.pojo.po.PlotOutline;

public record PlotOutlineView(String id, PlotOutlineType type, String title, String content, String parentId, int version) {
    public static PlotOutlineView from(PlotOutline outline) {
        return new PlotOutlineView(outline.getId().toString(), outline.getType(), outline.getTitle(),
                outline.getContent() == null ? "" : outline.getContent(),
                outline.getParentId() == null ? null : outline.getParentId().toString(), outline.getVersion());
    }
}
