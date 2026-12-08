package com.ai.aiwriting.novel.chat.pojo.vo;

import com.ai.aiwriting.novel.chat.pojo.po.AiConversation;
import java.time.LocalDateTime;

public record ConversationView(String id, String title, LocalDateTime lastMessageAt) {
    public static ConversationView from(AiConversation conversation) {
        return new ConversationView(conversation.getId().toString(),
                conversation.getTitle(), conversation.getLastMessageAt());
    }
}
