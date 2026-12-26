package com.childcare.demo.common;

public record CurrentUser(Long id, String username, String realName, String roleCode, Long deptId) {
}
