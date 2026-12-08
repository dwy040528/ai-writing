package com.ai.aiwriting.common.context;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;

/**
 * 当前请求用户身份上下文。请求结束时必须调用 clear，避免 servlet 线程复用导致身份串请求。
 */
public final class CurrentUserContext {
    private static final ThreadLocal<CurrentUser> CURRENT_USER = new ThreadLocal<>();

    private CurrentUserContext() {
    }

    public static void set(CurrentUser currentUser) {
        CURRENT_USER.set(currentUser);
    }

    public static CurrentUser get() {
        return CURRENT_USER.get();
    }

    public static CurrentUser requireCurrentUser() {
        CurrentUser currentUser = CURRENT_USER.get();
        if (currentUser == null) {
            throw new BizException(CommonErrorCode.UNAUTHORIZED);
        }
        return currentUser;
    }

    public static void clear() {
        CURRENT_USER.remove();
    }
}
