package com.ai.aiwriting.common.context;

/**
 * 保存或获取当前请求的用户身份信息
 * */
public record CurrentUser(
        Long userId,
        String username,
        String role) {}
