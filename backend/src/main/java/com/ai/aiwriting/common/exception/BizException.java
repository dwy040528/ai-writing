package com.ai.aiwriting.common.exception;

import java.util.Objects;

/**
 * 业务层exception基础设施
 * */
public class BizException extends RuntimeException {
    private final ErrorCode errorCode;


    public BizException(ErrorCode errorCode) {
        this(errorCode, null);
    }

    public BizException(ErrorCode errorCode, Throwable cause) {
        super(Objects.requireNonNull(errorCode, "errorCode").getMessage(), cause);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
