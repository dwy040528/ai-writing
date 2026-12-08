package com.ai.aiwriting.user.pojo.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum UserStatus {
    DISABLED(0, "禁用"),
    NORMAL(1, "正常"),
    BANNED(2, "封禁");

    @EnumValue
    private final Integer code;

    private final String description;
}
