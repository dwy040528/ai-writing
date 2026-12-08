package com.ai.aiwriting.novel.plot.mapper;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.novel.plot.pojo.po.PlotOutlineIndexTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface PlotOutlineIndexTaskMapper {
    void schedule(@Param("outlineId") long outlineId, @Param("novelId") long novelId,
                  @Param("userId") long userId, @Param("version") int version,
                  @Param("availableAt") LocalDateTime availableAt, @Param("embedding") AiModelOption embedding);

    void cancel(@Param("outlineId") long outlineId);

    PlotOutlineIndexTask findDue(@Param("now") LocalDateTime now);

    @Select("""
            SELECT EXISTS (SELECT 1 FROM novel_plot_outline_index_task task
                JOIN novel_plot_outline outline ON outline.id = task.outline_id
                WHERE task.user_id = #{userId} AND task.novel_id = #{novelId}
                  AND task.embedding_provider = #{embedding.provider} AND task.embedding_model = #{embedding.modelName}
                  AND outline.novel_id = task.novel_id AND outline.status = 0
                  AND outline.version = task.outline_version)
            """)
    boolean hasPending(@Param("userId") Long userId, @Param("novelId") Long novelId,
                       @Param("embedding") AiModelOption embedding);

    int claim(@Param("task") PlotOutlineIndexTask task, @Param("token") String token,
              @Param("now") LocalDateTime now, @Param("leaseUntil") LocalDateTime leaseUntil);

    void complete(@Param("task") PlotOutlineIndexTask task, @Param("token") String token);

    int retry(@Param("task") PlotOutlineIndexTask task, @Param("token") String token,
              @Param("availableAt") LocalDateTime availableAt);
}
