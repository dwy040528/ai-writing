package com.ai.aiwriting.novel.common.exception;

import com.ai.aiwriting.common.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum NovelErrorCode implements ErrorCode {
    INVALID_COVER(40010, "封面须为有效的JPEG或PNG图片，大小不超过5 MiB，宽高不超过4096像素"),
    COVER_STORAGE_FAILED(50010, "封面保存失败，请稍后重试");

    private final int code;
    private final String message;
}
