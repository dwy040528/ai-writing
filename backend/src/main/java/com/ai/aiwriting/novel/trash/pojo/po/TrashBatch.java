package com.ai.aiwriting.novel.trash.pojo.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/** 记录一次删除操作及删除时间。 */
@Getter
@Setter
@TableName("novel_trash_batch")
public class TrashBatch {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String rootType;
    private Long rootId;
    private LocalDateTime trashedAt;
}
