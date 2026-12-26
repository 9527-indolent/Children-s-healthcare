package com.childcare.demo.parent;

import com.childcare.demo.appointment.AppointmentService;
import com.childcare.demo.archive.ArchiveService;
import com.childcare.demo.common.AgeUtil;
import com.childcare.demo.common.AuditService;
import com.childcare.demo.common.BizException;
import com.childcare.demo.common.CurrentUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ParentService {
    private final JdbcTemplate jdbc;
    private final AuditService auditService;
    private final ArchiveService archiveService;

    public ParentService(JdbcTemplate jdbc, AuditService auditService, ArchiveService archiveService) {
        this.jdbc = jdbc;
        this.auditService = auditService;
        this.archiveService = archiveService;
    }

    public Map<String, Object> home(CurrentUser user) {
        List<Map<String, Object>> children = boundChildren(user.id());
        List<Map<String, Object>> appointments = jdbc.queryForList(
                "SELECT a.id, a.child_id AS childId, c.name AS childName, a.appointment_no AS appointmentNo, "
                        + "DATE_FORMAT(s.work_date,'%Y-%m-%d') AS date, s.period, u.real_name AS doctorName, "
                        + "d.name AS deptName, "
                        + "a.status, a.cancelled_reason AS cancelledReason FROM appointment a "
                        + "JOIN slot s ON s.id=a.slot_id JOIN child_archive c ON c.id=a.child_id "
                        + "JOIN user_account u ON u.id=a.doctor_id LEFT JOIN dept d ON d.id=s.dept_id "
                        + "WHERE a.child_id IN (SELECT child_id FROM child_binding WHERE parent_id=?) "
                        + "AND a.status IN (1,2,3,4) AND s.work_date >= CURDATE() "
                        + "ORDER BY s.work_date, s.period LIMIT 20", user.id());
        for (Map<String, Object> a : appointments) {
            a.put("statusLabel", AppointmentService.statusLabel(((Number) a.get("status")).intValue()));
            a.put("id", ((Number) a.get("id")).longValue());
            a.put("childId", ((Number) a.get("childId")).longValue());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("children", children);
        out.put("appointments", appointments);
        return out;
    }

    private List<Map<String, Object>> boundChildren(Long parentId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT c.id, c.archive_no, c.name, c.sex, DATE_FORMAT(c.birth_date,'%Y-%m-%d') AS birthDate, "
                        + "c.birth_week, c.guardian_name, c.guardian_phone, c.height_cm, c.weight_kg, c.status "
                        + "FROM child_binding b JOIN child_archive c ON c.id=b.child_id "
                        + "WHERE b.parent_id=? ORDER BY b.id", parentId);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            long childId = ((Number) row.get("id")).longValue();
            LocalDate birth = LocalDate.parse(row.get("birthDate").toString());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", childId);
            item.put("archiveNo", row.get("archive_no"));
            item.put("name", row.get("name"));
            item.put("sex", row.get("sex"));
            item.put("sexLabel", AgeUtil.sexLabel((String) row.get("sex")));
            item.put("birthDate", row.get("birthDate"));
            item.put("ageText", AgeUtil.ageText(birth, LocalDate.now()));
            item.put("ageMonths", AgeUtil.monthsBetween(birth, LocalDate.now()));
            item.put("guardianName", row.get("guardian_name"));
            item.put("guardianPhone", AgeUtil.maskPhone((String) row.get("guardian_phone")));
            item.put("heightCm", row.get("height_cm"));
            item.put("weightKg", row.get("weight_kg"));
            item.put("status", ((Number) row.get("status")).intValue());
            item.put("statusLabel", AgeUtil.statusLabel(((Number) row.get("status")).intValue()));
            item.put("allergies", jdbc.queryForList(
                    "SELECT allergen, severity, CASE severity WHEN 2 THEN '禁用' ELSE '慎用' END AS severityLabel "
                            + "FROM child_allergy WHERE child_id=? ORDER BY severity DESC", childId));
            List<Map<String, Object>> last = jdbc.queryForList(
                    "SELECT DATE_FORMAT(v.visit_time,'%Y-%m-%d') AS visitDate, v.diagnosis, u.real_name AS doctorName, "
                            + "d.name AS deptName FROM visit_record v LEFT JOIN user_account u ON u.id=v.doctor_id "
                            + "LEFT JOIN dept d ON d.id=u.dept_id "
                            + "WHERE v.child_id=? AND v.status=1 ORDER BY v.visit_time DESC LIMIT 1", childId);
            item.put("lastVisit", last.isEmpty() ? null : last.get(0));
            list.add(item);
        }
        return list;
    }

    public List<Map<String, Object>> visits(Long childId, CurrentUser user) {
        assertBinding(user.id(), childId);
        List<Map<String, Object>> visits = jdbc.queryForList(
                "SELECT v.id, DATE_FORMAT(v.visit_time,'%Y-%m-%d %H:%i') AS visitTime, "
                        + "DATE_FORMAT(s.work_date,'%Y-%m-%d') AS appointmentDate, s.period, "
                        + "v.chief_complaint AS chiefComplaint, v.diagnosis, v.status, u.real_name AS doctorName, "
                        + "d.name AS deptName "
                        + "FROM visit_record v LEFT JOIN user_account u ON u.id=v.doctor_id "
                        + "LEFT JOIN dept d ON d.id=u.dept_id "
                        + "LEFT JOIN appointment a ON a.id=v.appointment_id LEFT JOIN slot s ON s.id=a.slot_id "
                        + "WHERE v.child_id=? ORDER BY v.visit_time DESC LIMIT 20", childId);
        for (Map<String, Object> visit : visits) {
            long visitId = ((Number) visit.get("id")).longValue();
            visit.put("id", visitId);
            visit.put("statusLabel", ((Number) visit.get("status")).intValue() == 0 ? "就诊中" : "已完成");
            List<Map<String, Object>> prescriptions = jdbc.queryForList(
                    "SELECT id, DATE_FORMAT(created_at,'%Y-%m-%d %H:%i') AS createdAt "
                            + "FROM prescription WHERE visit_id=? ORDER BY id", visitId);
            for (Map<String, Object> p : prescriptions) {
                p.put("items", jdbc.queryForList(
                        "SELECT d.name AS drugName, d.spec, pi.single_dose AS singleDose, pi.dose_unit AS doseUnit, "
                                + "pi.freq_per_day AS freqPerDay, pi.days, pi.route FROM prescription_item pi "
                                + "LEFT JOIN drug_info d ON d.drug_code=pi.drug_code WHERE pi.presc_id=? ORDER BY pi.sort_no, pi.id",
                        ((Number) p.get("id")).longValue()));
            }
            visit.put("prescriptions", prescriptions);
        }
        return visits;
    }

    public List<Map<String, Object>> reports(Long childId, CurrentUser user) {
        assertBinding(user.id(), childId);
        return jdbc.queryForList(
                "SELECT r.id, r.report_no AS reportNo, r.report_type AS reportType, "
                        + "COALESCE(d.dict_label, r.report_type) AS reportTypeLabel, r.title, "
                        + "DATE_FORMAT(r.report_date,'%Y-%m-%d') AS reportDate, r.summary, r.findings, "
                        + "r.conclusion, r.file_url AS fileUrl, DATE_FORMAT(r.created_at,'%Y-%m-%d %H:%i') AS createdAt "
                        + "FROM medical_report r LEFT JOIN sys_data_dict d ON d.dict_type='report_type' "
                        + "AND d.dict_code=r.report_type AND d.status=1 WHERE r.child_id=? AND r.status=1 "
                        + "ORDER BY r.report_date DESC, r.id DESC", childId);
    }

    @Transactional
    public Map<String, Object> bind(String archiveNo, String phoneLast4, CurrentUser user) {
        if (archiveNo == null || archiveNo.isBlank() || phoneLast4 == null || phoneLast4.isBlank()) {
            throw BizException.badRequest("请填写档案号和手机号后四位");
        }
        List<Map<String, Object>> children = jdbc.queryForList(
                "SELECT id, name, guardian_phone FROM child_archive WHERE archive_no=?", archiveNo.trim());
        if (children.isEmpty()) {
            throw BizException.notFound("档案号不存在");
        }
        Map<String, Object> child = children.get(0);
        String phone = child.get("guardian_phone") == null ? "" : child.get("guardian_phone").toString();
        String suffix = phone.length() >= 4 ? phone.substring(phone.length() - 4) : "";
        if (!suffix.equals(phoneLast4.trim())) {
            throw BizException.badRequest("档案号与监护人手机号后四位不匹配");
        }
        Integer existing = jdbc.queryForObject(
                "SELECT COUNT(*) FROM child_binding WHERE parent_id=? AND child_id=?",
                Integer.class, user.id(), ((Number) child.get("id")).longValue());
        if (existing != null && existing > 0) {
            return home(user);
        }
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM child_binding WHERE child_id=?",
                Integer.class, ((Number) child.get("id")).longValue());
        if (count != null && count >= 3) {
            throw BizException.conflict("该儿童最多绑定 3 个家长账号");
        }
        jdbc.update("INSERT INTO child_binding(parent_id,child_id,relation,phone_last4) VALUES (?,?,?,?)",
                user.id(), ((Number) child.get("id")).longValue(), "监护人", phoneLast4.trim());
        auditService.log(user, "PARENT_BIND", archiveNo, "SUCCESS", "绑定儿童：" + child.get("name"));
        return home(user);
    }

    private void assertBinding(Long parentId, Long childId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM child_binding WHERE parent_id=? AND child_id=?",
                Integer.class, parentId, childId);
        if (count == null || count == 0) {
            throw BizException.forbidden("未绑定该儿童，不能查看");
        }
    }
}
