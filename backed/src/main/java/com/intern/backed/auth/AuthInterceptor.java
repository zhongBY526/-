package com.intern.backed.auth;

import com.intern.backed.common.ForbiddenException;
import com.intern.backed.common.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
@Component
public class AuthInterceptor implements HandlerInterceptor {
    private static final String BEARER_PREFIX = "Bearer ";
    private final TokenStore tokenStore;
    public AuthInterceptor(TokenStore tokenStore) {
        this.tokenStore = tokenStore;
    }
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // CORS 预检请求直接放行
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String token = extractToken(request);
        User user = tokenStore.resolve(token);
        if (user == null) {
            throw new UnauthorizedException("未登录或登录已过期");
        }
        if (handler instanceof HandlerMethod method
                && method.hasMethodAnnotation(AdminOnly.class)
                && !user.isAdmin()) {
            throw new ForbiddenException("该操作仅管理员可执行");
        }
        UserContext.set(user);
        return true;
    }
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        UserContext.clear();
    }
    public static String extractToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            return header.substring(BEARER_PREFIX.length()).trim();
        }
        return null;
    }
}