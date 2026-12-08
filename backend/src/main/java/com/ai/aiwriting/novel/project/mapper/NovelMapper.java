package com.ai.aiwriting.novel.project.mapper;

import com.ai.aiwriting.novel.project.pojo.po.Novel;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface NovelMapper extends BaseMapper<Novel> {
    Novel selectOwnedNovel(@Param("userId") Long userId,
                        @Param("novelId") Long novelId,
                        @Param("lock") boolean lock);

    List<Novel> selectActiveNovels(@Param("userId") Long userId);
}
