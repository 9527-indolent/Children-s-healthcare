package com.childcare.demo.appointment;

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
public class QueueService {
    private final JdbcTemplate jdbc;
    private final AuditService auditService;

    public QueueService(JdbcTemplate jdbc, AuditService auditService) {
        this.jdbc = jdbc;
        this.auditService = auditService;
    }

    @Transactional
    public Map<String, Object> next(Long doctorId, CurrentUser user) {
        if (doctorId == null) {
            throw BizException.badRequest("医生标识不能为空");
        }
        assertDoctorDept(doctorId, user);
        List<Map<String, Object>> calling = jdbc.queryForList(
                "SELECT q.id, a.status AS appointmentStatus, q.queue_no, c.name AS childName "
                        + "FROM queue_record q JOIN appointment a ON a.id=q.appointment_id "
                        + "JOIN child_archive c ON c.id=q.child_id "
                        + "WHERE q.doctor_id=? AND q.status=1 AND q.signin_time >= CURDATE() "
                        + "AND q.signin_time < DATE_ADD(CURDATE(), INTERVAL 1 DAY) LIMIT 1", doctorId);
        if (!calling.isEmpty()) {
            Map<String, Object> current = calling.get(0);
            int appointmentStatus = ((Number) current.get("appointmentStatus")).intValue();
            if (appointmentStatus == 3) {
                throw BizException.conflict("医生正在接诊，暂不能叫下一位");
            }
            throw BizException.conflict("当前已有叫号，请先处理当前患者（过号或等待接诊）");
        }
        List<Map<String, Object>> waiting = jdbc.queryForList(
                "SELECT q.id, q.appointment_id, q.child_id, q.doctor_id, q.queue_no, q.triage_level, "
                        + "c.name AS childName, c.sex, DATE_FORMAT(c.birth_date,'%Y-%m-%d') AS birthDate, "
                        + "c.birth_week, c.weight_kg, c.height_cm "
                        + "FROM queue_record q JOIN appointment a ON a.id=q.appointment_id "
                        + "JOIN child_archive c ON c.id=q.child_id "
                        + "WHERE q.doctor_id=? AND q.status=0 AND a.status=2 "
                        + "AND q.signin_time >= CURDATE() AND q.signin_time < DATE_ADD(CURDATE(), INTERVAL 1 DAY) "
                        + "ORDER BY COALESCE(q.triage_level, 4), q.queue_no, q.id LIMIT 1", doctorId);
        if (waiting.isEmpty()) {
            throw BizException.conflict("当前没有候诊患者");
        }
        Map<String, Object> q = waiting.get(0);
        long queueId = ((Number) q.get("id")).longValue();
        jdbc.update("UPDATE queue_record SET status=1, called_time=NOW() WHERE id=?", queueId);
        auditService.log(user, "QUEUE_CALL", "queue:" + queueId, "SUCCESS",
                "叫号 No." + q.get("queue_no") + " " + q.get("childName"));
        return toQueueItem(queueId, "叫号成功", q.get("childName"));
    }

    @Transactional
    public Map<String, Object> skip(Long queueId, CurrentUser user) {
        Map<String, Object> q = loadQueue(queueId);
        assertDoctorDept(((Number) q.get("doctor_id")).longValue(), user);
        if (((Number) q.get("todayFlag")).intValue() != 1) {
            throw BizException.badRequest("只能处理今日候诊队列");
        }
        int queueStatus = ((Number) q.get("status")).intValue();
        int appointmentStatus = ((Number) q.get("appointment_status")).intValue();
        if (queueStatus == 2) {
            throw BizException.badRequest("已完成的队列不能过号");
        }
        if (queueStatus == 3) {
            throw BizException.badRequest("该患者已经过号");
        }
        if (appointmentStatus == 3 || appointmentStatus == 4) {
            throw BizException.badRequest("就诊中或已完成的患者不能过号");
        }
        if (queueStatus != 0 && queueStatus != 1) {
            throw BizException.badRequest("当前队列状态不能过号");
        }
        jdbc.update("UPDATE queue_record SET status=3 WHERE id=?", queueId);
        auditService.log(user, "QUEUE_SKIP", "queue:" + queueId, "SUCCESS",
                "过号 No." + q.get("queue_no") + " " + q.get("childName"));
        return toQueueItem(queueId, "已标记过号", q.get("childName"));
    }

    @Transactional
    public Map<String, Object> requeue(Long queueId, CurrentUser user) {
        Map<String, Object> q = loadQueue(queueId);
        assertDoctorDept(((Number) q.get("doctor_id")).longValue(), user);
        if (((Number) q.get("todayFlag")).intValue() != 1) {
            throw BizException.badRequest("只能处理今日候诊队列");
        }
        if (((Number) q.get("status")).intValue() != 3) {
            throw BizException.badRequest("只有已过号的患者可以重新候诊");
        }
        if (((Number) q.get("appointment_status")).intValue() != 2) {
            throw BizException.badRequest("当前预约状态不能重新候诊");
        }
        Integer nextNo = jdbc.queryForObject(
                "SELECT COALESCE(MAX(queue_no),0)+1 FROM queue_record WHERE doctor_id=? "
                        + "AND signin_time >= CURDATE() AND signin_time < DATE_ADD(CURDATE(), INTERVAL 1 DAY)",
                Integer.class, q.get("doctor_id"));
        jdbc.update("UPDATE queue_record SET status=0, queue_no=?, called_time=NULL WHERE id=?",
                nextNo, queueId);
        auditService.log(user, "QUEUE_REQUEUE", "queue:" + queueId, "SUCCESS",
                "重新候诊 No." + nextNo + " " + q.get("childName"));
        return toQueueItem(queueId, "已重新候诊，排队号 " + nextNo, q.get("childName"));
    }

    public List<Map<String, Object>> list(Long doctorId, CurrentUser user) {
        if (doctorId == null) {
            throw BizException.badRequest("医生标识不能为空");
        }
        assertDoctorDept(doctorId, user);
        return jdbc.queryForList(
                "SELECT q.id, q.appointment_id AS appointmentId, q.child_id AS childId, q.queue_no AS queueNo, "
                        + "q.triage_level AS triageLevel, q.status AS queueStatus, c.name AS childName, "
                        + "a.status AS appointmentStatus, a.appointment_no AS appointmentNo "
                        + "FROM queue_record q JOIN appointment a ON a.id=q.appointment_id "
                        + "JOIN child_archive c ON c.id=q.child_id "
                        + "WHERE q.doctor_id=? AND q.signin_time >= CURDATE() "
                        + "AND q.signin_time < DATE_ADD(CURDATE(), INTERVAL 1 DAY) "
                        + "ORDER BY CASE q.status WHEN 1 THEN 0 WHEN 0 THEN 1 WHEN 3 THEN 2 ELSE 3 END, "
                        + "COALESCE(q.triage_level, 4), q.queue_no", doctorId);
    }

    private Map<String, Object> loadQueue(Long queueId) {
        if (queueId == null) {
            throw BizException.badRequest("队列标识不能为空");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT q.id, q.appointment_id, q.child_id, q.doctor_id, q.queue_no, q.status, q.triage_level, "
                        + "a.status AS appointment_status, c.name AS childName, "
                        + "CASE WHEN q.signin_time >= CURDATE() AND q.signin_time < DATE_ADD(CURDATE(), INTERVAL 1 DAY) "
                        + "THEN 1 ELSE 0 END AS todayFlag "
                        + "FROM queue_record q JOIN appointment a ON a.id=q.appointment_id "
                        + "JOIN child_archive c ON c.id=q.child_id WHERE q.id=?", queueId);
        if (rows.isEmpty()) {
            throw BizException.notFound("队列记录不存在");
        }
        return rows.get(0);
    }

    private void assertDoctorDept(Long doctorId, CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, dept_id FROM user_account WHERE id=? AND role_code='DOCTOR'", doctorId);
        if (rows.isEmpty()) {
            throw BizException.notFound("医生不存在");
        }
        long deptId = ((Number) rows.get(0).get("dept_id")).longValue();
        if (!"SYS_ADMIN".equals(user.roleCode()) && user.deptId() != null && user.deptId().longValue() != deptId) {
            throw BizException.forbidden("只能管理本科室候诊队列");
        }
    }

    private Map<String, Object> toQueueItem(Long queueId, String message, Object childName) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("queueId", queueId);
        out.put("message", message);
        out.put("childName", childName);
        return out;
    }
}
