package com.ai.aiwriting.novel.plot.mapper;

import com.ai.aiwriting.novel.plot.pojo.po.NovelCharacter;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface CharacterMapper extends BaseMapper<NovelCharacter> {
    List<NovelCharacter> selectSummaries(@Param("novelId") Long novelId, @Param("name") String name,
                                         @Param("roleType") Integer roleType);
    NovelCharacter selectActive(@Param("novelId") Long novelId, @Param("id") Long id);
    // 计入回收站中的人物，避免新人物占用它们恢复前的尾部位置。
    Long selectLastSortOrder(@Param("novelId") Long novelId);
    List<SortPosition> selectActivePositions(@Param("novelId") Long novelId);
    int updateByRevision(@Param("card") NovelCharacter character, @Param("expectedRevision") int expectedRevision,
                         @Param("writeExtra") boolean writeExtra);
    int updateSortOrder(@Param("novelId") Long novelId, @Param("positions") List<SortPosition> positions,
                        @Param("now") LocalDateTime now);

    record SortPosition(Long id, Long sortOrder) {}
}
