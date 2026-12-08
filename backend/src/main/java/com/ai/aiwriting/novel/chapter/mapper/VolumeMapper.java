package com.ai.aiwriting.novel.chapter.mapper;

import com.ai.aiwriting.novel.chapter.pojo.po.Volume;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface VolumeMapper extends BaseMapper<Volume> {
    List<Volume> selectActiveVolumes(@Param("novelId") Long novelId);
}
