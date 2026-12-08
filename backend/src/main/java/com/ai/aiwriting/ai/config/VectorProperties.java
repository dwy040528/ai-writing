package com.ai.aiwriting.ai.config;

import com.ai.aiwriting.ai.api.AiModelOption;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.ai.vector")
public record VectorProperties(Qdrant qdrant) {
    public record Qdrant(String baseUrl, String collection, String apiKey, AiModelOption legacyEmbedding) {}
}
