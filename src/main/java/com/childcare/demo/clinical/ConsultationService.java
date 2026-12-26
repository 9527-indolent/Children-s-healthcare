package com.childcare.demo.clinical;

import com.childcare.demo.common.AgeUtil;
import com.childcare.demo.common.AuditService;
import com.childcare.demo.common.BizException;
import com.childcare.demo.common.CurrentUser;
import com.childcare.demo.parent.NotificationService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ConsultationService {
    private final JdbcTemplate jdbc;
    private final AuditService auditService;
    private final NotificationService notificationService;

    public ConsultationService(JdbcTemplate jdbc, AuditService auditService,
                               NotificationService notificationService) {
        this.jdbc = jdbc;
        this.auditService = auditService;
        this.notificationService = notificationService;
    }

    public Map<String, Object> visitDetail(Long visitId, CurrentUser user) {
        Map<String, Object> visit = ownedVisit(visitId, user);
        long childId = ((Number) visit.get("child_id")).longValue();
        List<Map<String, Object>> children = jdbc.queryForList(
                "SELECT id, archive_no, name, sex, DATE_FORMAT(birth_date,'%Y-%m-%d') AS birthDate, birth_week, "
                        + "weight_kg, height_cm, guardian_name, guardian_phone, status "
                        + "FROM child_archive WHERE id=?", childId);
        Map<String, Object> childRow = children.get(0);
        LocalDate birth = LocalDate.parse(childRow.get("birthDate").toString());
        Integer birthWeek = childRow.get("birth_week") == null ? null : ((Number) childRow.get("birth_week")).intValue();
        Map<String, Object> child = new LinkedHashMap<>();
        child.put("id", childId);
        child.put("archiveNo", childRow.get("archive_no"));
        child.put("name", childRow.get("name"));
        child.put("sex", childRow.get("sex"));
        child.put("sexLabel", AgeUtil.sexLabel((String) childRow.get("sex")));
        child.put("birthDate", childRow.get("birthDate"));
        child.put("birthWeek", birthWeek);
        child.put("ageText", AgeUtil.ageText(birth, LocalDate.now()));
        child.put("ageMonths", AgeUtil.monthsBetween(birth, LocalDate.now()));
        child.put("effectiveAgeMonths", AgeUtil.effectiveAgeMonths(birth, birthWeek, LocalDate.now()));
        child.put("weightKg", childRow.get("weight_kg"));
        child.put("heightCm", childRow.get("height_cm"));
        child.put("guardianName", childRow.get("guardian_name"));
        child.put("guardianPhone", AgeUtil.maskPhone((String) childRow.get("guardian_phone")));
        child.put("allergies", jdbc.queryForList(
                "SELECT allergen, severity, CASE severity WHEN 2 THEN '禁用' ELSE '慎用' END AS severityLabel, source "
                        + "FROM child_allergy WHERE child_id=? ORDER BY severity DESC, id", childId));
        child.put("medicalHistory", jdbc.queryForList(
                "SELECT disease, DATE_FORMAT(diag_date,'%Y-%m-%d') AS diagDate, note FROM medical_history WHERE child_id=? ORDER BY id", childId));
        child.put("previousVisits", jdbc.queryForList(
                "SELECT v.id, DATE_FORMAT(v.visit_time,'%Y-%m-%d %H:%i') AS visitTime, u.real_name AS doctorName, "
                        + "v.chief_complaint AS chiefComplaint, v.diagnosis FROM visit_record v "
                        + "LEFT JOIN user_account u ON u.id=v.doctor_id WHERE v.child_id=? AND v.id<>? "
                        + "ORDER BY v.visit_time DESC LIMIT 5", childId, visitId));
        Map<String, Object> visitOut = new LinkedHashMap<>();
        visitOut.put("id", ((Number) visit.get("id")).longValue());
        visitOut.put("childId", childId);
        visitOut.put("appointmentId", visit.get("appointment_id"));
        visitOut.put("doctorId", ((Number) visit.get("doctor_id")).longValue());
        visitOut.put("chiefComplaint", visit.get("chief_complaint"));
        visitOut.put("diagnosis", visit.get("diagnosis"));
        int status = ((Number) visit.get("status")).intValue();
        visitOut.put("status", status);
        visitOut.put("statusLabel", status == 0 ? "就诊中" : "已完成");
        visitOut.put("visitTime", visit.get("visitTime"));
        List<Map<String, Object>> prescriptions = jdbc.queryForList(
                "SELECT id, check_level AS checkLevel, rule_ver AS ruleVer, override_reason AS overrideReason, "
                        + "DATE_FORMAT(created_at,'%Y-%m-%d %H:%i') AS createdAt FROM prescription WHERE visit_id=? ORDER BY id",
                visitId);
        for (Map<String, Object> p : prescriptions) {
            List<Map<String, Object>> items = jdbc.queryForList(
                    "SELECT pi.drug_code AS drugCode, d.name AS drugName, d.spec, pi.single_dose AS singleDose, "
                            + "pi.dose_unit AS doseUnit, pi.freq_per_day AS freqPerDay, pi.days, pi.route "
                            + "FROM prescription_item pi LEFT JOIN drug_info d ON d.drug_code=pi.drug_code "
                            + "WHERE pi.presc_id=? ORDER BY pi.sort_no, pi.id", ((Number) p.get("id")).longValue());
            p.put("items", items);
            int level = ((Number) p.get("checkLevel")).intValue();
            p.put("levelLabel", level == 2 ? "硬拦截" : level == 1 ? "软提示" : "通过");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("visit", visitOut);
        result.put("child", child);
        result.put("prescriptions", prescriptions);
        return result;
    }

    @Transactional
    public Map<String, Object> updateVisit(Long visitId, String chiefComplaint, String diagnosis, CurrentUser user) {
        Map<String, Object> visit = ownedVisit(visitId, user);
        if (((Number) visit.get("status")).intValue() != 0) {
            throw BizException.badRequest("就诊已结束，不能修改诊断");
        }
        if (chiefComplaint != null && chiefComplaint.length() > 450) {
            throw BizException.badRequest("主诉过长");
        }
        if (diagnosis != null && diagnosis.length() > 450) {
            throw BizException.badRequest("诊断过长");
        }
        jdbc.update("UPDATE visit_record SET chief_complaint=?, diagnosis=? WHERE id=?", chiefComplaint, diagnosis, visitId);
        auditService.log(user, "VISIT_UPDATE", "visit:" + visitId, "SUCCESS", "保存诊断：" + diagnosis);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", visitId);
        out.put("chiefComplaint", chiefComplaint);
        out.put("diagnosis", diagnosis);
        return out;
    }

    @Transactional
    public Map<String, Object> complete(Long visitId, CurrentUser user) {
        Map<String, Object> visit = ownedVisit(visitId, user);
        if (((Number) visit.get("status")).intValue() != 0) {
            throw BizException.badRequest("本次就诊已经完成");
        }
        jdbc.update("UPDATE visit_record SET status=1, completed_at=NOW() WHERE id=?", visitId);
        Object appointmentId = visit.get("appointment_id");
        if (appointmentId != null) {
            long appointmentIdValue = ((Number) appointmentId).longValue();
            jdbc.update("UPDATE appointment SET status=4 WHERE id=?", appointmentIdValue);
            jdbc.update("UPDATE queue_record SET status=2 WHERE appointment_id=?", appointmentIdValue);
        }
        auditService.log(user, "VISIT_COMPLETE", "visit:" + visitId, "SUCCESS", "完成接诊");
        long childId = ((Number) visit.get("child_id")).longValue();
        int followupDays = notificationService.followupDays();
        notificationService.notifyParents(childId, "FOLLOWUP", "复诊提醒",
                "本次就诊已完成。请按医嘱于 " + followupDays + " 天后复诊；如症状加重请及时就医。",
                "visit", visitId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("visitId", visitId);
        out.put("status", 1);
        out.put("statusLabel", "已完成");
        return out;
    }

    private Map<String, Object> ownedVisit(Long visitId, CurrentUser user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT v.id, v.child_id, v.doctor_id, v.appointment_id, v.chief_complaint, v.diagnosis, v.status, "
                        + "DATE_FORMAT(v.visit_time,'%Y-%m-%d %H:%i') AS visitTime FROM visit_record v WHERE v.id=?", visitId);
        if (rows.isEmpty()) {
            throw BizException.notFound("就诊记录不存在");
        }
        Map<String, Object> visit = rows.get(0);
        if (!user.id().equals(((Number) visit.get("doctor_id")).longValue())) {
            throw BizException.forbidden("只能访问自己接诊的就诊记录");
        }
        return visit;
    }
}
