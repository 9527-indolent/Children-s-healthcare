package com.childcare.demo.growth;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.CurrentUser;
import com.childcare.demo.common.RequireRole;
import com.childcare.demo.common.UserContext;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/growth")
public class GrowthController {
    private final GrowthService growthService;

    public GrowthController(GrowthService growthService) {
        this.growthService = growthService;
    }

    public static class RecordRequest {
        public String measureDate;
        public Double heightCm;
        public Double weightKg;
        public Double headCm;
    }

    @GetMapping("/children/{childId}/curve")
    @RequireRole({"NURSE", "DOCTOR", "PARENT"})
    public ApiResult<Map<String, Object>> curve(@PathVariable Long childId,
                                                @RequestParam(defaultValue = "height") String indicator) {
        return ApiResult.ok(growthService.curve(childId, indicator, UserContext.require()));
    }

    @PostMapping("/children/{childId}/records")
    @RequireRole({"NURSE", "DOCTOR"})
    public ApiResult<Map<String, Object>> record(@PathVariable Long childId, @RequestBody RecordRequest request) {
        CurrentUser user = UserContext.require();
        return ApiResult.ok(growthService.saveRecord(childId, request.measureDate, request.heightCm,
                request.weightKg, request.headCm, user));
    }

    @PostMapping("/children/{childId}/records/withdraw-latest")
    @RequireRole({"NURSE", "DOCTOR"})
    public ApiResult<Map<String, Object>> withdrawLatest(@PathVariable Long childId) {
        return ApiResult.ok(growthService.withdrawLatest(childId, UserContext.require()));
    }
}
