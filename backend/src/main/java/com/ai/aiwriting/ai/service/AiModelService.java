package com.ai.aiwriting.ai.service;

import com.ai.aiwriting.ai.api.AiModelOption;

import java.util.List;

/** 向 HTTP 层提供可选聊天模型和嵌入模型的查询接口。 */
public interface AiModelService {
    List<AiModelOption> listChatModels();

    List<AiModelOption> listEmbeddingModels();
}
