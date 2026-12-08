package com.ai.aiwriting.novel.chapter.pojo.po;

import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 卷
 * */
@Getter
@Setter
@TableName(value = "novel_volume")
public class Volume {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private Long novelId;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private ContentStatus status;
    private Long trashBatchId;
    private Integer totalChapterCount;
}
