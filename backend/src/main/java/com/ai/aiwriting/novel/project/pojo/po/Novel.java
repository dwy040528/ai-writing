package com.ai.aiwriting.novel.project.pojo.po;

import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 小说基本信息
 * */
@Getter
@Setter
@TableName(value = "novel")
public class Novel {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String coverUrl;
    /**
     * 简介
     * */
    private String description;
    private String genre;
    /**
     * 全文总字数
     * */
    private Long totalWordCount;
    /**
     * 总章节数
     * */
    private Integer totalChapterCount;
    /**
     * 总卷数量
     * */
    private Integer totalVolumeCount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    /**
     * 状态
     * 正常/回收站/已删除
     * */
    private ContentStatus status;
    /**
     * 表示这条内容属于哪一次删除操作
     * */
    private Long trashBatchId;
    private Long userId;
}
