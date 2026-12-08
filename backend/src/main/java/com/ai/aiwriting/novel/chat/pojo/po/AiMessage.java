package com.ai.aiwriting.novel.chat.pojo.po;

import com.ai.aiwriting.novel.chat.pojo.enums.MessageRole;
import com.ai.aiwriting.novel.chat.pojo.enums.MessageStatus;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 会话内的消息
 * */
@Getter
@Setter
@NoArgsConstructor
@TableName(value = "novel_ai_message", autoResultMap = true)
public class AiMessage {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long conversationId;
    private MessageRole role;
    private String content;
    private Long parentMessageId;
    private MessageStatus status;
    /**
     * 用户指定上下文
     * 业务需求：ai根据用户意图寻找相关文件，或用户指定文件
     * */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Map<String, Object> contextRequest;
    private String modelName;
    private LocalDateTime createAt;

    public AiMessage(Long conversationId, MessageRole role, String content, MessageStatus status,Long parent, String modelName) {
        this.conversationId = conversationId;
        this.role = role;
        this.content = content;
        this.status = status;
        this.modelName = modelName;
        this.parentMessageId = parent;
        createAt = LocalDateTime.now();
    }
}
