package com.ai.aiwriting.novel;

import com.ai.aiwriting.auth.service.JwtTokenService;
import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.novel.common.exception.CharacterErrorCode;
import com.ai.aiwriting.novel.plot.pojo.dto.CreateCharacterRequest;
import com.ai.aiwriting.novel.plot.pojo.dto.UpdateCharacterRequest;
import com.ai.aiwriting.novel.plot.pojo.vo.CharacterSummary;
import com.ai.aiwriting.novel.plot.service.CharacterService;
import com.ai.aiwriting.novel.project.service.NovelCoverStorage;
import com.ai.aiwriting.novel.trash.pojo.dto.RestoreRequest.Item;
import com.ai.aiwriting.novel.trash.service.TrashService;
import com.ai.aiwriting.user.pojo.enums.UserRole;
import com.ai.aiwriting.user.pojo.po.User;
import com.ai.aiwriting.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@SpringBootTest(properties = {
        "spring.sql.init.mode=never",
        "spring.datasource.url=jdbc:h2:mem:character_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class CharacterDatabaseTest {
    private static final String NOVEL = "/api/novel/novels/1";
    private static final String CARDS = NOVEL + "/characters";

    @Autowired JdbcTemplate db;
    @Autowired CharacterService characters;
    @Autowired TrashService trash;
    @Autowired WebApplicationContext context;
    @Autowired JwtTokenService tokens;
    @Autowired ObjectMapper json;
    @MockitoBean UserService users;
    @MockitoBean NovelCoverStorage covers;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = webAppContextSetup(context).build();
        db.execute("DROP ALL OBJECTS");
        db.execute("""
                CREATE TABLE novel (id BIGINT PRIMARY KEY, user_id BIGINT, name VARCHAR(25), cover_url VARCHAR(1024),
                  description VARCHAR(500), genre VARCHAR(15), total_word_count BIGINT DEFAULT 0,
                  total_chapter_count INT DEFAULT 0, total_volume_count INT DEFAULT 0, create_time TIMESTAMP,
                  update_time TIMESTAMP, status INT, trash_batch_id BIGINT)
                """);
        db.execute("""
                CREATE TABLE novel_trash_batch (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT,
                  root_type VARCHAR(16), root_id BIGINT, trashed_at TIMESTAMP)
                """);
        db.execute("""
                CREATE TABLE novel_plot_character (id BIGINT AUTO_INCREMENT PRIMARY KEY,
                  novel_id BIGINT NOT NULL REFERENCES novel(id), name VARCHAR(100) NOT NULL,
                  gender VARCHAR(20), age VARCHAR(50), role_type INT DEFAULT 0, `identity` VARCHAR(200),
                  appearance CLOB, personality CLOB, background CLOB, extra CLOB, sort_order BIGINT DEFAULT 0,
                  status INT DEFAULT 0, revision INT DEFAULT 0, trashed_at TIMESTAMP, trash_batch_id BIGINT,
                  create_at TIMESTAMP NOT NULL, update_at TIMESTAMP)
                """);
        db.execute("""
                CREATE TABLE novel_volume (id BIGINT PRIMARY KEY, novel_id BIGINT REFERENCES novel(id),
                  name VARCHAR(25), status INT DEFAULT 0, trash_batch_id BIGINT, total_chapter_count INT DEFAULT 0)
                """);
        db.execute("""
                CREATE TABLE novel_chapter (id BIGINT PRIMARY KEY, novel_id BIGINT REFERENCES novel(id),
                  volume_id BIGINT REFERENCES novel_volume(id), title VARCHAR(50), word_count INT,
                  status INT DEFAULT 0, trash_batch_id BIGINT, trashed_at TIMESTAMP, revision INT DEFAULT 0)
                """);
        db.execute("""
                CREATE TABLE novel_plot_outline (id BIGINT PRIMARY KEY, novel_id BIGINT REFERENCES novel(id),
                  parent_id BIGINT, type INT, title VARCHAR(50), status INT DEFAULT 0, trash_batch_id BIGINT)
                """);
        db.execute("""
                CREATE TABLE novel_plot_outline_index_task (
                  outline_id BIGINT PRIMARY KEY, novel_id BIGINT, claim_token VARCHAR(40), available_at TIMESTAMP)
                """);
        db.execute("""
                CREATE TABLE novel_ai_conversation (id BIGINT PRIMARY KEY, novel_id BIGINT REFERENCES novel(id),
                  user_id BIGINT, title VARCHAR(100), is_deleted INT DEFAULT 0, trash_batch_id BIGINT)
                """);
        db.execute("CREATE TABLE novel_ai_message (id BIGINT PRIMARY KEY, conversation_id BIGINT REFERENCES novel_ai_conversation(id))");
        db.update("INSERT INTO novel(id,user_id,name,status) VALUES (1,9,'原书',0),(2,9,'同作者书',0),(3,10,'他人书',0)");
    }

    @Test
    void createsSearchesAndExplicitlyClearsFieldsWithoutTouchingOmittedExtra() throws Exception {
        String owner = token(9L);
        mvc.perform(get(CARDS)).andExpect(status().isUnauthorized());
        mvc.perform(post(CARDS).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  林青  \"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").isString())
                .andExpect(jsonPath("$.data.name").value("林青"))
                .andExpect(jsonPath("$.data.roleType").value(0)).andExpect(jsonPath("$.data.revision").value(0))
                .andExpect(jsonPath("$.data.extra").isEmpty()).andExpect(jsonPath("$.data.gender").isEmpty());
        assertEquals(0, count("SELECT MIN(sort_order) FROM novel_plot_character WHERE novel_id = 1"));
        mvc.perform(post(CARDS).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"林青","gender":"自定义","age":"三千余岁","roleType":2,
                                 "identity":"掌门","appearance":"外貌","extra":[
                                 {"label":"境界","value":"筑基"},{"label":"目标","value":"求索"}]}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.extra[1].label").value("目标"));
        long id = Long.parseLong(characters.list(9L, 1L, null, 2).get(0).id());
        create(1L, "林青%");
        mvc.perform(get(CARDS).header("Authorization", owner).param("name", "林").param("roleType", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(Long.toString(id)))
                .andExpect(jsonPath("$.data[0].appearance").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data[0].extra").doesNotHaveJsonPath());
        assertEquals(1, characters.list(9L, 1L, "%", null).size());

        String original = extra(id);
        mvc.perform(put(CARDS + "/" + id).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"revision":0,"gender":null,"age":null,"roleType":null,"appearance":null,
                                 "novelId":2,"status":1,"sortOrder":500}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.novelId").value("1"))
                .andExpect(jsonPath("$.data.age").isEmpty()).andExpect(jsonPath("$.data.appearance").isEmpty())
                .andExpect(jsonPath("$.data.gender").isEmpty())
                .andExpect(jsonPath("$.data.roleType").value(0)).andExpect(jsonPath("$.data.revision").value(1));
        assertEquals(original, extra(id));
        assertEquals("掌门", characters.detail(9L, 1L, id).identity());
        assertEquals(1, count("SELECT sort_order FROM novel_plot_character WHERE id = ?", id));
        mvc.perform(put(CARDS + "/" + id).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":0,\"name\":\"旧请求\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(40906));
        mvc.perform(put(CARDS + "/" + id).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"revision":1,"extra":[{"label":"目标","value":"求索"},{"label":"境界","value":"金丹"}]}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.extra[0].label").value("目标"))
                .andExpect(jsonPath("$.data.extra[1].value").value("金丹"));
        mvc.perform(put(CARDS + "/" + id).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":2,\"extra\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.extra").isEmpty());
        assertEquals("[]", extra(id));
    }

    @Test
    void rejectsInvalidPayloadsAndCrossNovelAccess() throws Exception {
        long id = create(1L, "人物");
        String owner = token(9L);
        String other = token(10L);
        mvc.perform(get(CARDS + "/" + id).header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(get("/api/novel/novels/2/characters/" + id).header("Authorization", owner))
                .andExpect(status().isNotFound());
        mvc.perform(delete(CARDS + "/" + id).header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(put(CARDS + "/" + id).header("Authorization", other).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":0,\"name\":\"越权\"}"))
                .andExpect(status().isNotFound());
        for (String invalid : List.of(
                "{\"name\":\"  \"}", "{\"name\":\"人物\",\"roleType\":4}",
                "{\"name\":\"人物\",\"extra\":[null]}",
                "{\"name\":\"人物\",\"extra\":[{\"label\":\" \",\"value\":\"内容\"}]}",
                "{\"name\":\"人物\",\"extra\":[{\"label\":\"标签\",\"value\":\"" + "字".repeat(2001) + "\"}]}",
                "{\"name\":\"人物\",\"extra\":[" + String.join(",", Collections.nCopies(
                        51, "{\"label\":\"属性\",\"value\":\"内容\"}")) + "]}")) {
            mvc.perform(post(CARDS).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        }
        for (String invalid : List.of(
                "{\"name\":\"修订号缺失\"}", "{\"revision\":-1,\"name\":\"非法\"}",
                "{\"revision\":0,\"name\":null}", "{\"revision\":0,\"status\":1,\"submitted\":[\"EXTRA\"]}",
                "{\"revision\":0,\"extra\":[{\"label\":\"标签\",\"value\":\" \"}]}")) {
            mvc.perform(put(CARDS + "/" + id).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                            .content(invalid)).andExpect(status().isBadRequest());
        }
        assertEquals("人物", characters.detail(9L, 1L, id).name());
        assertEquals(0, characters.detail(9L, 1L, id).revision());
        assertEquals(0, count("SELECT COUNT(*) FROM novel_trash_batch"));
    }

    @Test
    void concurrentUpdatesWithTheSameRevisionCommitOnlyOneChange() throws Exception {
        long id = create(1L, "初始");
        ExecutorService writers = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<String> first = writers.submit(() -> writeAtRevisionZero(start, id, "胜出甲"));
            Future<String> second = writers.submit(() -> writeAtRevisionZero(start, id, "胜出乙"));
            start.countDown();
            List<String> results = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            assertTrue(results.contains("conflict"));
            assertTrue(results.contains(characters.detail(9L, 1L, id).name()));
            assertEquals(1, characters.detail(9L, 1L, id).revision());
        } finally {
            writers.shutdownNow();
        }
    }

    @Test
    void sortingRejectsInvalidSelectionsAndRollsBackTheBatchOnFailure() throws Exception {
        characters.sort(9L, 1L, List.of());
        long first = create(1L, "甲");
        long second = create(1L, "乙");
        long third = create(1L, "丙");
        long elsewhere = create(2L, "其他小说");
        long trashed = create(1L, "已删除");
        characters.remove(9L, 1L, trashed);
        assertThrows(BizException.class, () -> characters.sort(9L, 1L, List.of()));
        assertThrows(BizException.class, () -> characters.sort(9L, 1L, List.of(first, second, second)));
        assertThrows(BizException.class, () -> characters.sort(9L, 1L, List.of(first, second)));
        assertThrows(BizException.class, () -> characters.sort(9L, 1L, List.of(first, second, elsewhere)));
        assertThrows(BizException.class, () -> characters.sort(9L, 1L, List.of(first, second, trashed)));

        db.execute("ALTER TABLE novel_plot_character ADD CHECK (name <> '丙' OR sort_order = 2)");
        assertThrows(DataIntegrityViolationException.class, () -> characters.sort(9L, 1L, List.of(third, first, second)));
        assertEquals(ids(first, second, third), visibleIds());
        assertEquals(0, characters.detail(9L, 1L, first).revision());

        mvc.perform(put(CARDS + "/sort").header("Authorization", token(9L)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("characterIds", ids(second, first, third)))))
                .andExpect(status().isOk());
        assertEquals(ids(second, first, third), visibleIds());
        assertEquals(0, characters.detail(9L, 1L, first).revision());
        assertEquals(0, characters.detail(9L, 1L, third).revision());
        mvc.perform(put(CARDS + "/" + first).header("Authorization", token(9L)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":0,\"name\":\"排序前打开的人物\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.revision").value(1));
        assertEquals(ids(second, first, third), visibleIds());
    }

    @Test
    void failureInTheFinalSortBatchRollsBackEarlierBatches() {
        List<Object[]> cards = IntStream.rangeClosed(1, 501)
                .mapToObj(id -> new Object[]{id, id - 1}).toList();
        db.batchUpdate("""
                INSERT INTO novel_plot_character(id, novel_id, name, sort_order, create_at)
                VALUES (?, 1, '人物', ?, CURRENT_TIMESTAMP)
                """, cards);
        db.execute("ALTER TABLE novel_plot_character ADD CHECK (id <> 1 OR sort_order = 0)");
        List<Long> reordered = IntStream.rangeClosed(2, 502).mapToLong(id -> id == 502 ? 1 : id).boxed().toList();

        assertThrows(DataIntegrityViolationException.class, () -> characters.sort(9L, 1L, reordered));
        assertEquals(0, count("SELECT COUNT(*) FROM novel_plot_character WHERE sort_order <> id - 1 OR revision <> 0"));
    }

    @Test
    void sharedTrashRestoresCardsAndPurgesOnlyTheAuthorizedSelection() throws Exception {
        long first = create(1L, "随小说删除");
        long independent = create(1L, "独立删除");
        long later = create(1L, "恢复后删除");
        long other = create(2L, "其他小说");
        mvc.perform(delete(CARDS + "/" + independent).header("Authorization", token(9L))).andExpect(status().isOk());
        long independentBatch = batch(independent);
        characters.remove(9L, 2L, other);
        trash.remove(9L, 1L, "novel", 1L);
        long sharedBatch = batch(first);
        assertEquals(independentBatch, batch(independent));
        assertEquals(1, count("SELECT COUNT(*) FROM novel_plot_character WHERE id = ? AND trashed_at IS NOT NULL", first));
        assertThrows(BizException.class, () -> characters.detail(9L, 1L, first));
        trash.restoreNovel(9L, 1L);
        assertTrue(visibleIds().isEmpty());
        assertEquals(3, trash.listContents(9L, 1L).size());
        String purge = NOVEL + "/trash/purge";
        String restore = NOVEL + "/trash/restore";
        String one = items(independent);
        mvc.perform(post(purge).contentType(MediaType.APPLICATION_JSON).content(one)).andExpect(status().isUnauthorized());
        mvc.perform(post(purge).header("Authorization", token(10L)).contentType(MediaType.APPLICATION_JSON).content(one))
                .andExpect(status().isNotFound());
        mvc.perform(post(purge).header("Authorization", token(9L)).contentType(MediaType.APPLICATION_JSON)
                        .content(items(independent, other))).andExpect(status().isNotFound());
        assertEquals(3, trash.listContents(9L, 1L).size());

        mvc.perform(post(restore).header("Authorization", token(9L)).contentType(MediaType.APPLICATION_JSON)
                        .content(items(later))).andExpect(status().isOk());
        assertEquals(2, characters.detail(9L, 1L, later).revision());
        assertEquals(1, count("SELECT COUNT(*) FROM novel_plot_character WHERE id = ? AND trashed_at IS NULL AND trash_batch_id IS NULL", later));
        UpdateCharacterRequest stale = new UpdateCharacterRequest();
        stale.setRevision(0);
        stale.setName("旧自动保存");
        assertEquals(CharacterErrorCode.REVISION_CONFLICT, assertThrows(BizException.class,
                () -> characters.update(9L, 1L, later, stale)).getErrorCode());
        mvc.perform(post(purge).header("Authorization", token(9L)).contentType(MediaType.APPLICATION_JSON)
                        .content(items(independent, first))).andExpect(status().isOk());
        assertEquals(ids(later), visibleIds());
        assertEquals(0, count("SELECT COUNT(*) FROM novel_plot_character WHERE id = ?", independent));
        assertEquals(0, count("SELECT COUNT(*) FROM novel_trash_batch WHERE id = ?", independentBatch));
        assertEquals(1, count("SELECT COUNT(*) FROM novel_trash_batch WHERE id = ?", sharedBatch));
        assertThrows(BizException.class, () -> trash.restoreContents(9L, 1L, List.of(new Item("character", first))));
    }

    @Test
    void wholeNovelPurgeKeepsOtherNovelsAndRollsBackWhenAnFkBlocksDeletion() throws Exception {
        long first = create(1L, "正常人物");
        long second = create(1L, "已进回收站");
        long other = create(2L, "另一小说的人物");
        characters.remove(9L, 1L, second);
        db.update("UPDATE novel SET cover_url = '/api/novel/novel-covers/book.png' WHERE id = 1");
        db.update("INSERT INTO novel_volume(id,novel_id,name) VALUES (10,1,'卷')");
        db.update("INSERT INTO novel_chapter(id,novel_id,volume_id,title) VALUES (20,1,10,'章')");
        db.update("INSERT INTO novel_plot_outline(id,novel_id,type,title) VALUES (30,1,0,'纲')");
        db.update("INSERT INTO novel_plot_outline_index_task(outline_id,novel_id) VALUES (30,1)");
        db.update("INSERT INTO novel_ai_conversation(id,novel_id,user_id,title) VALUES (40,1,9,'对话'),(41,2,9,'其他对话')");
        db.update("INSERT INTO novel_ai_message(id,conversation_id) VALUES (50,40),(51,41)");
        assertThrows(BizException.class, () -> trash.purgeNovel(9L, 1L));
        trash.remove(9L, 1L, "novel", 1L);
        assertThrows(BizException.class, () -> trash.purgeNovel(10L, 1L));

        db.execute("CREATE TABLE purge_guard (novel_id BIGINT REFERENCES novel(id))");
        db.update("INSERT INTO purge_guard VALUES (1)");
        assertThrows(DataIntegrityViolationException.class, () -> trash.purgeNovel(9L, 1L));
        verifyNoInteractions(covers);
        assertEquals(1, count("SELECT COUNT(*) FROM novel_ai_message WHERE id = 50"));
        assertEquals(2, count("SELECT COUNT(*) FROM novel_plot_character WHERE novel_id = 1"));
        assertEquals(2, count("SELECT COUNT(*) FROM novel_trash_batch"));

        db.update("DELETE FROM purge_guard WHERE novel_id = 1");
        mvc.perform(delete("/api/novel/trash/novel/1").header("Authorization", token(9L))).andExpect(status().isOk());
        for (String table : List.of("novel_volume", "novel_chapter", "novel_plot_outline", "novel_plot_outline_index_task",
                "novel_ai_conversation", "novel_plot_character")) {
            assertEquals(0, count("SELECT COUNT(*) FROM " + table + " WHERE novel_id = 1"), table);
        }
        assertEquals(0, count("SELECT COUNT(*) FROM novel WHERE id = 1"));
        assertEquals(0, count("SELECT COUNT(*) FROM novel_trash_batch"));
        assertEquals(0, count("SELECT COUNT(*) FROM novel_ai_message WHERE id = 50"));
        assertEquals(1, count("SELECT COUNT(*) FROM novel_ai_message WHERE id = 51"));
        assertEquals("另一小说的人物", characters.detail(9L, 2L, other).name());
        verify(covers).delete("/api/novel/novel-covers/book.png");
        assertThrows(BizException.class, () -> trash.restoreNovel(9L, 1L));
        assertThrows(BizException.class, () -> characters.detail(9L, 1L, first));
    }

    @Test
    void coverCleanupSkipsHistoricalUrlsAndOnlyDeletesManagedFiles(@TempDir Path directory) throws Exception {
        NovelCoverStorage storage = new NovelCoverStorage(directory.toString());
        String filename = "12345678-1234-1234-1234-123456789abc.png";
        Path file = Files.createFile(storage.path(filename));
        storage.delete("https://example.invalid/covers/" + filename);
        storage.delete("/api/novel/novel-covers/old.png");
        assertTrue(Files.exists(file));

        storage.delete(storage.url(filename));
        assertFalse(Files.exists(file));
    }

    private String writeAtRevisionZero(CountDownLatch start, long id, String name) throws InterruptedException {
        assertTrue(start.await(5, TimeUnit.SECONDS));
        UpdateCharacterRequest request = new UpdateCharacterRequest();
        request.setName(name);
        request.setRevision(0);
        try {
            return characters.update(9L, 1L, id, request).name();
        } catch (BizException conflict) {
            assertEquals(CharacterErrorCode.REVISION_CONFLICT, conflict.getErrorCode());
            return "conflict";
        }
    }

    private long create(long novelId, String name) {
        return Long.parseLong(characters.create(9L, novelId, new CreateCharacterRequest(
                name, null, null, null, null, null, null, null, null)).id());
    }

    private String token(long userId) {
        User user = new User();
        user.setId(userId);
        user.setUsername("writer");
        user.setRole(UserRole.COMMON_USER);
        return "Bearer " + tokens.createToken(user);
    }

    private String extra(long id) {
        return db.queryForObject("SELECT extra FROM novel_plot_character WHERE id = ?", String.class, id);
    }

    private long batch(long id) {
        return db.queryForObject("SELECT trash_batch_id FROM novel_plot_character WHERE id = ?", Long.class, id);
    }

    private int count(String query, Object... args) {
        return db.queryForObject(query, Integer.class, args);
    }

    private List<String> visibleIds() {
        return characters.list(9L, 1L, null, null).stream().map(CharacterSummary::id).toList();
    }

    private List<String> ids(long... ids) {
        return Arrays.stream(ids).mapToObj(Long::toString).toList();
    }

    private String items(long... ids) {
        return json.writeValueAsString(Map.of("items", Arrays.stream(ids)
                .mapToObj(id -> Map.of("type", "character", "id", Long.toString(id))).toList()));
    }
}
