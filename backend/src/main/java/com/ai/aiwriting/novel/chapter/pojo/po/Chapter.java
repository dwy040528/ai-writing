package com.ai.aiwriting.novel.chapter.pojo.po;

import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.ai.aiwriting.novel.chapter.pojo.dto.ChapterLayout;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 小说正文
 * */
@Getter
@Setter
@TableName(value = "novel_chapter")
public class Chapter {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long novelId;
    private String title;
    private Long volumeId;
    private Integer wordCount;
    private String content;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private ChapterLayout layout;
    private Long sortOrder;
    private ContentStatus status;
    private Long trashBatchId;
    private Integer revision;
    private LocalDateTime trashedAt;
    private LocalDateTime createAt;
    private LocalDateTime updateAt;
}
