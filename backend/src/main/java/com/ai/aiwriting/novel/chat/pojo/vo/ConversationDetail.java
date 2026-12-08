package com.ai.aiwriting.novel.chat.pojo.vo;

import com.ai.aiwriting.novel.chat.pojo.po.AiMessage;
import java.util.List;

public record ConversationDetail(ConversationView conversation, List<MessageView> messages) {
    public record MessageView(String id, String role, String content, String parentMessageId, String status) {
        public static MessageView from(AiMessage message) {
            return new MessageView(message.getId().toString(), message.getRole().getDescription(), message.getContent(),
                    message.getParentMessageId() == null ? null : message.getParentMessageId().toString(),
                    message.getStatus().name().toLowerCase(java.util.Locale.ROOT));
        }
    }
}
