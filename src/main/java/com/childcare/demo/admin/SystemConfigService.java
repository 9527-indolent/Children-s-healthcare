package com.childcare.demo.admin;

import com.childcare.demo.common.AuditService;
import com.childcare.demo.common.BizException;
import com.childcare.demo.common.CurrentUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SystemConfigService {
    private final JdbcTemplate jdbc;
    private final AuditService auditService;

    public SystemConfigService(JdbcTemplate jdbc, AuditService auditService) {
        this.jdbc = jdbc;
        this.auditService = auditService;
    }

    public List<Map<String, Object>> dicts(String type) {
        if (type == null || type.isBlank()) {
            return jdbc.queryForList(
                    "SELECT id, dict_type AS dictType, dict_code AS dictCode, dict_label AS dictLabel, "
                            + "sort_no AS sortNo, status FROM sys_data_dict ORDER BY dict_type, sort_no, id");
        }
        return jdbc.queryForList(
                "SELECT id, dict_type AS dictType, dict_code AS dictCode, dict_label AS dictLabel, "
                        + "sort_no AS sortNo, status FROM sys_data_dict WHERE dict_type=? ORDER BY sort_no, id",
                type.trim());
    }

    public String dictLabel(String type, String code, String fallback) {
        List<String> rows = jdbc.queryForList(
                "SELECT dict_label FROM sys_data_dict WHERE dict_type=? AND dict_code=? AND status=1 LIMIT 1",
                String.class, type, code);
        return rows.isEmpty() ? fallback : rows.get(0);
    }

    public List<Map<String, Object>> params() {
        return jdbc.queryForList(
                "SELECT id, param_key AS paramKey, param_name AS paramName, param_value AS paramValue, "
                        + "description, DATE_FORMAT(updated_at,'%Y-%m-%d %H:%i:%s') AS updatedAt "
                        + "FROM system_param ORDER BY param_key");
    }

    public String param(String key, String fallback) {
        List<String> rows = jdbc.queryForList(
                "SELECT param_value FROM system_param WHERE param_key=? LIMIT 1", String.class, key);
        return rows.isEmpty() ? fallback : rows.get(0);
    }

    public boolean boolParam(String key, boolean fallback) {
        String value = param(key, null);
        if (value == null) {
            return fallback;
        }
        return "true".equalsIgnoreCase(value) || "1".equals(value) || "yes".equalsIgnoreCase(value);
    }

    public int intParam(String key, int fallback, int min, int max) {
        try {
            int value = Integer.parseInt(param(key, String.valueOf(fallback)));
            return Math.max(min, Math.min(max, value));
        } catch (Exception e) {
            return fallback;
        }
    }

    @Transactional
    public Map<String, Object> createDict(String type, String code, String label, Integer sortNo, Integer status,
                                          CurrentUser user) {
        if (type == null || type.isBlank() || code == null || code.isBlank() || label == null || label.isBlank()) {
            throw BizException.badRequest("字典类型、编码和名称不能为空");
        }
        if (jdbc.queryForObject("SELECT COUNT(*) FROM sys_data_dict WHERE dict_type=? AND dict_code=?",
                Integer.class, type.trim(), code.trim()) > 0) {
            throw BizException.conflict("该字典编码已存在");
        }
        int sort = sortNo == null ? 0 : sortNo;
        int st = status == null ? 1 : status;
        jdbc.update("INSERT INTO sys_data_dict(dict_type,dict_code,dict_label,sort_no,status) VALUES (?,?,?,?,?)",
                type.trim(), code.trim(), label.trim(), sort, st);
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        auditService.log(user, "DICT_UPDATE", type.trim() + ":" + code.trim(), "SUCCESS", "新增字典：" + label.trim());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("message", "字典已新增");
        return out;
    }

    @Transactional
    public Map<String, Object> updateDict(Long id, String label, Integer sortNo, Integer status, CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, dict_type, dict_code, dict_label, sort_no, status FROM sys_data_dict WHERE id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("字典项不存在");
        }
        Map<String, Object> before = rows.get(0);
        if (label == null || label.isBlank()) {
            throw BizException.badRequest("字典名称不能为空");
        }
        int sort = sortNo == null ? ((Number) before.get("sort_no")).intValue() : sortNo;
        int st = status == null ? ((Number) before.get("status")).intValue() : status;
        if (st != 0 && st != 1) {
            throw BizException.badRequest("状态只能为 0 或 1");
        }
        jdbc.update("UPDATE sys_data_dict SET dict_label=?, sort_no=?, status=? WHERE id=?",
                label.trim(), sort, st, id);
        auditService.log(user, "DICT_UPDATE", before.get("dict_type") + ":" + before.get("dict_code"), "SUCCESS",
                "字典修改：" + before.get("dict_label") + " -> " + label.trim());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("message", "字典已更新");
        return out;
    }

    @Transactional
    public Map<String, Object> deleteDict(Long id, CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT dict_type, dict_code, dict_label FROM sys_data_dict WHERE id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("字典项不存在");
        }
        Map<String, Object> item = rows.get(0);
        jdbc.update("DELETE FROM sys_data_dict WHERE id=?", id);
        auditService.log(user, "DICT_UPDATE", item.get("dict_type") + ":" + item.get("dict_code"), "SUCCESS",
                "删除字典：" + item.get("dict_label"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("message", "字典已删除");
        return out;
    }

    @Transactional
    public Map<String, Object> saveParam(String key, String name, String value, String description, CurrentUser user) {
        if (key == null || key.isBlank() || name == null || name.isBlank() || value == null) {
            throw BizException.badRequest("参数标识、名称和值不能为空");
        }
        String paramKey = key.trim();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT param_value FROM system_param WHERE param_key=?", paramKey);
        if (rows.isEmpty()) {
            jdbc.update("INSERT INTO system_param(param_key,param_name,param_value,description) VALUES (?,?,?,?)",
                    paramKey, name.trim(), value.trim(), description);
            auditService.log(user, "PARAM_UPDATE", paramKey, "SUCCESS", "新增系统参数：" + name.trim());
        } else {
            String oldValue = String.valueOf(rows.get(0).get("param_value"));
            jdbc.update("UPDATE system_param SET param_name=?, param_value=?, description=?, updated_at=NOW() "
                    + "WHERE param_key=?", name.trim(), value.trim(), description, paramKey);
            auditService.log(user, "PARAM_UPDATE", paramKey, "SUCCESS",
                    "系统参数修改：" + oldValue + " -> " + value.trim());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("paramKey", paramKey);
        out.put("message", "参数已保存");
        return out;
    }

    @Transactional
    public Map<String, Object> deleteParam(String key, CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT param_name FROM system_param WHERE param_key=?", key);
        if (rows.isEmpty()) {
            throw BizException.notFound("系统参数不存在");
        }
        jdbc.update("DELETE FROM system_param WHERE param_key=?", key);
        auditService.log(user, "PARAM_UPDATE", key, "SUCCESS", "删除系统参数：" + rows.get(0).get("param_name"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("paramKey", key);
        out.put("message", "参数已删除");
        return out;
    }
}
