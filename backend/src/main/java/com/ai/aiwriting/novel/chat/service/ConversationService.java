package com.ai.aiwriting.novel.chat.service;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.chat.mapper.ConversationMapper;
import com.ai.aiwriting.novel.chat.mapper.MessageMapper;
import com.ai.aiwriting.novel.chat.pojo.po.AiConversation;
import com.ai.aiwriting.novel.chat.pojo.po.AiMessage;
import com.ai.aiwriting.novel.chat.pojo.vo.ConversationDetail;
import com.ai.aiwriting.novel.chat.pojo.vo.ConversationView;
import com.ai.aiwriting.novel.project.service.NovelService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理当前小说的会话列表、创建和历史详情，负责检查小说与会话归属。
 * 读取会话详情或开始新一轮对话时，在会话锁内将超时未结束的回复标记为失败。
 */
@Service
public class ConversationService {
    private final ConversationMapper conversations;
    private final MessageMapper messageMapper;
    private final NovelService novels;
    private final TransactionTemplate transactions;

    public ConversationService(ConversationMapper conversations, MessageMapper messageMapper,
                               NovelService novels, PlatformTransactionManager transactionManager) {
        this.conversations = conversations;
        this.messageMapper = messageMapper;
        this.novels = novels;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public List<ConversationView> list(Long userId, Long novelId) {
        novels.ownedNovel(userId, novelId, false);
        return conversations.history(userId, novelId).stream().map(ConversationView::from).toList();
    }

    public ConversationView create(Long userId, Long novelId) {
        return transactions.execute(status -> {
            novels.ownedNovel(userId, novelId, true);
            AiConversation conversation = new AiConversation();
            conversation.setUserId(userId);
            conversation.setNovelId(novelId);
            conversation.setTitle("新对话");
            conversation.setCreateAt(LocalDateTime.now());
            conversation.setDeleted(false);
            conversations.insert(conversation);
            return ConversationView.from(conversation);
        });
    }

    // 调用方在事务中获取会话锁，并在同一事务中恢复超时消息。
    AiConversation lockAndRecover(Long userId, Long novelId, Long id, boolean lockNovel) {
        novels.ownedNovel(userId, novelId, lockNovel);
        AiConversation conversation = conversations.owned(userId, novelId, id, true);
        if (conversation == null) throw new BizException(CommonErrorCode.NOT_FOUND);
        // 模型调用最长三分钟，超过 200 秒仍在生成的记录视为异常中断。
        messageMapper.recover(id, LocalDateTime.now().minusSeconds(200));
        return conversation;
    }

    /**
     * 获取历史消息
     * */
    List<AiMessage> history(Long id) {
        return messageMapper.selectList(new LambdaQueryWrapper<AiMessage>()
                .eq(AiMessage::getConversationId, id).orderByAsc(AiMessage::getId));
    }

    public ConversationDetail detail(Long userId, Long novelId, Long id) {
        return transactions.execute(status -> {
            AiConversation conversation = lockAndRecover(userId, novelId, id, false);
            return new ConversationDetail(ConversationView.from(conversation),
                    history(id).stream().map(ConversationDetail.MessageView::from).toList());
        });
    }
}
