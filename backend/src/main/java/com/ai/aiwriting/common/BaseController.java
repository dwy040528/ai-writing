package com.ai.aiwriting.common;

import com.ai.aiwriting.common.context.CurrentUser;
import com.ai.aiwriting.common.context.CurrentUserContext;

/**
 * Controller 基类，提供当前请求用户身份的读取方法。
 */
public class BaseController {

    protected final CurrentUser currentUser() {
        return CurrentUserContext.requireCurrentUser();
    }

    protected final Long currentUserId() {
        return currentUser().userId();
    }
}
