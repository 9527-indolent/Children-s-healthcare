package com.childcare.demo.archive;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.CurrentUser;
import com.childcare.demo.common.RequireRole;
import com.childcare.demo.common.UserContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ArchiveController {
    private final ArchiveService archiveService;

    public ArchiveController(ArchiveService archiveService) {
        this.archiveService = archiveService;
    }

    public static class DedupeRequest {
        public String name;
        public String sex;
        public String birthDate;
        public String guardianPhone;
    }

    public static class ArchiveRequest {
        public String name;
        public String sex;
        public String birthDate;
        public Integer birthWeek;
        public String guardianName;
        public String guardianPhone;
        public Double heightCm;
        public Double weightKg;
        public List<Map<String, Object>> allergies;
        public List<Map<String, Object>> histories;
        public boolean force;
    }

    public static class StatusRequest {
        public Integer status;
        public String reason;
    }

    public static class AllergyRequest {
        public String allergen;
        public Integer severity;
        public String source;
    }

    public static class HistoryRequest {
        public String disease;
        public String diagDate;
        public String note;
    }

    @GetMapping("/archives")
    @RequireRole({"NURSE", "DOCTOR", "DEPT_ADMIN", "SYS_ADMIN"})
    public ApiResult<List<Map<String, Object>>> list(@RequestParam(required = false) String keyword) {
        return ApiResult.ok(archiveService.list(keyword, UserContext.require()));
    }

    @GetMapping("/children")
    @RequireRole({"NURSE", "DOCTOR", "DEPT_ADMIN", "SYS_ADMIN"})
    public ApiResult<List<Map<String, Object>>> children() {
        return ApiResult.ok(archiveService.allChildren(UserContext.require()));
    }

    @PostMapping("/archives/dedupe")
    @RequireRole({"NURSE", "DOCTOR", "DEPT_ADMIN", "SYS_ADMIN"})
    public ApiResult<List<Map<String, Object>>> dedupe(@RequestBody DedupeRequest request) {
        return ApiResult.ok(archiveService.dedupe(request.name, request.sex, request.birthDate,
                request.guardianPhone, UserContext.require()));
    }

    @PostMapping("/archives")
    @RequireRole({"NURSE", "SYS_ADMIN"})
    public ApiResult<Map<String, Object>> create(@RequestBody ArchiveRequest request,
                                                 @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        CurrentUser user = UserContext.require();
        return ApiResult.ok(archiveService.create(request.name, request.sex, request.birthDate, request.birthWeek,
                request.guardianName, request.guardianPhone, request.heightCm, request.weightKg,
                request.allergies, request.histories, request.force, idempotencyKey, user));
    }

    @GetMapping("/archives/{id}")
    @RequireRole({"NURSE", "DOCTOR", "DEPT_ADMIN", "SYS_ADMIN"})
    public ApiResult<Map<String, Object>> detail(@PathVariable Long id) {
        archiveService.assertStaffAccess(id, UserContext.require());
        return ApiResult.ok(archiveService.detail(id));
    }

    @PostMapping("/archives/{id}/status")
    @RequireRole({"NURSE", "SYS_ADMIN"})
    public ApiResult<Map<String, Object>> status(@PathVariable Long id, @RequestBody StatusRequest request) {
        if (request.status == null) {
            throw new com.childcare.demo.common.BizException(400, "目标状态不能为空");
        }
        return ApiResult.ok(archiveService.changeStatus(id, request.status, request.reason, UserContext.require()));
    }

    @PostMapping("/archives/{id}/allergies")
    @RequireRole({"NURSE", "DOCTOR"})
    public ApiResult<Map<String, Object>> addAllergy(@PathVariable Long id, @RequestBody AllergyRequest request) {
        return ApiResult.ok(archiveService.addAllergy(id, request.allergen, request.severity, request.source,
                UserContext.require()));
    }

    @PostMapping("/archives/{id}/histories")
    @RequireRole({"NURSE", "DOCTOR"})
    public ApiResult<Map<String, Object>> addHistory(@PathVariable Long id, @RequestBody HistoryRequest request) {
        return ApiResult.ok(archiveService.addHistory(id, request.disease, request.diagDate, request.note,
                UserContext.require()));
    }
}
