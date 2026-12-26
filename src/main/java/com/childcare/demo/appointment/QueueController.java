package com.childcare.demo.appointment;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.RequireRole;
import com.childcare.demo.common.UserContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/queue")
@RequireRole({"NURSE"})
public class QueueController {
    private final QueueService queueService;

    public QueueController(QueueService queueService) {
        this.queueService = queueService;
    }

    public static class NextRequest {
        public Long doctorId;
    }

    @GetMapping
    public ApiResult<List<Map<String, Object>>> list(@RequestParam(name = "doctorId") Long doctorId) {
        return ApiResult.ok(queueService.list(doctorId, UserContext.require()));
    }

    @PostMapping("/next")
    public ApiResult<Map<String, Object>> next(@RequestBody NextRequest request) {
        return ApiResult.ok(queueService.next(request.doctorId, UserContext.require()));
    }

    @PostMapping("/{id}/skip")
    public ApiResult<Map<String, Object>> skip(@PathVariable Long id) {
        return ApiResult.ok(queueService.skip(id, UserContext.require()));
    }

    @PostMapping("/{id}/requeue")
    public ApiResult<Map<String, Object>> requeue(@PathVariable Long id) {
        return ApiResult.ok(queueService.requeue(id, UserContext.require()));
    }
}
