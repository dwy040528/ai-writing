package com.ai.aiwriting.security.interceptor;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.common.exception.ErrorCode;
import com.ai.aiwriting.common.response.Result;
import com.ai.aiwriting.common.context.CurrentUserContext;
import com.ai.aiwriting.auth.service.JwtTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.AsyncHandlerInterceptor;
import tools.jackson.databind.json.JsonMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 校验 JWT 并设置当前用户身份。
 * 使用 AsyncHandlerInterceptor，在 SSE 请求转入异步处理时及时清理 ThreadLocal，避免身份残留在线程池中。
 */
@Component
@RequiredArgsConstructor
public class JwtAuthInterceptor implements AsyncHandlerInterceptor {
    private final JwtTokenService jwtTokenService;
    private final JsonMapper jsonMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        CurrentUserContext.clear();

        if (org.springframework.web.cors.CorsUtils.isPreFlightRequest(request))
            return true;
        if (request.getDispatcherType() == jakarta.servlet.DispatcherType.ASYNC)
            return true;

        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            writeUnauthorized(response, CommonErrorCode.UNAUTHORIZED);
            return false;
        }

        String token = authorization.substring(7).trim();
        try {
            CurrentUserContext.set(jwtTokenService.verifyAndRead(token));
            return true;
        } catch (BizException exception) {
            writeUnauthorized(response, exception.getErrorCode());
            return false;
        }
    }

    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response,
                                               Object handler) {
        CurrentUserContext.clear();
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception exception) {
        CurrentUserContext.clear();
    }

    private void writeUnauthorized(
            HttpServletResponse response,
            ErrorCode errorCode) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        jsonMapper.writeValue(response.getWriter(), Result.error(errorCode));
    }
}
