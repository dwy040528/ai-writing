package com.ai.aiwriting.novel;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.ai.model.DefaultAiModelGateway;
import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.context.CurrentUser;
import com.ai.aiwriting.common.context.CurrentUserContext;
import com.ai.aiwriting.common.exception.GlobalExceptionHandler;
import com.ai.aiwriting.novel.chat.controller.ChatController;
import com.ai.aiwriting.novel.common.exception.ChatErrorCode;
import com.ai.aiwriting.novel.chat.pojo.vo.ChatRequest;
import com.ai.aiwriting.novel.chat.service.ChatService;
import com.ai.aiwriting.novel.chat.service.ConversationService;
import com.ai.aiwriting.user.service.UserService;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.Model;
import io.agentscope.core.message.TextBlock;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import reactor.core.publisher.Flux;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static org.hamcrest.Matchers.containsString;

@SpringBootTest(properties = {
        "spring.sql.init.mode=never",
        "spring.datasource.url=jdbc:h2:mem:chat_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class ChatDatabaseTest {
    @Autowired JdbcTemplate db;
    @Autowired ChatService chat;
    @Autowired ConversationService conversations;
    @MockitoBean UserService users;
    @MockitoSpyBean DefaultAiModelGateway gateway;
    private final Model model = mock(Model.class);

    @BeforeEach void setup() {
        db.execute("DROP TABLE IF EXISTS novel_ai_message");
        db.execute("DROP TABLE IF EXISTS novel_ai_conversation");
        db.execute("DROP TABLE IF EXISTS novel");
        db.execute("CREATE TABLE novel (id BIGINT PRIMARY KEY, user_id BIGINT, name VARCHAR(25), cover_url VARCHAR(1024), description VARCHAR(500), genre VARCHAR(15), total_word_count BIGINT, total_chapter_count INT, total_volume_count INT, create_time TIMESTAMP, update_time TIMESTAMP, status INT, trash_batch_id BIGINT)");
        db.execute("CREATE TABLE novel_ai_conversation (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, novel_id BIGINT NOT NULL, title VARCHAR(100), last_message_at TIMESTAMP, create_at TIMESTAMP, update_at TIMESTAMP, is_deleted INT DEFAULT 0, trash_batch_id BIGINT)");
        db.execute("CREATE TABLE novel_ai_message (id BIGINT AUTO_INCREMENT PRIMARY KEY, conversation_id BIGINT NOT NULL, role INT, content CLOB, parent_message_id BIGINT, status INT, context_request JSON, model_name VARCHAR(60), create_at TIMESTAMP)");
        db.update("INSERT INTO novel(id,user_id,name,status) VALUES(1,9,'原书',0),(2,9,'另一本',0),(3,10,'他人书',0),(4,9,'已删除',1)");
        when(model.getModelName()).thenReturn("test-model");
        when(model.stream(anyList(), anyList(), any())).thenReturn(Flux.just(response("完整回复")));
        doReturn(model).when(gateway).model(eq("deepseek"), eq("deepseek-flash"), any());
        doReturn(model).when(gateway).model(eq("deepseek"), eq("deepseek-v4-pro"), any());
    }

    private ChatResponse response(String text) {
        return ChatResponse.builder().id("test-reply")
                .content(List.of(TextBlock.builder().text(text).build())).build();
    }
    private Long create() { return Long.valueOf(conversations.create(9L, 1L).id()); }
    private void send(Long id, String content) {
        chat.stream(9L, 1L, id, new ChatRequest(content, "deepseek", "deepseek-flash", null)).blockLast(Duration.ofSeconds(5));
    }

    @Test void finishesAnExistingReplyInTheTrashAndKeepsItsMessages() {
        Long id = create();
        var pending = chat.begin(9L, 1L, id, "进行中", "deepseek-flash");
        db.update("UPDATE novel_ai_conversation SET is_deleted = 1, trash_batch_id = 1 WHERE id = ?", id);
        assertTrue(conversations.list(9L, 1L).isEmpty());
        assertThrows(BizException.class, () -> chat.begin(9L, 1L, id, "新问题", "deepseek-flash"));
        assertTrue(chat.finish(pending, "已回答", true));
        assertThrows(BizException.class, () -> conversations.detail(9L, 1L, id));
        db.update("UPDATE novel_ai_conversation SET is_deleted = 0, trash_batch_id = NULL WHERE id = ?", id);
        assertEquals(List.of("进行中", "已回答"), conversations.detail(9L, 1L, id).messages()
                .stream().map(message -> message.content()).toList());
    }

    // 验证模型参数无效时，消息尚未入库，也不会调用模型。
    @Test void rejectsInvalidModelsBeforeWritingMessages() {
        Long id = create();
        for (var request : List.of(new ChatRequest("内容", null, null, null),
                new ChatRequest("内容", "unknown", "deepseek-flash", null),
                new ChatRequest("内容", "ollama", "qwen3-embedding:0.6b", null),
                new ChatRequest("内容", "deepseek", "unknown", null),
                new ChatRequest("内容", "deepseek", "deepseek-flash", null, new AiModelOption("ollama", "unknown")))) {
            assertThrows(BizException.class, () -> chat.stream(9L, 1L, id, request));
        }
        assertTrue(conversations.detail(9L, 1L, id).messages().isEmpty());
        verify(model, never()).stream(anyList(), anyList(), any());
    }

    // 验证本轮使用并保存用户选择的模型。
    @Test void usesAndSavesSelectedModel() {
        Long id = create();
        chat.stream(9L, 1L, id, new ChatRequest("问题", "deepseek", "deepseek-v4-pro", null)).blockLast(Duration.ofSeconds(5));
        verify(gateway).model(eq("deepseek"), eq("deepseek-v4-pro"), any());
        assertEquals("deepseek-v4-pro", db.queryForObject("SELECT model_name FROM novel_ai_message WHERE role = 1", String.class));
    }

    // 验证历史消息可恢复，并按顺序进入下一轮上下文。
    @Test void savesAndRestoresMessagesAndUsesDatabaseContext() {
        Long id = create();
        assertTrue(conversations.list(9L, 1L).isEmpty());
        send(id, "首个问题");
        var detail = conversations.detail(9L, 1L, id);
        assertEquals("首个问题", detail.conversation().title());
        assertEquals(List.of("user", "assistant"), detail.messages().stream().map(m -> m.role()).toList());
        assertEquals("完整回复", detail.messages().get(1).content());
        assertEquals("completed", detail.messages().get(1).status());
        assertEquals(detail.messages().get(0).id(), detail.messages().get(1).parentMessageId());
        var next = chat.begin(9L, 1L, id, "继续", "test-model");
        assertEquals(List.of("首个问题", "完整回复", "继续"), next.context().stream().map(m -> m.getContent()).toList());
        chat.finish(next, "下一轮", true);
        assertEquals(4, conversations.detail(9L, 1L, id).messages().size());
    }

    @Test void failedModelRoundDiscardsUnconfirmedTextAndIsExcludedFromHistory() {
        Long id = create();
        var partial = response("部分回复");
        when(model.stream(anyList(), anyList(), any()))
                .thenReturn(Flux.concat(Flux.just(partial), Flux.error(new TimeoutException())));
        assertThrows(Exception.class, () -> send(id, "失败的问题"));
        var detail = conversations.detail(9L, 1L, id);
        assertEquals("failed", detail.messages().get(1).status());
        assertEquals("", detail.messages().get(1).content());
        var next = chat.begin(9L, 1L, id, "新问题", "model");
        assertEquals(1, next.context().size());
    }

    @Test void cancellationStopsModelAndLeavesAnUnconfirmedReplyFailed() throws Exception {
        Long id = create();
        var partial = response("停止前的内容");
        CountDownLatch received = new CountDownLatch(1);
        CountDownLatch cancelled = new CountDownLatch(1);
        when(model.stream(anyList(), anyList(), any())).thenReturn(Flux.concat(Flux.just(partial), Flux.never())
                .doOnSubscribe(subscriber -> received.countDown()).doOnCancel(cancelled::countDown));
        var subscription = chat.stream(9L, 1L, id, new ChatRequest("停止", "deepseek", "deepseek-flash", null)).subscribe();
        assertTrue(received.await(3, TimeUnit.SECONDS));
        subscription.dispose();
        assertTrue(cancelled.await(3, TimeUnit.SECONDS));
        for (int attempt = 0; attempt < 100 && "generating".equals(conversations.detail(9L, 1L, id).messages().get(1).status()); attempt++) {
            Thread.sleep(20);
        }
        var detail = conversations.detail(9L, 1L, id);
        assertEquals("failed", detail.messages().get(1).status());
        assertEquals("", detail.messages().get(1).content());
    }

    // 验证同一会话拒绝并发生成，并可恢复超时的生成记录。
    @Test void rejectsConcurrentGenerationAndRecoversExpiredRows() throws Exception {
        Long id = create();
        var executor = Executors.newFixedThreadPool(2);
        try {
            var results = executor.invokeAll(List.<Callable<Boolean>>of(() -> beginOrConflict(id), () -> beginOrConflict(id)));
            assertEquals(1, results.stream().filter(result -> {
                try { return result.get(); } catch (Exception e) { throw new AssertionError(e); }
            }).count());
        } finally { executor.shutdownNow(); }
        db.update("UPDATE novel_ai_message SET create_at = DATEADD('SECOND', -201, CURRENT_TIMESTAMP) WHERE conversation_id = ?", id);
        assertEquals("failed", conversations.detail(9L, 1L, id).messages().get(1).status());
        assertDoesNotThrow(() -> chat.begin(9L, 1L, id, "恢复后", "model"));
    }
    private boolean beginOrConflict(Long id) {
        try { chat.begin(9L, 1L, id, "并发", "model"); return true; }
        catch (BizException error) { assertEquals(ChatErrorCode.GENERATING, error.getErrorCode()); return false; }
    }

    // 验证会话访问受用户归属、小说归属及删除状态限制。
    @Test void enforcesUserNovelAndDeletionBoundaries() {
        Long id = create(); send(id, "私密问题");
        assertThrows(BizException.class, () -> conversations.list(10L, 1L));
        assertThrows(BizException.class, () -> conversations.detail(10L, 1L, id));
        assertThrows(BizException.class, () -> conversations.detail(9L, 2L, id));
        assertThrows(BizException.class, () -> chat.begin(9L, 2L, id, "越界", "model"));
        assertThrows(BizException.class, () -> conversations.create(9L, 4L));
        db.update("UPDATE novel SET status = 1 WHERE id = 1");
        assertThrows(BizException.class, () -> conversations.list(9L, 1L));
        assertThrows(BizException.class, () -> conversations.detail(9L, 1L, id));
        assertThrows(BizException.class, () -> send(id, "已删除小说"));
        db.update("UPDATE novel SET status = 0 WHERE id = 1");
        db.update("UPDATE novel_ai_conversation SET is_deleted = 1 WHERE id = ?", id);
        assertTrue(conversations.list(9L, 1L).isEmpty());
        assertThrows(BizException.class, () -> conversations.detail(9L, 1L, id));
    }

    // 验证会话按活跃时间排序，且历史超限时拒绝继续发送。
    @Test void sortsByActivityAndDoesNotTruncateContext() {
        Long first = create(), second = create(); send(first, "一"); send(second, "二");
        db.update("UPDATE novel_ai_conversation SET last_message_at = DATEADD('DAY', -1, CURRENT_TIMESTAMP) WHERE id = ?", first);
        assertEquals(second.toString(), conversations.list(9L, 1L).get(0).id());
        for (int i = 0; i < 20; i++) send(first, "问题" + i);
        assertEquals(ChatErrorCode.CONTEXT_LIMIT, assertThrows(BizException.class,
                () -> send(first, "超限")).getErrorCode());
        assertEquals(42, conversations.detail(9L, 1L, first).messages().size());
    }

    // 验证空回复按生成失败保存。
    @Test void emptyReplyIsSavedAsFailed() {
        Long id = create();
        when(model.stream(anyList(), anyList(), any())).thenReturn(Flux.empty());
        assertThrows(BizException.class, () -> send(id, "空回复"));
        assertEquals("failed", conversations.detail(9L, 1L, id).messages().get(1).status());
    }

    // 验证助手消息写入失败时回滚整轮消息。
    @Test void rollsBackTheWholeTurnIfAssistantInsertionFails() {
        Long id = create();
        db.execute("ALTER TABLE novel_ai_message ADD CONSTRAINT reject_assistant CHECK (role = 0)");
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> send(id, "写入失败"));
        assertTrue(conversations.detail(9L, 1L, id).messages().isEmpty());
        assertTrue(conversations.list(9L, 1L).isEmpty());
        assertEquals("新对话", conversations.detail(9L, 1L, id).conversation().title());
    }

    // 验证 HTTP 返回字符串 ID，并能在流式生成完成后读取历史。
    @Test void httpResourcesReturnStringIdsAndRecoverableHistory() throws Exception {
        var mvc = standaloneSetup(
                new ChatController(chat, conversations))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        CurrentUserContext.set(
                new CurrentUser(9L, "作者", "COMMON_USER"));
        try {
            String root = "/api/novel/novels/1/conversations";
            var created = mvc.perform(post(root))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").isString())
                    .andReturn().getResponse().getContentAsString();
            // Creation is also checked through HTTP; the single created row is not yet listed.
            mvc.perform(get(root))
                    .andExpect(jsonPath("$.data").isEmpty());
            assertTrue(created.contains("新对话"));
            Long id = db.queryForObject("SELECT id FROM novel_ai_conversation", Long.class);
            var streaming = mvc.perform(post(root + "/" + id + "/stream")
                            .contentType("application/json").content("{\"content\":\"HTTP问题\",\"provider\":\"deepseek\",\"modelName\":\"deepseek-flash\"}"))
                    .andExpect(request().asyncStarted()).andReturn();
            mvc.perform(asyncDispatch(streaming))
                    .andExpect(content().string(containsString("event:done")));
            mvc.perform(get(root + "/" + id))
                    .andExpect(jsonPath("$.data.messages[1].status").value("completed"));
            mvc.perform(get(root))
                    .andExpect(jsonPath("$.data[0].title").value("HTTP问题"));
        } finally { CurrentUserContext.clear(); }
    }
}
