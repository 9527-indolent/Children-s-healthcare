package com.childcare.demo.drug;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.RequireRole;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class DrugController {
    private final DrugCheckService drugCheckService;

    public DrugController(DrugCheckService drugCheckService) {
        this.drugCheckService = drugCheckService;
    }

    @GetMapping("/drugs")
    @RequireRole({"DOCTOR", "NURSE"})
    public ApiResult<List<Map<String, Object>>> drugs() {
        return ApiResult.ok(drugCheckService.listDrugs());
    }
}
