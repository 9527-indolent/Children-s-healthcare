package com.childcare.demo.admin;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.RequireRole;
import com.childcare.demo.common.UserContext;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequireRole({"DEPT_ADMIN", "SYS_ADMIN"})
public class AdminController {
    private final AdminService adminService;
    private final AccountService accountService;

    public AdminController(AdminService adminService, AccountService accountService) {
        this.adminService = adminService;
        this.accountService = accountService;
    }

    public static class RuleRequest {
        public String drugCode;
        public String ruleNo;
        public Integer ageMin;
        public Integer ageMax;
        public String route;
        public String doseBasis;
        public BigDecimal doseMax;
        public BigDecimal doseMin;
        public String version;
        public String note;
    }

    public static class UserCreateRequest {
        public String username;
        public String realName;
        public String roleCode;
        public Long deptId;
        public String password;
    }

    public static class UserUpdateRequest {
        public String realName;
        public String roleCode;
        public Long deptId;
    }

    public static class PasswordRequest {
        public String password;
    }

    public static class ReviewRequest {
        public Boolean approved;
        public String note;
    }

    @GetMapping("/dashboard")
    public ApiResult<Map<String, Object>> dashboard() {
        return ApiResult.ok(adminService.dashboard(UserContext.require()));
    }

    @GetMapping("/rules")
    public ApiResult<List<Map<String, Object>>> rules(
            @RequestParam(name = "keyword", required = false) String keyword) {
        return ApiResult.ok(adminService.rules(keyword));
    }

    @GetMapping("/drugs")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<List<Map<String, Object>>> drugs() {
        return ApiResult.ok(adminService.drugOptions());
    }

    @PostMapping("/rules")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<Map<String, Object>> createRule(@RequestBody RuleRequest request) {
        return ApiResult.ok(adminService.createRule(request.drugCode, request.ruleNo, request.ageMin,
                request.ageMax, request.route, request.doseBasis, request.doseMax, request.doseMin,
                request.version, request.note, UserContext.require()));
    }

    @PutMapping("/rules/{id}")
    public ApiResult<Map<String, Object>> updateRule(@PathVariable Long id, @RequestBody RuleRequest request) {
        return ApiResult.ok(adminService.updateRule(id, request.ageMin, request.ageMax, request.doseMax,
                request.doseMin, request.version, request.note, UserContext.require()));
    }

    @DeleteMapping("/rules/{id}")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<Map<String, Object>> deleteRule(@PathVariable Long id) {
        return ApiResult.ok(adminService.deleteRule(id, UserContext.require()));
    }

    @PostMapping("/rules/{id}/review")
    @RequireRole({"DEPT_ADMIN"})
    public ApiResult<Map<String, Object>> reviewRule(@PathVariable Long id, @RequestBody ReviewRequest request) {
        if (request.approved == null) {
            throw new com.childcare.demo.common.BizException(400, "请选择审核结果");
        }
        return ApiResult.ok(adminService.reviewRule(id, request.approved, request.note, UserContext.require()));
    }

    @GetMapping("/audit-logs")
    public ApiResult<List<Map<String, Object>>> auditLogs(
            @RequestParam(name = "type", required = false) String type,
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "limit", defaultValue = "200") int limit) {
        return ApiResult.ok(adminService.auditLogs(type, keyword, limit, UserContext.require()));
    }

    @GetMapping("/users")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<List<Map<String, Object>>> users() {
        return ApiResult.ok(adminService.users());
    }

    @GetMapping("/departments")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<List<Map<String, Object>>> departments() {
        return ApiResult.ok(accountService.departments());
    }

    @PostMapping("/users")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<Map<String, Object>> createUser(@RequestBody UserCreateRequest request) {
        return ApiResult.ok(accountService.create(request.username, request.realName, request.roleCode,
                request.deptId, request.password, UserContext.require()));
    }

    @PutMapping("/users/{id}")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<Map<String, Object>> updateUser(@PathVariable Long id, @RequestBody UserUpdateRequest request) {
        return ApiResult.ok(accountService.update(id, request.realName, request.roleCode, request.deptId,
                UserContext.require()));
    }

    @PostMapping("/users/{id}/reset-password")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<Map<String, Object>> resetPassword(@PathVariable Long id, @RequestBody PasswordRequest request) {
        return ApiResult.ok(accountService.resetPassword(id, request.password, UserContext.require()));
    }

    @PostMapping("/users/{id}/unlock")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<Map<String, Object>> unlock(@PathVariable Long id) {
        return ApiResult.ok(accountService.unlock(id, UserContext.require()));
    }

    @PostMapping("/users/{id}/activate")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<Map<String, Object>> activate(@PathVariable Long id) {
        return ApiResult.ok(accountService.activate(id, UserContext.require()));
    }

    @PostMapping("/users/{id}/deactivate")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<Map<String, Object>> deactivateUser(@PathVariable Long id) {
        return ApiResult.ok(adminService.deactivateUser(id, UserContext.require()));
    }

    @GetMapping("/role-permissions")
    @RequireRole({"SYS_ADMIN"})
    public ApiResult<List<Map<String, Object>>> rolePermissions() {
        return ApiResult.ok(adminService.rolePermissions());
    }
}
