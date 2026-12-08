package com.ai.aiwriting.ai.provider;

import com.ai.aiwriting.ai.config.AiProperties;

/** 在构造时按供应商标识读取配置，供具体适配器初始化客户端。 */
public abstract class AiProviderAdapter {
    private final String provider;
    private final AiProperties.ProviderConfig config;

    protected AiProviderAdapter(String provider, AiProperties properties) {
        this.provider = provider;
        this.config = properties.requireProvider(provider);
    }

    public final String provider() {
        return provider;
    }

    protected final AiProperties.ProviderConfig config() {
        return config;
    }
}
