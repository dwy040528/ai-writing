package com.ai.aiwriting.ai.provider;

import com.ai.aiwriting.ai.capability.EmbeddingCapability;
import com.ai.aiwriting.ai.config.AiProperties;
import com.ai.aiwriting.ai.exception.AiErrorCode;
import com.ai.aiwriting.common.exception.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Ollama 供应商适配器，负责用调用方选定的嵌入模型完成批量索引和在线查询的向量化。
 * 两条路径共用请求格式，各自配置连接和读取超时。
 * 适配器会核对向量数量、检查每个向量是否非空，并将调用失败转换为向量化业务错误。
 */
@Component
public final class OllamaAdapter extends AiProviderAdapter implements EmbeddingCapability {
    private static final Logger LOGGER = LoggerFactory.getLogger(OllamaAdapter.class);

    private final Set<String> models;
    private final RestClient batchEmbeddingClient;
    private final RestClient queryEmbeddingClient;

    public OllamaAdapter(AiProperties properties) {
        super("ollama", properties);
        AiProperties.ProviderConfig config = config();
        List<String> names = config.models();
        if (names == null || names.isEmpty() || names.stream().anyMatch(name -> !StringUtils.hasText(name))) {
            throw new IllegalStateException("app.ai.providers.ollama.models 必须配置非空的嵌入模型名");
        }
        this.models = Collections.unmodifiableSet(new LinkedHashSet<>(names));
        // 批量索引在后台执行，可为多段文本留出较长的计算时间。
        SimpleClientHttpRequestFactory batch = new SimpleClientHttpRequestFactory();
        batch.setConnectTimeout(Duration.ofSeconds(5));
        batch.setReadTimeout(Duration.ofMinutes(2));
        this.batchEmbeddingClient = RestClient.builder().baseUrl(config.baseUrl()).requestFactory(batch).build();
        // 在线向量化受本轮检索预算约束，并用支持线程中断的请求客户端传播取消。
        JdkClientHttpRequestFactory query = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        query.setReadTimeout(Duration.ofSeconds(10));
        this.queryEmbeddingClient = RestClient.builder().baseUrl(config.baseUrl()).requestFactory(query).build();
    }

    @Override
    public Set<String> embeddingModelNames() {
        return models;
    }

    @Override
    public List<float[]> embed(String modelName, List<String> texts) {
        return embed(batchEmbeddingClient, modelName, texts);
    }

    @Override
    public float[] embedQuery(String modelName, String text) {
        return embed(queryEmbeddingClient, modelName, List.of(text)).get(0);
    }

    private List<float[]> embed(RestClient transport, String modelName, List<String> texts) {
        try {
            // 禁用 Ollama 的静默截断，让向量覆盖参与索引复核的完整片段。
            EmbedResponse response = transport.post().uri("/api/embed")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new EmbedRequest(modelName, texts, false))
                    .retrieve().body(EmbedResponse.class);
            if (response == null || response.embeddings() == null
                    || response.embeddings().size() != texts.size()
                    || response.embeddings().stream().anyMatch(vector -> vector == null || vector.length == 0)) {
                throw new RestClientException("Ollama 返回的向量为空或数量与输入不一致");
            }
            return response.embeddings();
        } catch (RestClientException exception) {
            LOGGER.warn("Ollama embedding failed. model={}, reason={}", modelName,
                    exception.getClass().getSimpleName());
            throw new BizException(AiErrorCode.EMBEDDING_FAILED, exception);
        }
    }

    private record EmbedRequest(String model, List<String> input, boolean truncate) {}

    private record EmbedResponse(List<float[]> embeddings) {}
}
