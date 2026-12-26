package com.childcare.demo.auth;

import com.childcare.demo.common.AuditService;
import com.childcare.demo.common.BizException;
import com.childcare.demo.common.CurrentUser;
import com.childcare.demo.common.PasswordService;
import com.childcare.demo.common.UserContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthService {
    private final JdbcTemplate jdbc;
    private final PasswordService passwordService;
    private final AuditService auditService;

    public AuthService(JdbcTemplate jdbc, PasswordService passwordService, AuditService auditService) {
        this.jdbc = jdbc;
        this.passwordService = passwordService;
        this.auditService = auditService;
    }

    public static String roleName(String roleCode) {
        if (roleCode == null) {
            return "未知";
        }
        return switch (roleCode) {
            case "PARENT" -> "家长";
            case "NURSE" -> "护士";
            case "DOCTOR" -> "儿科医生";
            case "DEPT_ADMIN" -> "科室管理员";
            case "SYS_ADMIN" -> "系统管理员";
            default -> roleCode;
        };
    }

    @Transactional
    public Map<String, Object> register(String username, String password, String confirmPassword, String realName) {
        String account = username == null ? "" : username.trim();
        String name = realName == null ? "" : realName.trim();
        if (account.isEmpty() || name.isEmpty() || password == null || password.isEmpty()) {
            throw BizException.badRequest("请填写账号、姓名和密码");
        }
        if (!account.matches("^[A-Za-z0-9_]{4,20}$")) {
            throw BizException.badRequest("账号需为 4–20 位字母、数字或下划线");
        }
        if (name.length() < 2 || name.length() > 20) {
            throw BizException.badRequest("姓名长度需为 2–20 个字符");
        }
        if (password.length() < 6 || password.length() > 32) {
            throw BizException.badRequest("密码长度需为 6–32 位");
        }
        if (!password.equals(confirmPassword)) {
            throw BizException.badRequest("两次输入的密码不一致");
        }
        Long exists = jdbc.queryForObject("SELECT COUNT(*) FROM user_account WHERE username=?", Long.class, account);
        if (exists != null && exists > 0) {
            throw BizException.conflict("该账号已被注册，请更换账号名称");
        }
        try {
            jdbc.update("INSERT INTO user_account(username,password_hash,real_name,role_code,dept_id,status) "
                            + "VALUES (?,?,?,'PARENT',1,1)",
                    account, passwordService.hash(password), name);
        } catch (DuplicateKeyException e) {
            throw BizException.conflict("该账号已被注册，请更换账号名称");
        }
        Long userId = jdbc.queryForObject("SELECT id FROM user_account WHERE username=?", Long.class, account);
        auditService.log(userId, name, "PARENT", "REGISTER", account, "SUCCESS", "家长自助注册账号");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", userId);
        result.put("username", account);
        result.put("realName", name);
        result.put("roleCode", "PARENT");
        result.put("roleName", roleName("PARENT"));
        result.put("message", "注册成功，请使用新账号登录");
        return result;
    }

    @Transactional(noRollbackFor = BizException.class)
    public Map<String, Object> login(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw BizException.badRequest("请输入账号和密码");
        }
        List<Map<String, Object>> users = jdbc.queryForList(
                "SELECT u.id, u.username, u.password_hash, u.real_name, u.role_code, u.dept_id, d.name AS dept_name, "
                        + "u.status, u.failed_count, u.locked_until FROM user_account u "
                        + "LEFT JOIN dept d ON d.id=u.dept_id WHERE u.username=?", username.trim());
        if (users.isEmpty()) {
            auditService.log(null, username, null, "LOGIN", username, "FAIL", "账号不存在");
            throw BizException.unauthorized("账号或密码错误");
        }
        Map<String, Object> user = users.get(0);
        long id = ((Number) user.get("id")).longValue();
        int status = ((Number) user.get("status")).intValue();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime lockedUntil = toDateTime(user.get("locked_until"));
        if (status == 0) {
            throw BizException.forbidden("账号已注销");
        }
        if (lockedUntil != null && now.isBefore(lockedUntil)) {
            long minutes = Math.max(1, java.time.Duration.between(now, lockedUntil).toMinutes());
            throw new BizException(423, "账号已锁定，请 " + minutes + " 分钟后再试");
        }
        if (lockedUntil != null) {
            jdbc.update("UPDATE user_account SET failed_count=0, locked_until=NULL WHERE id=?", id);
            user.put("failed_count", 0);
        }
        boolean ok = passwordService.matches(password, (String) user.get("password_hash"));
        if (!ok) {
            int failed = ((Number) user.get("failed_count")).intValue() + 1;
            if (failed >= 5) {
                LocalDateTime lock = now.plusMinutes(30);
                jdbc.update("UPDATE user_account SET failed_count=?, locked_until=? WHERE id=?", failed, lock, id);
                auditService.log(id, (String) user.get("real_name"), (String) user.get("role_code"),
                        "LOGIN", username, "FAIL", "连续失败5次，锁定30分钟");
                throw new BizException(423, "密码连续错误5次，账号已锁定30分钟");
            }
            jdbc.update("UPDATE user_account SET failed_count=? WHERE id=?", failed, id);
            auditService.log(id, (String) user.get("real_name"), (String) user.get("role_code"),
                    "LOGIN", username, "FAIL", "密码错误，第" + failed + "次");
            throw BizException.unauthorized("账号或密码错误，还可尝试 " + (5 - failed) + " 次");
        }
        jdbc.update("UPDATE user_account SET failed_count=0, locked_until=NULL WHERE id=?", id);
        String token = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        LocalDateTime expiresAt = now.plusHours(2);
        jdbc.update("DELETE FROM token_session WHERE expires_at < ?", now);
        jdbc.update("INSERT INTO token_session(token, user_id, expires_at) VALUES (?,?,?)", token, id, expiresAt);
        auditService.log(id, (String) user.get("real_name"), (String) user.get("role_code"),
                "LOGIN", username, "SUCCESS", "登录成功");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("token", token);
        result.put("user", userInfo(user));
        return result;
    }

    private Map<String, Object> userInfo(Map<String, Object> user) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("id", ((Number) user.get("id")).longValue());
        info.put("username", user.get("username"));
        info.put("realName", user.get("real_name"));
        info.put("roleCode", user.get("role_code"));
        info.put("roleName", roleName((String) user.get("role_code")));
        info.put("deptId", user.get("dept_id"));
        info.put("deptName", user.get("dept_name"));
        return info;
    }

    public CurrentUser resolveToken(String token) {
        if (token == null || token.isBlank()) {
            throw BizException.unauthorized("请先登录");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT u.id, u.username, u.real_name, u.role_code, u.dept_id, u.status "
                        + "FROM token_session t JOIN user_account u ON u.id=t.user_id "
                        + "WHERE t.token=? AND t.expires_at > NOW()", token);
        if (rows.isEmpty()) {
            throw BizException.unauthorized("登录已过期，请重新登录");
        }
        Map<String, Object> row = rows.get(0);
        if (((Number) row.get("status")).intValue() == 0) {
            throw BizException.unauthorized("账号已注销");
        }
        return new CurrentUser(((Number) row.get("id")).longValue(), (String) row.get("username"),
                (String) row.get("real_name"), (String) row.get("role_code"),
                ((Number) row.get("dept_id")).longValue());
    }

    public void logout(String authorization) {
        if (authorization != null && authorization.startsWith("Bearer ")) {
            String token = authorization.substring(7).trim();
            jdbc.update("DELETE FROM token_session WHERE token=?", token);
            CurrentUser user = UserContext.get();
            if (user != null) {
                auditService.log(user, "LOGOUT", user.username(), "SUCCESS", "退出登录");
            }
        }
    }

    public List<Map<String, Object>> demoAccounts() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT username, real_name, role_code FROM user_account "
                        + "WHERE username IN ('parent1','nurse1','doctor1','doctor3','nurse2','parent3','deptadmin1','sysadmin1') ORDER BY id");
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("username", row.get("username"));
            item.put("realName", row.get("real_name"));
            item.put("roleCode", row.get("role_code"));
            item.put("roleName", roleName((String) row.get("role_code")));
            String description = switch ((String) row.get("role_code")) {
                case "PARENT" -> "查看孩子档案、预约挂号、就诊记录与生长曲线";
                case "NURSE" -> "儿童建档查重、签到分诊、生长测量";
                case "DOCTOR" -> "接诊、开具处方与用药安全校验";
                case "DEPT_ADMIN" -> "药品规则、排班号源、操作日志";
                case "SYS_ADMIN" -> "药品规则、账号角色、系统配置";
                default -> "演示账号";
            };
            if ("doctor3".equals(row.get("username"))) {
                description = "儿童保健科医生，演示科室数据范围";
            } else if ("nurse2".equals(row.get("username"))) {
                description = "儿童保健科护士，演示科室数据范围";
            } else if ("parent3".equals(row.get("username"))) {
                description = "苏糖糖家长，儿童保健科预约与档案";
            }
            item.put("description", description);
            result.add(item);
        }
        return result;
    }

    public Map<String, Object> me(CurrentUser user) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("id", user.id());
        info.put("username", user.username());
        info.put("realName", user.realName());
        info.put("roleCode", user.roleCode());
        info.put("roleName", roleName(user.roleCode()));
        info.put("deptId", user.deptId());
        return info;
    }

    private LocalDateTime toDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDateTime ldt) {
            return ldt;
        }
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime();
        }
        return LocalDateTime.parse(value.toString());
    }
}
