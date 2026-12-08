package com.ai.aiwriting.novel;

import com.ai.aiwriting.auth.service.JwtTokenService;
import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.model.DefaultAiModelGateway;
import com.ai.aiwriting.novel.plot.mapper.PlotOutlineIndexTaskMapper;
import com.ai.aiwriting.novel.plot.pojo.dto.CreatePlotOutlineRequest;
import com.ai.aiwriting.novel.plot.pojo.dto.UpdatePlotOutlineRequest;
import com.ai.aiwriting.novel.plot.pojo.enums.PlotOutlineType;
import com.ai.aiwriting.novel.plot.service.NovelRetrievalService;
import com.ai.aiwriting.novel.plot.service.PlotOutlineIndexService;
import com.ai.aiwriting.novel.plot.service.PlotOutlineIndexWorker;
import com.ai.aiwriting.novel.plot.service.PlotOutlineService;
import com.ai.aiwriting.novel.trash.pojo.dto.RestoreRequest.Item;
import com.ai.aiwriting.novel.trash.service.TrashService;
import com.ai.aiwriting.user.pojo.enums.UserRole;
import com.ai.aiwriting.user.pojo.po.User;
import com.ai.aiwriting.user.service.UserService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.StreamSupport;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@SpringBootTest(properties = {
        "spring.sql.init.mode=never",
        "spring.datasource.url=jdbc:h2:mem:outline_index_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "app.ai.providers.deepseek.api-key=test"
})
class PlotOutlineIndexApiTest {
    private static final String OUTLINES_URL = "/api/novel/novels/1/outlines";
    private static final String INDEX_URL = "/api/novel/novels/1/outlines/8/embedding";
    private static final String CHAT_URL = "/api/novel/novels/1/conversations";
    private static final String DEFAULT_EMBEDDING = "test-embedding";
    private static final String ALTERNATE_EMBEDDING = "alternate-embedding";
    private static final AiModelOption EMBEDDING = new AiModelOption("ollama", DEFAULT_EMBEDDING);
    private static final JsonMapper JSON = new JsonMapper();
    private static final AtomicReference<JsonNode> COLLECTION = new AtomicReference<>();
    private static final List<JsonNode> EMBEDDINGS = new CopyOnWriteArrayList<>();
    private static final List<JsonNode> WRITES = new CopyOnWriteArrayList<>();
    private static final List<JsonNode> MODEL_CALLS = new CopyOnWriteArrayList<>();
    private static final ConcurrentLinkedQueue<String> TOOL_QUERIES = new ConcurrentLinkedQueue<>();
    private static final Map<String, JsonNode> INDEXED = new ConcurrentHashMap<>();
    private static final AtomicReference<List<Map<String, Object>>> HITS = new AtomicReference<>(List.of());
    private static final Map<String, VectorCollection> VECTOR_COLLECTIONS = new ConcurrentHashMap<>();
    private static final AtomicBoolean FAIL_QUERY = new AtomicBoolean();
    private static final AtomicBoolean FAIL_EMBEDDING = new AtomicBoolean();
    private static final AtomicBoolean FAIL_WRITE = new AtomicBoolean();
    private static final AtomicReference<Runnable> DURING_EMBEDDING = new AtomicReference<>();
    private static final HttpServer SERVICES = startServices();

    @Autowired WebApplicationContext context;
    @Autowired JwtTokenService tokens;
    @Autowired JdbcTemplate db;
    @Autowired PlotOutlineService outlines;
    @Autowired TrashService trash;
    @Autowired DefaultAiModelGateway gateway;
    @Autowired NovelRetrievalService retrieval;
    @Autowired PlotOutlineIndexService index;
    @Autowired PlotOutlineIndexTaskMapper tasks;
    @Autowired PlotOutlineIndexWorker worker;
    @Autowired TransactionTemplate transactions;
    @MockitoBean UserService users;

    private MockMvc mvc;

    @DynamicPropertySource
    static void configureServices(DynamicPropertyRegistry properties) {
        String url = "http://127.0.0.1:" + SERVICES.getAddress().getPort();
        properties.add("app.ai.providers.ollama.base-url", () -> url);
        properties.add("app.ai.providers.ollama.models", () -> DEFAULT_EMBEDDING + "," + ALTERNATE_EMBEDDING);
        properties.add("app.ai.vector.qdrant.legacy-embedding.model-name", () -> DEFAULT_EMBEDDING);
        properties.add("app.ai.vector.qdrant.base-url", () -> url);
        properties.add("app.ai.vector.qdrant.collection", () -> "test_content");
        properties.add("app.ai.providers.deepseek.base-url", () -> url);
    }

    @AfterAll
    static void stopServices() {
        SERVICES.stop(0);
    }

    @BeforeEach
    void setup() {
        COLLECTION.set(null);
        EMBEDDINGS.clear();
        WRITES.clear();
        MODEL_CALLS.clear();
        TOOL_QUERIES.clear();
        INDEXED.clear();
        HITS.set(List.of());
        VECTOR_COLLECTIONS.clear();
        VECTOR_COLLECTIONS.put("test_content", new VectorCollection(COLLECTION, INDEXED, HITS));
        FAIL_QUERY.set(false);
        FAIL_EMBEDDING.set(false);
        FAIL_WRITE.set(false);
        DURING_EMBEDDING.set(null);
        mvc = webAppContextSetup(context).build();
        db.execute("DROP TABLE IF EXISTS novel_plot_outline_index_task");
        new ResourceDatabasePopulator(new ClassPathResource("sql/novel_plot_outline_index_task.sql"))
                .execute(db.getDataSource());
        db.execute("DROP TABLE IF EXISTS novel_ai_message");
        db.execute("DROP TABLE IF EXISTS novel_ai_conversation");
        db.execute("DROP TABLE IF EXISTS novel_plot_outline");
        db.execute("DROP TABLE IF EXISTS novel");

        db.execute("DROP TABLE IF EXISTS novel_trash_batch");
        db.execute("DROP TABLE IF EXISTS novel_volume");
        db.execute("DROP TABLE IF EXISTS novel_chapter");
        db.execute("DROP TABLE IF EXISTS novel_plot_character");
        db.execute("CREATE TABLE novel_volume (id BIGINT, novel_id BIGINT, name VARCHAR(50), status INT, trash_batch_id BIGINT)");
        db.execute("CREATE TABLE novel_chapter (id BIGINT, novel_id BIGINT, title VARCHAR(50), volume_id BIGINT, status INT, trash_batch_id BIGINT)");
        db.execute("CREATE TABLE novel_plot_character (id BIGINT, novel_id BIGINT, name VARCHAR(50), status INT, trash_batch_id BIGINT)");
        db.execute("CREATE TABLE novel_trash_batch (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, root_type VARCHAR(16), root_id BIGINT, trashed_at TIMESTAMP)");
        db.execute("""
                CREATE TABLE novel (id BIGINT PRIMARY KEY, user_id BIGINT, name VARCHAR(25), cover_url VARCHAR(1024),
                description VARCHAR(500), genre VARCHAR(15), total_word_count BIGINT, total_chapter_count INT,
                total_volume_count INT, create_time TIMESTAMP, update_time TIMESTAMP, status INT, trash_batch_id BIGINT)
                """);
        db.execute("""
                CREATE TABLE novel_plot_outline (id BIGINT PRIMARY KEY, novel_id BIGINT, parent_id BIGINT,
                type INT, title VARCHAR(50), content CLOB, sort_order INT, version INT, status INT,
                create_time TIMESTAMP, update_time TIMESTAMP, trash_batch_id BIGINT)
                """);
        db.execute("""
                CREATE TABLE novel_ai_conversation (id BIGINT AUTO_INCREMENT PRIMARY KEY,
                user_id BIGINT NOT NULL, novel_id BIGINT NOT NULL, title VARCHAR(100), is_deleted INT DEFAULT 0,
                last_message_at TIMESTAMP, create_at TIMESTAMP, update_at TIMESTAMP, trash_batch_id BIGINT)
                """);
        db.execute("""
                CREATE TABLE novel_ai_message (id BIGINT AUTO_INCREMENT PRIMARY KEY, conversation_id BIGINT NOT NULL,
                role INT, content CLOB, parent_message_id BIGINT, status INT, context_request JSON,
                model_name VARCHAR(60), create_at TIMESTAMP)
                """);
        db.update("INSERT INTO novel (id, user_id, status) VALUES (1, 9, 0), (2, 9, 0)");
        String content = "海".repeat(999) + "🌊" + "远航";
        db.update("INSERT INTO novel_plot_outline (id, novel_id, type, title, content, version, status) VALUES (8, 1, 0, '序章', ?, 1, 0)", content);
        db.update("INSERT INTO novel_plot_outline (id, novel_id, type, title, version, status) VALUES (9, 2, 0, '别书', 1, 0), (10, 1, 0, '回收站', 1, 1)");
    }

    @Test
    void createsAndListsOnlyActiveOutlinesWithValidParents() throws Exception {
        String author = bearerToken(9L);
        mvc.perform(get(OUTLINES_URL).header(HttpHeaders.AUTHORIZATION, bearerToken(10L)))
                .andExpect(status().isNotFound());
        mvc.perform(post(OUTLINES_URL).header(HttpHeaders.AUTHORIZATION, author).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"VOLUME","title":" 卷一 ","content":"启程\\n远航",
                                 "embedding":{"provider":"ollama","modelName":"test-embedding"}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isString())
                .andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.parentId").doesNotExist())
                .andExpect(jsonPath("$.data.title").value("卷一"));

        mvc.perform(post(OUTLINES_URL).header(HttpHeaders.AUTHORIZATION, author).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"CHAPTER","title":"卷外章节"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").value(""));

        for (String parentId : List.of("9", "10")) {
            mvc.perform(post(OUTLINES_URL).header(HttpHeaders.AUTHORIZATION, author).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"type":"CHAPTER","title":"不可创建","parentId":"%s"}
                                    """.formatted(parentId)))
                    .andExpect(status().isNotFound());
        }
        for (String type : List.of("NOVEL", "VOLUME", "CHAPTER")) {
            mvc.perform(post(OUTLINES_URL).header(HttpHeaders.AUTHORIZATION, author).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"type":"%s","title":"不可创建","parentId":"8"}
                                    """.formatted(type)))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get(OUTLINES_URL).header(HttpHeaders.AUTHORIZATION, author))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].id").value("8"))
                .andExpect(jsonPath("$.data[1].type").value("VOLUME"))
                .andExpect(jsonPath("$.data[1].content").value("启程\n远航"))
                .andExpect(jsonPath("$.data[2].type").value("CHAPTER"));
        assertTrue(EMBEDDINGS.isEmpty());
        assertEquals(1, taskCount());
    }

    @Test
    void savesOnlyTheCurrentVersionOfAnOwnedActiveOutline() throws Exception {
        String author = bearerToken(9L);
        String draft = """
                {"title":" 新大纲 ","content":"第一段\\n第二段","version":1,
                 "embedding":{"provider":"ollama","modelName":"test-embedding"}}
                """;
        mvc.perform(put(OUTLINES_URL + "/8").header(HttpHeaders.AUTHORIZATION, bearerToken(10L))
                        .contentType(MediaType.APPLICATION_JSON).content(draft))
                .andExpect(status().isNotFound());
        for (long outlineId : List.of(9L, 10L)) {
            mvc.perform(put(OUTLINES_URL + "/{outlineId}", outlineId).header(HttpHeaders.AUTHORIZATION, author)
                            .contentType(MediaType.APPLICATION_JSON).content(draft))
                    .andExpect(status().isNotFound());
        }
        mvc.perform(put(OUTLINES_URL + "/8").header(HttpHeaders.AUTHORIZATION, author)
                        .contentType(MediaType.APPLICATION_JSON).content(draft))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("新大纲"))
                .andExpect(jsonPath("$.data.version").value(2));
        mvc.perform(put(OUTLINES_URL + "/8").header(HttpHeaders.AUTHORIZATION, author)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"title":"旧草稿","content":"不应覆盖","version":1}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40905));
        mvc.perform(get(OUTLINES_URL).header(HttpHeaders.AUTHORIZATION, author))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].title").value("新大纲"))
                .andExpect(jsonPath("$.data[0].content").value("第一段\n第二段"))
                .andExpect(jsonPath("$.data[0].version").value(2));
        assertTrue(EMBEDDINGS.isEmpty());
        assertEquals(1, taskCount());
    }

    @Test
    void indexesOnlyTheLatestSavedDraftAndRetrievesItInChat() throws Exception {
        worker.processNext();
        assertEquals(0, taskCount());
        assertTrue(EMBEDDINGS.isEmpty());

        var draft = outlines.create(9L, 1L, new CreatePlotOutlineRequest(PlotOutlineType.NOVEL, "旅程", null, null, EMBEDDING));
        long id = Long.parseLong(draft.id());
        assertEquals(0, taskCount());

        saveDraft(id, 1, "旅程", "第一稿");
        assertEquals(2, saveDraft(id, 2, " 旅程 ", "第一稿"));
        saveDraft(id, 2, "新旅程", "第一稿");
        saveDraft(id, 3, "新旅程", "主角乘船远航。");
        assertEquals(1, taskCount());
        assertTrue(EMBEDDINGS.isEmpty());
        assertNull(tasks.findDue(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1)));

        makeTasksDue();
        worker.processNext();
        assertEquals(0, taskCount());
        assertEquals(1, EMBEDDINGS.size());
        assertEquals("新旅程\n主角乘船远航。", EMBEDDINGS.get(0).path("input").get(0).asString());
        JsonNode hitPoint = WRITES.get(0);
        assertEquals(4, hitPoint.path("payload").path("source_version").asInt());
        HITS.set(List.of(hit(hitPoint, 0.9, Map.of())));
        String author = bearerToken(9L);
        String conversation = createConversation(author);
        TOOL_QUERIES.add("主角怎么出发？");
        send(author, conversation, "主角怎么出发？");
        assertEquals("主角乘船远航。", knowledgeFromCall(1).path("passages").get(0).path("text").asString());

        saveDraft(id, 4, "新旅程", "准备撤掉");
        saveDraft(id, 5, "新旅程", " ");
        assertEquals(0, taskCount());
        TOOL_QUERIES.add("主角怎么出发？");
        send(author, conversation, "主角怎么出发？");
        assertEquals("stale_index", knowledgeFromCall(3).path("status").asString());
    }

    @Test
    void pausesAnInFlightIndexTaskWhenTheOutlineIsRecycled() {
        saveDraft(8L, 1, "序章", "准备索引");
        makeTasksDue();
        DURING_EMBEDDING.set(() -> trash.remove(9L, 1L, "outline", 8L));
        worker.processNext();
        assertTrue(WRITES.isEmpty());
        assertTrue(outlines.list(9L, 1L).isEmpty());
        assertNull(tasks.findDue(LocalDateTime.now(ZoneOffset.UTC)));
        assertEquals(1, taskCount());

        db.update("UPDATE novel_plot_outline SET status = 0, trash_batch_id = NULL WHERE id = 8");
        makeTasksDue();
        worker.processNext();
        assertEquals(0, taskCount());
        assertEquals(1, WRITES.size());
    }

    @Test
    void recycledOutlinesDoNotConsumeVectorCandidatesAndReuseTheirIndexOnRestore() throws Exception {
        outlines.update(9L, 1L, 8L, new UpdatePlotOutlineRequest("回收前的大纲", "远".repeat(12_000), 1, null));
        var retained = outlines.create(9L, 1L,
                new CreatePlotOutlineRequest(PlotOutlineType.NOVEL, "另一份大纲", "主角在码头登船。", null, null));
        long retainedId = Long.parseLong(retained.id());
        index.index(9L, 1L, 8L, EMBEDDING);
        index.index(9L, 1L, retainedId, EMBEDDING);
        assertEquals(13, WRITES.size());
        HITS.set(WRITES.stream()
                .map(point -> hit(point, point.path("payload").path("source_id").asLong() == 8L ? 0.95 : 0.8, Map.of()))
                .toList());

        assertEquals("8", firstRetrievedOutline());
        trash.remove(9L, 1L, "outline", 8L);
        assertEquals(retained.id(), firstRetrievedOutline());
        trash.restoreContents(9L, 1L, List.of(new Item("outline", 8L)));
        assertEquals("8", firstRetrievedOutline());
        assertEquals(13, WRITES.size());
    }

    private String firstRetrievedOutline() throws Exception {
        var result = retrieval.retrieve(9L, 1L, "主角从哪里出发？",
                System.nanoTime() + Duration.ofSeconds(10).toNanos(), gateway.embedding(EMBEDDING));
        assertEquals(NovelRetrievalService.Status.AVAILABLE, result.status());
        return result.passages().get(0).outlineId();
    }

    @Test
    void doesNotQueueARolledBackSave() {
        transactions.executeWithoutResult(status -> {
            saveDraft(8L, 1, "序章", "仅用于回滚");
            assertEquals(1, taskCount());
            status.setRollbackOnly();
        });
        assertEquals(0, taskCount());
        assertEquals(1, db.queryForObject("SELECT version FROM novel_plot_outline WHERE id=8", Integer.class));
    }

    @Test
    void supersededTaskCannotWriteOrClearTheNewerVersion() {
        saveDraft(8L, 1, "序章", "旧稿");
        makeTasksDue();
        var alternate = new AiModelOption("ollama", ALTERNATE_EMBEDDING);
        DURING_EMBEDDING.set(() -> outlines.update(9L, 1L, 8L, new UpdatePlotOutlineRequest("序章", "新稿", 2, alternate)));
        worker.processNext();
        assertTrue(WRITES.isEmpty());
        assertEquals(1, taskCount());
        assertFalse(tasks.hasPending(9L, 1L, EMBEDDING));
        assertTrue(tasks.hasPending(9L, 1L, alternate));

        makeTasksDue();
        worker.processNext();
        assertEquals(0, taskCount());
        assertEquals(3, WRITES.get(0).path("payload").path("source_version").asInt());
        assertEquals(ALTERNATE_EMBEDDING, EMBEDDINGS.get(1).path("model").asString());
    }

    @Test
    void retriesOutagesAndRecoversAnExpiredClaim() {
        saveDraft(8L, 1, "序章", "等待索引");
        assertEquals("等待索引", db.queryForObject("SELECT content FROM novel_plot_outline WHERE id=8", String.class));

        makeTasksDue();
        FAIL_EMBEDDING.set(true);
        worker.processNext();
        assertEquals(1, db.queryForObject("SELECT attempt_count FROM novel_plot_outline_index_task", Integer.class));
        assertNull(tasks.findDue(LocalDateTime.now(ZoneOffset.UTC)));

        makeTasksDue();
        FAIL_EMBEDDING.set(false);
        FAIL_WRITE.set(true);
        worker.processNext();
        assertEquals(2, db.queryForObject("SELECT attempt_count FROM novel_plot_outline_index_task", Integer.class));
        assertTrue(WRITES.isEmpty());

        makeTasksDue();
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        var task = tasks.findDue(now);
        assertEquals(1, tasks.claim(task, "interrupted-worker", now, now.plusMinutes(10)));
        assertEquals(0, tasks.claim(task, "other-worker", now, now.plusMinutes(10)));
        FAIL_WRITE.set(false);
        var restartedWorker = new PlotOutlineIndexWorker(tasks, index);
        restartedWorker.processNext();
        assertTrue(WRITES.isEmpty());

        makeTasksDue();
        restartedWorker.processNext();
        assertEquals(0, taskCount());
        assertEquals(1, WRITES.size());
    }

    private int saveDraft(long id, int version, String title, String draft) {
        return outlines.update(9L, 1L, id, new UpdatePlotOutlineRequest(title, draft, version, EMBEDDING)).version();
    }

    private int taskCount() {
        return db.queryForObject("SELECT COUNT(*) FROM novel_plot_outline_index_task", Integer.class);
    }

    private void makeTasksDue() {
        db.update("UPDATE novel_plot_outline_index_task SET available_at = ?", LocalDateTime.of(2000, 1, 1, 0, 0));
    }

    private JsonNode knowledgeFromCall(int call) {
        JsonNode messages = MODEL_CALLS.get(call).path("messages");
        JsonNode tool = messages.get(messages.size() - 1);
        assertEquals("tool", tool.path("role").asString());
        assertEquals(messages.get(messages.size() - 2).path("tool_calls").get(0).path("id").asString(),
                tool.path("tool_call_id").asString());
        return JSON.readTree(tool.path("content").asString());
    }

    // 验证大纲索引接口的权限校验、逐段写入和重建后的旧段清理。
    @Test
    void indexesAndReplacesAnOwnedOutline() throws Exception {
        String author = bearerToken(9L);
        mvc.perform(post(INDEX_URL)).andExpect(status().isUnauthorized());
        mvc.perform(post(INDEX_URL).header(HttpHeaders.AUTHORIZATION, bearerToken(10L)))
                .andExpect(status().isNotFound());
        for (long outlineId : List.of(9L, 10L)) {
            mvc.perform(post("/api/novel/novels/1/outlines/{outlineId}/embedding", outlineId)
                            .header(HttpHeaders.AUTHORIZATION, author))
                    .andExpect(status().isNotFound());
        }
        assertTrue(INDEXED.isEmpty());

        mvc.perform(post(INDEX_URL).header(HttpHeaders.AUTHORIZATION, author)).andExpect(status().isBadRequest());
        mvc.perform(indexWithEmbedding(author))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertEquals(2, INDEXED.size());
        assertEquals("序章\n🌊远航", EMBEDDINGS.get(0).path("input").get(1).asString());
        String original = WRITES.get(0).path("id").asString();

        mvc.perform(put(OUTLINES_URL + "/8").header(HttpHeaders.AUTHORIZATION, author)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"title":"序章","content":"","version":1}
                                """))
                .andExpect(status().isOk());
        mvc.perform(indexWithEmbedding(author))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertEquals(1, INDEXED.size());
        JsonNode replacement = INDEXED.values().iterator().next();
        assertNotEquals(original, replacement.path("id").asString());
        assertEquals(2, replacement.path("payload").path("source_version").asInt());
    }

    // 验证聊天接口将有效的大纲段落和已完成的历史传给模型，并保存用户原文。
    @Test
    void streamsWithRelevantOutlineAndConversationHistory() throws Exception {
        String author = bearerToken(9L);
        String conversation = createConversation(author);
        String firstQuestion = "故事进行到了哪里？";
        send(author, conversation, firstQuestion);
        assertEquals(1, MODEL_CALLS.size());
        assertTrue(EMBEDDINGS.isEmpty());

        mvc.perform(indexWithEmbedding(author)).andExpect(status().isOk());
        JsonNode start = WRITES.get(0);
        JsonNode tail = WRITES.get(1);
        HITS.set(List.of(
                hit(start, 0.99, Map.of("user_id", 10)),
                hit(start, 0.98, Map.of("novel_id", 2)),
                hit(start, 0.97, Map.of("source_version", 2)),
                hit(tail, 0.9, Map.of())));

        String question = "  那他下一步做什么？  ";
        String query = "序章主角下一步要做什么？";
        TOOL_QUERIES.add(query);
        String body = send(author, conversation, question);
        assertTrue(body.contains("searching_outline"));
        assertTrue(body.contains("outline_ready"));

        JsonNode sent = MODEL_CALLS.get(1).path("messages");
        assertEquals("system", sent.get(0).path("role").asString());
        assertEquals(firstQuestion, sent.get(1).path("content").asString());
        assertEquals("assistant", sent.get(2).path("role").asString());
        assertEquals(question, sent.get(3).path("content").asString());
        assertEquals(query, EMBEDDINGS.get(EMBEDDINGS.size() - 1).path("input").get(0).asString());
        JsonNode passages = knowledgeFromCall(2).path("passages");
        assertEquals(1, passages.size());
        assertEquals("🌊远航", passages.get(0).path("text").asString());
        for (JsonNode call : MODEL_CALLS) {
            assertEquals("u_9_chat", call.path("user_id").asString());
            assertEquals("disabled", call.path("thinking").path("type").asString());
        }
        mvc.perform(get(conversation).header(HttpHeaders.AUTHORIZATION, author))
                .andExpect(jsonPath("$.data.messages[2].content").value(question))
                .andExpect(jsonPath("$.data.messages[3].content").value("主角即将远航。"))
                .andExpect(jsonPath("$.data.messages[3].status").value("completed"));
    }

    // 验证向量检索失败后，聊天接口仍返回正常的 SSE 回复，并标明本轮资料不可用。
    @Test
    void streamsWhenKnowledgeSearchFails() throws Exception {
        String author = bearerToken(9L);
        String conversation = createConversation(author);
        FAIL_QUERY.set(true);

        TOOL_QUERIES.add("主角动机是什么？");
        TOOL_QUERIES.add("主角在序章的动机是什么？");
        String body = send(author, conversation, "主角的动机是什么？");

        assertEquals("vector_search_failed", knowledgeFromCall(1).path("status").asString());
        assertEquals("vector_search_failed", knowledgeFromCall(2).path("status").asString());
        assertEquals(2, EMBEDDINGS.size());
        assertTrue(MODEL_CALLS.get(2).path("tools").isEmpty());
        assertTrue(body.contains("knowledge_unavailable"));
        assertTrue(body.contains("本轮无法核对资料。"));
    }

    @Test
    void explicitOutlineReadsCurrentDatabaseVersionBeforeIndexingAndRejectsOtherNovels() throws Exception {
        String author = bearerToken(9L);
        String conversation = createConversation(author);
        saveDraft(8L, 1, "最新序章", "新内容" + "海".repeat(6_500) + "结尾标记");
        assertEquals(1, taskCount());
        String body = send(author, conversation, "读一下", "8");
        assertTrue(body.contains("reading_outline"));
        assertTrue(body.contains("outline_ready"));
        assertTrue(EMBEDDINGS.isEmpty());
        String call = MODEL_CALLS.get(0).path("messages").toString();
        assertTrue(call.contains("新内容"));
        assertTrue(call.contains("truncated"));
        assertFalse(call.contains("结尾标记"));
        assertTrue(send(author, conversation, "读别书", "9").contains("本轮无法读取引用大纲"));
        assertEquals(1, MODEL_CALLS.size());
    }

    @Test
    void resourceChangesPreserveHistoryAndNewConversationsStartWithIndependentContext() throws Exception {
        String author = bearerToken(9L);
        String original = createConversation(author);
        String firstQuestion = "在旧会话中读取大纲";
        send(author, original, firstQuestion, "8");
        JsonNode originalMessages = conversationMessages(author, original);
        assertEquals(2, originalMessages.size());

        outlines.update(9L, 1L, 8L, new UpdatePlotOutlineRequest("新版序章", "新版设定", 1, null));
        assertEquals(originalMessages, conversationMessages(author, original));
        trash.remove(9L, 1L, "outline", 8L);
        assertEquals(originalMessages, conversationMessages(author, original));

        send(author, original, "继续聊刚才的想法");
        JsonNode continuing = MODEL_CALLS.get(1).path("messages");
        assertEquals(firstQuestion, continuing.get(1).path("content").asString());
        assertEquals(originalMessages.get(1).path("content"), continuing.get(2).path("content"));
        assertTrue(continuing.get(0).path("content").asString().contains("按当前资料回答"));
        assertTrue(send(author, original, "再读这份大纲", "8").contains("可以新建会话"));

        String fresh = createConversation(author);
        assertNotEquals(original, fresh);
        send(author, fresh, "从当前设定继续");
        JsonNode freshMessages = MODEL_CALLS.get(2).path("messages");
        assertEquals(2, freshMessages.size());
        assertEquals("从当前设定继续", freshMessages.get(1).path("content").asString());
        assertFalse(send(author, createConversation(author), "读已回收的大纲", "8").contains("可以新建会话"));

        JsonNode beforeRestore = conversationMessages(author, original);
        trash.restoreContents(9L, 1L, List.of(new Item("outline", 8L)));
        assertEquals(beforeRestore, conversationMessages(author, original));
    }

    private JsonNode conversationMessages(String author, String conversation) throws Exception {
        byte[] response = mvc.perform(get(conversation).header(HttpHeaders.AUTHORIZATION, author))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        return JSON.readTree(response).path("data").path("messages");
    }

    @Test
    void providerDisconnectBeforeFinishDoesNotPublishSpeculativeText() throws Exception {
        String author = bearerToken(9L);
        String conversation = createConversation(author);
        chatResponse(author, conversation, "模拟供应商断流", null)
                .andExpect(content().string(containsString("event:error")))
                .andExpect(content().string(not(containsString("event:done"))))
                .andExpect(content().string(not(containsString("中间正文"))));
        mvc.perform(get(conversation).header(HttpHeaders.AUTHORIZATION, author))
                .andExpect(jsonPath("$.data.messages[1].status").value("failed"))
                .andExpect(jsonPath("$.data.messages[1].content").value(""));
    }

    @Test
    void usesSelectedEmbeddingForIndexingAndChatInItsOwnCollection() throws Exception {
        String author = bearerToken(9L);
        var model = new AiModelOption("ollama", ALTERNATE_EMBEDDING);
        mvc.perform(indexWithEmbedding(author)).andExpect(status().isOk());
        mvc.perform(post(INDEX_URL).header(HttpHeaders.AUTHORIZATION, author)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsBytes(model)))
                .andExpect(status().isOk());

        assertEquals(2, COLLECTION.get().path("size").asInt());
        assertEquals(2, VECTOR_COLLECTIONS.size());
        var alternate = VECTOR_COLLECTIONS.entrySet().stream().filter(entry -> !"test_content".equals(entry.getKey()))
                .findFirst().orElseThrow().getValue();
        assertEquals(3, alternate.config().get().path("size").asInt());
        assertEquals(2, INDEXED.size());
        assertEquals(2, alternate.points().size());
        alternate.hits().set(List.of(hit(WRITES.get(3), 0.95, Map.of())));

        TOOL_QUERIES.add("序章结局");
        chatResponse(author, createConversation(author), "结局如何？", null, model)
                .andExpect(content().string(containsString("event:done")));
        assertEquals("🌊远航", knowledgeFromCall(1).path("passages").get(0).path("text").asString());
        assertEquals(List.of(DEFAULT_EMBEDDING, ALTERNATE_EMBEDDING, ALTERNATE_EMBEDDING),
                EMBEDDINGS.stream().map(call -> call.path("model").asString()).toList());

        mvc.perform(post(INDEX_URL).header(HttpHeaders.AUTHORIZATION, author)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsBytes(new AiModelOption("ollama", "unknown"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40003));
        assertEquals(3, EMBEDDINGS.size());

        TOOL_QUERIES.add("未指定模型的查询");
        chatResponse(author, createConversation(author), "可以查一下吗？", null, null)
                .andExpect(content().string(containsString("knowledge_unavailable")));
        assertEquals("embedding_not_selected", knowledgeFromCall(3).path("status").asString());
        assertEquals(3, EMBEDDINGS.size());
    }

    private String createConversation(String author) throws Exception {
        byte[] responseBody = mvc.perform(post(CHAT_URL).header(HttpHeaders.AUTHORIZATION, author))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isString())
                .andReturn().getResponse().getContentAsByteArray();
        return CHAT_URL + "/" + JSON.readTree(responseBody).path("data").path("id").asString();
    }

    private MockHttpServletRequestBuilder indexWithEmbedding(String author) {
        return post(INDEX_URL).header(HttpHeaders.AUTHORIZATION, author)
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsBytes(EMBEDDING));
    }

    private String send(String author, String conversation, String question) throws Exception {
        return send(author, conversation, question, null);
    }

    private String send(String author, String conversation, String question, String outlineId) throws Exception {
        return chatResponse(author, conversation, question, outlineId)
                .andExpect(content().string(containsString("event:delta")))
                .andExpect(content().string(containsString("event:done")))
                .andExpect(content().string(not(containsString("中间正文"))))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private ResultActions chatResponse(String author, String conversation, String question, String outlineId) throws Exception {
        return chatResponse(author, conversation, question, outlineId, EMBEDDING);
    }

    private ResultActions chatResponse(String author, String conversation, String question, String outlineId,
                                       AiModelOption embedding) throws Exception {
        var requestBody = JSON.createObjectNode().put("content", question).put("provider", "deepseek")
                .put("modelName", "deepseek-flash");
        if (outlineId != null) requestBody.put("outlineId", outlineId);
        if (embedding != null) requestBody.set("embedding", JSON.valueToTree(embedding));
        MvcResult response = mvc.perform(post(conversation + "/stream").header(HttpHeaders.AUTHORIZATION, author)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsBytes(requestBody)))
                .andExpect(request().asyncStarted()).andReturn();
        return mvc.perform(asyncDispatch(response))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));
    }

    private Map<String, Object> hit(JsonNode point, double score, Map<String, Object> overrides) {
        ObjectNode payload = (ObjectNode) point.path("payload").deepCopy();
        overrides.forEach((key, value) -> payload.set(key, JSON.valueToTree(value)));
        return Map.of("score", score, "payload", payload);
    }

    private String bearerToken(long userId) {
        var user = new User();
        user.setId(userId);
        user.setUsername("作者");
        user.setRole(UserRole.COMMON_USER);
        return "Bearer " + tokens.createToken(user);
    }

    private static HttpServer startServices() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/embed", exchange -> {
                JsonNode request = JSON.readTree(exchange.getRequestBody());
                EMBEDDINGS.add(request);
                if (FAIL_EMBEDDING.get()) {
                    respond(exchange, 503, Map.of("status", "embedding unavailable"));
                    return;
                }
                Runnable concurrentSave = DURING_EMBEDDING.getAndSet(null);
                if (concurrentSave != null) concurrentSave.run();
                List<List<Double>> vectors = new ArrayList<>();
                List<Double> vector = ALTERNATE_EMBEDDING.equals(request.path("model").asString())
                        ? List.of(0.3, 0.4, 0.5) : List.of(0.3, 0.4);
                request.path("input").forEach(text -> vectors.add(vector));
                respond(exchange, 200, Map.of("embeddings", vectors));
            });
            server.createContext("/collections/", PlotOutlineIndexApiTest::respondToVectorStore);
            server.createContext("/v1/chat/completions", exchange -> {
                var request = JSON.readTree(exchange.getRequestBody());
                MODEL_CALLS.add(request);
                String query = request.path("tools").isEmpty() ? null : TOOL_QUERIES.poll();
                var messages = request.path("messages");
                var latest = messages.get(messages.size() - 1);
                boolean closesEarly = "模拟供应商断流".equals(latest.path("content").asString());
                var frames = new StringBuilder();
                if (closesEarly) {
                    frames.append(modelChunk(Map.of("role", "assistant", "content", "中间正文"), null));
                } else if (query != null) {
                    frames.append(modelChunk(Map.of("role", "assistant", "content", "中间正文"), null));
                    frames.append(modelChunk(Map.of("tool_calls", List.of(Map.of("index", 0,
                            "id", "outline-" + MODEL_CALLS.size(), "type", "function", "function", Map.of(
                            "name", "search_outline", "arguments", JSON.writeValueAsString(Map.of("query", query)))))), null));
                    frames.append(modelChunk(Map.of(), "tool_calls"));
                } else {
                    String answer = latest.path("content").asString().contains("vector_search_failed")
                            ? "本轮无法核对资料。" : "主角即将远航。";
                    frames.append(modelChunk(Map.of("role", "assistant", "content", answer), null));
                    frames.append(modelChunk(Map.of(), "stop"));
                }
                if (!closesEarly) frames.append("data: [DONE]\n\n");
                byte[] stream = frames.toString().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, stream.length);
                try (OutputStream output = exchange.getResponseBody()) {
                    output.write(stream);
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static void respondToVectorStore(HttpExchange exchange) throws IOException {
        String[] path = exchange.getRequestURI().getPath().split("/");
        VectorCollection store = VECTOR_COLLECTIONS.computeIfAbsent(path[2], ignored -> new VectorCollection(
                new AtomicReference<>(), new ConcurrentHashMap<>(), new AtomicReference<>(List.of())));
        String action = path.length == 3 ? "collection" : path.length == 4 ? "write" : path[4];
        switch (action) {
            case "collection" -> {
                if ("PUT".equals(exchange.getRequestMethod())) {
                    store.config().set(JSON.readTree(exchange.getRequestBody()).path("vectors"));
                    respond(exchange, 200, Map.of("result", true));
                } else if (store.config().get() == null) {
                    respond(exchange, 404, Map.of("status", "missing"));
                } else {
                    respond(exchange, 200, Map.of("result", Map.of("config",
                            Map.of("params", Map.of("vectors", store.config().get())))));
                }
            }
            case "write" -> {
                if (FAIL_WRITE.get()) {
                    respond(exchange, 503, Map.of("status", "write unavailable"));
                    return;
                }
                for (JsonNode point : JSON.readTree(exchange.getRequestBody()).path("points")) {
                    WRITES.add(point);
                    store.points().put(point.path("id").asString(), point);
                }
                respond(exchange, 200, Map.of("result", Map.of("status", "completed")));
            }
            case "scroll" -> {
                JsonNode conditions = JSON.readTree(exchange.getRequestBody()).path("filter").path("must");
                List<Map<String, JsonNode>> matches = store.points().values().stream()
                        .filter(point -> StreamSupport.stream(conditions.spliterator(), false).allMatch(condition ->
                                point.path("payload").path(condition.path("key").asString())
                                        .equals(condition.path("match").path("value"))))
                        .map(point -> Map.of("id", point.path("id")))
                        .toList();
                respond(exchange, 200, Map.of("result", Map.of("points", matches)));
            }
            case "delete" -> {
                JSON.readTree(exchange.getRequestBody()).path("points").forEach(id -> store.points().remove(id.asString()));
                respond(exchange, 200, Map.of("result", Map.of("status", "completed")));
            }
            case "query" -> {
                if (FAIL_QUERY.get()) {
                    respond(exchange, 503, Map.of("status", "query unavailable"));
                } else if (store.config().get() == null) {
                    respond(exchange, 404, Map.of("status", "missing"));
                } else {
                    JsonNode query = JSON.readTree(exchange.getRequestBody());
                    JsonNode excluded = query.path("filter").path("must_not");
                    // 保留可注入的异常归属数据，在截取候选前模拟排除条件。
                    List<Map<String, Object>> matches = store.hits().get().stream()
                            .filter(hit -> StreamSupport.stream(excluded.spliterator(), false).noneMatch(condition -> {
                                JsonNode payload = (JsonNode) hit.get("payload");
                                JsonNode value = payload.path(condition.path("key").asString());
                                return StreamSupport.stream(condition.path("match").path("any").spliterator(), false)
                                        .anyMatch(value::equals);
                            }))
                            .limit(query.path("limit").asInt())
                            .toList();
                    respond(exchange, 200, Map.of("result", Map.of("points", matches)));
                }
            }
            default -> respond(exchange, 404, Map.of());
        }
    }

    private record VectorCollection(AtomicReference<JsonNode> config, Map<String, JsonNode> points,
                                    AtomicReference<List<Map<String, Object>>> hits) {}

    private static String modelChunk(Map<String, ?> delta, String finish) {
        var chunk = JSON.createObjectNode().put("id", "test").put("object", "chat.completion.chunk")
                .put("created", 1).put("model", "deepseek-flash");
        var choice = chunk.putArray("choices").addObject().put("index", 0).put("finish_reason", finish);
        choice.set("delta", JSON.valueToTree(delta));
        return "data: " + JSON.writeValueAsString(chunk) + "\n\n";
    }

    private static void respond(HttpExchange exchange, int status, Map<String, ?> body) throws IOException {
        byte[] json = JSON.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
        try (exchange) {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, json.length);
            exchange.getResponseBody().write(json);
        }
    }
}
