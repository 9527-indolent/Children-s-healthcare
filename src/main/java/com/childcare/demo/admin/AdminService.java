package com.childcare.demo.admin;

import com.childcare.demo.auth.AuthService;
import com.childcare.demo.common.AuditService;
import com.childcare.demo.common.BizException;
import com.childcare.demo.common.CurrentUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AdminService {
    private final JdbcTemplate jdbc;
    private final AuditService auditService;

    public AdminService(JdbcTemplate jdbc, AuditService auditService) {
        this.jdbc = jdbc;
        this.auditService = auditService;
    }

    public Map<String, Object> dashboard(CurrentUser user) {
        boolean scoped = !"SYS_ADMIN".equals(user.roleCode());
        Long deptId = user.deptId();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("children", scoped
                ? count("SELECT COUNT(*) FROM child_archive WHERE status<>2 AND dept_id=?", deptId)
                : count("SELECT COUNT(*) FROM child_archive WHERE status<>2"));
        out.put("todayAppointments", scoped
                ? count("SELECT COUNT(*) FROM appointment a JOIN slot s ON s.id=a.slot_id "
                + "WHERE s.work_date=CURDATE() AND a.status IN (1,2,3,4) AND s.dept_id=?", deptId)
                : count("SELECT COUNT(*) FROM appointment a JOIN slot s ON s.id=a.slot_id "
                + "WHERE s.work_date=CURDATE() AND a.status IN (1,2,3,4)"));
        out.put("waiting", scoped
                ? count("SELECT COUNT(*) FROM queue_record q JOIN appointment a ON a.id=q.appointment_id "
                + "JOIN slot s ON s.id=a.slot_id WHERE q.status IN (0,1) AND s.dept_id=? "
                + "AND q.signin_time >= CURDATE() AND q.signin_time < DATE_ADD(CURDATE(), INTERVAL 1 DAY)", deptId)
                : count("SELECT COUNT(*) FROM queue_record WHERE status IN (0,1) "
                + "AND signin_time >= CURDATE() AND signin_time < DATE_ADD(CURDATE(), INTERVAL 1 DAY)"));
        out.put("prescriptions", scoped
                ? count("SELECT COUNT(*) FROM prescription p JOIN visit_record v ON v.id=p.visit_id "
                + "JOIN user_account u ON u.id=v.doctor_id WHERE u.dept_id=?", deptId)
                : count("SELECT COUNT(*) FROM prescription"));
        out.put("blockedChecks", scoped
                ? count("SELECT COUNT(*) FROM audit_log a JOIN user_account u ON u.id=a.operator_id "
                + "WHERE a.event_type='PRESCRIPTION_CHECK' AND a.result='BLOCK' AND a.created_at >= CURDATE() "
                + "AND u.dept_id=? AND u.role_code<>'SYS_ADMIN'", deptId)
                : count("SELECT COUNT(*) FROM audit_log WHERE event_type='PRESCRIPTION_CHECK' "
                + "AND result='BLOCK' AND created_at >= CURDATE()"));
        out.put("warnChecks", scoped
                ? count("SELECT COUNT(*) FROM audit_log a JOIN user_account u ON u.id=a.operator_id "
                + "WHERE a.event_type='PRESCRIPTION_CHECK' AND a.result='WARN' AND a.created_at >= CURDATE() "
                + "AND u.dept_id=? AND u.role_code<>'SYS_ADMIN'", deptId)
                : count("SELECT COUNT(*) FROM audit_log WHERE event_type='PRESCRIPTION_CHECK' "
                + "AND result='WARN' AND created_at >= CURDATE()"));
        out.put("recentAudits", auditLogs(null, null, 8, user));
        return out;
    }

    private Long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private Long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }

    public List<Map<String, Object>> rules(String keyword) {
        StringBuilder sql = new StringBuilder(
                "SELECT r.id, r.drug_code AS drugCode, d.name AS drugName, d.spec, d.unit, d.category AS drugCategory, "
                        + "r.rule_no AS ruleNo, r.age_min AS ageMin, r.age_max AS ageMax, r.route, "
                        + "r.dose_basis AS doseBasis, r.dose_max AS doseMax, r.dose_min AS doseMin, r.version, r.note, "
                        + "r.review_status AS reviewStatus, r.reviewed_by AS reviewedBy, "
                        + "DATE_FORMAT(r.reviewed_at,'%Y-%m-%d %H:%i') AS reviewedAt, "
                        + "rv.real_name AS reviewedByName "
                        + "FROM drug_dose_rule r JOIN drug_info d ON d.drug_code=r.drug_code "
                        + "LEFT JOIN user_account rv ON rv.id=r.reviewed_by WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (r.rule_no LIKE ? OR d.drug_code LIKE ? OR d.name LIKE ? OR r.note LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY r.drug_code, r.age_min");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), params.toArray());
        for (Map<String, Object> row : rows) {
            row.put("doseBasisLabel", "weight".equalsIgnoreCase(String.valueOf(row.get("doseBasis")))
                    ? "按体重（" + row.get("unit") + "/kg/日）" : "按年龄（" + row.get("unit") + "/日）");
            int reviewStatus = row.get("reviewStatus") == null ? 1 : ((Number) row.get("reviewStatus")).intValue();
            row.put("reviewStatus", reviewStatus);
            row.put("reviewStatusLabel", reviewStatus == 0 ? "待审核" : reviewStatus == 2 ? "已退回" : "已生效");
        }
        return rows;
    }

    public List<Map<String, Object>> drugOptions() {
        return jdbc.queryForList(
                "SELECT drug_code AS drugCode, name AS drugName, spec, unit, route, category "
                        + "FROM drug_info WHERE status=1 ORDER BY drug_code");
    }

    @Transactional
    public Map<String, Object> createRule(String drugCode, String ruleNo, Integer ageMin, Integer ageMax,
                                          String route, String doseBasis, BigDecimal doseMax, BigDecimal doseMin,
                                          String version, String note, CurrentUser user) {
        if (drugCode == null || drugCode.isBlank()) {
            throw BizException.badRequest("请选择药品");
        }
        String code = drugCode.trim().toUpperCase();
        List<Map<String, Object>> drugs = jdbc.queryForList(
                "SELECT drug_code AS drugCode, name AS drugName, unit, route FROM drug_info "
                        + "WHERE drug_code=? AND status=1", code);
        if (drugs.isEmpty()) {
            throw BizException.badRequest("药品不存在或已停用");
        }
        Map<String, Object> drug = drugs.get(0);
        if (ruleNo == null || ruleNo.isBlank()) {
            throw BizException.badRequest("规则编号不能为空");
        }
        String no = ruleNo.trim();
        if (no.length() > 30) {
            throw BizException.badRequest("规则编号不能超过 30 个字符");
        }
        if (route == null || route.isBlank()) {
            route = String.valueOf(drug.get("route"));
        }
        route = route.trim();
        if (!route.equals(drug.get("route"))) {
            throw BizException.badRequest("给药途径必须与药品基础信息一致");
        }
        if (doseBasis == null || doseBasis.isBlank()) {
            throw BizException.badRequest("请选择剂量基准");
        }
        String basis = doseBasis.trim().toLowerCase();
        if (!"age".equals(basis) && !"weight".equals(basis)) {
            throw BizException.badRequest("剂量基准只能是 age 或 weight");
        }
        validateRuleValues(ageMin, ageMax, doseMax, doseMin, version, note);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM drug_dose_rule WHERE rule_no=?", Integer.class, no) > 0) {
            throw BizException.conflict("规则编号已存在：" + no);
        }
        ensureNoOverlap(code, route, ageMin, ageMax, null);
        jdbc.update("INSERT INTO drug_dose_rule(drug_code,rule_no,age_min,age_max,route,dose_basis,dose_max,"
                        + "dose_min,version,note,review_status) VALUES (?,?,?,?,?,?,?,?,?,?,0)",
                code, no, ageMin, ageMax, route, basis, doseMax, doseMin, version.trim(), note);
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        auditService.log(user, "RULE_CREATE", no, "SUCCESS",
                "新增药品规则：药品 " + drug.get("drugName") + "，适用月龄 " + ageMin + "–" + ageMax
                        + "，每日上限 " + doseMax + "，下限 " + doseMin + "，版本 " + version.trim());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("message", "规则已新增");
        return out;
    }

    @Transactional
    public Map<String, Object> deleteRule(Long id, CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT r.id, r.rule_no, r.drug_code, r.age_min, r.age_max, d.name AS drugName "
                        + "FROM drug_dose_rule r JOIN drug_info d ON d.drug_code=r.drug_code WHERE r.id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("剂量规则不存在");
        }
        Map<String, Object> rule = rows.get(0);
        jdbc.update("DELETE FROM drug_dose_rule WHERE id=?", id);
        auditService.log(user, "RULE_DELETE", (String) rule.get("rule_no"), "SUCCESS",
                "删除药品规则：药品 " + rule.get("drugName") + "，规则 " + rule.get("rule_no")
                        + "，适用月龄 " + rule.get("age_min") + "–" + rule.get("age_max"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("message", "规则已删除");
        return out;
    }

    @Transactional
    public Map<String, Object> updateRule(Long id, Integer ageMin, Integer ageMax, BigDecimal doseMax,
                                         BigDecimal doseMin, String version, String note, CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT r.*, d.name AS drugName FROM drug_dose_rule r JOIN drug_info d ON d.drug_code=r.drug_code WHERE r.id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("剂量规则不存在");
        }
        validateRuleValues(ageMin, ageMax, doseMax, doseMin, version, note);
        Map<String, Object> before = rows.get(0);
        ensureNoOverlap(String.valueOf(before.get("drug_code")), String.valueOf(before.get("route")),
                ageMin, ageMax, id);
        boolean reviewer = "DEPT_ADMIN".equals(user.roleCode());
        if (reviewer) {
            jdbc.update("UPDATE drug_dose_rule SET age_min=?, age_max=?, dose_max=?, dose_min=?, version=?, note=?, "
                            + "review_status=1, reviewed_by=?, reviewed_at=NOW() WHERE id=?",
                    ageMin, ageMax, doseMax, doseMin, version.trim(), note, user.id(), id);
        } else {
            jdbc.update("UPDATE drug_dose_rule SET age_min=?, age_max=?, dose_max=?, dose_min=?, version=?, note=?, "
                            + "review_status=0, reviewed_by=NULL, reviewed_at=NULL WHERE id=?",
                    ageMin, ageMax, doseMax, doseMin, version.trim(), note, id);
        }
        auditService.log(user, "RULE_UPDATE", (String) before.get("rule_no"), "SUCCESS",
                "药品 " + before.get("drugName") + " 规则修改：月龄 " + before.get("age_min") + "–" + before.get("age_max")
                        + " → " + ageMin + "–" + ageMax + "，上限 " + before.get("dose_max") + " → " + doseMax
                        + "，下限 " + before.get("dose_min") + " → " + doseMin + "，版本 " + version.trim()
                        + (reviewer ? "；科室管理员调整并生效" : "；提交科室管理员审核"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("message", reviewer ? "规则已更新并生效" : "规则已提交审核");
        return out;
    }

    @Transactional
    public Map<String, Object> reviewRule(Long id, boolean approved, String note, CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, rule_no, review_status FROM drug_dose_rule WHERE id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("剂量规则不存在");
        }
        int status = ((Number) rows.get(0).get("review_status")).intValue();
        if (status == 1) {
            throw BizException.badRequest("规则已生效，无需重复审核");
        }
        jdbc.update("UPDATE drug_dose_rule SET review_status=?, reviewed_by=?, reviewed_at=NOW() WHERE id=?",
                approved ? 1 : 2, user.id(), id);
        auditService.log(user, "RULE_REVIEW", (String) rows.get(0).get("rule_no"),
                approved ? "SUCCESS" : "RETURN",
                (approved ? "审核通过：" : "审核退回：") + (note == null || note.isBlank() ? "无说明" : note));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("message", approved ? "规则审核通过" : "规则已退回");
        return out;
    }

    private void validateRuleValues(Integer ageMin, Integer ageMax, BigDecimal doseMax, BigDecimal doseMin,
                                    String version, String note) {
        if (ageMin == null || ageMax == null || ageMin < 0 || ageMax > 240 || ageMin > ageMax) {
            throw BizException.badRequest("适用月龄范围不正确");
        }
        if (doseMax == null || doseMax.compareTo(BigDecimal.ZERO) <= 0) {
            throw BizException.badRequest("剂量上限必须大于 0");
        }
        if (doseMin != null && (doseMin.compareTo(BigDecimal.ZERO) < 0 || doseMin.compareTo(doseMax) > 0)) {
            throw BizException.badRequest("剂量下限不能小于 0 或大于上限");
        }
        if (version == null || version.isBlank()) {
            throw BizException.badRequest("规则版本不能为空");
        }
        if (version.trim().length() > 20) {
            throw BizException.badRequest("规则版本不能超过 20 个字符");
        }
        if (note != null && note.length() > 300) {
            throw BizException.badRequest("备注不能超过 300 个字符");
        }
    }

    private void ensureNoOverlap(String drugCode, String route, Integer ageMin, Integer ageMax, Long excludeId) {
        String sql = "SELECT COUNT(*) FROM drug_dose_rule WHERE drug_code=? AND route=? "
                + "AND age_min<=? AND age_max>=?";
        Integer count;
        if (excludeId == null) {
            count = jdbc.queryForObject(sql, Integer.class, drugCode, route, ageMax, ageMin);
        } else {
            count = jdbc.queryForObject(sql + " AND id<>?", Integer.class, drugCode, route, ageMax, ageMin, excludeId);
        }
        if (count != null && count > 0) {
            throw BizException.conflict("该药品在同一年龄段已有剂量规则");
        }
    }

    public List<Map<String, Object>> auditLogs(String type, String keyword, int limit, CurrentUser user) {
        int safeLimit = Math.max(1, Math.min(limit, 500));
        boolean scoped = user != null && !"SYS_ADMIN".equals(user.roleCode());
        StringBuilder sql = new StringBuilder(
                "SELECT a.id, a.operator_id AS operatorId, a.operator_name AS operatorName, a.role_code AS roleCode, "
                        + "a.event_type AS eventType, a.target, a.result, a.detail, a.trace_id AS traceId, "
                        + "DATE_FORMAT(a.created_at,'%Y-%m-%d %H:%i:%s') AS createdAt FROM audit_log a");
        List<Object> params = new ArrayList<>();
        if (scoped) {
            sql.append(" JOIN user_account u ON u.id=a.operator_id");
        }
        sql.append(" WHERE 1=1");
        if (scoped) {
            sql.append(" AND u.dept_id=?");
            params.add(user.deptId());
            sql.append(" AND u.role_code<>'SYS_ADMIN'");
        }
        if (type != null && !type.isBlank()) {
            sql.append(" AND event_type=?");
            params.add(type.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (operator_name LIKE ? OR event_type LIKE ? OR target LIKE ? OR detail LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY id DESC LIMIT ?");
        params.add(safeLimit);
        return jdbc.queryForList(sql.toString(), params.toArray());
    }

    public List<Map<String, Object>> users() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT u.id, u.username, u.real_name AS realName, u.role_code AS roleCode, u.dept_id AS deptId, "
                        + "COALESCE(d.name, CONCAT('科室 ', u.dept_id)) AS deptName, u.status, "
                        + "u.failed_count AS failedCount, DATE_FORMAT(u.locked_until,'%Y-%m-%d %H:%i') AS lockedUntil, "
                        + "DATE_FORMAT(u.created_at,'%Y-%m-%d %H:%i:%s') AS createdAt "
                        + "FROM user_account u LEFT JOIN dept d ON d.id=u.dept_id ORDER BY u.id DESC");
        for (Map<String, Object> row : rows) {
            row.put("roleName", AuthService.roleName((String) row.get("roleCode")));
            row.put("statusLabel", ((Number) row.get("status")).intValue() == 1 ? "正常" : "已注销");
        }
        return rows;
    }

    @Transactional
    public Map<String, Object> deactivateUser(Long id, CurrentUser operator) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, username, real_name, role_code, status FROM user_account WHERE id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("账号不存在");
        }
        Map<String, Object> user = rows.get(0);
        long userId = ((Number) user.get("id")).longValue();
        if (userId == operator.id()) {
            throw BizException.badRequest("不能注销当前登录账号");
        }
        if (((Number) user.get("status")).intValue() == 0) {
            throw BizException.badRequest("该账号已经注销");
        }
        String roleCode = (String) user.get("role_code");
        if ("SYS_ADMIN".equals(roleCode)) {
            Long activeAdmins = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM user_account WHERE role_code='SYS_ADMIN' AND status=1", Long.class);
            if (activeAdmins == null || activeAdmins <= 1) {
                throw BizException.badRequest("至少保留一个可用的系统管理员账号");
            }
        }
        jdbc.update("UPDATE user_account SET status=0, failed_count=0, locked_until=NULL WHERE id=?", id);
        jdbc.update("DELETE FROM token_session WHERE user_id=?", id);
        auditService.log(operator, "USER_DEACTIVATE", (String) user.get("username"), "SUCCESS",
                "系统管理员注销账号（姓名：" + user.get("real_name") + "，角色：" + AuthService.roleName(roleCode) + "）");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("username", user.get("username"));
        result.put("status", 0);
        result.put("statusLabel", "已注销");
        result.put("message", "账号已注销");
        return result;
    }

    public List<Map<String, Object>> rolePermissions() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT role_code AS roleCode, permission_code AS permissionCode, permission_name AS permissionName, "
                        + "data_scope AS dataScope, sort_no AS sortNo FROM role_permission ORDER BY role_code, sort_no");
        for (Map<String, Object> row : rows) {
            row.put("roleName", AuthService.roleName((String) row.get("roleCode")));
        }
        return rows;
    }
}
