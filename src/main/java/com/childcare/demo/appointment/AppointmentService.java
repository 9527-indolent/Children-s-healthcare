package com.childcare.demo.appointment;

import com.childcare.demo.archive.ArchiveService;
import com.childcare.demo.common.*;
import com.childcare.demo.parent.NotificationService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class AppointmentService {
    private final JdbcTemplate jdbc;
    private final ArchiveService archiveService;
    private final SequenceService sequenceService;
    private final AuditService auditService;
    private final NotificationService notificationService;

    public AppointmentService(JdbcTemplate jdbc, ArchiveService archiveService,
                              SequenceService sequenceService, AuditService auditService,
                              NotificationService notificationService) {
        this.jdbc = jdbc;
        this.archiveService = archiveService;
        this.sequenceService = sequenceService;
        this.auditService = auditService;
        this.notificationService = notificationService;
    }

    public List<Map<String, Object>> slots(int days) {
        int safeDays = Math.max(1, Math.min(days, 14));
        LocalDate end = LocalDate.now().plusDays(safeDays - 1L);
        return jdbc.queryForList(
                "SELECT s.id AS slotId, s.doctor_id AS doctorId, u.real_name AS doctorName, s.dept_id AS deptId, "
                        + "d.name AS deptName, "
                        + "DATE_FORMAT(s.work_date,'%Y-%m-%d') AS date, s.period, s.total, s.remain "
                        + "FROM slot s JOIN user_account u ON u.id=s.doctor_id LEFT JOIN dept d ON d.id=s.dept_id "
                        + "WHERE s.work_date BETWEEN CURDATE() AND ? "
                        + "ORDER BY s.work_date, s.period, s.doctor_id", end);
    }

    @Transactional
    public Map<String, Object> book(Long childId, Long slotId, CurrentUser user) {
        if (childId == null || slotId == null) {
            throw BizException.badRequest("儿童和号源不能为空");
        }
        Map<String, Object> child = archiveService.requireChild(childId);
        if (((Number) child.get("status")).intValue() == 2) {
            throw BizException.badRequest("已归档档案不能预约");
        }
        assertBinding(user.id(), childId);
        Integer active = jdbc.queryForObject(
                "SELECT COUNT(*) FROM appointment WHERE child_id=? AND slot_id=? AND status IN (1,2,3)",
                Integer.class, childId, slotId);
        if (active != null && active > 0) {
            throw BizException.conflict("该儿童已预约此时段");
        }
        List<Map<String, Object>> slotRows = jdbc.queryForList(
                "SELECT s.id, s.doctor_id, s.dept_id, DATE_FORMAT(s.work_date,'%Y-%m-%d') AS workDate, "
                        + "s.period, s.total, s.remain, s.version, d.name AS deptName FROM slot s "
                        + "LEFT JOIN dept d ON d.id=s.dept_id WHERE s.id=?", slotId);
        if (slotRows.isEmpty()) {
            throw BizException.notFound("号源不存在");
        }
        Map<String, Object> slot = slotRows.get(0);
        LocalDate workDate = LocalDate.parse(slot.get("workDate").toString());
        if (workDate.isBefore(LocalDate.now())) {
            throw BizException.badRequest("不能预约过去的号源");
        }
        if (((Number) slot.get("remain")).intValue() <= 0) {
            throw BizException.conflict("该时段号源已约满，请选择其他时段");
        }
        boolean locked = false;
        for (int attempt = 0; attempt < 3; attempt++) {
            int version = ((Number) slot.get("version")).intValue();
            int updated = jdbc.update("UPDATE slot SET remain=remain-1, version=version+1 "
                    + "WHERE id=? AND remain>0 AND version=?", slotId, version);
            if (updated == 1) {
                locked = true;
                break;
            }
            List<Map<String, Object>> again = jdbc.queryForList(
                    "SELECT remain, version FROM slot WHERE id=?", slotId);
            if (again.isEmpty() || ((Number) again.get(0).get("remain")).intValue() <= 0) {
                throw BizException.conflict("该时段号源已约满，请选择其他时段");
            }
            slot.put("version", again.get(0).get("version"));
        }
        if (!locked) {
            throw BizException.conflict("号源较紧张，请稍后重试");
        }
        String day = workDate.toString().replace("-", "");
        long seq = sequenceService.next("appointment_" + day);
        String appointmentNo = "AP" + day + String.format("%04d", seq);
        jdbc.update("INSERT INTO appointment(appointment_no,child_id,slot_id,doctor_id,dept_id,status,created_at) "
                        + "VALUES (?,?,?,?,?,1,NOW())",
                appointmentNo, childId, slotId, ((Number) slot.get("doctor_id")).longValue(),
                ((Number) slot.get("dept_id")).longValue());
        Long appointmentId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        auditService.log(user, "APPOINTMENT_BOOK", appointmentNo, "SUCCESS",
                child.get("name") + " 预约 " + workDate + " " + slot.get("period"));
        List<Map<String, Object>> doctor = jdbc.queryForList(
                "SELECT real_name FROM user_account WHERE id=?", slot.get("doctor_id"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("appointmentId", appointmentId);
        out.put("appointmentNo", appointmentNo);
        out.put("childId", childId);
        out.put("childName", child.get("name"));
        out.put("doctorId", slot.get("doctor_id"));
        out.put("doctorName", doctor.isEmpty() ? null : doctor.get(0).get("real_name"));
        out.put("deptName", slot.get("deptName"));
        out.put("date", workDate.toString());
        out.put("period", slot.get("period"));
        out.put("status", 1);
        out.put("statusLabel", statusLabel(1));
        notificationService.notifyParents(childId, "APPOINTMENT", "预约提醒",
                child.get("name") + " 已预约 " + workDate + " " + slot.get("period") + " · "
                        + (doctor.isEmpty() ? "医生" : doctor.get(0).get("real_name"))
                        + "，预约号 " + appointmentNo + "。请按时到院签到。", "appointment", appointmentId);
        return out;
    }

    @Transactional
    public Map<String, Object> cancel(Long appointmentId, String reason, CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT a.id, a.child_id, a.slot_id, a.status, a.appointment_no, c.name AS childName "
                        + "FROM appointment a JOIN child_archive c ON c.id=a.child_id WHERE a.id=?", appointmentId);
        if (rows.isEmpty()) {
            throw BizException.notFound("预约不存在");
        }
        Map<String, Object> row = rows.get(0);
        long childId = ((Number) row.get("child_id")).longValue();
        assertBinding(user.id(), childId);
        if (((Number) row.get("status")).intValue() != 1) {
            throw BizException.badRequest("只有待就诊的预约可以取消");
        }
        jdbc.update("UPDATE appointment SET status=5, cancelled_reason=?, cancelled_at=NOW() WHERE id=?",
                reason == null ? "家长取消" : reason, appointmentId);
        jdbc.update("UPDATE slot SET remain=remain+1, version=version+1 WHERE id=?", row.get("slot_id"));
        auditService.log(user, "APPOINTMENT_CANCEL", (String) row.get("appointment_no"), "SUCCESS",
                "取消预约：" + childId + (reason == null ? "" : "；原因：" + reason));
        notificationService.notifyParents(childId, "APPOINTMENT", "预约取消",
                row.get("childName") + " 的预约 " + row.get("appointment_no") + " 已取消"
                        + (reason == null || reason.isBlank() ? "。" : "，原因：" + reason + "。"), "appointment", appointmentId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("appointmentId", appointmentId);
        out.put("status", 5);
        out.put("statusLabel", statusLabel(5));
        return out;
    }

    public Map<String, Object> nurseWorkbench(CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT a.id AS appointmentId, a.appointment_no AS appointmentNo, a.child_id AS childId, "
                        + "a.doctor_id AS doctorId, a.status, u.real_name AS doctorName, s.period, "
                        + "q.id AS queueRecordId, "
                        + "q.queue_no AS queueNo, q.triage_level AS triageLevel, q.status AS queueStatus, "
                        + "q.temperature, q.heart_rate AS heartRate, q.resp_rate AS respRate "
                        + "FROM appointment a JOIN slot s ON s.id=a.slot_id JOIN user_account u ON u.id=a.doctor_id "
                        + "LEFT JOIN queue_record q ON q.appointment_id=a.id "
                        + "WHERE s.work_date=CURDATE() AND a.status IN (1,2,3,4) AND s.dept_id=? "
                        + "ORDER BY s.period, a.id", user.deptId());
        Map<String, Integer> counts = countMap();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            int status = ((Number) row.get("status")).intValue();
            if (counts.containsKey(statusLabelKey(status))) {
                counts.put(statusLabelKey(status), counts.get(statusLabelKey(status)) + 1);
            }
            Map<String, Object> item = childInfo(((Number) row.get("childId")).longValue());
            item.put("appointmentId", ((Number) row.get("appointmentId")).longValue());
            item.put("appointmentNo", row.get("appointmentNo"));
            item.put("doctorId", ((Number) row.get("doctorId")).longValue());
            item.put("doctorName", row.get("doctorName"));
            item.put("period", row.get("period"));
            if (row.get("queueRecordId") != null) {
                item.put("queueRecordId", ((Number) row.get("queueRecordId")).longValue());
            }
            item.put("status", status);
            item.put("statusLabel", statusLabel(status));
            item.put("queueNo", row.get("queueNo"));
            item.put("queueStatus", row.get("queueStatus"));
            item.put("triageLevel", row.get("triageLevel"));
            item.put("triageLabel", triageLabel(row.get("triageLevel")));
            item.put("temperature", row.get("temperature"));
            item.put("heartRate", row.get("heartRate"));
            item.put("respRate", row.get("respRate"));
            list.add(item);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", LocalDate.now().toString());
        out.put("counts", counts);
        out.put("appointments", list);
        return out;
    }

    public Map<String, Object> doctorWorkbench(CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT a.id AS appointmentId, a.appointment_no AS appointmentNo, a.child_id AS childId, a.status, "
                        + "s.period, q.queue_no AS queueNo, q.triage_level AS triageLevel, q.status AS queueStatus, "
                        + "v.id AS visitId, v.status AS visitStatus "
                        + "FROM appointment a JOIN slot s ON s.id=a.slot_id "
                        + "LEFT JOIN queue_record q ON q.appointment_id=a.id "
                        + "LEFT JOIN visit_record v ON v.appointment_id=a.id "
                        + "WHERE s.work_date=CURDATE() AND a.doctor_id=? AND a.status IN (1,2,3,4) "
                        + "ORDER BY s.period, a.id", user.id());
        Map<String, Integer> counts = countMap();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            int status = ((Number) row.get("status")).intValue();
            counts.put(statusLabelKey(status), counts.get(statusLabelKey(status)) + 1);
            Map<String, Object> item = childInfo(((Number) row.get("childId")).longValue());
            item.put("appointmentId", ((Number) row.get("appointmentId")).longValue());
            item.put("appointmentNo", row.get("appointmentNo"));
            item.put("period", row.get("period"));
            item.put("status", status);
            item.put("statusLabel", statusLabel(status));
            item.put("queueNo", row.get("queueNo"));
            item.put("triageLevel", row.get("triageLevel"));
            item.put("triageLabel", triageLabel(row.get("triageLevel")));
            item.put("visitId", row.get("visitId"));
            item.put("visitStatus", row.get("visitStatus"));
            list.add(item);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", LocalDate.now().toString());
        out.put("counts", counts);
        out.put("appointments", list);
        return out;
    }

    @Transactional
    public Map<String, Object> signin(Long appointmentId, BigDecimal temperature, Integer heartRate,
                                      Integer respRate, Integer triageLevel, String note, CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT a.id, a.child_id, a.doctor_id, a.status, a.appointment_no, "
                        + "DATE_FORMAT(s.work_date,'%Y-%m-%d') AS workDate FROM appointment a "
                        + "JOIN slot s ON s.id=a.slot_id WHERE a.id=?", appointmentId);
        if (rows.isEmpty()) {
            throw BizException.notFound("预约不存在");
        }
        Map<String, Object> row = rows.get(0);
        if (((Number) row.get("status")).intValue() != 1) {
            throw BizException.badRequest("当前预约状态不能签到");
        }
        if (!LocalDate.now().toString().equals(row.get("workDate").toString())) {
            throw BizException.badRequest("只能为今日预约签到");
        }
        if (triageLevel != null && (triageLevel < 1 || triageLevel > 4)) {
            throw BizException.badRequest("分诊级别应为 1 至 4");
        }
        Integer nextNo = jdbc.queryForObject(
                "SELECT COALESCE(MAX(queue_no),0)+1 FROM queue_record WHERE doctor_id=? "
                        + "AND signin_time >= CURDATE() AND signin_time < DATE_ADD(CURDATE(), INTERVAL 1 DAY)",
                Integer.class, row.get("doctor_id"));
        jdbc.update("UPDATE appointment SET status=2 WHERE id=?", appointmentId);
        jdbc.update("INSERT INTO queue_record(appointment_id,child_id,doctor_id,queue_no,status,triage_level,"
                        + "temperature,heart_rate,resp_rate,note,signin_time) VALUES (?,?,?,?,0,?,?,?,?,?,NOW())",
                appointmentId, row.get("child_id"), row.get("doctor_id"), nextNo, triageLevel, temperature,
                heartRate, respRate, note);
        auditService.log(user, "SIGNIN", (String) row.get("appointment_no"), "SUCCESS",
                "签到并分诊，排队号 " + nextNo);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("appointmentId", appointmentId);
        out.put("queueNo", nextNo);
        out.put("status", 2);
        out.put("statusLabel", statusLabel(2));
        return out;
    }

    @Transactional
    public Map<String, Object> startConsult(Long appointmentId, CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, child_id, doctor_id, status, appointment_no FROM appointment WHERE id=?", appointmentId);
        if (rows.isEmpty()) {
            throw BizException.notFound("预约不存在");
        }
        Map<String, Object> row = rows.get(0);
        if (!user.id().equals(((Number) row.get("doctor_id")).longValue())) {
            throw BizException.forbidden("只能接诊自己的预约");
        }
        int status = ((Number) row.get("status")).intValue();
        if (status == 1) {
            throw BizException.badRequest("请先由护士签到后再开始接诊");
        }
        if (status != 2 && status != 3) {
            throw BizException.badRequest("该预约当前状态不能开始接诊");
        }
        List<Map<String, Object>> visits = jdbc.queryForList(
                "SELECT id, status FROM visit_record WHERE appointment_id=?", appointmentId);
        Long visitId;
        if (!visits.isEmpty()) {
            if (((Number) visits.get(0).get("status")).intValue() != 0) {
                throw BizException.badRequest("该预约已结束接诊");
            }
            visitId = ((Number) visits.get(0).get("id")).longValue();
        } else {
            jdbc.update("INSERT INTO visit_record(child_id,doctor_id,appointment_id,status,visit_time) "
                    + "VALUES (?,?,?,0,NOW())", row.get("child_id"), row.get("doctor_id"), appointmentId);
            visitId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        }
        jdbc.update("UPDATE appointment SET status=3 WHERE id=?", appointmentId);
        jdbc.update("UPDATE queue_record SET status=1, called_time=NOW() WHERE appointment_id=?", appointmentId);
        auditService.log(user, "CONSULT_START", "visit:" + visitId, "SUCCESS",
                "开始接诊 " + row.get("appointment_no"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("visitId", visitId);
        out.put("appointmentId", appointmentId);
        out.put("childId", row.get("child_id"));
        out.put("status", 0);
        out.put("statusLabel", "就诊中");
        return out;
    }

    private Map<String, Object> childInfo(Long childId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, archive_no, name, sex, DATE_FORMAT(birth_date,'%Y-%m-%d') AS birthDate, birth_week, "
                        + "weight_kg, height_cm FROM child_archive WHERE id=?", childId);
        Map<String, Object> item = new LinkedHashMap<>();
        if (rows.isEmpty()) {
            item.put("childId", childId);
            return item;
        }
        Map<String, Object> row = rows.get(0);
        LocalDate birth = LocalDate.parse(row.get("birthDate").toString());
        Integer birthWeek = row.get("birth_week") == null ? null : ((Number) row.get("birth_week")).intValue();
        item.put("childId", childId);
        item.put("childName", row.get("name"));
        item.put("archiveNo", row.get("archive_no"));
        item.put("sexLabel", AgeUtil.sexLabel((String) row.get("sex")));
        item.put("ageText", AgeUtil.ageText(birth, LocalDate.now()));
        item.put("ageMonths", AgeUtil.monthsBetween(birth, LocalDate.now()));
        item.put("effectiveAgeMonths", AgeUtil.effectiveAgeMonths(birth, birthWeek, LocalDate.now()));
        item.put("weightKg", row.get("weight_kg"));
        item.put("heightCm", row.get("height_cm"));
        item.put("allergies", jdbc.queryForList(
                "SELECT allergen, severity, CASE severity WHEN 2 THEN '禁用' ELSE '慎用' END AS severityLabel "
                        + "FROM child_allergy WHERE child_id=? ORDER BY severity DESC", childId));
        return item;
    }

    private void assertBinding(Long parentId, Long childId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM child_binding WHERE parent_id=? AND child_id=?",
                Integer.class, parentId, childId);
        if (count == null || count == 0) {
            throw BizException.forbidden("未绑定该儿童，不能操作");
        }
    }

    private Map<String, Integer> countMap() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("pending", 0);
        counts.put("signed", 0);
        counts.put("inProgress", 0);
        counts.put("done", 0);
        return counts;
    }

    private String statusLabelKey(int status) {
        return switch (status) {
            case 1 -> "pending";
            case 2 -> "signed";
            case 3 -> "inProgress";
            default -> "done";
        };
    }

    public static String statusLabel(int status) {
        return switch (status) {
            case 1 -> "待就诊";
            case 2 -> "已签到";
            case 3 -> "就诊中";
            case 4 -> "已完成";
            case 5 -> "已取消";
            case 6 -> "爽约";
            default -> "未知";
        };
    }

    public static String triageLabel(Object level) {
        if (level == null) {
            return "未分诊";
        }
        return switch (((Number) level).intValue()) {
            case 1 -> "一级（危重）";
            case 2 -> "二级（紧急）";
            case 3 -> "三级（急症）";
            case 4 -> "四级（非急症）";
            default -> "未分诊";
        };
    }
}
