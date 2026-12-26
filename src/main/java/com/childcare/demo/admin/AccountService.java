package com.childcare.demo.admin;

import com.childcare.demo.common.AuditService;
import com.childcare.demo.common.BizException;
import com.childcare.demo.common.CurrentUser;
import com.childcare.demo.common.PasswordService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AccountService {
    private static final Set<String> ROLES = Set.of("PARENT", "NURSE", "DOCTOR", "DEPT_ADMIN", "SYS_ADMIN");
    private final JdbcTemplate jdbc;
    private final AuditService auditService;
    private final PasswordService passwordService;

    public AccountService(JdbcTemplate jdbc, AuditService auditService, PasswordService passwordService) {
        this.jdbc = jdbc;
        this.auditService = auditService;
        this.passwordService = passwordService;
    }

    public List<Map<String, Object>> departments() {
        return jdbc.queryForList("SELECT id, name, code FROM dept WHERE status=1 ORDER BY id");
    }

    @Transactional
    public Map<String, Object> create(String username, String realName, String roleCode, Long deptId,
                                      String password, CurrentUser operator) {
        String account = username == null ? "" : username.trim();
        String name = realName == null ? "" : realName.trim();
        if (account.isEmpty() || name.isEmpty() || password == null || password.isEmpty()) {
            throw BizException.badRequest("账号、姓名和密码不能为空");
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
        String role = roleCode == null ? "" : roleCode.trim();
        if (!ROLES.contains(role)) {
            throw BizException.badRequest("角色不正确");
        }
        Long dept = deptId == null ? 1L : deptId;
        if (!deptExists(dept)) {
            throw BizException.badRequest("科室不存在");
        }
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM user_account WHERE username=?",
                Integer.class, account);
        if (exists != null && exists > 0) {
            throw BizException.conflict("该账号已存在");
        }
        jdbc.update("INSERT INTO user_account(username,password_hash,real_name,role_code,dept_id,status) "
                        + "VALUES (?,?,?,?,?,1)",
                account, passwordService.hash(password), name, role, dept);
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        auditService.log(operator, "USER_CREATE", account, "SUCCESS",
                "新增账号：" + name + "，角色 " + role);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("username", account);
        out.put("message", "账号已创建");
        return out;
    }

    @Transactional
    public Map<String, Object> update(Long id, String realName, String roleCode, Long deptId, CurrentUser operator) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, username, real_name, role_code, dept_id, status FROM user_account WHERE id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("账号不存在");
        }
        Map<String, Object> target = rows.get(0);
        String name = realName == null ? "" : realName.trim();
        if (name.length() < 2 || name.length() > 20) {
            throw BizException.badRequest("姓名长度需为 2–20 个字符");
        }
        String oldRole = (String) target.get("role_code");
        String newRole = roleCode == null ? oldRole : roleCode.trim();
        if (!ROLES.contains(newRole)) {
            throw BizException.badRequest("角色不正确");
        }
        Long oldDept = ((Number) target.get("dept_id")).longValue();
        Long newDept = deptId == null ? oldDept : deptId;
        if (!deptExists(newDept)) {
            throw BizException.badRequest("科室不存在");
        }
        if (operator != null && operator.id().equals(id) && !oldRole.equals(newRole)) {
            throw BizException.badRequest("不能修改当前登录账号的角色");
        }
        if ("SYS_ADMIN".equals(oldRole) && !"SYS_ADMIN".equals(newRole)) {
            Long activeAdmins = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM user_account WHERE role_code='SYS_ADMIN' AND status=1 AND id<>?",
                    Long.class, id);
            if (activeAdmins == null || activeAdmins == 0) {
                throw BizException.badRequest("至少保留一个可用的系统管理员账号");
            }
        }
        jdbc.update("UPDATE user_account SET real_name=?, role_code=?, dept_id=? WHERE id=?",
                name, newRole, newDept, id);
        if (!oldRole.equals(newRole) || !oldDept.equals(newDept)) {
            jdbc.update("DELETE FROM token_session WHERE user_id=?", id);
        }
        auditService.log(operator, "USER_UPDATE", (String) target.get("username"), "SUCCESS",
                "账号修改：" + target.get("real_name") + " -> " + name + "，角色 " + oldRole + " -> " + newRole);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("message", "账号已更新");
        return out;
    }

    @Transactional
    public Map<String, Object> resetPassword(Long id, String password, CurrentUser operator) {
        if (operator != null && operator.id().equals(id)) {
            throw BizException.badRequest("请勿在当前登录会话中重置自己的口令");
        }
        if (password == null || password.length() < 6 || password.length() > 32) {
            throw BizException.badRequest("密码长度需为 6–32 位");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT username, real_name FROM user_account WHERE id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("账号不存在");
        }
        jdbc.update("UPDATE user_account SET password_hash=?, failed_count=0, locked_until=NULL WHERE id=?",
                passwordService.hash(password), id);
        jdbc.update("DELETE FROM token_session WHERE user_id=?", id);
        auditService.log(operator, "USER_RESET_PASSWORD", (String) rows.get(0).get("username"), "SUCCESS",
                "重置账号口令：" + rows.get(0).get("real_name"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("message", "口令已重置，原会话已失效");
        return out;
    }

    @Transactional
    public Map<String, Object> unlock(Long id, CurrentUser operator) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT username, real_name FROM user_account WHERE id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("账号不存在");
        }
        jdbc.update("UPDATE user_account SET failed_count=0, locked_until=NULL WHERE id=?", id);
        auditService.log(operator, "USER_UNLOCK", (String) rows.get(0).get("username"), "SUCCESS",
                "解除账号锁定：" + rows.get(0).get("real_name"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("message", "账号已解锁");
        return out;
    }

    @Transactional
    public Map<String, Object> activate(Long id, CurrentUser operator) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT username, real_name, status FROM user_account WHERE id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("账号不存在");
        }
        if (((Number) rows.get(0).get("status")).intValue() == 1) {
            throw BizException.badRequest("账号已经是正常状态");
        }
        jdbc.update("UPDATE user_account SET status=1, failed_count=0, locked_until=NULL WHERE id=?", id);
        auditService.log(operator, "USER_ACTIVATE", (String) rows.get(0).get("username"), "SUCCESS",
                "启用账号：" + rows.get(0).get("real_name"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("message", "账号已启用");
        return out;
    }

    private boolean deptExists(Long id) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM dept WHERE id=? AND status=1", Integer.class, id);
        return count != null && count > 0;
    }
}
