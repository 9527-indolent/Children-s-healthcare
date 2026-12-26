package com.childcare.demo.drug;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class DoseCheckResult {
    public int level;
    public String levelCode;
    public String levelLabel;
    public String message;
    public List<Map<String, Object>> rules = new ArrayList<>();
    public Set<String> ruleIds = new LinkedHashSet<>();
    public String ruleVersion;
}
