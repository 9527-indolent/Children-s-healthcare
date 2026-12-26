package com.childcare.demo.clinical;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.CurrentUser;
import com.childcare.demo.common.RequireRole;
import com.childcare.demo.common.UserContext;
import com.childcare.demo.drug.DoseItem;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/prescriptions")
public class PrescriptionController {
    private final PrescriptionService prescriptionService;

    public PrescriptionController(PrescriptionService prescriptionService) {
        this.prescriptionService = prescriptionService;
    }

    public static class ItemDto {
        public String drugCode;
        public BigDecimal singleDose;
        public String doseUnit;
        public Integer freqPerDay;
        public Integer days;
        public String route;
    }

    public static class CheckRequest {
        public Long childId;
        public List<ItemDto> items;
    }

    public static class SubmitRequest {
        public Long visitId;
        public List<ItemDto> items;
        public String overrideReason;
    }

    @PostMapping("/check")
    @RequireRole({"DOCTOR"})
    public ApiResult<Map<String, Object>> check(@RequestBody CheckRequest request) {
        CurrentUser user = UserContext.require();
        return ApiResult.ok(prescriptionService.check(request.childId, toItems(request.items), user));
    }

    @PostMapping("/submit")
    @RequireRole({"DOCTOR"})
    public ApiResult<Map<String, Object>> submit(@RequestBody SubmitRequest request) {
        CurrentUser user = UserContext.require();
        return ApiResult.ok(prescriptionService.submit(request.visitId, toItems(request.items), request.overrideReason, user));
    }

    private static List<DoseItem> toItems(List<ItemDto> dtos) {
        if (dtos == null || dtos.isEmpty()) {
            return List.of();
        }
        List<DoseItem> items = new ArrayList<>();
        for (ItemDto dto : dtos) {
            DoseItem item = new DoseItem();
            item.drugCode = dto.drugCode;
            item.singleDose = dto.singleDose;
            item.doseUnit = dto.doseUnit;
            item.freqPerDay = dto.freqPerDay;
            item.days = dto.days;
            item.route = dto.route;
            items.add(item);
        }
        return items;
    }
}
