package com.ai.aiwriting.novel;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.ai.aiwriting.novel.chapter.mapper.ChapterMapper;
import com.ai.aiwriting.novel.chapter.mapper.VolumeMapper;
import com.ai.aiwriting.novel.chapter.pojo.dto.CreateVolumeRequest;
import com.ai.aiwriting.novel.chapter.pojo.po.Chapter;
import com.ai.aiwriting.novel.chapter.pojo.po.Volume;
import com.ai.aiwriting.novel.chapter.service.VolumeService;
import com.ai.aiwriting.novel.project.mapper.NovelMapper;
import com.ai.aiwriting.novel.project.pojo.po.Novel;
import com.ai.aiwriting.novel.project.service.NovelCoverStorage;
import com.ai.aiwriting.novel.project.service.NovelService;
import com.ai.aiwriting.user.service.UserService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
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

class VolumeServiceTest {
    private VolumeMapper volumes;
    private ChapterMapper chapters;
    private NovelMapper novels;
    private VolumeService service;
    private com.ai.aiwriting.novel.trash.service.TrashService trash;
    private Novel novel;
    private Volume volume;
    private MybatisConfiguration configuration;

    @BeforeEach void setup() throws Exception {
        configuration = new MybatisConfiguration();
        var assistant = new MapperBuilderAssistant(configuration, "");
        TableInfoHelper.initTableInfo(assistant, Novel.class);
        TableInfoHelper.initTableInfo(assistant, Chapter.class);
        TableInfoHelper.initTableInfo(assistant, Volume.class);
        for (String resource : List.of("mapper/novel/ChapterMapper.xml", "mapper/novel/VolumeMapper.xml")) {
            try (var input = Resources.getResourceAsStream(resource)) {
                new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
            }
        }
        volumes = mock(VolumeMapper.class); chapters = mock(ChapterMapper.class); novels = mock(NovelMapper.class);
        NovelService novelService = new NovelService(novels, mock(UserService.class), mock(NovelCoverStorage.class));
        trash = mock(com.ai.aiwriting.novel.trash.service.TrashService.class);
        service = new VolumeService(novelService, volumes, trash);
        novel = new Novel(); novel.setId(1L); novel.setTotalVolumeCount(1); novel.setTotalChapterCount(2); novel.setTotalWordCount(17L);
        volume = new Volume(); volume.setId(8L); volume.setNovelId(1L); volume.setStatus(ContentStatus.NORMAL); volume.setName("第一卷"); volume.setTotalChapterCount(2);
        when(novels.selectOwnedNovel(anyLong(), anyLong(), anyBoolean())).thenReturn(novel);
    }
    @Test void listsOnlyActiveVolumesInCreationOrder() {
        var query = configuration.getMappedStatement(VolumeMapper.class.getName() + ".selectActiveVolumes")
                .getBoundSql(Map.of("novelId", 1L));
        assertTrue(query.getSql().contains("ORDER BY create_time ASC, id ASC"));
        assertTrue(query.getSql().contains("novel_id = ? AND status = 0"));
        assertEquals("novelId", query.getParameterMappings().get(0).getProperty());
        when(volumes.selectActiveVolumes(1L)).thenReturn(List.of(volume));
        assertEquals("8", service.list(9L, 1L).get(0).id());
        verify(novels).selectOwnedNovel(9L, 1L, false);
        verify(volumes).selectActiveVolumes(1L);
    }
    @Test void createIncrementsNovelVolumeCount() {
        when(volumes.insert(any(Volume.class))).thenAnswer(call -> {
            Volume created = call.getArgument(0); assertEquals(ContentStatus.NORMAL, created.getStatus()); created.setId(9L); return 1;
        });
        when(novels.updateById(any(Novel.class))).thenReturn(1);
        var created = service.create(9L, 1L, new CreateVolumeRequest("  第二卷  "));
        assertEquals("第二卷", created.name()); assertEquals(0, created.chapterCount());
        assertEquals(2, novel.getTotalVolumeCount());
    }
    @Test void delegatesRemovalToTransactionalTrashService() {
        service.remove(9L, 1L, 8L);
        verify(trash).remove(9L, 1L, "volume", 8L);
        verifyNoInteractions(chapters, volumes);
    }
}
