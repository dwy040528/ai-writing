package com.ai.aiwriting.ai.capability;

import com.ai.aiwriting.ai.api.ModelCallContext;
import io.agentscope.core.model.Model;

import java.util.Set;

/**
 * 定义聊天能力。实现提供可选聊天模型，并将选定模型绑定到本轮服务端上下文，
 * 供网关和 AgentScope 发起调用。
 */
public interface ChatCapability {
    int MAX_CHAT_REPLY_LENGTH = 8_000;

    /** 按供应商配置顺序返回可选聊天模型。 */
    Set<String> chatModelNames();

    default boolean supportsChatModel(String modelName) {
        return chatModelNames().contains(modelName);
    }

    /** 绑定本轮的身份和业务场景，供直接调用或 AgentScope 在同一轮内的多次推理使用。 */
    Model bind(String modelName, ModelCallContext context);
}
