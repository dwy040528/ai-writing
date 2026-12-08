package com.ai.aiwriting.ai.capability;

import java.util.List;
import java.util.Set;

/**
 * 供应商向索引和检索业务提供的向量化能力。实现负责把输入文本转换成向量，
 * 并保证批量结果和原文一一对应。索引和查询使用同一模型，确保生成的向量可比较。
 */
public interface EmbeddingCapability {
    Set<String> embeddingModelNames();

    default boolean supportsEmbeddingModel(String modelName) {
        return embeddingModelNames().contains(modelName);
    }

    /** 按输入顺序生成批量索引向量。 */
    List<float[]> embed(String modelName, List<String> texts);

    /** 生成在线查询向量，实现可为这条路径配置独立的超时。 */
    float[] embedQuery(String modelName, String text);
}
