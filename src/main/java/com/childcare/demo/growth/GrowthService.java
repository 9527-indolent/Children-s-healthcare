package com.childcare.demo.growth;

import com.childcare.demo.archive.ArchiveService;
import com.childcare.demo.common.*;
import com.childcare.demo.parent.NotificationService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;

@Service
public class GrowthService {
    public static final String VERSION = "DEMO-2026";
    private static final Map<String, String> LABELS = Map.of("height", "身高", "weight", "体重", "head", "头围");
    private static final Map<String, String> UNITS = Map.of("height", "cm", "weight", "kg", "head", "cm");
    private final JdbcTemplate jdbc;
    private final ArchiveService archiveService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    public GrowthService(JdbcTemplate jdbc, ArchiveService archiveService, AuditService auditService,
                         ObjectMapper objectMapper, NotificationService notificationService) {
        this.jdbc = jdbc;
        this.archiveService = archiveService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.notificationService = notificationService;
    }

    @Transactional
    public Map<String, Object> saveRecord(Long childId, String measureDate, Double heightCm, Double weightKg,
                                         Double headCm, CurrentUser user) {
        archiveService.assertStaffAccess(childId, user);
        Map<String, Object> child = archiveService.requireChild(childId);
        if (((Number) child.get("status")).intValue() == 2) {
            throw BizException.badRequest("已归档档案不能新增生长测量");
        }
        if (heightCm == null && weightKg == null && headCm == null) {
            throw BizException.badRequest("身高、体重、头围至少填写一项");
        }
        if (heightCm != null && (heightCm < 20 || heightCm > 220)) {
            throw BizException.badRequest("身高超出合理范围");
        }
        if (weightKg != null && (weightKg < 1 || weightKg > 200)) {
            throw BizException.badRequest("体重超出合理范围");
        }
        if (headCm != null && (headCm < 20 || headCm > 70)) {
            throw BizException.badRequest("头围超出合理范围");
        }
        LocalDate date;
        try {
            date = LocalDate.parse(measureDate);
        } catch (Exception e) {
            throw BizException.badRequest("测量日期格式应为 yyyy-MM-dd");
        }
        if (date.isAfter(LocalDate.now())) {
            throw BizException.badRequest("测量日期不能晚于今天");
        }
        LocalDate birth = LocalDate.parse(child.get("birth_date").toString());
        Integer birthWeek = child.get("birth_week") == null ? null : ((Number) child.get("birth_week")).intValue();
        int actualAge = AgeUtil.monthsBetween(birth, date);
        if (actualAge > 120) {
            throw BizException.badRequest("超出生长标准适用的 0–120 月龄范围");
        }
        int effectiveAge = AgeUtil.effectiveAgeMonths(birth, birthWeek, date);
        String sex = (String) child.get("sex");
        Map<String, Object> evaluation = new LinkedHashMap<>();
        Map<String, Double> values = new LinkedHashMap<>();
        values.put("height", heightCm);
        values.put("weight", weightKg);
        values.put("head", headCm);
        Map<String, double[]> evals = new LinkedHashMap<>();
        for (Map.Entry<String, Double> entry : values.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            Map<String, Object> point = evaluate(sex, birth, birthWeek, childId, date, entry.getKey(), entry.getValue());
            evaluation.put(entry.getKey(), point);
            evals.put(entry.getKey(), new double[]{toDouble(point.get("z")), toDouble(point.get("percentile"))});
        }
        String json = writeJson(evaluation);
        jdbc.update("INSERT INTO growth_record(child_id,measure_date,age_month,height_cm,weight_kg,head_cm,"
                        + "height_z,weight_z,head_z,height_pct,weight_pct,head_pct,evaluation,standard_ver,created_by) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                childId, date, actualAge, heightCm, weightKg, headCm,
                zOf(evaluation, "height"), zOf(evaluation, "weight"), zOf(evaluation, "head"),
                pctOf(evaluation, "height"), pctOf(evaluation, "weight"), pctOf(evaluation, "head"),
                json, VERSION, user == null ? null : user.id());
        Long recordId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        boolean newDeviation = false;
        for (Map.Entry<String, Object> entry : evaluation.entrySet()) {
            Map<String, Object> point = (Map<String, Object>) entry.getValue();
            List<Map<String, Object>> deviations = (List<Map<String, Object>>) point.getOrDefault("deviations", List.of());
            for (Map<String, Object> deviation : deviations) {
                String type = (String) deviation.get("type");
                String indicator = entry.getKey();
                Integer count = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM growth_deviation WHERE child_id=? AND indicator=? AND deviation_type=? "
                                + "AND measure_date BETWEEN DATE_SUB(?, INTERVAL 6 DAY) AND ?",
                        Integer.class, childId, indicator, type, date, date);
                if (count != null && count > 0) {
                    continue;
                }
                jdbc.update("INSERT INTO growth_deviation(child_id,measure_date,indicator,deviation_type,level,basis,suggestion) "
                                + "VALUES (?,?,?,?,?,?,?)", childId, date, indicator, type,
                        deviation.get("level"), deviation.get("basis"), deviation.get("suggestion"));
                newDeviation = true;
            }
        }
        if (heightCm != null || weightKg != null) {
            jdbc.update("UPDATE child_archive SET height_cm=COALESCE(?,height_cm), weight_kg=COALESCE(?,weight_kg), "
                    + "updated_at=NOW() WHERE id=?", heightCm, weightKg, childId);
        }
        auditService.log(user, "GROWTH_RECORD", "child:" + childId, "SUCCESS",
                "录入生长测量 " + date + (heightCm == null ? "" : " 身高" + heightCm + "cm")
                        + (weightKg == null ? "" : " 体重" + weightKg + "kg")
                        + (headCm == null ? "" : " 头围" + headCm + "cm"));
        if (newDeviation) {
            notificationService.notifyParents(childId, "GROWTH", "生长预警",
                    child.get("name") + " 的本次生长测量出现偏离提示，请查看生长曲线并咨询医生。",
                    "growth_record", recordId);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", recordId);
        result.put("childId", childId);
        result.put("measureDate", date.toString());
        result.put("ageMonth", actualAge);
        result.put("effectiveAgeMonth", effectiveAge);
        result.put("evaluation", evaluation);
        result.put("standardVersion", VERSION);
        return result;
    }

    private Map<String, Object> evaluate(String sex, LocalDate birth, Integer birthWeek, Long childId,
                                         LocalDate date, String indicator, double value) {
        int actualAge = AgeUtil.monthsBetween(birth, date);
        int effectiveAge = AgeUtil.effectiveAgeMonths(birth, birthWeek, date);
        Map<String, Object> standard = standard(sex, indicator, effectiveAge);
        double z = GrowthMath.zScore(value, toDouble(standard.get("l")), toDouble(standard.get("m")), toDouble(standard.get("s")));
        double pct = GrowthMath.percentileFromZ(z);
        String level = GrowthMath.level(z);
        List<Map<String, Object>> deviations = new ArrayList<>();
        if ("LOW".equals(level)) {
            deviations.add(deviation("LOW", "偏低", "Z=" + fmt(z) + "（低于P3）",
                    "建议复查并咨询儿科医生"));
        } else if ("HIGH".equals(level)) {
            deviations.add(deviation("HIGH", "偏高", "Z=" + fmt(z) + "（高于P97）",
                    "建议评估并咨询儿科医生"));
        }
        List<Map<String, Object>> previous = jdbc.queryForList(
                "SELECT DATE_FORMAT(measure_date,'%Y-%m-%d') AS measureDate, " + column(indicator)
                        + ", " + zColumn(indicator) + " FROM growth_record WHERE child_id=? AND measure_date<? "
                        + "AND " + column(indicator) + " IS NOT NULL ORDER BY measure_date DESC, id DESC LIMIT 1",
                childId, date);
        if (!previous.isEmpty()) {
            Map<String, Object> prev = previous.get(0);
            LocalDate prevDate = LocalDate.parse(prev.get("measureDate").toString());
            if (AgeUtil.daysBetween(prevDate, date) >= 30) {
                double prevValue = toDouble(prev.get(column(indicator)));
                int prevAge = AgeUtil.effectiveAgeMonths(birth, birthWeek, prevDate);
                Map<String, Object> prevStd = standard(sex, indicator, prevAge);
                double prevZ = GrowthMath.zScore(prevValue, toDouble(prevStd.get("l")),
                        toDouble(prevStd.get("m")), toDouble(prevStd.get("s")));
                int prevBand = GrowthMath.band(prevZ);
                int curBand = GrowthMath.band(z);
                if (prevBand - curBand >= 2) {
                    deviations.add(deviation("TREND_DOWN", "增长不足",
                            "两次测量跨越主百分位线：Z " + fmt(prevZ) + " -> " + fmt(z),
                            "建议就诊评估生长速度"));
                } else if (curBand - prevBand >= 2) {
                    deviations.add(deviation("TREND_UP", "增长过快",
                            "两次测量跨越主百分位线：Z " + fmt(prevZ) + " -> " + fmt(z),
                            "建议评估体重增长原因"));
                }
            }
        }
        Map<String, Object> point = new LinkedHashMap<>();
        point.put("indicator", indicator);
        point.put("indicatorLabel", LABELS.get(indicator));
        point.put("value", value);
        point.put("unit", UNITS.get(indicator));
        point.put("z", round(z, 2));
        point.put("percentile", round(pct, 2));
        point.put("level", level);
        point.put("levelLabel", GrowthMath.levelLabel(level));
        point.put("zText", "Z " + fmt(z));
        point.put("ageMonth", actualAge);
        point.put("correctedAgeMonth", effectiveAge);
        point.put("deviations", deviations);
        return point;
    }

    private Map<String, Object> deviation(String type, String label, String basis, String suggestion) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("type", type);
        d.put("label", label);
        d.put("level", "偏离");
        d.put("basis", basis);
        d.put("suggestion", suggestion);
        return d;
    }

    public Map<String, Object> curve(Long childId, String indicator, CurrentUser user) {
        if (!LABELS.containsKey(indicator)) {
            throw BizException.badRequest("指标只能是 height、weight 或 head");
        }
        if ("PARENT".equals(user.roleCode()) && !bound(user.id(), childId)) {
            throw BizException.forbidden("只能查看已绑定儿童的生长数据");
        }
        if (!"PARENT".equals(user.roleCode())) {
            archiveService.assertStaffAccess(childId, user);
        }
        Map<String, Object> child = archiveService.requireChild(childId);
        String sex = (String) child.get("sex");
        LocalDate birth = LocalDate.parse(child.get("birth_date").toString());
        Integer birthWeek = child.get("birth_week") == null ? null : ((Number) child.get("birth_week")).intValue();
        int currentAge = AgeUtil.monthsBetween(birth, LocalDate.now());
        int maxMonth = Math.min(120, Math.max(36, currentAge + 12));
        List<Map<String, Object>> standards = jdbc.queryForList(
                "SELECT month_age AS monthAge, p3, p50, p97 FROM growth_standard WHERE sex=? AND indicator=? "
                        + "AND version=? AND month_age<=? ORDER BY month_age", sex, indicator, VERSION, maxMonth);
        List<Map<String, Object>> p3 = new ArrayList<>();
        List<Map<String, Object>> p50 = new ArrayList<>();
        List<Map<String, Object>> p97 = new ArrayList<>();
        for (Map<String, Object> s : standards) {
            p3.add(Map.of("month", s.get("monthAge"), "value", s.get("p3")));
            p50.add(Map.of("month", s.get("monthAge"), "value", s.get("p50")));
            p97.add(Map.of("month", s.get("monthAge"), "value", s.get("p97")));
        }
        String col = column(indicator);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, DATE_FORMAT(measure_date,'%Y-%m-%d') AS measureDate, age_month AS ageMonth, "
                        + col + " AS value, " + zColumn(indicator) + " AS z, " + pctColumn(indicator)
                        + " AS percentile, evaluation FROM growth_record WHERE child_id=? AND " + col
                        + " IS NOT NULL ORDER BY measure_date, id", childId);
        List<Map<String, Object>> points = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("id", ((Number) r.get("id")).longValue());
            p.put("measureDate", r.get("measureDate"));
            p.put("ageMonth", r.get("ageMonth"));
            p.put("value", r.get("value"));
            p.put("z", r.get("z"));
            p.put("percentile", r.get("percentile"));
            Map<String, Object> ev = readJson((String) r.get("evaluation"));
            if (ev != null && ev.get(indicator) != null) {
                p.put("evaluation", ev.get(indicator));
            }
            points.add(p);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> childOut = new LinkedHashMap<>();
        childOut.put("id", ((Number) child.get("id")).longValue());
        childOut.put("name", child.get("name"));
        childOut.put("sex", sex);
        childOut.put("sexLabel", AgeUtil.sexLabel(sex));
        childOut.put("birthDate", birth.toString());
        childOut.put("birthWeek", birthWeek);
        childOut.put("ageText", AgeUtil.ageText(birth, LocalDate.now()));
        childOut.put("ageMonths", currentAge);
        childOut.put("weightKg", child.get("weight_kg"));
        childOut.put("heightCm", child.get("height_cm"));
        result.put("child", childOut);
        result.put("indicator", indicator);
        result.put("indicatorLabel", LABELS.get(indicator));
        result.put("unit", UNITS.get(indicator));
        result.put("standardVersion", VERSION);
        result.put("maxMonth", maxMonth);
        Map<String, Object> ref = new LinkedHashMap<>();
        ref.put("p3", p3);
        ref.put("p50", p50);
        ref.put("p97", p97);
        result.put("standards", ref);
        result.put("points", points);
        List<Map<String, Object>> latestRecord = jdbc.queryForList(
                "SELECT id, DATE_FORMAT(measure_date,'%Y-%m-%d') AS measureDate FROM growth_record "
                        + "WHERE child_id=? ORDER BY measure_date DESC, id DESC LIMIT 1", childId);
        result.put("latestRecord", latestRecord.isEmpty() ? null : latestRecord.get(0));
        if (!points.isEmpty()) {
            result.put("latest", points.get(points.size() - 1).get("evaluation"));
        }
        return result;
    }

    @Transactional
    public Map<String, Object> withdrawLatest(Long childId, CurrentUser user) {
        archiveService.assertStaffAccess(childId, user);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, DATE_FORMAT(measure_date,'%Y-%m-%d') AS measureDate FROM growth_record "
                        + "WHERE child_id=? ORDER BY measure_date DESC, id DESC LIMIT 1", childId);
        if (rows.isEmpty()) {
            throw BizException.badRequest("暂无生长测量记录可撤回");
        }
        Map<String, Object> latest = rows.get(0);
        long recordId = ((Number) latest.get("id")).longValue();
        String measureDate = latest.get("measureDate").toString();
        jdbc.update("DELETE FROM growth_deviation WHERE child_id=? AND measure_date=?", childId, measureDate);
        jdbc.update("DELETE FROM growth_record WHERE id=?", recordId);
        Double height = latestValue(childId, "height_cm");
        Double weight = latestValue(childId, "weight_kg");
        jdbc.update("UPDATE child_archive SET height_cm=?, weight_kg=?, updated_at=NOW() WHERE id=?",
                height, weight, childId);
        String archiveNo = jdbc.queryForObject("SELECT archive_no FROM child_archive WHERE id=?",
                String.class, childId);
        auditService.log(user, "GROWTH_WITHDRAW", archiveNo, "SUCCESS",
                "撤回最近一次生长测量：" + measureDate + "，测量记录 #" + recordId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("recordId", recordId);
        out.put("measureDate", measureDate);
        out.put("message", "最近一次生长测量已撤回");
        return out;
    }

    private Double latestValue(Long childId, String column) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT " + column + " AS value FROM growth_record WHERE child_id=? AND " + column
                        + " IS NOT NULL ORDER BY measure_date DESC, id DESC LIMIT 1", childId);
        if (rows.isEmpty() || rows.get(0).get("value") == null) {
            return null;
        }
        return ((Number) rows.get(0).get("value")).doubleValue();
    }

    @Transactional
    public void seedRecord(Long childId, LocalDate date, Double height, Double weight, Double head) {
        saveRecord(childId, date.toString(), height, weight, head,
                new CurrentUser(7L, "sysadmin1", "系统管理员", "SYS_ADMIN", 1L));
    }

    private Map<String, Object> standard(String sex, String indicator, int monthAge) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT l, m, s, p3, p50, p97 FROM growth_standard WHERE sex=? AND indicator=? AND month_age=? AND version=?",
                sex, indicator, monthAge, VERSION);
        if (rows.isEmpty()) {
            rows = jdbc.queryForList(
                    "SELECT l, m, s, p3, p50, p97 FROM growth_standard WHERE sex=? AND indicator=? AND month_age=? AND version=?",
                    sex, indicator, Math.min(120, Math.max(0, monthAge)), VERSION);
        }
        if (rows.isEmpty()) {
            throw BizException.badRequest("缺少 " + monthAge + " 月龄的生长参考标准");
        }
        return rows.get(0);
    }

    private boolean bound(Long parentId, Long childId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM child_binding WHERE parent_id=? AND child_id=?",
                Integer.class, parentId, childId);
        return count != null && count > 0;
    }

    private String column(String indicator) {
        return switch (indicator) {
            case "weight" -> "weight_kg";
            case "head" -> "head_cm";
            default -> "height_cm";
        };
    }

    private String zColumn(String indicator) {
        return switch (indicator) {
            case "weight" -> "weight_z";
            case "head" -> "head_z";
            default -> "height_z";
        };
    }

    private String pctColumn(String indicator) {
        return switch (indicator) {
            case "weight" -> "weight_pct";
            case "head" -> "head_pct";
            default -> "height_pct";
        };
    }

    private Object zOf(Map<String, Object> evaluation, String indicator) {
        return pointOf(evaluation, indicator, "z");
    }

    private Object pctOf(Map<String, Object> evaluation, String indicator) {
        return pointOf(evaluation, indicator, "percentile");
    }

    private Object pointOf(Map<String, Object> evaluation, String indicator, String field) {
        Object p = evaluation.get(indicator);
        return p instanceof Map<?, ?> m ? m.get(field) : null;
    }

    private static double toDouble(Object o) {
        return o == null ? 0 : ((Number) o).doubleValue();
    }

    private static double round(double v, int scale) {
        double factor = Math.pow(10, scale);
        return Math.round(v * factor) / factor;
    }

    private static String fmt(double v) {
        return String.format("%.2f", v);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("评估结果序列化失败", e);
        }
    }

    private Map<String, Object> readJson(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(value, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return null;
        }
    }
}
