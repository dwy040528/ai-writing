package com.ai.aiwriting.ai.service;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.model.DefaultAiModelGateway;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** 将模型目录查询委托给 AI 网关。 */
@Service
@RequiredArgsConstructor
final class DefaultAiModelService implements AiModelService {
    private final DefaultAiModelGateway gateway;

    @Override
    public List<AiModelOption> listChatModels() {
        return gateway.listModels();
    }

    @Override
    public List<AiModelOption> listEmbeddingModels() {
        return gateway.listEmbeddingModels();
    }
}
