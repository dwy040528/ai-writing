package com.ai.aiwriting.ai.vector;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.config.VectorProperties;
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
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 封装 Qdrant REST 调用，负责创建集合并校验向量配置、批量写入向量点并清理旧点，
 * 以及按范围和相似度检索向量点。
 */
@Component
public class QdrantVectorStore {
    private static final Logger LOGGER = LoggerFactory.getLogger(QdrantVectorStore.class);
    private static final String COLLECTION_PATH = "/collections/{collection}";
    private static final String POINTS_PATH = COLLECTION_PATH + "/points";
    private static final int BATCH_SIZE = 128;

    private final RestClient client;
    private final RestClient queryClient;
    private final String collection;
    private final AiModelOption legacyEmbedding;

    public QdrantVectorStore(VectorProperties properties) {
        VectorProperties.Qdrant config = properties.qdrant();
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(Duration.ofSeconds(5));
        requests.setReadTimeout(Duration.ofSeconds(15));
        RestClient.Builder builder = RestClient.builder().baseUrl(config.baseUrl()).requestFactory(requests);
        if (StringUtils.hasText(config.apiKey())) {
            builder.defaultHeader("api-key", config.apiKey());
        }
        this.client = builder.build();
        JdkClientHttpRequestFactory query = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        query.setReadTimeout(Duration.ofSeconds(15));
        this.queryClient = builder.requestFactory(query).build();
        this.collection = config.collection();
        this.legacyEmbedding = config.legacyEmbedding();
    }

    private String collectionFor(AiModelOption model) {
        if (model.equals(legacyEmbedding)) return collection;
        // 不同模型即使维度相同，向量也不能混用。旧模型沿用原集合，其余模型各用独立集合。
        String key = UUID.nameUUIDFromBytes((model.provider() + "\n" + model.modelName())
                .getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
        return collection + "_" + key;
    }

    public void replace(AiModelOption model, Map<String, Object> scope, List<Point> points) {
        String collection = collectionFor(model);
        try {
            ensureCollection(collection, points.get(0).vector().length);
            Set<String> replacementIds = points.stream()
                    .map(point -> point.id().toString()).collect(Collectors.toSet());
            List<String> oldIds = existingIds(collection, scope);
            oldIds.removeIf(replacementIds::contains);

            for (int start = 0; start < points.size(); start += BATCH_SIZE) {
                JsonNode response = client.put().uri(POINTS_PATH + "?wait=true", collection)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("points", points.subList(start, Math.min(start + BATCH_SIZE, points.size()))))
                        .retrieve().body(JsonNode.class);
                requireCompleted(response);
            }
            // 只删除开始写入前发现的旧点，避免超时的清理请求波及之后写入的新版本。
            for (int start = 0; start < oldIds.size(); start += BATCH_SIZE) {
                JsonNode response = client.post().uri(POINTS_PATH + "/delete?wait=true", collection)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("points", oldIds.subList(start, Math.min(start + BATCH_SIZE, oldIds.size()))))
                        .retrieve().body(JsonNode.class);
                requireCompleted(response);
            }
        } catch (RestClientException exception) {
            LOGGER.warn("Qdrant point replacement failed. collection={}, reason={}",
                    collection, exception.getClass().getSimpleName());
            throw new BizException(AiErrorCode.VECTOR_STORE_FAILED, exception);
        }
    }

    public SearchResult search(AiModelOption model, float[] vector, Map<String, Object> scope,
                               Map<String, List<Long>> exclusions, int limit, double threshold) {
        String collection = collectionFor(model);
        Map<String, Object> searchFilter = new HashMap<>(filter(scope));
        if (!exclusions.isEmpty()) {
            searchFilter.put("must_not", exclusions.entrySet().stream()
                    .map(entry -> Map.of("key", entry.getKey(), "match", Map.of("any", entry.getValue())))
                    .toList());
        }
        try {
            JsonNode response;
            try {
                response = queryClient.post().uri(POINTS_PATH + "/query?timeout=10", collection)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("query", vector, "filter", searchFilter, "limit", limit,
                                "with_payload", true, "with_vector", false))
                        .retrieve().body(JsonNode.class);
            } catch (RestClientResponseException exception) {
                if (exception.getStatusCode().value() == 404 && collectionMissing(collection)) {
                    return new SearchResult(false, List.of());
                }
                throw exception;
            }
            List<JsonNode> payloads = new ArrayList<>();
            for (JsonNode point : resultPoints(response)) {
                JsonNode score = point.path("score");
                if (score.isNumber() && score.asDouble() >= threshold && point.path("payload").isObject()) {
                    payloads.add(point.path("payload"));
                }
            }
            return new SearchResult(true, payloads);
        } catch (RestClientException exception) {
            LOGGER.warn("Qdrant search failed. collection={}, reason={}",
                    collection, exception.getClass().getSimpleName());
            throw new BizException(AiErrorCode.VECTOR_SEARCH_FAILED, exception);
        }
    }

    private List<String> existingIds(String collection, Map<String, Object> scope) {
        List<String> ids = new ArrayList<>();
        Map<String, Object> request = new HashMap<>(Map.of("filter", filter(scope), "limit", BATCH_SIZE,
                "with_payload", false, "with_vector", false));
        while (true) {
            JsonNode response = client.post().uri(POINTS_PATH + "/scroll", collection)
                    .contentType(MediaType.APPLICATION_JSON).body(request).retrieve().body(JsonNode.class);
            for (JsonNode point : resultPoints(response)) {
                JsonNode id = point.path("id");
                if (!id.isString()) throw new RestClientException("Qdrant 返回了无效的段落索引 ID");
                ids.add(id.asString());
            }
            JsonNode offset = response.path("result").path("next_page_offset");
            if (offset.isNull() || offset.isMissingNode()) return ids;
            if (!offset.isString()) throw new RestClientException("Qdrant 返回了无效的分页位置");
            if (offset.asString().equals(request.get("offset"))) {
                throw new RestClientException("Qdrant 重复返回相同的分页位置");
            }
            request.put("offset", offset.asString());
        }
    }

    private Map<String, Object> filter(Map<String, Object> scope) {
        return Map.of("must", scope.entrySet().stream()
                .map(entry -> Map.of("key", entry.getKey(), "match", Map.of("value", entry.getValue())))
                .toList());
    }

    private JsonNode resultPoints(JsonNode response) {
        JsonNode points = response == null ? null : response.path("result").path("points");
        if (points == null || !points.isArray()) throw new RestClientException("Qdrant 未返回点列表");
        return points;
    }

    private void requireCompleted(JsonNode response) {
        if (response == null || !"completed".equals(response.path("result").path("status").asString())) {
            throw new RestClientException("Qdrant 未确认向量更新完成");
        }
    }

    private boolean collectionMissing(String collection) {
        try {
            queryClient.get().uri(COLLECTION_PATH, collection).retrieve().toBodilessEntity();
            return false;
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) return true;
            throw exception;
        }
    }

    private void ensureCollection(String collection, int dimensions) {
        JsonNode config;
        try {
            config = readVectorConfig(collection);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() != 404) throw exception;
            Map<String, Object> vectors = Map.of("size", dimensions, "distance", "Cosine");
            try {
                client.put().uri(COLLECTION_PATH, collection).contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("vectors", vectors)).retrieve().toBodilessEntity();
            } catch (RestClientResponseException creationFailure) {
                int status = creationFailure.getStatusCode().value();
                if (status != 400 && status != 409) throw creationFailure;
                // 另一个请求可能已经创建了集合，继续检查现有配置。
            }
            config = readVectorConfig(collection);
        }
        if (config.path("size").asInt() != dimensions
                || !"Cosine".equals(config.path("distance").asString())
                || config.hasNonNull("multivector_config")) {
            throw new RestClientException("Qdrant 集合的向量配置与当前嵌入模型不匹配");
        }
    }

    private JsonNode readVectorConfig(String collection) {
        JsonNode response = client.get().uri(COLLECTION_PATH, collection).retrieve().body(JsonNode.class);
        if (response == null) throw new RestClientException("Qdrant 未返回集合配置");
        return response.path("result").path("config").path("params").path("vectors");
    }

    public record Point(UUID id, float[] vector, Map<String, Object> payload) {}

    public record SearchResult(boolean collectionPresent, List<JsonNode> payloads) {}
}
