package com.ai.aiwriting.novel.plot.pojo.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum PlotOutlineType {
    NOVEL(0, "整本"),
    VOLUME(1, "卷"),
    CHAPTER(2, "章");

    @EnumValue
    private final Integer code;

    private final String description;
}
