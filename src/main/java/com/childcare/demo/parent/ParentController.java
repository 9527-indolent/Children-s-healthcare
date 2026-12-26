package com.childcare.demo.parent;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.RequireRole;
import com.childcare.demo.common.UserContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/parent")
@RequireRole({"PARENT"})
public class ParentController {
    private final ParentService parentService;
    private final NotificationService notificationService;

    public ParentController(ParentService parentService, NotificationService notificationService) {
        this.parentService = parentService;
        this.notificationService = notificationService;
    }

    public static class BindRequest {
        public String archiveNo;
        public String phoneLast4;
    }

    @GetMapping("/home")
    public ApiResult<Map<String, Object>> home() {
        return ApiResult.ok(parentService.home(UserContext.require()));
    }

    @GetMapping("/children/{id}/visits")
    public ApiResult<List<Map<String, Object>>> visits(@PathVariable Long id) {
        return ApiResult.ok(parentService.visits(id, UserContext.require()));
    }

    @GetMapping("/children/{id}/reports")
    public ApiResult<List<Map<String, Object>>> reports(@PathVariable Long id) {
        return ApiResult.ok(parentService.reports(id, UserContext.require()));
    }

    @GetMapping("/notices")
    public ApiResult<Map<String, Object>> notices() {
        Long parentId = UserContext.require().id();
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("items", notificationService.list(parentId));
        out.put("unread", notificationService.unread(parentId));
        return ApiResult.ok(out);
    }

    @PostMapping("/notices/{id}/read")
    public ApiResult<Void> readNotice(@PathVariable Long id) {
        notificationService.markRead(UserContext.require().id(), id);
        return ApiResult.ok(null);
    }

    @PostMapping("/notices/read-all")
    public ApiResult<Map<String, Object>> readAllNotices() {
        int count = notificationService.markAllRead(UserContext.require().id());
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("count", count);
        return ApiResult.ok(out);
    }

    @PostMapping("/binding")
    public ApiResult<Map<String, Object>> bind(@RequestBody BindRequest request) {
        return ApiResult.ok(parentService.bind(request.archiveNo, request.phoneLast4, UserContext.require()));
    }
}
