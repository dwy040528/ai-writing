package com.ai.aiwriting.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;
import java.util.Map;

@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(
        Map<String, ProviderConfig> providers
) {
    public ProviderConfig requireProvider(String provider) {
        if (providers == null) {
            throw new IllegalStateException("缺少 AI Provider 配置");
        }
        ProviderConfig config = providers.get(provider);
        if (config == null) {
            throw new IllegalStateException("缺少 Provider 配置: " + provider);
        }
        return config;
    }

    public record ProviderConfig(
            String apiKey,
            String baseUrl,
            List<String> models
    ) {}
}
