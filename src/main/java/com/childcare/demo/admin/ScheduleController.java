package com.childcare.demo.admin;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.RequireRole;
import com.childcare.demo.common.UserContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequireRole({"DEPT_ADMIN"})
public class ScheduleController {
    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    public static class SaveSlotRequest {
        public Integer total;
    }

    public static class UpsertRequest {
        public Long doctorId;
        public String date;
        public String period;
        public Integer total;
    }

    @GetMapping("/doctors")
    public ApiResult<List<Map<String, Object>>> doctors() {
        return ApiResult.ok(scheduleService.doctors(UserContext.require()));
    }

    @GetMapping("/schedules")
    public ApiResult<List<Map<String, Object>>> schedules(
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to) {
        return ApiResult.ok(scheduleService.list(from, to, UserContext.require()));
    }

    @PostMapping("/schedules")
    public ApiResult<Map<String, Object>> upsert(@RequestBody UpsertRequest request) {
        return ApiResult.ok(scheduleService.upsertSchedule(request.doctorId, request.date, request.period,
                request.total, UserContext.require()));
    }

    @PutMapping("/slots/{id}")
    public ApiResult<Map<String, Object>> saveSlot(@PathVariable Long id, @RequestBody SaveSlotRequest request) {
        return ApiResult.ok(scheduleService.saveSlot(id, request.total, UserContext.require()));
    }
}
