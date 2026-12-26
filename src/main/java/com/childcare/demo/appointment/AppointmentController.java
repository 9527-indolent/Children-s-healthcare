package com.childcare.demo.appointment;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.CurrentUser;
import com.childcare.demo.common.RequireRole;
import com.childcare.demo.common.UserContext;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AppointmentController {
    private final AppointmentService appointmentService;

    public AppointmentController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    public static class BookRequest {
        public Long childId;
        public Long slotId;
    }

    public static class CancelRequest {
        public String reason;
    }

    public static class SigninRequest {
        public BigDecimal temperature;
        public Integer heartRate;
        public Integer respRate;
        public Integer triageLevel;
        public String note;
    }

    public static class StartRequest {
        public Long appointmentId;
    }

    @GetMapping("/slots")
    @RequireRole({"PARENT", "NURSE", "DOCTOR", "DEPT_ADMIN", "SYS_ADMIN"})
    public ApiResult<List<Map<String, Object>>> slots(@RequestParam(defaultValue = "7") int days) {
        return ApiResult.ok(appointmentService.slots(days));
    }

    @PostMapping("/appointments")
    @RequireRole({"PARENT"})
    public ApiResult<Map<String, Object>> book(@RequestBody BookRequest request) {
        CurrentUser user = UserContext.require();
        return ApiResult.ok(appointmentService.book(request.childId, request.slotId, user));
    }

    @PostMapping("/appointments/{id}/cancel")
    @RequireRole({"PARENT"})
    public ApiResult<Map<String, Object>> cancel(@PathVariable Long id, @RequestBody(required = false) CancelRequest request) {
        return ApiResult.ok(appointmentService.cancel(id, request == null ? null : request.reason, UserContext.require()));
    }

    @GetMapping("/nurse/workbench")
    @RequireRole({"NURSE"})
    public ApiResult<Map<String, Object>> nurseWorkbench() {
        return ApiResult.ok(appointmentService.nurseWorkbench(UserContext.require()));
    }

    @GetMapping("/doctor/workbench")
    @RequireRole({"DOCTOR"})
    public ApiResult<Map<String, Object>> doctorWorkbench() {
        return ApiResult.ok(appointmentService.doctorWorkbench(UserContext.require()));
    }

    @PostMapping("/appointments/{id}/signin")
    @RequireRole({"NURSE"})
    public ApiResult<Map<String, Object>> signin(@PathVariable Long id,
                                                 @RequestBody(required = false) SigninRequest request) {
        SigninRequest body = request == null ? new SigninRequest() : request;
        return ApiResult.ok(appointmentService.signin(id, body.temperature, body.heartRate, body.respRate,
                body.triageLevel, body.note, UserContext.require()));
    }

    @PostMapping("/consultations/start")
    @RequireRole({"DOCTOR"})
    public ApiResult<Map<String, Object>> start(@RequestBody StartRequest request) {
        return ApiResult.ok(appointmentService.startConsult(request.appointmentId, UserContext.require()));
    }
}
