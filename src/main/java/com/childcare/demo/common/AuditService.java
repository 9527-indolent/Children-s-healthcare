package com.childcare.demo.common;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class AuditService {
    private final JdbcTemplate jdbc;

    public AuditService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void log(CurrentUser user, String eventType, String target, String result, String detail) {
        log(user == null ? null : user.id(), user == null ? null : user.realName(),
                user == null ? null : user.roleCode(), eventType, target, result, detail);
    }

    public void log(Long operatorId, String operatorName, String roleCode, String eventType,
                    String target, String result, String detail) {
        String safeDetail = detail != null && detail.length() > 900 ? detail.substring(0, 900) : detail;
        jdbc.update("INSERT INTO audit_log(operator_id, operator_name, role_code, event_type, target, result, detail, trace_id) "
                        + "VALUES (?,?,?,?,?,?,?,?)",
                operatorId, operatorName, roleCode, eventType, target, result, safeDetail,
                UUID.randomUUID().toString().replace("-", "").substring(0, 16));
    }
}
