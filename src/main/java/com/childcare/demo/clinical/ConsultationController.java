package com.childcare.demo.clinical;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.RequireRole;
import com.childcare.demo.common.UserContext;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/visits")
@RequireRole({"DOCTOR"})
public class ConsultationController {
    private final ConsultationService consultationService;

    public ConsultationController(ConsultationService consultationService) {
        this.consultationService = consultationService;
    }

    public static class VisitRequest {
        public String chiefComplaint;
        public String diagnosis;
    }

    @GetMapping("/{id}")
    public ApiResult<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResult.ok(consultationService.visitDetail(id, UserContext.require()));
    }

    @PutMapping("/{id}")
    public ApiResult<Map<String, Object>> update(@PathVariable Long id, @RequestBody VisitRequest request) {
        return ApiResult.ok(consultationService.updateVisit(id, request.chiefComplaint, request.diagnosis,
                UserContext.require()));
    }

    @PostMapping("/{id}/complete")
    public ApiResult<Map<String, Object>> complete(@PathVariable Long id) {
        return ApiResult.ok(consultationService.complete(id, UserContext.require()));
    }
}
