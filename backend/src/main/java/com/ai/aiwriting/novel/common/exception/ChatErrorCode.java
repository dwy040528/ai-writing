package com.ai.aiwriting.novel.common.exception;

import com.ai.aiwriting.common.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ChatErrorCode implements ErrorCode {
    GENERATING(40910, "会话正在生成，请等待完成或先停止生成"),
    CONTEXT_LIMIT(40010, "对话已达到上下文限制，请新建会话");
    private final int code;
    private final String message;
}
