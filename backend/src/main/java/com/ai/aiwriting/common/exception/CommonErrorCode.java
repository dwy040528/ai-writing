package com.ai.aiwriting.common.exception;

public enum CommonErrorCode implements ErrorCode {
    PARAM_INVALID(40001, "请求参数错误"),
    UNAUTHORIZED(40101, "用户未登录"),
    AUTHENTICATION_FAILED(40102, "账号或密码错误"),
    FORBIDDEN(40301, "无权执行此操作"),
    NOT_FOUND(40401, "资源不存在"),
    ACCOUNT_ALREADY_EXISTS(40901, "账号已存在"),
    INTERNAL_ERROR(50000, "服务器内部错误");

    private final int code;
    private final String message;

    CommonErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public int getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }
}
