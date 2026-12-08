package com.ai.aiwriting.ai.api;

/**
 * 由服务端为本轮调用确定的上下文。
 *
 * @param userId 经过认证的用户标识
 * @param feature 用于供应商调用隔离的业务场景
 * @param toolCalling 本轮是否采用工具对话策略，后续禁用工具生成正文时仍沿用该值
 */
public record ModelCallContext(
        String userId,
        AiFeature feature,
        boolean toolCalling
) {
    public ModelCallContext(String userId, AiFeature feature) {
        this(userId, feature, false);
    }
}
