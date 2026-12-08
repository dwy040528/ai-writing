package com.ai.aiwriting.ai.model;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.api.AiFeature;
import com.ai.aiwriting.ai.api.ModelCallContext;
import com.ai.aiwriting.ai.capability.ChatCapability;
import com.ai.aiwriting.ai.config.AiProperties;
import com.ai.aiwriting.ai.exception.AiErrorCode;
import com.ai.aiwriting.ai.provider.AiProviderAdapter;
import com.ai.aiwriting.ai.provider.DeepSeekAdapter;
import com.ai.aiwriting.ai.provider.OllamaAdapter;
import com.ai.aiwriting.common.exception.BizException;
import io.agentscope.core.model.Model;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiModelProviderRegistryTest {
    @Test void listsOnlyRegisteredModelsInConfigurationOrderWithoutSecrets() {
        var alpha = new TestProvider();
        var deepseek = new DeepSeekAdapter(new AiProperties(Map.of("deepseek",
                new AiProperties.ProviderConfig("test-key", "http://127.0.0.1:11435", List.of("second", "first")))));
        var embeddings = spy(new OllamaAdapter(new AiProperties(Map.of("ollama",
                new AiProperties.ProviderConfig(null, "http://127.0.0.1:11434", List.of("search-model"))))));
        var selected = new AiModelOption("ollama", "search-model");
        var registry = new AiModelProviderRegistry(List.of(deepseek, alpha, embeddings));
        var gateway = new DefaultAiModelGateway(registry);
        assertEquals(List.of(new AiModelOption("alpha", "other"), new AiModelOption("deepseek", "second"),
                new AiModelOption("deepseek", "first")), gateway.listModels());
        assertEquals(List.of(selected), gateway.listEmbeddingModels());
        var texts = List.of("大纲");
        var vector = new float[] {1.0f};
        doReturn(List.of(vector)).when(embeddings).embed(selected.modelName(), texts);
        doReturn(vector).when(embeddings).embedQuery(selected.modelName(), "查询");
        var embedding = gateway.embedding(selected);
        assertEquals(selected, embedding.option());
        assertSame(vector, embedding.embed(texts).get(0));
        assertSame(vector, embedding.embedQuery("查询"));
        verify(embeddings).supportsEmbeddingModel(selected.modelName());
        assertThrows(BizException.class, () -> gateway.embedding(null));
        assertEquals(AiErrorCode.AI_PROVIDER_NOT_SUPPORTED, assertThrows(BizException.class,
                () -> gateway.embedding(new AiModelOption("alpha", "first"))).getErrorCode());
        assertEquals(AiErrorCode.AI_MODEL_NOT_SUPPORTED, assertThrows(BizException.class,
                () -> gateway.embedding(new AiModelOption("ollama", "unknown"))).getErrorCode());
        var context = new ModelCallContext("1", AiFeature.CHAT);
        assertEquals(AiErrorCode.AI_MODEL_NOT_SUPPORTED,
                assertThrows(BizException.class, () -> gateway.model("deepseek", "other", context)).getErrorCode());
        assertEquals(AiErrorCode.AI_PROVIDER_NOT_SUPPORTED,
                assertThrows(BizException.class, () -> gateway.model("unsupported", "hidden", context)).getErrorCode());
        var bound = gateway.model("deepseek", "first", context);
        assertEquals("first", bound.getModelName());
        assertFalse(bound.supportsNativeStructuredOutput());
        assertFalse(bound.supportsNativeStructuredOutputWithTools());
    }

    private static final class TestProvider extends AiProviderAdapter implements ChatCapability {
        private TestProvider() {
            super("alpha", new AiProperties(Map.of("alpha", new AiProperties.ProviderConfig(null, null, List.of("other")))));
        }

        @Override
        public Set<String> chatModelNames() {
            return Set.copyOf(config().models());
        }

        @Override
        public Model bind(String modelName, ModelCallContext context) {
            return mock(Model.class);
        }
    }
}
