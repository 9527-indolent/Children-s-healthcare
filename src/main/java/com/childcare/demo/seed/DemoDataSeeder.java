package com.childcare.demo.seed;

import com.childcare.demo.appointment.AppointmentService;
import com.childcare.demo.common.AgeUtil;
import com.childcare.demo.common.AuditService;
import com.childcare.demo.common.CurrentUser;
import com.childcare.demo.common.PasswordService;
import com.childcare.demo.growth.GrowthMath;
import com.childcare.demo.growth.GrowthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Component
@Order(10)
public class DemoDataSeeder implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private final JdbcTemplate jdbc;
    private final PasswordService passwordService;
    private final GrowthService growthService;
    private final AppointmentService appointmentService;
    private final AuditService auditService;

    public DemoDataSeeder(JdbcTemplate jdbc, PasswordService passwordService,
                          GrowthService growthService, AppointmentService appointmentService,
                          AuditService auditService) {
        this.jdbc = jdbc;
        this.passwordService = passwordService;
        this.growthService = growthService;
        this.appointmentService = appointmentService;
        this.auditService = auditService;
    }

    @Override
    public void run(String... args) {
        seedDepartments();
        seedDicts();
        seedParams();
        if (count("user_account") == 0) {
            seedUsers();
        }
        ensureAdditionalUsers();
        ensureChildDepartments();
        if (count("role_permission") == 0) {
            seedPermissions();
        }
        jdbc.update("INSERT IGNORE INTO role_permission(role_code,permission_code,permission_name,data_scope,sort_no) "
                + "VALUES ('SYS_ADMIN','drug:rule','药品规则管理','全院',5)");
        if (count("child_archive") == 0) {
            seedChildren();
        }
        ensureSecondDeptDemoData();
        if (count("drug_info") == 0) {
            seedDrugs();
        }
        if (count("drug_dose_rule") == 0) {
            seedRules();
        }
        if (count("growth_standard") == 0) {
            seedStandards();
        }
        if (count("growth_record") == 0) {
            seedGrowthRecords();
        }
        if (count("medical_report") == 0) {
            seedReports();
        }
        if (completedVisits() == 0) {
            seedHistoryVisits();
        }
        ensureSlots();
        ensureDemoAppointments();
        log.info("课程演示数据检查完成");
    }

    private void seedDepartments() {
        jdbc.update("INSERT IGNORE INTO dept(id,name,code,status) VALUES (1,'儿科门诊','PED',1)");
        jdbc.update("INSERT IGNORE INTO dept(id,name,code,status) VALUES (2,'儿童保健科','CHC',1)");
    }

    private void seedDicts() {
        Object[][] dicts = {
                {"report_type", "LAB", "检验报告", 1},
                {"report_type", "IMAGING", "影像报告", 2},
                {"report_type", "CHECKUP", "体检报告", 3},
                {"report_type", "OTHER", "其他报告", 4},
                {"notice_type", "APPOINTMENT", "预约提醒", 1},
                {"notice_type", "MEDICATION", "用药提醒", 2},
                {"notice_type", "FOLLOWUP", "复诊提醒", 3},
                {"notice_type", "GROWTH", "生长预警", 4},
                {"notice_type", "REPORT", "报告通知", 5}
        };
        for (Object[] d : dicts) {
            jdbc.update("INSERT IGNORE INTO sys_data_dict(dict_type,dict_code,dict_label,sort_no,status) "
                    + "VALUES (?,?,?,?,1)", d[0], d[1], d[2], d[3]);
        }
    }

    private void seedParams() {
        jdbc.update("INSERT IGNORE INTO system_param(param_key,param_name,param_value,description) "
                + "VALUES ('followup_reminder_days','复诊提醒天数','3','就诊完成后生成复诊提醒的天数')");
        jdbc.update("INSERT IGNORE INTO system_param(param_key,param_name,param_value,description) "
                + "VALUES ('medication_reminder_enabled','用药提醒开关','true','提交处方后是否生成家长站内用药提醒')");
    }

    private void ensureAdditionalUsers() {
        ensureUser("doctor3", "王医生", "DOCTOR", 2L);
        ensureUser("nurse2", "赵护士", "NURSE", 2L);
        ensureUser("parent3", "苏女士", "PARENT", 2L);
    }

    private void ensureSecondDeptDemoData() {
        List<java.util.Map<String, Object>> parentRows = jdbc.queryForList(
                "SELECT id FROM user_account WHERE username='parent3'");
        if (parentRows.isEmpty()) {
            return;
        }
        long parentId = ((Number) parentRows.get(0).get("id")).longValue();
        Integer bound = jdbc.queryForObject(
                "SELECT COUNT(*) FROM child_binding WHERE parent_id=? AND child_id=4", Integer.class, parentId);
        if (bound == null || bound == 0) {
            jdbc.update("INSERT IGNORE INTO child_binding(parent_id,child_id,relation,phone_last4) "
                    + "VALUES (?,4,'母亲','1111')", parentId);
        }
        Integer allergy = jdbc.queryForObject(
                "SELECT COUNT(*) FROM child_allergy WHERE child_id=4 AND allergen='头孢菌素类'", Integer.class);
        if (allergy == null || allergy == 0) {
            jdbc.update("INSERT INTO child_allergy(child_id,allergen,severity,source) VALUES (4,'头孢菌素类',1,'门诊诊断')");
        }
    }

    private void ensureUser(String username, String realName, String roleCode, long deptId) {
        Integer existing = jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_account WHERE username=?", Integer.class, username);
        if (existing != null && existing > 0) {
            return;
        }
        jdbc.update("INSERT INTO user_account(username,password_hash,real_name,role_code,dept_id,status) "
                        + "VALUES (?,?,?,?,?,1)",
                username, passwordService.hash("123456"), realName, roleCode, deptId);
    }

    private void ensureChildDepartments() {
        jdbc.update("UPDATE child_archive SET dept_id=2 WHERE id=4 AND name='苏糖糖'");
    }

    private long count(String table) {
        Long value = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        return value == null ? 0 : value;
    }

    private void seedUsers() {
        Object[][] users = {
                {1L, "parent1", "王女士", "PARENT"},
                {2L, "parent2", "李先生", "PARENT"},
                {3L, "nurse1", "李护士", "NURSE"},
                {4L, "doctor1", "周医生", "DOCTOR"},
                {5L, "doctor2", "林医生", "DOCTOR"},
                {6L, "deptadmin1", "张主任", "DEPT_ADMIN"},
                {7L, "sysadmin1", "系统管理员", "SYS_ADMIN"}
        };
        for (Object[] user : users) {
            jdbc.update("INSERT INTO user_account(id,username,password_hash,real_name,role_code,dept_id,status) "
                            + "VALUES (?,?,?,?,?,1,1)",
                    user[0], user[1], passwordService.hash("123456"), user[2], user[3]);
        }
        auditService.log(7L, "系统管理员", "SYS_ADMIN", "SYSTEM_INIT", "演示数据初始化", "SUCCESS",
                "初始化演示账号、儿童档案、药品规则与生长标准（演示数据）");
    }

    private void seedPermissions() {
        Object[][] permissions = {
                {"PARENT", "parent:home", "查看家长首页", "本人绑定儿童", 1},
                {"PARENT", "parent:visits", "查看就诊记录与处方", "本人绑定儿童", 2},
                {"PARENT", "parent:appointment", "预约挂号与取消", "本人绑定儿童", 3},
                {"PARENT", "parent:growth", "查看生长曲线", "本人绑定儿童", 4},
                {"PARENT", "parent:binding", "绑定与解绑儿童", "本人绑定儿童", 5},
                {"NURSE", "archive:view", "检索儿童档案", "本科室", 1},
                {"NURSE", "archive:create", "新建儿童档案与查重", "本科室", 2},
                {"NURSE", "archive:status", "档案状态维护", "本科室", 3},
                {"NURSE", "triage:signin", "签到与分诊", "本科室", 4},
                {"NURSE", "growth:record", "录入生长测量", "本科室", 5},
                {"DOCTOR", "archive:view", "查看儿童档案", "本科室", 1},
                {"DOCTOR", "consultation:start", "开始接诊", "本科室", 2},
                {"DOCTOR", "prescription:check", "处方用药校验", "本科室", 3},
                {"DOCTOR", "prescription:submit", "提交处方", "本科室", 4},
                {"DOCTOR", "growth:record", "录入生长测量", "本科室", 5},
                {"DEPT_ADMIN", "drug:rule", "维护药品剂量规则", "本科室", 1},
                {"DEPT_ADMIN", "audit:view", "查看操作日志", "本科室", 2},
                {"DEPT_ADMIN", "stats:view", "查看门诊统计", "本科室", 3},
                {"SYS_ADMIN", "user:manage", "账号管理", "全院", 1},
                {"SYS_ADMIN", "role:manage", "角色权限管理", "全院", 2},
                {"SYS_ADMIN", "audit:view", "查看操作日志", "全院", 3},
                {"SYS_ADMIN", "system:param", "系统参数维护", "全院", 4},
                {"SYS_ADMIN", "drug:rule", "药品规则管理", "全院", 5}
        };
        for (Object[] p : permissions) {
            jdbc.update("INSERT INTO role_permission(role_code,permission_code,permission_name,data_scope,sort_no) "
                    + "VALUES (?,?,?,?,?)", p[0], p[1], p[2], p[3], p[4]);
        }
    }

    private void seedChildren() {
        Object[][] children = {
                {1L, "4401202306000001", "陈小满", "F", "2023-06-15", 39, "王女士", "13800001234", 95.6, 14.59, 1, 1},
                {2L, "4401202503000001", "林一一", "M", "2025-03-10", 38, "李先生", "13900005678", 81.9, 11.12, 1, 1},
                {3L, "4401202409000001", "周豆豆", "M", "2024-09-01", 34, "周女士", "13700009012", 86.6, 12.44, 1, 1},
                {4L, "4401202608000001", "苏糖糖", "F", "2026-08-01", 40, "苏先生", "13600001111", 66.0, 7.5, 0, 2}
        };
        for (Object[] c : children) {
            jdbc.update("INSERT INTO child_archive(id,archive_no,name,sex,birth_date,birth_week,guardian_name,"
                            + "guardian_phone,height_cm,weight_kg,status,dept_id,created_at,updated_at) "
                            + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,NOW(),NOW())",
                    c[0], c[1], c[2], c[3], LocalDate.parse(c[4].toString()), c[5], c[6], c[7], c[8], c[9], c[10], c[11]);
        }
        Object[][] allergies = {
                {1L, "阿莫西林", 2, "家长申报"},
                {2L, "头孢菌素类", 1, "门诊诊断"},
                {3L, "青霉素类", 2, "门诊诊断"}
        };
        for (Object[] a : allergies) {
            jdbc.update("INSERT INTO child_allergy(child_id,allergen,severity,source) VALUES (?,?,?,?)",
                    a[0], a[1], a[2], a[3]);
        }
        Object[][] histories = {
                {1L, "过敏性鼻炎", "2025-04-10", "反复鼻塞、打喷嚏"},
                {2L, "婴儿湿疹", "2025-08-01", "面颊部皮疹，已缓解"},
                {3L, "早产儿随访", "2024-09-01", "出生孕周 34 周，出生体重 2.1kg"}
        };
        for (Object[] h : histories) {
            jdbc.update("INSERT INTO medical_history(child_id,disease,diag_date,note) VALUES (?,?,?,?)",
                    h[0], h[1], LocalDate.parse(h[2].toString()), h[3]);
        }
        jdbc.update("INSERT INTO child_binding(parent_id,child_id,relation,phone_last4) VALUES (1,1,'母亲','1234')");
        jdbc.update("INSERT INTO child_binding(parent_id,child_id,relation,phone_last4) VALUES (2,2,'父亲','5678')");
    }

    private void seedDrugs() {
        Object[][] drugs = {
                {1L, "IBU", "布洛芬混悬液", "布洛芬", "解热镇痛药", "布洛芬", "100ml:2g", "mg", "口服"},
                {2L, "PARA", "对乙酰氨基酚混悬液", "对乙酰氨基酚", "解热镇痛药", "对乙酰氨基酚", "100ml:2.4g", "mg", "口服"},
                {3L, "AMOX", "阿莫西林胶囊", "阿莫西林", "青霉素类抗生素", "阿莫西林", "0.25g×24粒", "mg", "口服"},
                {4L, "CEFIX", "头孢克肟颗粒", "头孢克肟", "头孢菌素类抗生素", "头孢克肟", "50mg×6袋", "mg", "口服"},
                {5L, "CEFACLOR", "头孢克洛干混悬剂", "头孢克洛", "头孢菌素类抗生素", "头孢克洛", "0.125g×6袋", "mg", "口服"},
                {6L, "SMECTA", "蒙脱石散", "蒙脱石", "止泻药", "蒙脱石", "3g×10袋", "g", "口服"},
                {7L, "PROBIO", "枯草杆菌二联活菌颗粒", "枯草杆菌二联活菌", "微生态制剂", "枯草杆菌二联活菌", "1g×10袋", "g", "口服"},
                {8L, "AZITHRO", "阿奇霉素干混悬剂", "阿奇霉素", "大环内酯类抗生素", "阿奇霉素", "0.1g×6袋", "mg", "口服"}
        };
        for (Object[] d : drugs) {
            jdbc.update("INSERT INTO drug_info(id,drug_code,name,generic_name,category,ingredient,spec,unit,route,status) "
                    + "VALUES (?,?,?,?,?,?,?,?,?,1)", d[0], d[1], d[2], d[3], d[4], d[5], d[6], d[7], d[8]);
        }
    }

    private void seedRules() {
        List<Object[]> rules = new ArrayList<>();
        String v = "V2026.1";
        rules.add(new Object[]{"IBU", "R-IBU-01", 6, 144, "口服", "weight", 30, 10, v,
                "布洛芬 5–10 mg/kg/次，每日不超过 4 次；演示版按 30 mg/kg/日上限校验"});
        rules.add(new Object[]{"PARA", "R-PARA-01", 3, 144, "口服", "weight", 60, 30, v,
                "对乙酰氨基酚 10–15 mg/kg/次，日剂量不超过 60 mg/kg"});
        rules.add(new Object[]{"AMOX", "R-AMOX-01", 3, 144, "口服", "weight", 100, 20, v,
                "阿莫西林 20–40 mg/kg/日，分 3 次；演示版上限按 100 mg/kg/日"});
        rules.add(new Object[]{"CEFIX", "R-CEFIX-01", 6, 144, "口服", "weight", 8, 3, v,
                "头孢克肟 3–8 mg/kg/日"});
        rules.add(new Object[]{"CEFACLOR", "R-CEFACLOR-01", 1, 144, "口服", "weight", 40, 20, v,
                "头孢克洛 20–40 mg/kg/日，分 3 次"});
        rules.add(new Object[]{"SMECTA", "R-SMECTA-01", 0, 11, "口服", "age", 3, 1, v,
                "1 岁以下：每日 1 袋（3g）"});
        rules.add(new Object[]{"SMECTA", "R-SMECTA-02", 12, 23, "口服", "age", 6, 3, v,
                "1–2 岁：每日 1–2 袋"});
        rules.add(new Object[]{"SMECTA", "R-SMECTA-03", 24, 144, "口服", "age", 9, 3, v,
                "2 岁以上：每日 2–3 袋"});
        rules.add(new Object[]{"PROBIO", "R-PROBIO-01", 0, 144, "口服", "age", 2, 0.5, v,
                "每日 0.5–2g"});
        rules.add(new Object[]{"AZITHRO", "R-AZITHRO-01", 6, 144, "口服", "weight", 10, 5, v,
                "阿奇霉素 5–10 mg/kg/日"});
        for (Object[] r : rules) {
            jdbc.update("INSERT INTO drug_dose_rule(drug_code,rule_no,age_min,age_max,route,dose_basis,dose_max,"
                            + "dose_min,version,note) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    r[0], r[1], r[2], r[3], r[4], r[5], r[6], r[7], r[8], r[9]);
        }
    }

    private void seedReports() {
        Object[][] reports = {
                {1L, "LAB20261201001", "LAB", "血常规检查", "2026-12-01", 1L,
                        "白细胞 9.8×10^9/L，中性粒细胞比例 68%，淋巴细胞比例 26%",
                        "血红蛋白 118 g/L，血小板 236×10^9/L；C 反应蛋白 12 mg/L",
                        "提示轻度炎症反应，请结合临床症状复查。"},
                {1L, "IMG20261202001", "IMAGING", "胸部正位片", "2026-12-02", 1L,
                        "双肺纹理增粗，未见明显斑片状实变影",
                        "心影大小形态正常，双侧膈面光滑，肋膈角锐利",
                        "考虑支气管炎改变，请结合临床。"},
                {2L, "LAB20261128001", "LAB", "C 反应蛋白与血常规", "2026-11-28", 1L,
                        "白细胞 7.2×10^9/L，中性粒细胞比例 55%",
                        "C 反应蛋白 6 mg/L，血红蛋白 126 g/L，血小板 248×10^9/L",
                        "各项指标大致正常，建议按医嘱观察。"}
        };
        for (Object[] r : reports) {
            jdbc.update("INSERT INTO medical_report(child_id,report_no,report_type,title,report_date,dept_id,"
                            + "summary,findings,conclusion,status) VALUES (?,?,?,?,?,?,?,?,?,1)",
                    r[0], r[1], r[2], r[3], LocalDate.parse(r[4].toString()), r[5], r[6], r[7], r[8]);
        }
    }

    private void seedStandards() {
        int[] ages = {0, 3, 6, 9, 12, 18, 24, 36, 48, 60, 72, 84, 96, 108, 120};
        double[] heightM = {50.0, 61.4, 67.6, 72.0, 75.7, 82.3, 87.1, 96.1, 103.3, 110.0, 116.4, 122.6, 128.6, 134.3, 139.6};
        double[] heightF = {49.1, 60.3, 66.4, 70.8, 74.5, 80.9, 85.7, 94.6, 101.8, 108.5, 114.8, 120.8, 126.6, 132.3, 137.7};
        double[] weightM = {3.3, 6.4, 7.9, 8.9, 9.6, 10.9, 12.2, 14.3, 16.3, 18.3, 20.5, 23.0, 26.0, 29.0, 33.0};
        double[] weightF = {3.2, 5.8, 7.3, 8.2, 8.9, 10.2, 11.5, 13.9, 16.1, 18.2, 20.7, 23.5, 26.7, 30.4, 35.0};
        double[] headM = {34.5, 40.5, 43.3, 45.0, 46.1, 47.4, 48.3, 49.5, 50.3, 50.8, 51.2, 51.5, 51.8, 52.0, 52.2};
        double[] headF = {33.9, 39.5, 42.1, 43.8, 44.9, 46.2, 47.2, 48.4, 49.2, 49.7, 50.1, 50.4, 50.7, 50.9, 51.1};
        String sql = "INSERT INTO growth_standard(sex,month_age,indicator,p3,p50,p97,l,m,s,version) VALUES (?,?,?,?,?,?,?,?,?,?)";
        List<Object[]> batch = new ArrayList<>();
        for (int month = 0; month <= 120; month++) {
            addStandardBatch(batch, "M", month, "height", interpolate(ages, heightM, month), 0.045);
            addStandardBatch(batch, "F", month, "height", interpolate(ages, heightF, month), 0.045);
            addStandardBatch(batch, "M", month, "weight", interpolate(ages, weightM, month), 0.11);
            addStandardBatch(batch, "F", month, "weight", interpolate(ages, weightF, month), 0.11);
            addStandardBatch(batch, "M", month, "head", interpolate(ages, headM, month), 0.03);
            addStandardBatch(batch, "F", month, "head", interpolate(ages, headF, month), 0.03);
        }
        jdbc.batchUpdate(sql, batch);
    }

    private void addStandardBatch(List<Object[]> batch, String sex, int month, String indicator, double m, double s) {
        double p3 = m * (1 + GrowthMath.Z_P3 * s);
        double p97 = m * (1 + GrowthMath.Z_P97 * s);
        batch.add(new Object[]{sex, month, indicator, round(p3, 2), round(m, 2), round(p97, 2),
                BigDecimal.ONE, round(m, 3), new BigDecimal(String.valueOf(s)), GrowthService.VERSION});
    }

    private double interpolate(int[] xs, double[] ys, int x) {
        if (x <= xs[0]) {
            return ys[0];
        }
        for (int i = 1; i < xs.length; i++) {
            if (x <= xs[i]) {
                double ratio = (x - xs[i - 1]) / (double) (xs[i] - xs[i - 1]);
                return ys[i - 1] + ratio * (ys[i] - ys[i - 1]);
            }
        }
        return ys[ys.length - 1];
    }

    private double round(double v, int scale) {
        return BigDecimal.valueOf(v).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }

    private void seedGrowthRecords() {
        List<java.util.Map<String, Object>> children = jdbc.queryForList(
                "SELECT id, sex, birth_date FROM child_archive ORDER BY id");
        int[] ages = {3, 6, 9, 12, 18, 24, 30, 36};
        for (java.util.Map<String, Object> child : children) {
            long childId = ((Number) child.get("id")).longValue();
            String sex = (String) child.get("sex");
            LocalDate birth = LocalDate.parse(child.get("birth_date").toString());
            int currentAge = AgeUtil.monthsBetween(birth, LocalDate.now());
            for (int age : ages) {
                if (age > currentAge) {
                    continue;
                }
                LocalDate measureDate = birth.plusMonths(age);
                double height = standardMedian(sex, "height", age) * 0.995;
                double weight = standardMedian(sex, "weight", age) * 1.02;
                double head = standardMedian(sex, "head", age);
                growthService.seedRecord(childId, measureDate, round(height, 1), round(weight, 2), round(head, 1));
            }
        }
    }

    private double standardMedian(String sex, String indicator, int month) {
        List<Double> values = jdbc.queryForList(
                "SELECT m FROM growth_standard WHERE sex=? AND indicator=? AND month_age=? AND version=?",
                Double.class, sex, indicator, month, GrowthService.VERSION);
        return values.isEmpty() ? 0 : values.get(0);
    }

    private long completedVisits() {
        Long value = jdbc.queryForObject("SELECT COUNT(*) FROM visit_record WHERE status=1", Long.class);
        return value == null ? 0 : value;
    }

    private void seedHistoryVisits() {
        java.time.LocalDateTime visit1Time = java.time.LocalDateTime.now().minusDays(10)
                .withHour(10).withMinute(15).withSecond(0).withNano(0);
        jdbc.update("INSERT INTO visit_record(child_id,doctor_id,appointment_id,chief_complaint,diagnosis,status,"
                        + "visit_time,completed_at) VALUES (1,4,NULL,'发热伴咳嗽3天','急性上呼吸道感染',1,?,?)",
                visit1Time, visit1Time.plusMinutes(25));
        long visit1 = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        insertHistoryPrescription(visit1, 4, 0, null, visit1Time,
                new Object[][]{{"IBU", new BigDecimal("100"), "mg", 3, 3, "口服"},
                        {"PROBIO", new BigDecimal("1"), "g", 1, 3, "口服"}});

        java.time.LocalDateTime visit2Time = java.time.LocalDateTime.now().minusDays(12)
                .withHour(15).withMinute(30).withSecond(0).withNano(0);
        jdbc.update("INSERT INTO visit_record(child_id,doctor_id,appointment_id,chief_complaint,diagnosis,status,"
                        + "visit_time,completed_at) VALUES (2,4,NULL,'咳嗽伴流涕2天','急性支气管炎',1,?,?)",
                visit2Time, visit2Time.plusMinutes(20));
        long visit2 = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        insertHistoryPrescription(visit2, 4, 1, "家长既往使用无不适，知情同意", visit2Time,
                new Object[][]{{"CEFIX", new BigDecimal("25"), "mg", 3, 3, "口服"},
                        {"IBU", new BigDecimal("80"), "mg", 3, 3, "口服"}});
    }

    private void insertHistoryPrescription(long visitId, long doctorId, int checkLevel, String reason,
                                           java.time.LocalDateTime createdAt, Object[][] items) {
        jdbc.update("INSERT INTO prescription(visit_id,doctor_id,check_level,rule_ver,override_reason,status,created_at) "
                        + "VALUES (?,?,?,?,?,1,?)",
                visitId, doctorId, checkLevel, "V2026.1", reason, createdAt);
        long prescId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        int sort = 0;
        for (Object[] item : items) {
            jdbc.update("INSERT INTO prescription_item(presc_id,drug_code,single_dose,dose_unit,freq_per_day,days,route,sort_no) "
                            + "VALUES (?,?,?,?,?,?,?,?)",
                    prescId, item[0], item[1], item[2], item[3], item[4], item[5], sort++);
        }
    }

    private void ensureSlots() {
        List<java.util.Map<String, Object>> doctors = jdbc.queryForList(
                "SELECT id, dept_id FROM user_account WHERE role_code='DOCTOR' ORDER BY id");
        String[] periods = {"08:30-09:00", "09:00-09:30", "09:30-10:00", "10:00-10:30"};
        for (int offset = 0; offset < 7; offset++) {
            LocalDate date = LocalDate.now().plusDays(offset);
            for (java.util.Map<String, Object> doctor : doctors) {
                long doctorId = ((Number) doctor.get("id")).longValue();
                long deptId = ((Number) doctor.get("dept_id")).longValue();
                for (String period : periods) {
                    Integer existing = jdbc.queryForObject(
                            "SELECT COUNT(*) FROM slot WHERE doctor_id=? AND work_date=? AND period=?",
                            Integer.class, doctorId, date, period);
                    if (existing != null && existing > 0) {
                        continue;
                    }
                    int total = doctorId == 4L ? 5 : 4;
                    jdbc.update("INSERT IGNORE INTO schedule(doctor_id,dept_id,work_date,period,total) VALUES (?,?,?,?,?)",
                            doctorId, deptId, date, period, total);
                    Long scheduleId = jdbc.queryForObject(
                            "SELECT id FROM schedule WHERE doctor_id=? AND work_date=? AND period=?",
                            Long.class, doctorId, date, period);
                    jdbc.update("INSERT INTO slot(schedule_id,doctor_id,dept_id,work_date,period,total,remain,version) "
                            + "VALUES (?,?,?,?,?,?,?,0)", scheduleId, doctorId, deptId, date, period, total, total);
                }
            }
        }
    }

    private void ensureDemoAppointments() {
        CurrentUser parent1 = new CurrentUser(1L, "parent1", "王女士", "PARENT", 1L);
        CurrentUser parent2 = new CurrentUser(2L, "parent2", "李先生", "PARENT", 1L);
        CurrentUser nurse = new CurrentUser(3L, "nurse1", "李护士", "NURSE", 1L);
        try {
            if (activeAppointments(1L) == 0) {
                Long slotId = findSlot("09:00-09:30");
                if (slotId != null) {
                    var booked = appointmentService.book(1L, slotId, parent1);
                    appointmentService.signin(((Number) booked.get("appointmentId")).longValue(),
                            new BigDecimal("36.7"), 104, 22, 4, "咳嗽伴低热", nurse);
                }
            }
            if (activeAppointments(2L) == 0) {
                Long slotId = findSlot("08:30-09:00");
                if (slotId != null) {
                    appointmentService.book(2L, slotId, parent2);
                }
            }
            if (activeAppointments(4L) == 0) {
                Long doctor3Id = userId("doctor3");
                CurrentUser parent3 = currentUser("parent3");
                CurrentUser nurse2 = currentUser("nurse2");
                Long slotId = doctor3Id == null ? null : findSlotForDoctor(doctor3Id, "10:00-10:30");
                if (slotId != null && parent3 != null && nurse2 != null) {
                    var booked = appointmentService.book(4L, slotId, parent3);
                    appointmentService.signin(((Number) booked.get("appointmentId")).longValue(),
                            new BigDecimal("36.8"), 102, 23, 4, "儿童保健科演示", nurse2);
                }
            }
            List<Long> pendingChild1 = jdbc.queryForList(
                    "SELECT a.id FROM appointment a JOIN slot s ON s.id=a.slot_id "
                            + "WHERE a.child_id=1 AND a.status=1 AND s.work_date=CURDATE() ORDER BY a.id LIMIT 1",
                    Long.class);
            if (!pendingChild1.isEmpty()) {
                appointmentService.signin(pendingChild1.get(0), new BigDecimal("36.7"), 104, 22, 4,
                        "咳嗽伴低热", nurse);
            }
        } catch (Exception e) {
            log.warn("初始化今日演示预约时出现问题：{}", e.getMessage());
        }
    }

    private int activeAppointments(long childId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM appointment a JOIN slot s ON s.id=a.slot_id "
                        + "WHERE a.child_id=? AND s.work_date=CURDATE() AND a.status IN (1,2,3)",
                Integer.class, childId);
        return count == null ? 0 : count;
    }

    private Long findSlot(String preferredPeriod) {
        List<Long> ids = jdbc.queryForList(
                "SELECT s.id FROM slot s WHERE s.doctor_id=4 AND s.work_date=CURDATE() AND s.remain>0 "
                        + "ORDER BY FIELD(s.period, ?, '08:30-09:00', '09:00-09:30', '09:30-10:00', '10:00-10:30'), s.id LIMIT 1",
                Long.class, preferredPeriod);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private Long findSlotForDoctor(long doctorId, String preferredPeriod) {
        List<Long> ids = jdbc.queryForList(
                "SELECT s.id FROM slot s WHERE s.doctor_id=? AND s.work_date=CURDATE() AND s.remain>0 "
                        + "ORDER BY FIELD(s.period, ?, '08:30-09:00', '09:00-09:30', '09:30-10:00', '10:00-10:30'), s.id LIMIT 1",
                Long.class, doctorId, preferredPeriod);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private Long userId(String username) {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM user_account WHERE username=?", Long.class, username);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private CurrentUser currentUser(String username) {
        List<java.util.Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, username, real_name, role_code, dept_id FROM user_account WHERE username=?", username);
        if (rows.isEmpty()) {
            return null;
        }
        java.util.Map<String, Object> row = rows.get(0);
        return new CurrentUser(((Number) row.get("id")).longValue(), (String) row.get("username"),
                (String) row.get("real_name"), (String) row.get("role_code"),
                ((Number) row.get("dept_id")).longValue());
    }
}
