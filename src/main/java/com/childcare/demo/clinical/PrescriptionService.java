package com.childcare.demo.clinical;

import com.childcare.demo.common.AuditService;
import com.childcare.demo.common.BizException;
import com.childcare.demo.common.CurrentUser;
import com.childcare.demo.drug.DoseItem;
import com.childcare.demo.drug.DrugCheckService;
import com.childcare.demo.drug.DrugInfo;
import com.childcare.demo.parent.NotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PrescriptionService {
    private final JdbcTemplate jdbc;
    private final DrugCheckService drugCheckService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    public PrescriptionService(JdbcTemplate jdbc, DrugCheckService drugCheckService,
                               AuditService auditService, ObjectMapper objectMapper,
                               NotificationService notificationService) {
        this.jdbc = jdbc;
        this.drugCheckService = drugCheckService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.notificationService = notificationService;
    }

    public Map<String, Object> check(Long childId, List<DoseItem> items, CurrentUser user) {
        if (childId == null) {
            throw BizException.badRequest("儿童标识不能为空");
        }
        return drugCheckService.check(childId, items, user);
    }

    @Transactional
    public Map<String, Object> submit(Long visitId, List<DoseItem> items, String overrideReason, CurrentUser user) {
        List<Map<String, Object>> visits = jdbc.queryForList(
                "SELECT id, child_id, doctor_id, status FROM visit_record WHERE id=?", visitId);
        if (visits.isEmpty()) {
            throw BizException.notFound("就诊记录不存在");
        }
        Map<String, Object> visit = visits.get(0);
        long doctorId = ((Number) visit.get("doctor_id")).longValue();
        if (!user.id().equals(doctorId)) {
            throw BizException.forbidden("只能为自己接诊的就诊记录提交处方");
        }
        if (((Number) visit.get("status")).intValue() != 0) {
            throw BizException.badRequest("就诊已结束，不能继续提交处方");
        }
        long childId = ((Number) visit.get("child_id")).longValue();
        Map<String, Object> check = drugCheckService.check(childId, items, user);
        int level = ((Number) check.get("level")).intValue();
        if (level >= 2) {
            throw BizException.conflict("处方存在硬拦截规则，不能提交：" + check.get("message"));
        }
        String reason = overrideReason == null ? null : overrideReason.trim();
        if (level == 1 && (reason == null || reason.isBlank())) {
            throw BizException.badRequest("存在软提示规则，请填写继续用药理由");
        }
        if (reason != null && reason.length() > 290) {
            throw BizException.badRequest("理由过长，最多 290 个字符");
        }
        if (level == 0) {
            reason = null;
        }
        String detail;
        try {
            detail = objectMapper.writeValueAsString(check);
        } catch (Exception e) {
            detail = String.valueOf(check);
        }
        jdbc.update("INSERT INTO prescription(visit_id,doctor_id,check_level,rule_ver,override_reason,check_detail,status) "
                        + "VALUES (?,?,?,?,?,?,1)",
                visitId, doctorId, level, check.get("ruleVersion"), reason, detail);
        Long prescId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        int sort = 0;
        for (DoseItem item : items) {
            jdbc.update("INSERT INTO prescription_item(presc_id,drug_code,single_dose,dose_unit,freq_per_day,days,route,sort_no) "
                            + "VALUES (?,?,?,?,?,?,?,?)",
                    prescId, item.drugCode, item.singleDose, item.doseUnit, item.freqPerDay, item.days,
                    item.route, sort++);
        }
        auditService.log(user, "PRESCRIPTION_SUBMIT", "visit:" + visitId, "SUCCESS",
                "提交处方 #" + prescId + "，校验级别：" + check.get("levelLabel")
                        + (reason == null ? "" : "；放行理由：" + reason));
        if (notificationService.medicationReminderEnabled() && items != null && !items.isEmpty()) {
            Map<String, DrugInfo> drugs = drugCheckService.loadDrugs();
            StringBuilder content = new StringBuilder("请按医嘱用药：");
            int index = 0;
            for (DoseItem item : items) {
                DrugInfo drug = drugs.get(item.drugCode);
                if (index++ > 0) {
                    content.append("；");
                }
                content.append(drug == null ? item.drugCode : drug.name)
                        .append(" 每次 ").append(item.singleDose).append(item.doseUnit)
                        .append("，每日 ").append(item.freqPerDay).append(" 次，共 ")
                        .append(item.days).append(" 天");
            }
            content.append("。如出现不适请及时就医。");
            notificationService.notifyParents(childId, "MEDICATION", "用药提醒", content.toString(),
                    "prescription", prescId);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("prescriptionId", prescId);
        out.put("visitId", visitId);
        out.put("checkLevel", level);
        out.put("levelCode", check.get("levelCode"));
        out.put("levelLabel", check.get("levelLabel"));
        out.put("message", check.get("message"));
        out.put("overrideReason", reason);
        return out;
    }
}
