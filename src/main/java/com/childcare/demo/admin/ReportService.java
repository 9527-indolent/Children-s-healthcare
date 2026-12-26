package com.childcare.demo.admin;

import com.childcare.demo.common.AuditService;
import com.childcare.demo.common.BizException;
import com.childcare.demo.common.CurrentUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ReportService {
    private final JdbcTemplate jdbc;
    private final AuditService auditService;

    public ReportService(JdbcTemplate jdbc, AuditService auditService) {
        this.jdbc = jdbc;
        this.auditService = auditService;
    }

    public Map<String, Object> report(String fromText, String toText, CurrentUser user) {
        LocalDate today = LocalDate.now();
        LocalDate from = parse(fromText, today.minusDays(6));
        LocalDate to = parse(toText, today);
        if (to.isBefore(from)) {
            throw BizException.badRequest("结束日期不能早于开始日期");
        }
        if (from.plusDays(31).isBefore(to)) {
            throw BizException.badRequest("一次最多查询 31 天的报表");
        }
        long deptId = user.deptId();
        List<Map<String, Object>> rows = new ArrayList<>();
        long totalNew = 0, totalAppointments = 0, totalVisits = 0, totalPrescriptions = 0, totalBlocked = 0, totalWarn = 0;
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            long newChildren = count("SELECT COUNT(*) FROM child_archive WHERE dept_id=? AND created_at >= ? AND created_at < ?",
                    deptId, day, day.plusDays(1));
            long appointments = count("SELECT COUNT(*) FROM appointment a JOIN slot s ON s.id=a.slot_id "
                            + "WHERE s.dept_id=? AND s.work_date=? AND a.status IN (1,2,3,4)",
                    deptId, day);
            long visits = count("SELECT COUNT(*) FROM visit_record v JOIN user_account u ON u.id=v.doctor_id "
                            + "WHERE u.dept_id=? AND v.visit_time >= ? AND v.visit_time < ?",
                    deptId, day, day.plusDays(1));
            long prescriptions = count("SELECT COUNT(*) FROM prescription p JOIN visit_record v ON v.id=p.visit_id "
                            + "JOIN user_account u ON u.id=v.doctor_id WHERE u.dept_id=? AND p.created_at >= ? "
                            + "AND p.created_at < ?", deptId, day, day.plusDays(1));
            long blocked = count("SELECT COUNT(*) FROM audit_log a JOIN user_account u ON u.id=a.operator_id "
                            + "WHERE u.dept_id=? AND a.event_type='PRESCRIPTION_CHECK' AND a.result='BLOCK' "
                            + "AND a.created_at >= ? AND a.created_at < ? AND u.role_code<>'SYS_ADMIN'",
                    deptId, day, day.plusDays(1));
            long warn = count("SELECT COUNT(*) FROM audit_log a JOIN user_account u ON u.id=a.operator_id "
                            + "WHERE u.dept_id=? AND a.event_type='PRESCRIPTION_CHECK' AND a.result='WARN' "
                            + "AND a.created_at >= ? AND a.created_at < ? AND u.role_code<>'SYS_ADMIN'",
                    deptId, day, day.plusDays(1));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", day.toString());
            row.put("newChildren", newChildren);
            row.put("appointments", appointments);
            row.put("visits", visits);
            row.put("prescriptions", prescriptions);
            row.put("blockedChecks", blocked);
            row.put("warnChecks", warn);
            rows.add(row);
            totalNew += newChildren;
            totalAppointments += appointments;
            totalVisits += visits;
            totalPrescriptions += prescriptions;
            totalBlocked += blocked;
            totalWarn += warn;
        }
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("newChildren", totalNew);
        totals.put("appointments", totalAppointments);
        totals.put("visits", totalVisits);
        totals.put("prescriptions", totalPrescriptions);
        totals.put("blockedChecks", totalBlocked);
        totals.put("warnChecks", totalWarn);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", from.toString());
        out.put("to", to.toString());
        out.put("deptId", deptId);
        out.put("rows", rows);
        out.put("totals", totals);
        return out;
    }

    public byte[] exportCsv(String fromText, String toText, CurrentUser user) {
        Map<String, Object> report = report(fromText, toText, user);
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append("日期,新增儿童,预约数,就诊数,处方数,硬拦截,软提示\n");
        for (Object item : (List<?>) report.get("rows")) {
            Map<?, ?> row = (Map<?, ?>) item;
            csv.append(row.get("date")).append(',')
                    .append(row.get("newChildren")).append(',')
                    .append(row.get("appointments")).append(',')
                    .append(row.get("visits")).append(',')
                    .append(row.get("prescriptions")).append(',')
                    .append(row.get("blockedChecks")).append(',')
                    .append(row.get("warnChecks")).append('\n');
        }
        Map<?, ?> totals = (Map<?, ?>) report.get("totals");
        csv.append("合计,").append(totals.get("newChildren")).append(',')
                .append(totals.get("appointments")).append(',')
                .append(totals.get("visits")).append(',')
                .append(totals.get("prescriptions")).append(',')
                .append(totals.get("blockedChecks")).append(',')
                .append(totals.get("warnChecks")).append('\n');
        auditService.log(user, "REPORT_EXPORT", "dept:" + user.deptId(), "SUCCESS",
                "导出科室报表 " + report.get("from") + " 至 " + report.get("to"));
        return csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private LocalDate parse(String text, LocalDate defaultValue) {
        if (text == null || text.isBlank()) {
            return defaultValue;
        }
        try {
            return LocalDate.parse(text.trim(), DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (Exception e) {
            throw BizException.badRequest("日期格式应为 yyyy-MM-dd");
        }
    }
}
