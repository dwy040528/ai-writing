package com.ai.aiwriting.novel.chat.pojo.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum MessageRole {
    USER(0, "user"),
    ASSISTANT(1, "assistant");

    @EnumValue
    private final Integer code;

    private final String description;
}
