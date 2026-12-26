package com.childcare.demo.drug;

import com.childcare.demo.archive.ArchiveService;
import com.childcare.demo.common.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class DrugCheckService {
    private final JdbcTemplate jdbc;
    private final ArchiveService archiveService;
    private final AuditService auditService;

    public DrugCheckService(JdbcTemplate jdbc, ArchiveService archiveService, AuditService auditService) {
        this.jdbc = jdbc;
        this.archiveService = archiveService;
        this.auditService = auditService;
    }

    public List<Map<String, Object>> listDrugs() {
        return jdbc.queryForList(
                "SELECT id, drug_code AS code, name, generic_name AS genericName, category, ingredient, spec, unit, route "
                        + "FROM drug_info WHERE status=1 ORDER BY id");
    }

    public Map<String, Object> check(Long childId, List<DoseItem> items, CurrentUser user) {
        if (items == null || items.isEmpty()) {
            throw BizException.badRequest("请先添加处方药品");
        }
        Map<String, Object> child = archiveService.requireChild(childId);
        LocalDate birth = LocalDate.parse(child.get("birth_date").toString());
        Integer birthWeek = child.get("birth_week") == null ? null : ((Number) child.get("birth_week")).intValue();
        LocalDate today = LocalDate.now();
        int actualAge = AgeUtil.monthsBetween(birth, today);
        int effectiveAge = AgeUtil.effectiveAgeMonths(birth, birthWeek, today);
        BigDecimal weight = child.get("weight_kg") == null ? null : new BigDecimal(child.get("weight_kg").toString());
        Map<String, DrugInfo> drugs = loadDrugs();
        Map<String, List<DrugRule>> rules = loadRules();
        List<AllergyInfo> allergies = loadAllergies(childId);
        for (DoseItem item : items) {
            DrugInfo drug = drugs.get(item.drugCode);
            if (drug == null) {
                throw BizException.badRequest("药品不存在：" + item.drugCode);
            }
            if (item.singleDose == null || item.singleDose.compareTo(BigDecimal.ZERO) <= 0) {
                throw BizException.badRequest("单次剂量必须大于 0");
            }
            if (item.freqPerDay == null || item.freqPerDay < 1 || item.freqPerDay > 6) {
                throw BizException.badRequest("每日次数应在 1 至 6 之间");
            }
            if (item.days == null || item.days < 1 || item.days > 30) {
                throw BizException.badRequest("用药天数应在 1 至 30 天之间");
            }
            if (item.route == null || item.route.isBlank()) {
                item.route = drug.route;
            }
            if (item.doseUnit == null || item.doseUnit.isBlank()) {
                item.doseUnit = drug.unit;
            }
            if (!item.doseUnit.equals(drug.unit)) {
                throw BizException.badRequest("剂量单位与药品单位不一致：" + drug.name);
            }
        }
        DoseCheckResult result = DoseChecker.check(items, effectiveAge, weight, drugs, rules, allergies,
                latestRuleVersion());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("childId", ((Number) child.get("id")).longValue());
        out.put("childName", child.get("name"));
        out.put("ageMonths", actualAge);
        out.put("effectiveAgeMonths", effectiveAge);
        out.put("weightKg", weight);
        out.put("level", result.level);
        out.put("levelCode", result.levelCode);
        out.put("levelLabel", result.levelLabel);
        out.put("message", result.message);
        out.put("rules", result.rules);
        out.put("ruleIds", new ArrayList<>(result.ruleIds));
        out.put("ruleVersion", result.ruleVersion);
        out.put("checkedAt", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        auditService.log(user, "PRESCRIPTION_CHECK", "child:" + childId, result.levelCode,
                "处方校验：" + result.message + "；命中规则：" + result.ruleIds);
        return out;
    }

    private String latestRuleVersion() {
        List<String> versions = jdbc.queryForList(
                "SELECT version FROM drug_dose_rule ORDER BY id DESC LIMIT 1", String.class);
        return versions.isEmpty() ? "DEMO-2026" : versions.get(0);
    }

    public Map<String, DrugInfo> loadDrugs() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, drug_code, name, generic_name, category, ingredient, spec, unit, route FROM drug_info WHERE status=1");
        Map<String, DrugInfo> result = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            DrugInfo d = new DrugInfo();
            d.id = ((Number) row.get("id")).longValue();
            d.code = (String) row.get("drug_code");
            d.name = (String) row.get("name");
            d.genericName = (String) row.get("generic_name");
            d.category = (String) row.get("category");
            d.ingredient = (String) row.get("ingredient");
            d.spec = (String) row.get("spec");
            d.unit = (String) row.get("unit");
            d.route = (String) row.get("route");
            result.put(d.code, d);
        }
        return result;
    }

    public Map<String, List<DrugRule>> loadRules() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, drug_code, rule_no, age_min, age_max, route, dose_basis, dose_max, dose_min, version, note "
                        + "FROM drug_dose_rule WHERE review_status=1");
        Map<String, List<DrugRule>> result = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            DrugRule r = new DrugRule();
            r.id = ((Number) row.get("id")).longValue();
            r.drugCode = (String) row.get("drug_code");
            r.ruleNo = (String) row.get("rule_no");
            r.ageMin = ((Number) row.get("age_min")).intValue();
            r.ageMax = ((Number) row.get("age_max")).intValue();
            r.route = (String) row.get("route");
            r.doseBasis = (String) row.get("dose_basis");
            r.doseMax = (BigDecimal) row.get("dose_max");
            r.doseMin = (BigDecimal) row.get("dose_min");
            r.version = (String) row.get("version");
            r.note = (String) row.get("note");
            result.computeIfAbsent(r.drugCode, k -> new ArrayList<>()).add(r);
        }
        return result;
    }

    private List<AllergyInfo> loadAllergies(Long childId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT allergen, severity FROM child_allergy WHERE child_id=?", childId);
        List<AllergyInfo> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            AllergyInfo a = new AllergyInfo();
            a.allergen = (String) row.get("allergen");
            a.severity = ((Number) row.get("severity")).intValue();
            result.add(a);
        }
        return result;
    }
}
