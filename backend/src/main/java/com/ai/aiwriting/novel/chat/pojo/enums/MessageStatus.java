package com.ai.aiwriting.novel.chat.pojo.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum MessageStatus {
    GENERATING(0, "生成中"),
    COMPLETED(1, "已完成"),
    FAILED(2, "失败");

    @EnumValue
    private final Integer code;

    private final String description;
}
