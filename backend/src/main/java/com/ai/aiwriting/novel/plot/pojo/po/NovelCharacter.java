package com.ai.aiwriting.novel.plot.pojo.po;

import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("novel_plot_character")
public class NovelCharacter {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long novelId;
    private String name;
    /**
     * 性别为字符串，便于非二元化性别
     * */
    private String gender;
    private String age;
    private Integer roleType;
    @TableField("`identity`")
    private String identity;
    private String appearance;
    private String personality;
    private String background;
    // 数据库 JSON 列以字符串映射，由人物服务统一转换为有序属性列表。
    private String extra;
    private Long sortOrder;
    private ContentStatus status;
    private Integer revision;
    private LocalDateTime trashedAt;
    private Long trashBatchId;
    private LocalDateTime createAt;
    private LocalDateTime updateAt;
}
