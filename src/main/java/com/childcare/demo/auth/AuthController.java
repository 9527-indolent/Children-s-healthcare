package com.childcare.demo.auth;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.CurrentUser;
import com.childcare.demo.common.UserContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    public static class LoginRequest {
        public String username;
        public String password;
    }

    public static class RegisterRequest {
        public String username;
        public String password;
        public String confirmPassword;
        public String realName;
    }

    @PostMapping("/login")
    public ApiResult<Map<String, Object>> login(@RequestBody LoginRequest request) {
        return ApiResult.ok(authService.login(request.username, request.password));
    }

    @PostMapping("/register")
    public ApiResult<Map<String, Object>> register(@RequestBody RegisterRequest request) {
        return ApiResult.ok(authService.register(request.username, request.password,
                request.confirmPassword, request.realName));
    }

    @GetMapping("/demo-accounts")
    public ApiResult<List<Map<String, Object>>> demoAccounts() {
        return ApiResult.ok(authService.demoAccounts());
    }

    @GetMapping("/me")
    public ApiResult<Map<String, Object>> me() {
        return ApiResult.ok(authService.me(UserContext.require()));
    }

    @PostMapping("/logout")
    public ApiResult<Void> logout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        authService.logout(authorization);
        return ApiResult.ok(null);
    }
}
