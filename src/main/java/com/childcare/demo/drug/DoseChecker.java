package com.childcare.demo.drug;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * 纯业务规则的用药安全校验器，不依赖数据库与 Spring，便于单元测试。
 */
public final class DoseChecker {
    private static final BigDecimal HARD_RATIO = new BigDecimal("1.2");
    private static final BigDecimal WARN_RATIO = BigDecimal.ONE;

    private DoseChecker() {
    }

    public static DoseCheckResult check(List<DoseItem> items, int ageMonths, BigDecimal weightKg,
                                        Map<String, DrugInfo> drugs, Map<String, List<DrugRule>> rulesByDrug,
                                        List<AllergyInfo> allergies, String ruleVersion) {
        DoseCheckResult result = new DoseCheckResult();
        result.ruleVersion = ruleVersion;
        if (items == null || items.isEmpty()) {
            result.level = 1;
            result.levelCode = "WARN";
            result.levelLabel = "软提示";
            result.message = "未填写处方药品";
            return result;
        }
        Map<String, Integer> categoryLevels = new HashMap<>();
        for (DoseItem item : items) {
            DrugInfo drug = drugs.get(item.drugCode);
            if (drug == null) {
                addRule(result, "UNKNOWN_DRUG", 2, null, null, null, "药品不存在",
                        "无法识别的药品编码：" + item.drugCode, "请重新选择药品");
                continue;
            }
            String route = item.route == null || item.route.isBlank() ? drug.route : item.route;
            List<DrugRule> candidates = rulesByDrug.getOrDefault(item.drugCode, List.of()).stream()
                    .filter(r -> r.route == null || r.route.equals(route)).toList();
            DrugRule rule = candidates.stream()
                    .filter(r -> r.ageMin <= ageMonths && ageMonths <= r.ageMax)
                    .min(Comparator.comparing(r -> r.doseMax == null ? new BigDecimal("999999") : r.doseMax))
                    .orElse(null);
            if (rule == null && !candidates.isEmpty()) {
                rule = candidates.stream().filter(r -> r.ageMin <= ageMonths)
                        .max(Comparator.comparingInt(r -> r.ageMin))
                        .orElse(candidates.stream().min(Comparator.comparingInt(r -> r.ageMin)).orElseThrow());
                addRule(result, "RULE_FALLBACK", 1, rule.ruleNo, drug, rule.doseBasis,
                        "规则缺失降级", "未找到完全匹配的年龄段规则，已按最近年龄段规则（"
                                + rule.ageMin + "–" + rule.ageMax + " 月）校验", "请核对规则库");
            }
            if (rule == null) {
                addRule(result, "RULE_MISSING", 1, null, drug, null, "缺少剂量规则",
                        "未找到该药品的剂量规则，无法完成剂量校验", "请维护药品规则");
            } else {
                if (ageMonths < rule.ageMin) {
                    addRule(result, "AGE", 2, rule.ruleNo, drug, rule.ageMin + " 月",
                            "年龄禁忌", "当前矫正月龄 " + ageMonths + " 个月，低于最小使用月龄 " + rule.ageMin + " 个月",
                            "请更换药品");
                }
                boolean weightBasis = "weight".equalsIgnoreCase(rule.doseBasis);
                BigDecimal daily = item.singleDose.multiply(BigDecimal.valueOf(item.freqPerDay));
                BigDecimal effectiveDaily = daily;
                BigDecimal maxDaily;
                if (weightBasis) {
                    if (weightKg == null || weightKg.compareTo(BigDecimal.ZERO) <= 0) {
                        addRule(result, "DATA_MISSING", 2, rule.ruleNo, drug, "weight",
                                "缺少体重", "按体重给药的规则需要儿童当前体重", "请先补录体重");
                    } else {
                        effectiveDaily = daily.divide(weightKg, 8, RoundingMode.HALF_UP);
                        maxDaily = rule.doseMax.multiply(weightKg).setScale(2, RoundingMode.HALF_UP);
                        compareDose(result, item, drug, rule, daily, effectiveDaily, rule.doseMax, maxDaily,
                                true, weightKg);
                    }
                } else {
                    maxDaily = rule.doseMax;
                    compareDose(result, item, drug, rule, daily, effectiveDaily, maxDaily, maxDaily,
                            false, weightKg);
                }
                boolean canCheckDose = !weightBasis || (weightKg != null && weightKg.compareTo(BigDecimal.ZERO) > 0);
                if (canCheckDose && rule.doseMin != null) {
                    if (effectiveDaily.compareTo(rule.doseMin) < 0) {
                        addRule(result, "DOSE_LOW", 1, rule.ruleNo, drug, rule.doseBasis,
                                "日剂量低于下限",
                                (weightBasis ? "按体重计算日剂量 " + fmt(effectiveDaily) + " " + drug.unit + "/kg/日，"
                                        + "低于下限 " + fmt(rule.doseMin) + " " + drug.unit + "/kg/日"
                                        : "日剂量 " + fmt(effectiveDaily) + " " + drug.unit + "，低于下限 " + fmt(rule.doseMin)
                                        + " " + drug.unit),
                                "请确认剂量");
                    }
                }
            }
            checkAllergy(result, item, drug, allergies);
        }
        checkDuplicates(result, items, drugs);
        if (result.level == 2) {
            result.levelCode = "BLOCK";
            result.levelLabel = "硬拦截";
            result.message = "存在硬拦截规则，处方不能提交";
        } else if (result.level == 1) {
            result.levelCode = "WARN";
            result.levelLabel = "软提示";
            result.message = "存在用药风险，请确认并填写理由后继续";
        } else {
            result.levelCode = "PASS";
            result.levelLabel = "通过";
            result.message = "用药安全校验通过";
        }
        return result;
    }

    private static void compareDose(DoseCheckResult result, DoseItem item, DrugInfo drug, DrugRule rule,
                                    BigDecimal daily, BigDecimal effectiveDaily, BigDecimal ruleMax,
                                    BigDecimal maxDaily, boolean weightBasis, BigDecimal weightKg) {
        BigDecimal ratio = effectiveDaily.divide(ruleMax, 8, RoundingMode.HALF_UP);
        String basisText = weightBasis
                ? "体重 " + fmt(weightKg) + "kg，按 " + fmt(ruleMax) + " " + drug.unit + "/kg/日计算上限 "
                + fmt(maxDaily) + " " + drug.unit + "/日"
                : "规则上限 " + fmt(ruleMax) + " " + drug.unit + "/日";
        if (ratio.compareTo(HARD_RATIO) > 0) {
            String over = ratio.subtract(BigDecimal.ONE).multiply(new BigDecimal("100"))
                    .setScale(1, RoundingMode.HALF_UP).toPlainString();
            addRule(result, "DOSE_HIGH", 2, rule.ruleNo, drug, rule.doseBasis,
                    "日剂量超出安全上限",
                    basisText + "，当前日剂量 " + fmt(daily) + " " + drug.unit + "，超出 " + over + "%",
                    "请调整剂量或更换药品");
        } else if (ratio.compareTo(WARN_RATIO) > 0) {
            String over = ratio.subtract(BigDecimal.ONE).multiply(new BigDecimal("100"))
                    .setScale(1, RoundingMode.HALF_UP).toPlainString();
            addRule(result, "DOSE_HIGH", 1, rule.ruleNo, drug, rule.doseBasis,
                    "日剂量超过上限（20% 以内）",
                    basisText + "，当前日剂量 " + fmt(daily) + " " + drug.unit + "，超出 " + over + "%",
                    "请确认临床必要性，填写理由后可继续");
        }
    }

    private static void checkAllergy(DoseCheckResult result, DoseItem item, DrugInfo drug, List<AllergyInfo> allergies) {
        if (allergies == null) {
            return;
        }
        for (AllergyInfo allergy : allergies) {
            if (allergy.allergen == null || allergy.allergen.isBlank()) {
                continue;
            }
            String allergen = allergy.allergen.toLowerCase(Locale.ROOT);
            String haystack = (nvl(drug.genericName) + " " + nvl(drug.ingredient) + " " + nvl(drug.category)
                    + " " + nvl(drug.name)).toLowerCase(Locale.ROOT);
            if (haystack.contains(allergen)) {
                if (allergy.severity >= 2) {
                    addRule(result, "ALLERGY", 2, null, drug, null, "过敏史冲突（禁用）",
                            "过敏原：" + allergy.allergen + "；药品：" + drug.name, "请更换药品并复核过敏史");
                } else {
                    addRule(result, "ALLERGY", 1, null, drug, null, "过敏史冲突（慎用）",
                            "过敏原：" + allergy.allergen + "；药品：" + drug.name, "请确认后继续");
                }
            }
        }
    }

    private static void checkDuplicates(DoseCheckResult result, List<DoseItem> items, Map<String, DrugInfo> drugs) {
        Map<String, List<DrugInfo>> byIngredient = new LinkedHashMap<>();
        Map<String, Set<String>> categoryIngredients = new LinkedHashMap<>();
        Map<String, String> categoryNames = new LinkedHashMap<>();
        for (DoseItem item : items) {
            DrugInfo drug = drugs.get(item.drugCode);
            if (drug == null) {
                continue;
            }
            String ingredient = nvl(drug.ingredient).toLowerCase(Locale.ROOT);
            if (!ingredient.isBlank()) {
                byIngredient.computeIfAbsent(ingredient, k -> new ArrayList<>()).add(drug);
            }
            String category = nvl(drug.category).toLowerCase(Locale.ROOT);
            if (!category.isBlank()) {
                categoryIngredients.computeIfAbsent(category, k -> new LinkedHashSet<>()).add(ingredient);
                categoryNames.putIfAbsent(category, drug.category);
            }
        }
        for (Map.Entry<String, List<DrugInfo>> entry : byIngredient.entrySet()) {
            if (entry.getValue().size() > 1) {
                DrugInfo first = entry.getValue().get(0);
                addRule(result, "DUPLICATE", 2, null, first, null, "重复用药",
                        "同一成分「" + first.ingredient + "」出现 " + entry.getValue().size() + " 次",
                        "请删除重复药品");
            }
        }
        for (Map.Entry<String, Set<String>> entry : categoryIngredients.entrySet()) {
            if (entry.getValue().size() > 1) {
                String names = entry.getValue().stream().limit(4).reduce((a, b) -> a + "、" + b).orElse("");
                addRule(result, "SAME_CATEGORY", 1, null, null, null, "同类药物叠加",
                        "同一治疗类别「" + categoryNames.get(entry.getKey()) + "」包含不同成分：" + names,
                        "请评估联合用药风险");
            }
        }
    }

    private static void addRule(DoseCheckResult result, String type, int level, String ruleNo, DrugInfo drug,
                                String basis, String title, String detail, String suggestion) {
        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put("type", type);
        rule.put("level", level);
        rule.put("levelLabel", level >= 2 ? "硬拦截" : "软提示");
        rule.put("ruleNo", ruleNo);
        rule.put("drugCode", drug == null ? null : drug.code);
        rule.put("drugName", drug == null ? null : drug.name);
        rule.put("title", title);
        rule.put("detail", detail);
        rule.put("suggestion", suggestion);
        rule.put("basis", basis);
        result.rules.add(rule);
        if (ruleNo != null && !ruleNo.isBlank()) {
            result.ruleIds.add(ruleNo);
        }
        result.level = Math.max(result.level, level);
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }

    private static String fmt(BigDecimal value) {
        if (value == null) {
            return "";
        }
        return value.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
