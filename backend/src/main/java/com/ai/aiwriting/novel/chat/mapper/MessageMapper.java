package com.ai.aiwriting.novel.chat.mapper;

import com.ai.aiwriting.novel.chat.pojo.po.AiMessage;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;

@Mapper
public interface MessageMapper extends BaseMapper<AiMessage> {
    @Update("UPDATE novel_ai_message SET status = 2 WHERE conversation_id = #{id} AND status = 0 AND create_at < #{before}")
    int recover(@Param("id") Long conversationId, @Param("before") LocalDateTime before);

    @Update("UPDATE novel_ai_message SET content = #{content}, status = #{status} WHERE id = #{id} AND status = 0")
    int finish(@Param("id") Long id, @Param("content") String content, @Param("status") int status);
}
