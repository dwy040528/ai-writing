package com.ai.aiwriting.ai.model;

import com.ai.aiwriting.ai.exception.AiErrorCode;
import com.ai.aiwriting.ai.provider.AiProviderAdapter;
import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** 按供应商标识注册适配器，根据接口查找供应商具备的能力。模型由各适配器持有。 */
@Component
final class AiModelProviderRegistry {
    private final Map<String, AiProviderAdapter> providers;

    public AiModelProviderRegistry(List<AiProviderAdapter> adapters) {
        Map<String, AiProviderAdapter> registered = new HashMap<>();

        for (AiProviderAdapter adapter : adapters) {
            String provider = adapter.provider();
            if (registered.putIfAbsent(provider, adapter) != null) {
                throw new IllegalStateException(
                        "重复注册模型供应商: " + provider
                );
            }
        }

        this.providers = Map.copyOf(registered);
    }

    public Stream<AiProviderAdapter> adaptersWith(Class<?> capability) {
        return providers.values().stream().filter(capability::isInstance)
                .sorted(Comparator.comparing(AiProviderAdapter::provider));
    }

    public <T> T requireCapability(String provider, Class<T> capability) {
        if (!StringUtils.hasText(provider)) throw new BizException(CommonErrorCode.PARAM_INVALID);
        AiProviderAdapter adapter = providers.get(provider);
        if (!capability.isInstance(adapter)) throw new BizException(AiErrorCode.AI_PROVIDER_NOT_SUPPORTED);
        return capability.cast(adapter);
    }
}
