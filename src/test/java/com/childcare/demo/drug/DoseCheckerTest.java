package com.childcare.demo.drug;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DoseCheckerTest {

    private static DrugInfo drug(String code, String name, String ingredient, String category) {
        DrugInfo d = new DrugInfo();
        d.code = code;
        d.name = name;
        d.genericName = ingredient;
        d.ingredient = ingredient;
        d.category = category;
        d.spec = "测试规格";
        d.unit = "mg";
        d.route = "口服";
        return d;
    }

    private static DrugRule rule(String code, String ruleNo, int ageMin, int ageMax, String basis,
                                 String max, String min) {
        DrugRule r = new DrugRule();
        r.drugCode = code;
        r.ruleNo = ruleNo;
        r.ageMin = ageMin;
        r.ageMax = ageMax;
        r.route = "口服";
        r.doseBasis = basis;
        r.doseMax = max == null ? null : new BigDecimal(max);
        r.doseMin = min == null ? null : new BigDecimal(min);
        r.version = "TEST";
        return r;
    }

    private static DoseItem item(String code, String dose, int freq) {
        DoseItem i = new DoseItem();
        i.drugCode = code;
        i.singleDose = new BigDecimal(dose);
        i.freqPerDay = freq;
        i.days = 3;
        i.route = "口服";
        return i;
    }

    private static AllergyInfo allergy(String allergen, int severity) {
        AllergyInfo a = new AllergyInfo();
        a.allergen = allergen;
        a.severity = severity;
        return a;
    }

    private static Map<String, DrugInfo> drugs(DrugInfo... list) {
        Map<String, DrugInfo> map = new HashMap<>();
        for (DrugInfo d : list) {
            map.put(d.code, d);
        }
        return map;
    }

    private static Map<String, List<DrugRule>> rules(DrugRule... list) {
        Map<String, List<DrugRule>> map = new HashMap<>();
        for (DrugRule r : list) {
            map.computeIfAbsent(r.drugCode, k -> new ArrayList<>()).add(r);
        }
        return map;
    }

    private static DoseCheckResult check(List<DoseItem> items, int ageMonths, String weight,
                                         Map<String, DrugInfo> drugMap, Map<String, List<DrugRule>> ruleMap,
                                         List<AllergyInfo> allergies) {
        return DoseChecker.check(items, ageMonths, weight == null ? null : new BigDecimal(weight),
                drugMap, ruleMap, allergies == null ? List.of() : allergies, "TEST");
    }

    private static boolean hasType(DoseCheckResult result, String type) {
        return result.rules.stream().anyMatch(r -> type.equals(r.get("type")));
    }

    private static final DrugInfo IBU = drug("IBU", "布洛芬混悬液", "布洛芬", "解热镇痛药");
    private static final DrugInfo PARA = drug("PARA", "对乙酰氨基酚混悬液", "对乙酰氨基酚", "解热镇痛药");
    private static final DrugInfo AMOX = drug("AMOX", "阿莫西林胶囊", "阿莫西林", "青霉素类抗生素");
    private static final DrugInfo SMECTA = drug("SMECTA", "蒙脱石散", "蒙脱石", "止泻药");
    static {
        SMECTA.unit = "g";
    }
    private static final DrugRule IBU_RULE = rule("IBU", "R-IBU", 6, 144, "weight", "30", "10");
    private static final DrugRule PARA_RULE = rule("PARA", "R-PARA", 3, 144, "weight", "60", "30");
    private static final DrugRule AMOX_RULE = rule("AMOX", "R-AMOX", 3, 144, "weight", "100", "20");
    private static final DrugRule SMECTA_RULE = rule("SMECTA", "R-SMECTA", 24, 144, "age", "9", "3");

    @Test
    void exactUpperLimitPasses() {
        DoseCheckResult r = check(List.of(item("IBU", "100", 3)), 24, "10",
                drugs(IBU), rules(IBU_RULE), List.of());
        assertEquals(0, r.level);
        assertEquals("PASS", r.levelCode);
    }

    @Test
    void slightlyOverLimitWarns() {
        DoseCheckResult r = check(List.of(item("IBU", "110", 3)), 24, "10",
                drugs(IBU), rules(IBU_RULE), List.of());
        assertEquals(1, r.level);
        assertTrue(hasType(r, "DOSE_HIGH"));
    }

    @Test
    void exactlyTwentyPercentOverWarns() {
        DoseCheckResult r = check(List.of(item("IBU", "120", 3)), 24, "10",
                drugs(IBU), rules(IBU_RULE), List.of());
        assertEquals(1, r.level);
        assertTrue(hasType(r, "DOSE_HIGH"));
    }

    @Test
    void overTwentyPercentBlocks() {
        DoseCheckResult r = check(List.of(item("IBU", "121", 3)), 24, "10",
                drugs(IBU), rules(IBU_RULE), List.of());
        assertEquals(2, r.level);
        assertTrue(hasType(r, "DOSE_HIGH"));
    }

    @Test
    void weightBasisBelowLowerLimitWarns() {
        DoseCheckResult r = check(List.of(item("IBU", "30", 3)), 24, "10",
                drugs(IBU), rules(IBU_RULE), List.of());
        assertEquals(1, r.level);
        assertTrue(hasType(r, "DOSE_LOW"));
    }

    @Test
    void ageBasisPasses() {
        DoseCheckResult r = check(List.of(item("SMECTA", "4", 1)), 36, "12",
                drugs(SMECTA), rules(SMECTA_RULE), List.of());
        assertEquals(0, r.level);
    }

    @Test
    void ageBasisOverLimitWarns() {
        DoseCheckResult r = check(List.of(item("SMECTA", "10", 1)), 36, "12",
                drugs(SMECTA), rules(SMECTA_RULE), List.of());
        assertEquals(1, r.level);
        assertTrue(hasType(r, "DOSE_HIGH"));
    }

    @Test
    void ageBasisOverTwentyPercentBlocks() {
        DoseCheckResult r = check(List.of(item("SMECTA", "11", 1)), 36, "12",
                drugs(SMECTA), rules(SMECTA_RULE), List.of());
        assertEquals(2, r.level);
        assertTrue(hasType(r, "DOSE_HIGH"));
    }

    @Test
    void ageBelowMinimumBlocks() {
        DrugInfo ageDrug = drug("AGE", "测试年龄药品", "测试成分", "测试类别");
        DrugRule ageRule = rule("AGE", "R-AGE", 6, 144, "age", "100", "0");
        DoseCheckResult r = check(List.of(item("AGE", "10", 1)), 4, "8",
                drugs(ageDrug), rules(ageRule), List.of());
        assertEquals(2, r.level);
        assertTrue(hasType(r, "AGE"));
        assertTrue(hasType(r, "RULE_FALLBACK"));
    }

    @Test
    void ageAtMinimumPasses() {
        DrugInfo ageDrug = drug("AGE", "测试年龄药品", "测试成分", "测试类别");
        DrugRule ageRule = rule("AGE", "R-AGE", 6, 144, "age", "100", "0");
        DoseCheckResult r = check(List.of(item("AGE", "10", 1)), 6, "8",
                drugs(ageDrug), rules(ageRule), List.of());
        assertEquals(0, r.level);
    }

    @Test
    void allergySeverityTwoBlocks() {
        DoseCheckResult r = check(List.of(item("AMOX", "250", 3)), 24, "10",
                drugs(AMOX), rules(AMOX_RULE), List.of(allergy("阿莫西林", 2)));
        assertEquals(2, r.level);
        assertTrue(hasType(r, "ALLERGY"));
    }

    @Test
    void allergySeverityOneWarns() {
        DoseCheckResult r = check(List.of(item("AMOX", "250", 3)), 24, "10",
                drugs(AMOX), rules(AMOX_RULE), List.of(allergy("阿莫西林", 1)));
        assertEquals(1, r.level);
        assertTrue(hasType(r, "ALLERGY"));
    }

    @Test
    void allergyMatchingCategoryBlocks() {
        DoseCheckResult r = check(List.of(item("AMOX", "250", 3)), 24, "10",
                drugs(AMOX), rules(AMOX_RULE), List.of(allergy("青霉素类", 2)));
        assertEquals(2, r.level);
        assertTrue(hasType(r, "ALLERGY"));
    }

    @Test
    void duplicateIngredientBlocks() {
        DoseCheckResult r = check(List.of(item("IBU", "100", 3), item("IBU", "100", 3)), 24, "10",
                drugs(IBU), rules(IBU_RULE), List.of());
        assertEquals(2, r.level);
        assertTrue(hasType(r, "DUPLICATE"));
    }

    @Test
    void sameCategoryDifferentIngredientWarns() {
        DoseCheckResult r = check(List.of(item("IBU", "100", 3), item("PARA", "100", 1)), 24, "10",
                drugs(IBU, PARA), rules(IBU_RULE, PARA_RULE), List.of());
        assertEquals(1, r.level);
        assertTrue(hasType(r, "SAME_CATEGORY"));
    }

    @Test
    void missingRuleWarns() {
        DrugInfo noRule = drug("NORULE", "无规则药品", "无规则成分", "测试类别");
        DoseCheckResult r = check(List.of(item("NORULE", "10", 1)), 24, "10",
                drugs(noRule), rules(), List.of());
        assertEquals(1, r.level);
        assertTrue(hasType(r, "RULE_MISSING"));
    }

    @Test
    void fallbackRuleWarns() {
        DrugInfo fb = drug("FB", "跨年龄段药品", "FB成分", "测试类别");
        DrugRule r1 = rule("FB", "R-FB-1", 0, 5, "age", "100", null);
        DrugRule r2 = rule("FB", "R-FB-2", 12, 24, "age", "100", null);
        DoseCheckResult r = check(List.of(item("FB", "10", 1)), 8, "10",
                drugs(fb), rules(r1, r2), List.of());
        assertEquals(1, r.level);
        assertTrue(hasType(r, "RULE_FALLBACK"));
    }

    @Test
    void strictestRuleChosen() {
        DrugInfo st = drug("ST", "严格规则药品", "ST成分", "测试类别");
        DrugRule strict = rule("ST", "R-ST-STRICT", 6, 144, "weight", "30", null);
        DrugRule loose = rule("ST", "R-ST-LOOSE", 6, 144, "weight", "100", null);
        DoseCheckResult r = check(List.of(item("ST", "110", 3)), 24, "10",
                drugs(st), rules(strict, loose), List.of());
        assertEquals(1, r.level);
        assertTrue(r.ruleIds.contains("R-ST-STRICT"));
    }

    @Test
    void hardPrecedenceOverWarn() {
        DoseCheckResult r = check(List.of(item("IBU", "110", 3), item("AMOX", "250", 3)), 24, "10",
                drugs(IBU, AMOX), rules(IBU_RULE, AMOX_RULE), List.of(allergy("阿莫西林", 2)));
        assertEquals(2, r.level);
    }

    @Test
    void missingWeightBlocks() {
        DoseCheckResult r = check(List.of(item("IBU", "100", 3)), 24, null,
                drugs(IBU), rules(IBU_RULE), List.of());
        assertEquals(2, r.level);
        assertTrue(hasType(r, "DATA_MISSING"));
        assertFalse(hasType(r, "DOSE_LOW"));
    }

    @Test
    void unknownDrugBlocks() {
        DoseCheckResult r = check(List.of(item("UNKNOWN", "10", 1)), 24, "10",
                drugs(IBU), rules(IBU_RULE), List.of());
        assertEquals(2, r.level);
        assertTrue(hasType(r, "UNKNOWN_DRUG"));
    }

    @Test
    void ageBasisBelowLowerLimitWarns() {
        DoseCheckResult r = check(List.of(item("SMECTA", "2", 1)), 36, "12",
                drugs(SMECTA), rules(SMECTA_RULE), List.of());
        assertEquals(1, r.level);
        assertTrue(hasType(r, "DOSE_LOW"));
    }

    @Test
    void emptyItemsWarns() {
        DoseCheckResult r = check(List.of(), 24, "10", drugs(IBU), rules(IBU_RULE), List.of());
        assertEquals(1, r.level);
        assertEquals("未填写处方药品", r.message);
    }
}
