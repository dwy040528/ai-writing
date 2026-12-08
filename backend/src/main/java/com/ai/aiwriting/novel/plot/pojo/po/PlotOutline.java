package com.ai.aiwriting.novel.plot.pojo.po;

import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.ai.aiwriting.novel.plot.pojo.enums.PlotOutlineType;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 章节大纲
 * */
@Getter
@Setter
@TableName(value = "novel_plot_outline")
public class PlotOutline {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long novelId;
    /**
     * 大纲的上级大纲
     * 作品大纲没有上级，分卷大纲可关联作品大纲，章节大纲可关联分卷大纲。
     * */
    private Long parentId;
    /**
     * 大纲分级
     * 大纲分为三级：整本/卷/章
     * */
    private PlotOutlineType type;
    private String title;
    private String content;
    private Integer sortOrder;
    private Integer version;
    private ContentStatus status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
