package com.ai.aiwriting.novel.chapter.mapper;

import com.ai.aiwriting.novel.chapter.pojo.po.Chapter;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ChapterMapper extends BaseMapper<Chapter> {
    Chapter selectActiveChapter(@Param("novelId") Long novelId, @Param("chapterId") Long chapterId);

    List<Chapter> selectActiveChapters(@Param("novelId") Long novelId);

    Chapter selectLastChapter(@Param("novelId") Long novelId);

    int updateContentByRevision(@Param("chapter") Chapter chapter, @Param("expectedRevision") Integer expectedRevision);

    int detachChaptersFromVolume(@Param("novelId") Long novelId, @Param("volumeId") Long volumeId);
}
