package com.childcare.demo.admin;

import com.childcare.demo.common.AuditService;
import com.childcare.demo.common.BizException;
import com.childcare.demo.common.CurrentUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ScheduleService {
    private static final List<String> PERIODS = List.of(
            "08:30-09:00", "09:00-09:30", "09:30-10:00", "10:00-10:30");
    private final JdbcTemplate jdbc;
    private final AuditService auditService;

    public ScheduleService(JdbcTemplate jdbc, AuditService auditService) {
        this.jdbc = jdbc;
        this.auditService = auditService;
    }

    public List<Map<String, Object>> doctors(CurrentUser user) {
        return jdbc.queryForList(
                "SELECT id, real_name AS doctorName, dept_id AS deptId FROM user_account "
                        + "WHERE role_code='DOCTOR' AND status=1 AND dept_id=? ORDER BY id", user.deptId());
    }

    public List<Map<String, Object>> list(String fromText, String toText, CurrentUser user) {
        LocalDate today = LocalDate.now();
        LocalDate from = parseDate(fromText, today);
        LocalDate to = parseDate(toText, today.plusDays(6));
        if (to.isBefore(from)) {
            throw BizException.badRequest("结束日期不能早于开始日期");
        }
        if (from.plusDays(31).isBefore(to)) {
            throw BizException.badRequest("一次最多查询 31 天的排班");
        }
        return jdbc.queryForList(
                "SELECT s.id AS scheduleId, s.doctor_id AS doctorId, u.real_name AS doctorName, "
                        + "s.dept_id AS deptId, DATE_FORMAT(s.work_date,'%Y-%m-%d') AS workDate, s.period, "
                        + "s.total, sl.id AS slotId, sl.total AS slotTotal, sl.remain, sl.version "
                        + "FROM schedule s JOIN user_account u ON u.id=s.doctor_id "
                        + "LEFT JOIN slot sl ON sl.doctor_id=s.doctor_id AND sl.work_date=s.work_date "
                        + "AND sl.period=s.period "
                        + "WHERE s.dept_id=? AND s.work_date BETWEEN ? AND ? "
                        + "ORDER BY s.work_date, s.doctor_id, s.period", user.deptId(), from, to);
    }

    @Transactional
    public Map<String, Object> saveSlot(Long slotId, Integer total, CurrentUser user) {
        if (slotId == null || total == null || total < 0 || total > 99) {
            throw BizException.badRequest("号源总数应为 0 至 99");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT sl.id, sl.schedule_id, sl.doctor_id, sl.dept_id, DATE_FORMAT(sl.work_date,'%Y-%m-%d') AS workDate, "
                        + "sl.period, sl.total AS oldTotal, sl.remain, sl.version, u.real_name AS doctorName "
                        + "FROM slot sl JOIN user_account u ON u.id=sl.doctor_id WHERE sl.id=?", slotId);
        if (rows.isEmpty()) {
            throw BizException.notFound("号源不存在");
        }
        Map<String, Object> slot = rows.get(0);
        if (((Number) slot.get("dept_id")).longValue() != user.deptId()) {
            throw BizException.forbidden("只能维护本科室号源");
        }
        LocalDate workDate = LocalDate.parse(slot.get("workDate").toString());
        if (workDate.isBefore(LocalDate.now())) {
            throw BizException.badRequest("不能修改过去的号源");
        }
        int oldTotal = ((Number) slot.get("oldTotal")).intValue();
        int oldRemain = ((Number) slot.get("remain")).intValue();
        int consumed = oldTotal - oldRemain;
        if (total < consumed) {
            throw BizException.conflict("该时段已有 " + consumed + " 个已占用号源，总数不能小于 " + consumed);
        }
        int newRemain = total - consumed;
        jdbc.update("UPDATE slot SET total=?, remain=?, version=version+1 WHERE id=?", total, newRemain, slotId);
        jdbc.update("UPDATE schedule SET total=? WHERE id=?", total, slot.get("schedule_id"));
        auditService.log(user, "SCHEDULE_UPDATE", slot.get("doctorName") + " " + slot.get("workDate") + " " + slot.get("period"),
                "SUCCESS", "号源总数 " + oldTotal + " -> " + total + "，剩余 " + newRemain);
        return slotSummary(slotId);
    }

    @Transactional
    public Map<String, Object> upsertSchedule(Long doctorId, String dateText, String period, Integer total, CurrentUser user) {
        if (doctorId == null || dateText == null || period == null || total == null) {
            throw BizException.badRequest("医生、日期、时段和号源总数不能为空");
        }
        if (total < 0 || total > 99) {
            throw BizException.badRequest("号源总数应为 0 至 99");
        }
        if (!PERIODS.contains(period)) {
            throw BizException.badRequest("时段不在可预约时段内");
        }
        LocalDate date;
        try {
            date = LocalDate.parse(dateText);
        } catch (Exception e) {
            throw BizException.badRequest("日期格式应为 yyyy-MM-dd");
        }
        if (date.isBefore(LocalDate.now())) {
            throw BizException.badRequest("不能创建过去的排班");
        }
        if (date.isAfter(LocalDate.now().plusDays(60))) {
            throw BizException.badRequest("最多可维护未来 60 天的排班");
        }
        List<Map<String, Object>> doctors = jdbc.queryForList(
                "SELECT id, real_name FROM user_account WHERE id=? AND role_code='DOCTOR' AND status=1 AND dept_id=?",
                doctorId, user.deptId());
        if (doctors.isEmpty()) {
            throw BizException.badRequest("只能维护本科室在职医生的排班");
        }
        String doctorName = (String) doctors.get(0).get("real_name");
        List<Map<String, Object>> schedules = jdbc.queryForList(
                "SELECT id, total FROM schedule WHERE doctor_id=? AND work_date=? AND period=?",
                doctorId, date, period);
        long scheduleId;
        if (schedules.isEmpty()) {
            jdbc.update("INSERT INTO schedule(doctor_id,dept_id,work_date,period,total) VALUES (?,?,?,?,?)",
                    doctorId, user.deptId(), date, period, total);
            scheduleId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } else {
            scheduleId = ((Number) schedules.get(0).get("id")).longValue();
        }
        List<Map<String, Object>> slots = jdbc.queryForList(
                "SELECT id, total, remain FROM slot WHERE doctor_id=? AND work_date=? AND period=?",
                doctorId, date, period);
        if (slots.isEmpty()) {
            jdbc.update("INSERT INTO slot(schedule_id,doctor_id,dept_id,work_date,period,total,remain,version) "
                            + "VALUES (?,?,?,?,?,?,?,0)",
                    scheduleId, doctorId, user.deptId(), date, period, total, total);
        } else {
            Map<String, Object> slot = slots.get(0);
            int oldTotal = ((Number) slot.get("total")).intValue();
            int oldRemain = ((Number) slot.get("remain")).intValue();
            int consumed = oldTotal - oldRemain;
            if (total < consumed) {
                throw BizException.conflict("该时段已有 " + consumed + " 个已占用号源，总数不能小于 " + consumed);
            }
            jdbc.update("UPDATE slot SET schedule_id=?, total=?, remain=?, version=version+1 WHERE id=?",
                    scheduleId, total, total - consumed, slot.get("id"));
        }
        jdbc.update("UPDATE schedule SET total=? WHERE id=?", total, scheduleId);
        auditService.log(user, "SCHEDULE_UPDATE", doctorName + " " + date + " " + period, "SUCCESS",
                "新增或调整排班，号源总数 " + total);
        return scheduleSummary(scheduleId);
    }

    private Map<String, Object> slotSummary(Long slotId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT sl.id AS slotId, sl.schedule_id AS scheduleId, sl.doctor_id AS doctorId, "
                        + "u.real_name AS doctorName, DATE_FORMAT(sl.work_date,'%Y-%m-%d') AS workDate, "
                        + "sl.period, sl.total, sl.remain, sl.version "
                        + "FROM slot sl JOIN user_account u ON u.id=sl.doctor_id WHERE sl.id=?", slotId);
        return rows.isEmpty() ? new LinkedHashMap<>() : rows.get(0);
    }

    private Map<String, Object> scheduleSummary(Long scheduleId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT s.id AS scheduleId, s.doctor_id AS doctorId, u.real_name AS doctorName, "
                        + "DATE_FORMAT(s.work_date,'%Y-%m-%d') AS workDate, s.period, s.total, "
                        + "sl.id AS slotId, sl.remain, sl.version "
                        + "FROM schedule s JOIN user_account u ON u.id=s.doctor_id "
                        + "LEFT JOIN slot sl ON sl.doctor_id=s.doctor_id AND sl.work_date=s.work_date "
                        + "AND sl.period=s.period WHERE s.id=?", scheduleId);
        return rows.isEmpty() ? new LinkedHashMap<>() : rows.get(0);
    }

    private LocalDate parseDate(String text, LocalDate defaultValue) {
        if (text == null || text.isBlank()) {
            return defaultValue;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (Exception e) {
            throw BizException.badRequest("日期格式应为 yyyy-MM-dd");
        }
    }
}
