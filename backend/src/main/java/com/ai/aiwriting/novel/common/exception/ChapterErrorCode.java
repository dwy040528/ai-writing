package com.ai.aiwriting.novel.common.exception;

import com.ai.aiwriting.common.exception.ErrorCode;
import lombok.Getter;

@Getter
public enum ChapterErrorCode implements ErrorCode {
    REVISION_CONFLICT(40902, "章节已在其他位置修改，请复制当前内容后重新加载"),
    CONTENT_TOO_LARGE(40011, "章节内容过长");
    private final int code;
    private final String message;
    ChapterErrorCode(int code, String message) { this.code = code; this.message = message; }
}
