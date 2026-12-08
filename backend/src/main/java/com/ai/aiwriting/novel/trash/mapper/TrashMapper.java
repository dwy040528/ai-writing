package com.ai.aiwriting.novel.trash.mapper;

import com.ai.aiwriting.novel.project.pojo.po.Novel;
import com.ai.aiwriting.novel.trash.pojo.dto.RestoreRequest.Item;
import com.ai.aiwriting.novel.trash.pojo.po.TrashBatch;
import com.ai.aiwriting.novel.trash.pojo.vo.TrashResource;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface TrashMapper extends BaseMapper<TrashBatch> {
    Novel lockNovel(@Param("userId") Long userId, @Param("novelId") Long novelId);
    List<TrashResource> listNovels(@Param("userId") Long userId);
    List<TrashResource> listContents(@Param("userId") Long userId, @Param("novelId") Long novelId,
                                     @Param("items") List<Item> items);
    int trashNovel(@Param("id") Long id, @Param("batchId") Long batchId);
    int trashVolumes(@Param("novelId") Long novelId, @Param("volumeId") Long volumeId, @Param("batchId") Long batchId);
    int trashChapters(@Param("novelId") Long novelId, @Param("volumeId") Long volumeId, @Param("chapterId") Long chapterId,
                      @Param("batchId") Long batchId, @Param("now") LocalDateTime now);
    int trashOutlines(@Param("novelId") Long novelId, @Param("outlineId") Long outlineId,
                      @Param("parentId") Long parentId, @Param("batchId") Long batchId);
    void pauseOutlineTasks(@Param("novelId") Long novelId, @Param("batchId") Long batchId,
                           @Param("now") LocalDateTime now);
    int trashCharacters(@Param("novelId") Long novelId, @Param("characterId") Long characterId,
                        @Param("batchId") Long batchId, @Param("now") LocalDateTime now);
    int trashConversations(@Param("userId") Long userId, @Param("novelId") Long novelId,
                           @Param("conversationId") Long conversationId, @Param("batchId") Long batchId);
    int restoreNovel(@Param("id") Long id);
    int restoreVolume(@Param("novelId") Long novelId, @Param("id") Long id);
    int restoreChapter(@Param("novelId") Long novelId, @Param("id") Long id, @Param("volumeId") Long volumeId);
    int restoreOutline(@Param("novelId") Long novelId, @Param("id") Long id, @Param("parentId") Long parentId);
    int restoreCharacter(@Param("novelId") Long novelId, @Param("id") Long id, @Param("now") LocalDateTime now);
    int restoreConversation(@Param("userId") Long userId, @Param("novelId") Long novelId, @Param("id") Long id);
    Long activeVolume(@Param("novelId") Long novelId, @Param("id") Long id);
    Long activeOutlineParent(@Param("novelId") Long novelId, @Param("id") Long id);
    void recountNovel(@Param("id") Long id);
    void recountVolumes(@Param("id") Long novelId);
    int purgeCharacters(@Param("novelId") Long novelId, @Param("ids") List<Long> ids);
    void purgeCharacterBatches(@Param("userId") Long userId, @Param("ids") List<Long> ids);
    void purgeNovelBatches(@Param("userId") Long userId, @Param("novelId") Long novelId);
    void purgeNovelMessages(@Param("novelId") Long novelId);
    void purgeNovelConversations(@Param("novelId") Long novelId);
    void purgeNovelChapters(@Param("novelId") Long novelId);
    void purgeNovelVolumes(@Param("novelId") Long novelId);
    void purgeNovelOutlineTasks(@Param("novelId") Long novelId);
    void purgeNovelOutlines(@Param("novelId") Long novelId);
    void purgeNovelCharacters(@Param("novelId") Long novelId);
    int purgeNovel(@Param("userId") Long userId, @Param("novelId") Long novelId);
}
