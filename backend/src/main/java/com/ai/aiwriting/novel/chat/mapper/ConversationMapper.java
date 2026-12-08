package com.ai.aiwriting.novel.chat.mapper;

import com.ai.aiwriting.novel.chat.pojo.po.AiConversation;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ConversationMapper extends BaseMapper<AiConversation> {
    AiConversation owned(@Param("userId") Long userId,
                         @Param("novelId") Long novelId,
                         @Param("id") Long id,
                         @Param("lock") boolean lock);

    Long lockForFinish(@Param("id") Long id);

    void updateReplyTime(@Param("id") Long id, @Param("now") LocalDateTime now);

    List<AiConversation> history(@Param("userId") Long userId,
                                 @Param("novelId") Long novelId);
}
