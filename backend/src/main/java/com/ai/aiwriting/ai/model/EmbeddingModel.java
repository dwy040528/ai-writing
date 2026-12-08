package com.ai.aiwriting.ai.model;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.capability.EmbeddingCapability;

import java.util.List;

/** 网关校验后绑定的嵌入模型，可在一次对话或索引任务中复用。 */
public final class EmbeddingModel {
    private final AiModelOption option;
    private final EmbeddingCapability capability;

    EmbeddingModel(AiModelOption option, EmbeddingCapability capability) {
        this.option = option;
        this.capability = capability;
    }

    /** 用于保存索引任务和定位对应的向量集合。 */
    public AiModelOption option() {
        return option;
    }

    public List<float[]> embed(List<String> texts) {
        return capability.embed(option.modelName(), texts);
    }

    public float[] embedQuery(String text) {
        return capability.embedQuery(option.modelName(), text);
    }
}
