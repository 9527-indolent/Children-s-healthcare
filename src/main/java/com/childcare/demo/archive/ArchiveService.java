package com.childcare.demo.archive;

import com.childcare.demo.common.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class ArchiveService {
    private final JdbcTemplate jdbc;
    private final AuditService auditService;
    private final SequenceService sequenceService;

    public ArchiveService(JdbcTemplate jdbc, AuditService auditService, SequenceService sequenceService) {
        this.jdbc = jdbc;
        this.auditService = auditService;
        this.sequenceService = sequenceService;
    }

    public List<Map<String, Object>> list(String keyword, CurrentUser user) {
        String kw = keyword == null ? "" : keyword.trim();
        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT id, archive_no, name, sex, DATE_FORMAT(birth_date,'%Y-%m-%d') AS birthDate, birth_week, "
                        + "guardian_name, guardian_phone, height_cm, weight_kg, status "
                        + "FROM child_archive WHERE (?='' OR name LIKE ? OR archive_no LIKE ?)");
        params.add(kw);
        params.add("%" + kw + "%");
        params.add("%" + kw + "%");
        if (isDeptScoped(user)) {
            sql.append(" AND dept_id=?");
            params.add(user.deptId());
        }
        sql.append(" ORDER BY id DESC LIMIT 200");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), params.toArray());
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            result.add(toListItem(row));
        }
        return result;
    }

    public List<Map<String, Object>> allChildren(CurrentUser user) {
        String sql = "SELECT id, archive_no, name, sex, DATE_FORMAT(birth_date,'%Y-%m-%d') AS birthDate, birth_week, "
                + "guardian_name, guardian_phone, height_cm, weight_kg, status "
                + "FROM child_archive WHERE status<>2";
        List<Map<String, Object>> rows;
        if (isDeptScoped(user)) {
            rows = jdbc.queryForList(sql + " AND dept_id=? ORDER BY id", user.deptId());
        } else {
            rows = jdbc.queryForList(sql + " ORDER BY id");
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            result.add(toListItem(row));
        }
        return result;
    }

    private Map<String, Object> toListItem(Map<String, Object> row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", ((Number) row.get("id")).longValue());
        item.put("archiveNo", row.get("archive_no"));
        item.put("name", row.get("name"));
        item.put("sex", row.get("sex"));
        item.put("sexLabel", AgeUtil.sexLabel((String) row.get("sex")));
        item.put("birthDate", row.get("birthDate"));
        item.put("birthWeek", row.get("birth_week"));
        item.put("guardianName", row.get("guardian_name"));
        item.put("guardianPhone", AgeUtil.maskPhone((String) row.get("guardian_phone")));
        item.put("heightCm", row.get("height_cm"));
        item.put("weightKg", row.get("weight_kg"));
        int status = ((Number) row.get("status")).intValue();
        item.put("status", status);
        item.put("statusLabel", AgeUtil.statusLabel(status));
        LocalDate birth = parseDate(row.get("birthDate"));
        if (birth != null) {
            item.put("ageMonths", AgeUtil.monthsBetween(birth, LocalDate.now()));
            item.put("ageText", AgeUtil.ageText(birth, LocalDate.now()));
            item.put("effectiveAgeMonths", AgeUtil.effectiveAgeMonths(birth, toInt(row.get("birth_week")), LocalDate.now()));
        }
        return item;
    }

    public List<Map<String, Object>> dedupe(String name, String sex, String birthDate, String guardianPhone,
                                            CurrentUser user) {
        if (name == null || name.isBlank()) {
            throw BizException.badRequest("姓名不能为空");
        }
        if (!"M".equalsIgnoreCase(sex) && !"F".equalsIgnoreCase(sex)) {
            throw BizException.badRequest("性别只能为 M 或 F");
        }
        LocalDate birth;
        try {
            birth = LocalDate.parse(birthDate);
        } catch (Exception e) {
            throw BizException.badRequest("出生日期格式应为 yyyy-MM-dd");
        }
        String suffix = phoneSuffix(guardianPhone);
        String sql = "SELECT id, archive_no, name, sex, DATE_FORMAT(birth_date,'%Y-%m-%d') AS birthDate, "
                + "guardian_name, guardian_phone, status, ABS(DATEDIFF(birth_date, ?)) AS birthDiff "
                + "FROM child_archive WHERE name=? AND sex=? AND status<>2 "
                + "AND (ABS(DATEDIFF(birth_date, ?)) <= 1 OR (?<>'' AND RIGHT(guardian_phone,4)=?))";
        List<Object> params = new ArrayList<>(Arrays.asList(
                birth, name.trim(), sex.toUpperCase(), birth, suffix, suffix));
        if (isDeptScoped(user)) {
            sql += " AND dept_id=?";
            params.add(user.deptId());
        }
        sql += " ORDER BY id LIMIT 10";
        List<Map<String, Object>> rows = jdbc.queryForList(sql, params.toArray());
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            int score = 40 + 20;
            int birthDiff = ((Number) row.get("birthDiff")).intValue();
            if (birthDiff <= 1) {
                score += 20;
            }
            boolean phoneMatch = !suffix.isEmpty() && suffix.equals(phoneSuffix((String) row.get("guardian_phone")));
            if (phoneMatch) {
                score += 20;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", ((Number) row.get("id")).longValue());
            item.put("archiveNo", row.get("archive_no"));
            item.put("name", row.get("name"));
            item.put("sexLabel", AgeUtil.sexLabel((String) row.get("sex")));
            item.put("birthDate", row.get("birthDate"));
            item.put("guardianName", row.get("guardian_name"));
            item.put("guardianPhone", AgeUtil.maskPhone((String) row.get("guardian_phone")));
            item.put("score", score);
            item.put("matchReason", (birthDiff <= 1 ? "出生日期相近" : "") + (phoneMatch ? " 监护人手机号后四位相同" : ""));
            result.add(item);
        }
        result.sort((a, b) -> Integer.compare((Integer) b.get("score"), (Integer) a.get("score")));
        return result;
    }

    @Transactional
    public Map<String, Object> create(String name, String sex, String birthDate, Integer birthWeek,
                                      String guardianName, String guardianPhone, Double heightCm, Double weightKg,
                                      List<Map<String, Object>> allergies, List<Map<String, Object>> histories,
                                      boolean force, String idempotencyKey, CurrentUser user) {
        if (name == null || name.isBlank()) {
            throw BizException.badRequest("姓名不能为空");
        }
        name = name.trim();
        if (!"M".equalsIgnoreCase(sex) && !"F".equalsIgnoreCase(sex)) {
            throw BizException.badRequest("性别只能为 M 或 F");
        }
        sex = sex.toUpperCase();
        LocalDate birth;
        try {
            birth = LocalDate.parse(birthDate);
        } catch (Exception e) {
            throw BizException.badRequest("出生日期格式应为 yyyy-MM-dd");
        }
        if (birth.isAfter(LocalDate.now())) {
            throw BizException.badRequest("出生日期不能晚于今天");
        }
        if (birth.isBefore(LocalDate.of(1900, 1, 1))) {
            throw BizException.badRequest("出生日期超出允许范围");
        }
        if (birthWeek != null && (birthWeek < 20 || birthWeek > 45)) {
            throw BizException.badRequest("出生孕周应在 20 至 45 周之间");
        }
        if (guardianPhone != null && !guardianPhone.isBlank() && !guardianPhone.matches("\\d{7,20}")) {
            throw BizException.badRequest("监护人手机号格式不正确");
        }
        String key = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.trim();
        if (key != null) {
            List<Map<String, Object>> existing = jdbc.queryForList(
                    "SELECT id FROM child_archive WHERE idempotency_key=?", key);
            if (!existing.isEmpty()) {
                return detail(((Number) existing.get(0).get("id")).longValue());
            }
        }
        if (!force) {
            List<Map<String, Object>> candidates = dedupe(name, sex, birthDate, guardianPhone, user);
            if (!candidates.isEmpty()) {
                throw BizException.conflict("发现 " + candidates.size() + " 条疑似重复档案，请确认后再建档");
            }
        }
        String month = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        String seqName = "archive_4401_" + month;
        long seq = sequenceService.next(seqName);
        String archiveNo = "4401" + month + String.format("%06d", seq);
        int status = (guardianName != null && !guardianName.isBlank()
                && guardianPhone != null && !guardianPhone.isBlank()) ? 1 : 0;
        jdbc.update("INSERT INTO child_archive(archive_no,name,sex,birth_date,birth_week,guardian_name,guardian_phone,"
                        + "height_cm,weight_kg,status,idempotency_key,dept_id,created_at,updated_at) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,NOW(),NOW())",
                archiveNo, name, sex, birth, birthWeek, blankToNull(guardianName), blankToNull(guardianPhone),
                heightCm, weightKg, status, key, user.deptId() == null ? 1L : user.deptId());
        Long id = jdbc.queryForObject("SELECT id FROM child_archive WHERE archive_no=?", Long.class, archiveNo);
        if (allergies != null) {
            for (Map<String, Object> allergy : allergies) {
                String allergen = stringValue(allergy.get("allergen"));
                if (allergen == null || allergen.isBlank()) {
                    continue;
                }
                int severity = allergy.get("severity") == null ? 1 : ((Number) allergy.get("severity")).intValue();
                if (severity != 1 && severity != 2) {
                    throw BizException.badRequest("过敏严重程度只能为 1（慎用）或 2（禁用）");
                }
                jdbc.update("INSERT INTO child_allergy(child_id,allergen,severity,source) VALUES (?,?,?,?)",
                        id, allergen.trim(), severity, stringValue(allergy.get("source")) == null
                                ? "门诊录入" : stringValue(allergy.get("source")));
            }
        }
        if (histories != null) {
            for (Map<String, Object> history : histories) {
                String disease = stringValue(history.get("disease"));
                if (disease == null || disease.isBlank()) {
                    continue;
                }
                Object diagDate = history.get("diagDate");
                jdbc.update("INSERT INTO medical_history(child_id,disease,diag_date,note) VALUES (?,?,?,?)",
                        id, disease.trim(), diagDate == null || diagDate.toString().isBlank() ? null : LocalDate.parse(diagDate.toString()),
                        blankToNull(stringValue(history.get("note"))));
            }
        }
        auditService.log(user, "ARCHIVE_CREATE", archiveNo, "SUCCESS", "新建儿童档案：" + name);
        return detail(id);
    }

    public Map<String, Object> detail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, archive_no, name, sex, DATE_FORMAT(birth_date,'%Y-%m-%d') AS birthDate, birth_week, "
                        + "guardian_name, guardian_phone, height_cm, weight_kg, status, merge_from, "
                        + "DATE_FORMAT(created_at,'%Y-%m-%d %H:%i') AS createdAt FROM child_archive WHERE id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("档案不存在");
        }
        Map<String, Object> row = rows.get(0);
        Map<String, Object> result = toListItem(row);
        result.put("createdAt", row.get("createdAt"));
        List<Map<String, Object>> allergies = jdbc.queryForList(
                "SELECT id, allergen, severity, source, DATE_FORMAT(created_at,'%Y-%m-%d') AS createdAt "
                        + "FROM child_allergy WHERE child_id=? ORDER BY severity DESC, id", id);
        List<Map<String, Object>> history = jdbc.queryForList(
                "SELECT id, disease, DATE_FORMAT(diag_date,'%Y-%m-%d') AS diagDate, note FROM medical_history WHERE child_id=? ORDER BY id", id);
        List<Map<String, Object>> visits = jdbc.queryForList(
                "SELECT v.id, DATE_FORMAT(v.visit_time,'%Y-%m-%d %H:%i') AS visitTime, u.real_name AS doctorName, "
                        + "v.diagnosis, v.status FROM visit_record v LEFT JOIN user_account u ON u.id=v.doctor_id "
                        + "WHERE v.child_id=? ORDER BY v.visit_time DESC LIMIT 10", id);
        result.put("allergies", allergies);
        result.put("medicalHistory", history);
        result.put("visits", visits);
        return result;
    }

    @Transactional
    public Map<String, Object> addAllergy(Long childId, String allergen, Integer severity, String source,
                                          CurrentUser user) {
        assertStaffAccess(childId, user);
        Map<String, Object> child = requireChild(childId);
        if (((Number) child.get("status")).intValue() == 2) {
            throw BizException.badRequest("已归档档案不能补充过敏史");
        }
        if (allergen == null || allergen.isBlank()) {
            throw BizException.badRequest("过敏原不能为空");
        }
        String name = allergen.trim();
        if (name.length() > 60) {
            throw BizException.badRequest("过敏原不能超过 60 个字符");
        }
        int level = severity == null ? 1 : severity;
        if (level != 1 && level != 2) {
            throw BizException.badRequest("过敏严重程度只能为 1（慎用）或 2（禁用）");
        }
        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM child_allergy WHERE child_id=? AND allergen=?", Integer.class, childId, name);
        if (exists != null && exists > 0) {
            throw BizException.conflict("该儿童已存在相同的过敏史");
        }
        String archiveNo = jdbc.queryForObject("SELECT archive_no FROM child_archive WHERE id=?", String.class, childId);
        jdbc.update("INSERT INTO child_allergy(child_id,allergen,severity,source) VALUES (?,?,?,?)",
                childId, name, level, source == null || source.isBlank() ? "医生补充" : source.trim());
        auditService.log(user, "ARCHIVE_SUPPLEMENT", archiveNo, "SUCCESS",
                "补充过敏史：" + name + "，严重度 " + (level == 2 ? "禁用" : "慎用"));
        return detail(childId);
    }

    @Transactional
    public Map<String, Object> addHistory(Long childId, String disease, String diagDate, String note,
                                         CurrentUser user) {
        assertStaffAccess(childId, user);
        Map<String, Object> child = requireChild(childId);
        if (((Number) child.get("status")).intValue() == 2) {
            throw BizException.badRequest("已归档档案不能补充既往病史");
        }
        if (disease == null || disease.isBlank()) {
            throw BizException.badRequest("疾病名称不能为空");
        }
        String name = disease.trim();
        if (name.length() > 80) {
            throw BizException.badRequest("疾病名称不能超过 80 个字符");
        }
        LocalDate date = null;
        if (diagDate != null && !diagDate.isBlank()) {
            try {
                date = LocalDate.parse(diagDate.trim());
            } catch (Exception e) {
                throw BizException.badRequest("诊断日期格式应为 yyyy-MM-dd");
            }
            if (date.isAfter(LocalDate.now())) {
                throw BizException.badRequest("诊断日期不能晚于今天");
            }
        }
        if (note != null && note.length() > 200) {
            throw BizException.badRequest("备注不能超过 200 个字符");
        }
        String archiveNo = jdbc.queryForObject("SELECT archive_no FROM child_archive WHERE id=?", String.class, childId);
        jdbc.update("INSERT INTO medical_history(child_id,disease,diag_date,note) VALUES (?,?,?,?)",
                childId, name, date, blankToNull(note));
        auditService.log(user, "ARCHIVE_SUPPLEMENT", archiveNo, "SUCCESS", "补充既往病史：" + name);
        return detail(childId);
    }

    @Transactional
    public Map<String, Object> changeStatus(Long id, int targetStatus, String reason, CurrentUser user) {
        assertStaffAccess(id, user);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT status, archive_no FROM child_archive WHERE id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("档案不存在");
        }
        int current = ((Number) rows.get(0).get("status")).intValue();
        if (targetStatus < 0 || targetStatus > 2) {
            throw BizException.badRequest("目标状态不正确");
        }
        boolean allowed = (current == 0 && (targetStatus == 1 || targetStatus == 2))
                || (current == 1 && targetStatus == 2);
        if (!allowed) {
            throw BizException.badRequest("档案状态不允许从“" + AgeUtil.statusLabel(current) + "”变更为“"
                    + AgeUtil.statusLabel(targetStatus) + "”");
        }
        jdbc.update("UPDATE child_archive SET status=?, updated_at=NOW() WHERE id=?", targetStatus, id);
        auditService.log(user, "ARCHIVE_STATUS", (String) rows.get(0).get("archive_no"), "SUCCESS",
                "状态 " + AgeUtil.statusLabel(current) + " -> " + AgeUtil.statusLabel(targetStatus)
                        + (reason == null || reason.isBlank() ? "" : "；原因：" + reason));
        return detail(id);
    }

    public Map<String, Object> requireChild(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, name, sex, birth_date, birth_week, weight_kg, height_cm, guardian_phone, status "
                        + "FROM child_archive WHERE id=?", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("儿童档案不存在");
        }
        return rows.get(0);
    }

    public void assertStaffAccess(Long childId, CurrentUser user) {
        if (!isDeptScoped(user)) {
            return;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT dept_id FROM child_archive WHERE id=?", childId);
        if (rows.isEmpty()) {
            throw BizException.notFound("儿童档案不存在");
        }
        long deptId = ((Number) rows.get(0).get("dept_id")).longValue();
        if (deptId != user.deptId()) {
            throw BizException.forbidden("只能访问本科室的儿童档案");
        }
    }

    public boolean isDeptScoped(CurrentUser user) {
        if (user == null || user.roleCode() == null) {
            return false;
        }
        return Set.of("NURSE", "DOCTOR", "DEPT_ADMIN").contains(user.roleCode());
    }

    private static String phoneSuffix(String phone) {
        if (phone == null) {
            return "";
        }
        String digits = phone.replaceAll("\\D", "");
        return digits.length() >= 4 ? digits.substring(digits.length() - 4) : "";
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String stringValue(Object o) {
        return o == null ? null : o.toString();
    }

    private static Integer toInt(Object o) {
        return o == null ? null : ((Number) o).intValue();
    }

    private static LocalDate parseDate(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return LocalDate.parse(o.toString());
        } catch (Exception e) {
            return null;
        }
    }
}
