package com.ai.aiwriting.novel.common.exception;

import com.ai.aiwriting.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum CharacterErrorCode implements ErrorCode {
    REVISION_CONFLICT(40906, "人物卡已在其他位置修改，请复制当前内容后重新加载");

    private final int code;
    private final String message;
}
