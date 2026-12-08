package com.ai.aiwriting.novel.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ContentStatus {
    NORMAL(0, "正常"),
    TRASHED(1, "回收站"),
    DELETED(2, "已删除");

    @EnumValue
    private final Integer code;

    private final String description;
}
