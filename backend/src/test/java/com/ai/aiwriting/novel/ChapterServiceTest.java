package com.ai.aiwriting.novel;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.ai.aiwriting.novel.common.exception.ChapterErrorCode;
import com.ai.aiwriting.novel.chapter.mapper.ChapterMapper;
import com.ai.aiwriting.novel.chapter.mapper.VolumeMapper;
import com.ai.aiwriting.novel.chapter.pojo.dto.CreateChapterRequest;
import com.ai.aiwriting.novel.chapter.pojo.dto.UpdateChapterRequest;
import com.ai.aiwriting.novel.chapter.pojo.po.Chapter;
import com.ai.aiwriting.novel.chapter.pojo.po.Volume;
import com.ai.aiwriting.novel.chapter.service.ChapterService;
import com.ai.aiwriting.novel.chapter.service.VolumeService;
import com.ai.aiwriting.novel.project.mapper.NovelMapper;
import com.ai.aiwriting.novel.project.pojo.po.Novel;
import com.ai.aiwriting.novel.project.service.NovelCoverStorage;
import com.ai.aiwriting.novel.project.service.NovelService;
import com.ai.aiwriting.user.service.UserService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChapterServiceTest {
    ChapterMapper chapters;
    NovelMapper novels;
    VolumeMapper volumes;
    ChapterService service;
    Novel novel;
    Chapter existing;
    MybatisConfiguration configuration;
    @BeforeEach void setup() throws Exception {
        configuration = new MybatisConfiguration();
        var assistant = new MapperBuilderAssistant(configuration, "");
        TableInfoHelper.initTableInfo(assistant, Novel.class);
        TableInfoHelper.initTableInfo(assistant, Chapter.class);
        TableInfoHelper.initTableInfo(assistant, Volume.class);
        for (String resource : List.of("mapper/novel/ChapterMapper.xml", "mapper/novel/NovelMapper.xml")) {
            try (var input = Resources.getResourceAsStream(resource)) {
                new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
            }
        }
        chapters = mock(ChapterMapper.class); novels = mock(NovelMapper.class); volumes = mock(VolumeMapper.class);
        NovelService novelService = new NovelService(novels, mock(UserService.class), mock(NovelCoverStorage.class));
        VolumeService volumeService = new VolumeService(novelService, volumes, mock(com.ai.aiwriting.novel.trash.service.TrashService.class));
        service = new ChapterService(chapters, novelService, volumeService);
        novel = new Novel(); novel.setId(1L); novel.setTotalChapterCount(1); novel.setTotalWordCount(2L); novel.setTotalVolumeCount(0);
        existing = new Chapter(); existing.setId(3L); existing.setNovelId(1L); existing.setTitle("旧章");
        existing.setContent("旧文"); existing.setWordCount(2); existing.setRevision(4); existing.setSortOrder(7L);
        when(novels.selectOwnedNovel(anyLong(), anyLong(), anyBoolean())).thenReturn(novel);
    }
    @Test void listScopesOwnerAndOrdersChapters() {
        var ownerQuery = configuration.getMappedStatement(NovelMapper.class.getName() + ".selectOwnedNovel")
                .getBoundSql(Map.of("userId", 9L, "novelId", 1L, "lock", false));
        assertTrue(ownerQuery.getSql().contains("user_id = ? AND status = 0"));
        assertEquals(List.of("novelId", "userId"), ownerQuery.getParameterMappings().stream().map(p -> p.getProperty()).toList());
        assertFalse(ownerQuery.getSql().contains("FOR UPDATE"));
        var chapterQuery = configuration.getMappedStatement(ChapterMapper.class.getName() + ".selectActiveChapters")
                .getBoundSql(Map.of("novelId", 1L));
        assertTrue(chapterQuery.getSql().contains("novel_id = ? AND status = 0 AND trashed_at IS NULL"));
        assertTrue(chapterQuery.getSql().contains("ORDER BY sort_order ASC, id ASC"));
        assertEquals("novelId", chapterQuery.getParameterMappings().get(0).getProperty());
        when(chapters.selectActiveChapters(1L)).thenReturn(List.of(existing));
        assertEquals("3", service.list(9L, 1L).get(0).id());
        verify(novels).selectOwnedNovel(9L, 1L, false);
    }
    @Test void missingOrForeignNovelIsNotFound() {
        when(novels.selectOwnedNovel(anyLong(), anyLong(), anyBoolean())).thenReturn(null);
        assertEquals(CommonErrorCode.NOT_FOUND, assertThrows(BizException.class, () -> service.list(9L, 1L)).getErrorCode());
        verifyNoInteractions(chapters);
    }
    @Test void createAppendsAndIncrementsCount() {
        when(chapters.selectLastChapter(1L)).thenReturn(existing);
        String lastSql = configuration.getMappedStatement(ChapterMapper.class.getName() + ".selectLastChapter")
                .getBoundSql(Map.of("novelId", 1L)).getSql().replaceAll("\\s+", " ");
        assertTrue(lastSql.contains("WHERE novel_id = ? ORDER BY sort_order DESC, id DESC LIMIT 1"));
        String lockedSql = configuration.getMappedStatement(NovelMapper.class.getName() + ".selectOwnedNovel")
                .getBoundSql(Map.of("userId", 9L, "novelId", 1L, "lock", true)).getSql();
        assertTrue(lockedSql.trim().endsWith("FOR UPDATE"));
        when(chapters.insert(any(Chapter.class))).thenAnswer(call -> {
            Chapter c = call.getArgument(0); assertEquals(8L, c.getSortOrder()); assertEquals(0, c.getRevision());
            assertEquals(ContentStatus.NORMAL, c.getStatus()); c.setId(4L); return 1;
        });
        when(novels.updateById(any(Novel.class))).thenReturn(1);
        var created = service.create(9L, 1L, new CreateChapterRequest("  第一章  ", null));
        assertEquals("4", created.id());
        assertEquals("第一章", created.title());
        assertNull(created.volumeId());
        assertEquals(2, novel.getTotalChapterCount());
        verify(novels).selectOwnedNovel(9L, 1L, true);
        verify(chapters).selectLastChapter(1L);
    }
    @Test void createInVolumeUpdatesBothCounts() {
        Volume volume = new Volume(); volume.setId(8L); volume.setNovelId(1L); volume.setTotalChapterCount(2);
        when(volumes.selectOne(any())).thenAnswer(call -> {
            LambdaQueryWrapper<Volume> query = call.getArgument(0);
            assertTrue(query.getSqlSegment().contains("novel_id ="));
            assertTrue(query.getParamNameValuePairs().containsValue(1L));
            assertTrue(query.getParamNameValuePairs().containsValue(8L));
            assertTrue(query.getParamNameValuePairs().containsValue(ContentStatus.NORMAL));
            return volume;
        });
        when(chapters.selectLastChapter(1L)).thenReturn(null);
        when(chapters.insert(any(Chapter.class))).thenAnswer(call -> { ((Chapter) call.getArgument(0)).setId(5L); return 1; });
        when(volumes.updateById(any(Volume.class))).thenReturn(1);
        when(novels.updateById(any(Novel.class))).thenReturn(1);
        var created = service.create(9L, 1L, new CreateChapterRequest("卷内章", 8L));
        assertEquals("8", created.volumeId());
        assertEquals(3, volume.getTotalChapterCount());
        assertEquals(2, novel.getTotalChapterCount());
    }
    @Test void rejectsForeignOrRemovedVolume() {
        when(volumes.selectOne(any())).thenReturn(null);
        assertEquals(CommonErrorCode.NOT_FOUND, assertThrows(BizException.class, () ->
                service.create(9L, 1L, new CreateChapterRequest("章节", 8L))).getErrorCode());
        verify(chapters, never()).insert(any(Chapter.class));
    }
    @Test void updateCountsUnicodeAndChecksRevision() {
        when(chapters.selectActiveChapter(1L, 3L)).thenReturn(existing);
        var detailQuery = configuration.getMappedStatement(ChapterMapper.class.getName() + ".selectActiveChapter")
                .getBoundSql(Map.of("novelId", 1L, "chapterId", 3L));
        assertTrue(detailQuery.getSql().replaceAll("\\s+", " ")
                .contains("WHERE novel_id = ? AND id = ? AND status = 0 AND trashed_at IS NULL"));
        assertEquals(List.of("novelId", "chapterId"), detailQuery.getParameterMappings().stream().map(p -> p.getProperty()).toList());
        when(chapters.updateContentByRevision(any(Chapter.class), eq(4))).thenAnswer(call -> {
            Chapter changes = call.getArgument(0);
            assertEquals(3L, changes.getId()); assertEquals(1L, changes.getNovelId());
            assertEquals("新章", changes.getTitle()); assertEquals(" 你\n好😀　", changes.getContent());
            assertEquals(3, changes.getWordCount()); assertEquals(5, changes.getRevision()); assertNotNull(changes.getUpdateAt());
            var update = configuration.getMappedStatement(ChapterMapper.class.getName() + ".updateContentByRevision")
                    .getBoundSql(Map.of("chapter", changes, "expectedRevision", 4));
            assertTrue(update.getSql().replaceAll("\\s+", " ")
                    .contains("WHERE id = ? AND novel_id = ? AND revision = ? AND status = 0 AND trashed_at IS NULL"));
            assertEquals(List.of("chapter.title", "chapter.content", "chapter.layout", "chapter.wordCount", "chapter.revision",
                    "chapter.updateAt", "chapter.id", "chapter.novelId", "expectedRevision"),
                    update.getParameterMappings().stream().map(p -> p.getProperty()).toList());
            return 1;
        });
        when(novels.updateById(any(Novel.class))).thenReturn(1);
        var saved = service.update(9L, 1L, 3L, new UpdateChapterRequest("新章", " 你\n好😀　", 4));
        assertEquals(3, saved.wordCount()); assertEquals(5, saved.revision()); assertEquals(3L, novel.getTotalWordCount());
        assertEquals(ChapterErrorCode.REVISION_CONFLICT, assertThrows(BizException.class, () ->
                service.update(9L, 1L, 3L, new UpdateChapterRequest("新章", "文本", 4))).getErrorCode());
        verify(chapters, times(1)).updateContentByRevision(any(Chapter.class), eq(4));
    }
    @Test void atomicUpdateRejectsConcurrentChange() {
        when(chapters.selectActiveChapter(1L, 3L)).thenReturn(existing);
        when(chapters.updateContentByRevision(any(Chapter.class), eq(4))).thenReturn(0);
        assertEquals(ChapterErrorCode.REVISION_CONFLICT, assertThrows(BizException.class, () ->
                service.update(9L, 1L, 3L, new UpdateChapterRequest("章节", "文本", 4))).getErrorCode());
        verify(novels, never()).updateById(any(Novel.class));
    }
}
