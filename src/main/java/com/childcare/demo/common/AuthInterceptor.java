package com.childcare.demo.common;

import com.childcare.demo.auth.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Arrays;

@Component
public class AuthInterceptor implements HandlerInterceptor {
    private final AuthService authService;

    public AuthInterceptor(AuthService authService) {
        this.authService = authService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw BizException.unauthorized("请先登录");
        }
        CurrentUser user = authService.resolveToken(authorization.substring(7).trim());
        if (handler instanceof HandlerMethod handlerMethod) {
            RequireRole required = handlerMethod.getMethodAnnotation(RequireRole.class);
            if (required == null) {
                required = handlerMethod.getBeanType().getAnnotation(RequireRole.class);
            }
            if (required != null && Arrays.stream(required.value()).noneMatch(role -> role.equals(user.roleCode()))) {
                throw BizException.forbidden("当前账号无权执行此操作");
            }
        }
        UserContext.set(user);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }
}
