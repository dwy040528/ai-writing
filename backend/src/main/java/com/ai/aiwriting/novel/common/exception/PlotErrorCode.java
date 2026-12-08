package com.ai.aiwriting.novel.common.exception;

import com.ai.aiwriting.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum PlotErrorCode implements ErrorCode {
    OUTLINE_CHANGED(40904, "大纲已更新，请重新建立索引"),
    VERSION_CONFLICT(40905, "大纲已在其他位置修改，请复制当前内容后重新加载");

    private final int code;
    private final String message;
}
