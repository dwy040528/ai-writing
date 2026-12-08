package com.ai.aiwriting.novel.chat.pojo.vo;

import com.ai.aiwriting.ai.api.AiModelOption;

public record ChatRequest(String content, String provider, String modelName
        , String outlineId, AiModelOption embedding) {
    public ChatRequest(String content, String provider, String modelName, String outlineId) {
        this(content, provider, modelName, outlineId, null);
    }
}
