package com.ai.aiwriting.novel;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.ai.aiwriting.novel.project.mapper.NovelMapper;
import com.ai.aiwriting.novel.project.pojo.dto.CreateNovelRequest;
import com.ai.aiwriting.novel.project.pojo.dto.UpdateNovelRequest;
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
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NovelProjectTest {
    @TempDir Path directory;
    private NovelMapper mapper;
    private UserService users;
    private NovelCoverStorage storage;
    private NovelService service;
    private MybatisConfiguration configuration;
    private final CreateNovelRequest metadata = new CreateNovelRequest(" 星海来信 ", " 科幻 ", "简介");

    @BeforeEach
    void setup() throws Exception {
        configuration = new MybatisConfiguration();
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), Novel.class);
        String resource = "mapper/novel/NovelMapper.xml";
        try (var input = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        mapper = mock(NovelMapper.class);
        users = mock(UserService.class);
        storage = new NovelCoverStorage(directory.toString());
        service = new NovelService(mapper, users, storage);
    }

    private MockMultipartFile image(int width, int height) throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return new MockMultipartFile("cover", "cover.png", "image/png", bytes.toByteArray());
    }

    @Test
    void createsServerOwnedFieldsWithOptionalCover() throws Exception {
        when(mapper.insert(any(Novel.class))).thenAnswer(invocation -> {
            Novel novel = invocation.getArgument(0);
            assertEquals(12L, novel.getUserId());
            assertEquals(ContentStatus.NORMAL, novel.getStatus());
            assertEquals(0L, novel.getTotalWordCount());
            assertEquals(0, novel.getTotalChapterCount());
            assertEquals(0, novel.getTotalVolumeCount());
            assertNotNull(novel.getCreateTime());
            novel.setId(9007199254740993L);
            return 1;
        });
        var plain = service.create(12L, metadata, null);
        assertEquals("9007199254740993", plain.id());
        assertEquals("星海来信", plain.name());
        assertNull(plain.coverUrl());
        var withCover = service.create(12L, metadata, image(2, 3));
        assertTrue(withCover.coverUrl().startsWith("/api/novel/novel-covers/"));
        String filename = withCover.coverUrl().substring(withCover.coverUrl().lastIndexOf('/') + 1);
        when(mapper.selectCount(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<Novel> query = invocation.getArgument(0);
            assertTrue(query.getSqlSegment().contains("cover_url ="));
            assertTrue(query.getSqlSegment().contains("user_id ="));
            assertTrue(query.getSqlSegment().contains("status ="));
            assertTrue(query.getParamNameValuePairs().containsValue(withCover.coverUrl()));
            assertTrue(query.getParamNameValuePairs().containsValue(12L));
            assertTrue(query.getParamNameValuePairs().containsValue(ContentStatus.NORMAL));
            return 1L;
        });
        assertTrue(Files.isRegularFile(service.cover(12L, filename)));
    }

    @Test
    void scopesQueriesToOwnerAndNormalStatus() throws Exception {
        var listQuery = configuration.getMappedStatement(NovelMapper.class.getName() + ".selectActiveNovels")
                .getBoundSql(Map.of("userId", 12L));
        assertTrue(listQuery.getSql().contains("user_id = ? AND status = 0"));
        assertTrue(listQuery.getSql().contains("ORDER BY create_time DESC, id DESC"));
        assertEquals(List.of("userId"), listQuery.getParameterMappings().stream().map(p -> p.getProperty()).toList());
        when(mapper.selectActiveNovels(12L)).thenReturn(List.of());
        assertTrue(service.list(12L).isEmpty());
        verify(mapper).selectActiveNovels(12L);
        var ownerQuery = configuration.getMappedStatement(NovelMapper.class.getName() + ".selectOwnedNovel")
                .getBoundSql(Map.of("userId", 12L, "novelId", 99L, "lock", false));
        assertTrue(ownerQuery.getSql().contains("user_id = ? AND status = 0"));
        assertFalse(ownerQuery.getSql().contains("FOR UPDATE"));
        assertEquals(List.of("novelId", "userId"), ownerQuery.getParameterMappings().stream().map(p -> p.getProperty()).toList());
        assertEquals(CommonErrorCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.detail(12L, 99L)).getErrorCode());
        verify(mapper).selectOwnedNovel(12L, 99L, false);
        String url = storage.save(image(1, 1));
        String filename = url.substring(url.lastIndexOf('/') + 1);
        when(mapper.selectCount(any())).thenReturn(0L);
        assertThrows(BizException.class, () -> service.cover(13L, filename));
        assertThrows(BizException.class, () -> storage.path("../secret.png"));
    }

    @Test
    void rejectsUnavailableUserBeforeNovelLookup() {
        doThrow(new BizException(CommonErrorCode.FORBIDDEN)).when(users).getProfile(12L);
        assertEquals(CommonErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> service.detail(12L, 99L)).getErrorCode());
        assertEquals(CommonErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> service.ownedNovel(12L, 99L, true)).getErrorCode());
        verifyNoInteractions(mapper);
    }

    @Test
    void rejectsFakeOversizedAndOverDimensionImages() throws Exception {
        assertThrows(BizException.class, () -> storage.save(new MockMultipartFile("cover", "fake.png", "image/png", new byte[]{1, 2})));
        assertThrows(BizException.class, () -> storage.save(new MockMultipartFile("cover", new byte[5 * 1024 * 1024 + 1])));
        var wide = image(4097, 1);
        assertThrows(BizException.class, () -> storage.save(wide));
    }

    @Test
    void cleansFilesOnInsertFailureAndTransactionRollback() throws Exception {
        when(mapper.insert(any(Novel.class))).thenThrow(new IllegalStateException("database failure"));
        var cover = image(1, 1);
        assertThrows(IllegalStateException.class, () -> service.create(12L, metadata, cover));
        try (var files = Files.list(directory)) { assertEquals(0, files.count()); }
        reset(mapper);
        when(mapper.insert(any(Novel.class))).thenAnswer(invocation -> {
            ((Novel) invocation.getArgument(0)).setId(1L);
            return 1;
        });
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.create(12L, metadata, cover);
            for (var callback : TransactionSynchronizationManager.getSynchronizations())
                callback.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            try (var files = Files.list(directory)) { assertEquals(0, files.count()); }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void updateRetainsOrRemovesCoverAndCleansReplacementAfterCommit() throws Exception {
        String original = storage.save(image(1, 1));
        Novel novel = new Novel(); novel.setId(1L); novel.setCoverUrl(original);
        when(mapper.selectOwnedNovel(12L, 1L, true)).thenReturn(novel);
        when(mapper.update(isNull(), any())).thenReturn(1);
        var keep = service.update(12L, 1L, new UpdateNovelRequest(" 改名 ", " 科幻 ", " 简介 ", false), null);
        assertEquals("改名", keep.name()); assertEquals(original, keep.coverUrl());
        assertThrows(BizException.class, () -> service.update(12L, 1L,
                new UpdateNovelRequest("书", "类型", null, true), image(1, 1)));
        TransactionSynchronizationManager.initSynchronization();
        try {
            var replaced = service.update(12L, 1L, new UpdateNovelRequest("书", "类型", null, false), image(2, 2));
            assertTrue(Files.exists(storage.path(original.substring(original.lastIndexOf('/') + 1))));
            for (var callback : TransactionSynchronizationManager.getSynchronizations())
                callback.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
            assertFalse(Files.exists(storage.path(original.substring(original.lastIndexOf('/') + 1))));
            assertTrue(Files.exists(storage.path(replaced.coverUrl().substring(replaced.coverUrl().lastIndexOf('/') + 1))));
        } finally { TransactionSynchronizationManager.clearSynchronization(); }
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertNull(service.update(12L, 1L, new UpdateNovelRequest("书", "类型", null, true), null).coverUrl());
            for (var callback : TransactionSynchronizationManager.getSynchronizations())
                callback.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
            try (var files = Files.list(directory)) { assertEquals(0, files.count()); }
        } finally { TransactionSynchronizationManager.clearSynchronization(); }
    }

    @Test
    void failedMetadataUpdateAndRollbackKeepOriginalFile() throws Exception {
        String original = storage.save(image(1, 1));
        Novel novel = new Novel(); novel.setId(1L); novel.setCoverUrl(original);
        when(mapper.selectOwnedNovel(12L, 1L, true)).thenReturn(novel);
        when(mapper.update(isNull(), any())).thenThrow(new IllegalStateException("database failure"));
        assertThrows(IllegalStateException.class, () -> service.update(12L, 1L,
                new UpdateNovelRequest("书", "类型", null, false), image(2, 2)));
        try (var files = Files.list(directory)) { assertEquals(1, files.count()); }
        novel.setCoverUrl(original);
        doReturn(1).when(mapper).update(isNull(), any());
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.update(12L, 1L, new UpdateNovelRequest("书", "类型", null, false), image(2, 2));
            for (var callback : TransactionSynchronizationManager.getSynchronizations())
                callback.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            try (var files = Files.list(directory)) { assertEquals(1, files.count()); }
            assertTrue(Files.exists(storage.path(original.substring(original.lastIndexOf('/') + 1))));
        } finally { TransactionSynchronizationManager.clearSynchronization(); }
    }
}
