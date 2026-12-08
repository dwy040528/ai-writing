package com.ai.aiwriting.ai.exception;

import com.ai.aiwriting.common.exception.ErrorCode;

public enum AiErrorCode implements ErrorCode {
    AI_PROVIDER_NOT_SUPPORTED(40002, "不支持的 AI 模型供应商"),
    AI_MODEL_NOT_SUPPORTED(40003, "不支持的 AI 模型"),
    AI_CALL_FAILED(50201, "AI 模型调用失败"),
    EMBEDDING_FAILED(50202, "文本向量化失败"),
    VECTOR_STORE_FAILED(50203, "向量索引写入失败"),
    VECTOR_SEARCH_FAILED(50204, "向量检索失败");

    private final int code;
    private final String message;

    AiErrorCode(int code, String message) {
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
