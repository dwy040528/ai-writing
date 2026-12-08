package com.ai.aiwriting.novel;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.chapter.pojo.dto.ChapterLayout;
import com.ai.aiwriting.novel.common.exception.ChapterErrorCode;
import com.ai.aiwriting.novel.chapter.pojo.dto.CreateChapterRequest;
import com.ai.aiwriting.novel.chapter.pojo.dto.CreateVolumeRequest;
import com.ai.aiwriting.novel.chapter.pojo.dto.UpdateChapterRequest;
import com.ai.aiwriting.novel.chapter.service.ChapterService;
import com.ai.aiwriting.novel.chapter.service.VolumeService;
import com.ai.aiwriting.novel.trash.pojo.dto.RestoreRequest.Item;
import com.ai.aiwriting.novel.trash.pojo.vo.TrashItem;
import com.ai.aiwriting.novel.trash.service.TrashService;
import com.ai.aiwriting.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.sql.init.mode=never",
        "spring.datasource.url=jdbc:h2:mem:volume_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class VolumeDatabaseTest {
    @Autowired JdbcTemplate db;
    @Autowired ChapterService chapters;
    @Autowired VolumeService volumes;
    @Autowired TrashService trash;
    @MockitoBean UserService users;

    @BeforeEach void setup() {
        db.execute("DROP TABLE IF EXISTS novel_ai_conversation");
        db.execute("DROP TABLE IF EXISTS novel_plot_outline_index_task");
        db.execute("DROP TABLE IF EXISTS novel_plot_outline");
        db.execute("DROP TABLE IF EXISTS novel_plot_character");
        db.execute("DROP TABLE IF EXISTS novel_chapter");
        db.execute("DROP TABLE IF EXISTS novel_volume");
        db.execute("DROP TABLE IF EXISTS novel");
        db.execute("DROP TABLE IF EXISTS novel_trash_batch");
        db.execute("CREATE TABLE novel_trash_batch (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, root_type VARCHAR(16), root_id BIGINT, trashed_at TIMESTAMP)");
        db.execute("CREATE TABLE novel (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, name VARCHAR(25), cover_url VARCHAR(1024), description VARCHAR(500), genre VARCHAR(15), total_word_count BIGINT NOT NULL, total_chapter_count INT NOT NULL, total_volume_count INT NOT NULL, create_time TIMESTAMP NOT NULL, update_time TIMESTAMP, status INT NOT NULL, trash_batch_id BIGINT)");
        db.execute("CREATE TABLE novel_volume (id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(25) NOT NULL, novel_id BIGINT NOT NULL, create_time TIMESTAMP NOT NULL, update_time TIMESTAMP, status INT NOT NULL, trash_batch_id BIGINT, total_chapter_count INT NOT NULL, FOREIGN KEY (novel_id) REFERENCES novel(id))");
        db.execute("CREATE TABLE novel_chapter (id BIGINT AUTO_INCREMENT PRIMARY KEY, novel_id BIGINT, title VARCHAR(50) NOT NULL, volume_id BIGINT, word_count INT NOT NULL, content CLOB, layout CLOB, sort_order BIGINT NOT NULL, status INT NOT NULL, trash_batch_id BIGINT, revision INT NOT NULL, trashed_at TIMESTAMP, create_at TIMESTAMP NOT NULL, update_at TIMESTAMP, FOREIGN KEY (novel_id) REFERENCES novel(id), FOREIGN KEY (volume_id) REFERENCES novel_volume(id))");
        db.execute("CREATE TABLE novel_plot_outline (id BIGINT PRIMARY KEY, novel_id BIGINT, parent_id BIGINT, type INT, title VARCHAR(50), status INT, trash_batch_id BIGINT)");
        db.execute("CREATE TABLE novel_plot_outline_index_task (outline_id BIGINT PRIMARY KEY, novel_id BIGINT, claim_token VARCHAR(40), available_at TIMESTAMP)");
        db.execute("CREATE TABLE novel_plot_character (id BIGINT PRIMARY KEY, novel_id BIGINT, name VARCHAR(50), status INT, trash_batch_id BIGINT, trashed_at TIMESTAMP, update_at TIMESTAMP, revision INT DEFAULT 0)");
        db.execute("CREATE TABLE novel_ai_conversation (id BIGINT PRIMARY KEY, novel_id BIGINT, user_id BIGINT, title VARCHAR(100), is_deleted INT, trash_batch_id BIGINT)");
        db.update("INSERT INTO novel(id, user_id, name, genre, total_word_count, total_chapter_count, total_volume_count, create_time, status) VALUES(1, 9, '原书', '类型', 0, 0, 0, CURRENT_TIMESTAMP, 0), (2, 9, '目标书', '类型', 0, 0, 0, CURRENT_TIMESTAMP, 0), (3, 10, '他人书', '类型', 0, 0, 0, CURRENT_TIMESTAMP, 0)");
    }

    private long chapter(String title, Long volumeId) {
        return Long.parseLong(chapters.create(9L, 1L, new CreateChapterRequest(title, volumeId)).id());
    }
    private long volume() {
        return Long.parseLong(volumes.create(9L, 1L, new CreateVolumeRequest("第一卷")).id());
    }
    private int number(String column, String table, long id) {
        return db.queryForObject("SELECT " + column + " FROM " + table + " WHERE id = ?", Integer.class, id);
    }

    @Test void cascadesVolumeAndRestoresSelectedContentWithRevisionAndCounts() {
        long v = volume(), first = chapter("卷内章", v), second = chapter("卷内下一章", v);
        chapters.update(9L, 1L, first, new UpdateChapterRequest("卷内章", "故事正文", 0));
        volumes.remove(9L, 1L, v);
        assertTrue(chapters.list(9L, 1L).isEmpty());
        assertTrue(volumes.list(9L, 1L).isEmpty());
        assertTrue(trash.listNovels(9L).isEmpty());
        assertEquals(3, trash.listContents(9L, 1L).size());
        assertEquals(0, number("total_word_count", "novel", 1));
        long later = chapter("新章", null);

        trash.restoreContents(9L, 1L, List.of(new Item("chapter", second), new Item("chapter", first), new Item("volume", v)));
        var restored = chapters.detail(9L, 1L, first);
        assertEquals("故事正文", restored.content());
        assertEquals(3, restored.revision());
        assertEquals(Long.toString(v), restored.volumeId());
        assertEquals(List.of(first, second, later).stream().map(String::valueOf).toList(),
                chapters.list(9L, 1L).stream().map(item -> item.id()).toList());
        assertEquals(4, number("total_word_count", "novel", 1));
        assertEquals(1, number("total_volume_count", "novel", 1));
        assertEquals(2, number("total_chapter_count", "novel_volume", v));
        assertTrue(trash.listContents(9L, 1L).isEmpty());
        assertEquals(ChapterErrorCode.REVISION_CONFLICT, assertThrows(BizException.class,
                () -> chapters.update(9L, 1L, first, new UpdateChapterRequest("旧", "旧", 1))).getErrorCode());
    }

    @Test void chapterLayoutSharesRevisionWithPlainTextAndSupportsLegacyClients() {
        long id = chapter("旧章", null);
        assertNull(chapters.detail(9L, 1L, id).layout());
        String body = "甲\r\n乙\n丙";
        ChapterLayout layout = new ChapterLayout(List.of(0),
                List.of(new ChapterLayout.Paragraph(1, ChapterLayout.Indent.MANUAL_OFF, true)));
        var saved = chapters.update(9L, 1L, id, new UpdateChapterRequest("旧章", body, 0, layout));
        assertEquals(layout, saved.layout());
        assertEquals(layout, chapters.list(9L, 1L).get(0).layout());
        assertEquals(body, chapters.detail(9L, 1L, id).content());
        assertEquals(3, saved.wordCount());

        var renamed = chapters.update(9L, 1L, id, new UpdateChapterRequest("新标题", body, 1));
        assertEquals(layout, renamed.layout());
        ChapterLayout invalid = new ChapterLayout(List.of(0, 0), List.of());
        assertEquals(CommonErrorCode.PARAM_INVALID, assertThrows(BizException.class,
                () -> chapters.update(9L, 1L, id, new UpdateChapterRequest("新标题", body, 2, invalid))).getErrorCode());
        assertEquals(2, chapters.detail(9L, 1L, id).revision());
        assertNull(chapters.update(9L, 1L, id, new UpdateChapterRequest("新标题", "新正文", 2)).layout());
        assertNull(chapters.detail(9L, 1L, id).layout());
    }

    @Test void wholeBookRestoreLeavesEveryContentTypeInTheBooksTrash() {
        long v = volume(), child = chapter("卷内章", v), independent = chapter("先删章节", null);
        db.update("INSERT INTO novel_plot_outline (id,novel_id,type,title,status) VALUES (30,1,0,'作品大纲',0)");
        db.update("INSERT INTO novel_plot_character (id,novel_id,name,status) VALUES (40,1,'人物卡',0)");
        db.update("INSERT INTO novel_ai_conversation (id,novel_id,user_id,title,is_deleted) VALUES (50,1,9,'对话',0)");
        trash.remove(9L, 1L, "chapter", independent);
        long independentBatch = number("trash_batch_id", "novel_chapter", independent);
        trash.remove(9L, 1L, "novel", 1L);
        assertEquals(List.of("1"), trash.listNovels(9L).stream().map(TrashItem::id).toList());
        assertTrue(trash.listNovels(10L).isEmpty());
        assertThrows(BizException.class, () -> trash.listContents(9L, 1L));
        assertThrows(BizException.class, () -> trash.restoreContents(9L, 1L, List.of(new Item("chapter", child))));

        trash.restoreNovel(9L, 1L);
        assertTrue(trash.listNovels(9L).isEmpty());
        assertTrue(chapters.list(9L, 1L).isEmpty());
        assertTrue(volumes.list(9L, 1L).isEmpty());
        var contents = trash.listContents(9L, 1L);
        assertEquals(6, contents.size());
        assertEquals(Set.of("chapter", "volume", "outline", "character", "conversation"),
                contents.stream().map(TrashItem::type).collect(Collectors.toSet()));
        assertEquals(independentBatch, number("trash_batch_id", "novel_chapter", independent));

        trash.restoreContents(9L, 1L, List.of(new Item("character", 40L), new Item("conversation", 50L)));
        assertEquals(0, number("status", "novel_plot_character", 40));
        assertEquals(0, number("is_deleted", "novel_ai_conversation", 50));
        assertEquals(4, trash.listContents(9L, 1L).size());
    }

    @Test void volumeAndOutlineChildrenCanRestoreIndependentlyOrWithTheirParent() {
        long v = volume(), first = chapter("先删章", v), second = chapter("随卷删除", v);
        trash.remove(9L, 1L, "chapter", first);
        volumes.remove(9L, 1L, v);
        trash.restoreContents(9L, 1L, List.of(new Item("chapter", first)));
        assertNull(chapters.detail(9L, 1L, first).volumeId());
        trash.restoreContents(9L, 1L, List.of(new Item("volume", v)));
        assertEquals(0, volumes.list(9L, 1L).get(0).chapterCount());
        trash.restoreContents(9L, 1L, List.of(new Item("chapter", second)));
        assertEquals(Long.toString(v), chapters.detail(9L, 1L, second).volumeId());

        db.update("INSERT INTO novel_plot_outline (id,novel_id,parent_id,type,title,status) VALUES "
                + "(30,1,NULL,1,'卷纲',0),(31,1,30,2,'独立还原',0),(32,1,30,2,'一起还原',0)");
        trash.remove(9L, 1L, "outline", 30L);
        assertEquals(3, trash.listContents(9L, 1L).size());
        trash.restoreContents(9L, 1L, List.of(new Item("outline", 31L)));
        assertNull(db.queryForObject("SELECT parent_id FROM novel_plot_outline WHERE id = 31", Long.class));
        trash.restoreContents(9L, 1L, List.of(new Item("outline", 32L), new Item("outline", 30L)));
        assertEquals(30, number("parent_id", "novel_plot_outline", 32));
        assertTrue(trash.listContents(9L, 1L).isEmpty());
    }

    @Test void emptyVolumesAreRecoverable() {
        long v = volume();
        volumes.remove(9L, 1L, v);
        assertEquals(1, number("status", "novel_volume", v));
        assertTrue(trash.listNovels(9L).isEmpty());
        assertEquals("volume", trash.listContents(9L, 1L).get(0).type());
        trash.restoreContents(9L, 1L, List.of(new Item("volume", v)));
        assertEquals(0, volumes.list(9L, 1L).get(0).chapterCount());
    }

    @Test void rejectsCrossBookAndCrossUserRestoresAndValidatesTheWholeSelection() {
        long c = chapter("章", null);
        trash.remove(9L, 1L, "chapter", c);
        Item item = new Item("chapter", c);
        assertThrows(BizException.class, () -> trash.restoreContents(9L, 2L, List.of(item)));
        assertThrows(BizException.class, () -> trash.restoreContents(10L, 1L, List.of(item)));
        assertThrows(BizException.class, () -> trash.restoreContents(10L, 3L, List.of(item)));
        assertThrows(BizException.class, () -> trash.remove(10L, 1L, "novel", 1L));
        assertThrows(BizException.class, () -> trash.restoreContents(9L, 1L, List.of(item, new Item("volume", 999L))));
        assertEquals(1, trash.listContents(9L, 1L).size());
        assertTrue(chapters.list(9L, 1L).isEmpty());
        trash.restoreContents(9L, 1L, List.of(item));
        assertThrows(BizException.class, () -> trash.restoreContents(9L, 1L, List.of(item)));
    }

    @Test void failedDeleteAndRestoreRollBackBatchStateAndCounts() {
        long v = volume(), c = chapter("章", v);
        db.execute("ALTER TABLE novel ADD CONSTRAINT keep_volume CHECK(id <> 1 OR total_volume_count = 1)");
        assertThrows(Exception.class, () -> volumes.remove(9L, 1L, v));
        assertTrue(trash.listContents(9L, 1L).isEmpty());
        assertEquals(0, chapters.detail(9L, 1L, c).revision());
        db.execute("ALTER TABLE novel DROP CONSTRAINT keep_volume");
        volumes.remove(9L, 1L, v);
        db.execute("ALTER TABLE novel ADD CONSTRAINT no_chapters CHECK(total_chapter_count = 0)");
        assertThrows(Exception.class, () -> trash.restoreContents(9L, 1L, List.of(new Item("volume", v), new Item("chapter", c))));
        assertEquals(2, trash.listContents(9L, 1L).size());
        assertEquals(1, number("status", "novel_volume", v));
        assertEquals(1, number("revision", "novel_chapter", c));
        assertTrue(chapters.list(9L, 1L).isEmpty());
    }

    @Test void failedCountUpdateRollsBackVolumeInsertion() {
        volumes.create(9L, 1L, new CreateVolumeRequest("第一卷"));
        db.execute("ALTER TABLE novel ADD CONSTRAINT max_volume CHECK(total_volume_count <= 1)");
        assertThrows(Exception.class, () -> volumes.create(9L, 1L, new CreateVolumeRequest("第二卷")));
        assertEquals(1, number("total_volume_count", "novel", 1));
        assertEquals(1, volumes.list(9L, 1L).size());
    }

    @Test void failedVolumeChapterCountUpdateRollsBackChapterInsertion() {
        long v = volume();
        db.execute("ALTER TABLE novel_volume ADD CONSTRAINT empty_volume CHECK(total_chapter_count = 0)");
        assertThrows(Exception.class, () -> chapter("卷内章", v));
        assertTrue(chapters.list(9L, 1L).isEmpty());
        assertEquals(0, number("total_chapter_count", "novel", 1));
    }
}
