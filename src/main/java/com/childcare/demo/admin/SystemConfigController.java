package com.childcare.demo.admin;

import com.childcare.demo.common.ApiResult;
import com.childcare.demo.common.RequireRole;
import com.childcare.demo.common.UserContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequireRole({"SYS_ADMIN"})
public class SystemConfigController {
    private final SystemConfigService systemConfigService;

    public SystemConfigController(SystemConfigService systemConfigService) {
        this.systemConfigService = systemConfigService;
    }

    public static class DictRequest {
        public String dictType;
        public String dictCode;
        public String dictLabel;
        public Integer sortNo;
        public Integer status;
    }

    public static class DictUpdateRequest {
        public String dictLabel;
        public Integer sortNo;
        public Integer status;
    }

    public static class ParamRequest {
        public String paramKey;
        public String paramName;
        public String paramValue;
        public String description;
    }

    @GetMapping("/dicts")
    public ApiResult<List<Map<String, Object>>> dicts(
            @RequestParam(name = "type", required = false) String type) {
        return ApiResult.ok(systemConfigService.dicts(type));
    }

    @PostMapping("/dicts")
    public ApiResult<Map<String, Object>> createDict(@RequestBody DictRequest request) {
        return ApiResult.ok(systemConfigService.createDict(request.dictType, request.dictCode, request.dictLabel,
                request.sortNo, request.status, UserContext.require()));
    }

    @PutMapping("/dicts/{id}")
    public ApiResult<Map<String, Object>> updateDict(@PathVariable Long id, @RequestBody DictUpdateRequest request) {
        return ApiResult.ok(systemConfigService.updateDict(id, request.dictLabel, request.sortNo,
                request.status, UserContext.require()));
    }

    @DeleteMapping("/dicts/{id}")
    public ApiResult<Map<String, Object>> deleteDict(@PathVariable Long id) {
        return ApiResult.ok(systemConfigService.deleteDict(id, UserContext.require()));
    }

    @GetMapping("/params")
    public ApiResult<List<Map<String, Object>>> params() {
        return ApiResult.ok(systemConfigService.params());
    }

    @PostMapping("/params")
    public ApiResult<Map<String, Object>> saveParam(@RequestBody ParamRequest request) {
        return ApiResult.ok(systemConfigService.saveParam(request.paramKey, request.paramName,
                request.paramValue, request.description, UserContext.require()));
    }

    @DeleteMapping("/params/{key}")
    public ApiResult<Map<String, Object>> deleteParam(@PathVariable String key) {
        return ApiResult.ok(systemConfigService.deleteParam(key, UserContext.require()));
    }
}
