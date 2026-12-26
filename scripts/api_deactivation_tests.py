#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
系统管理员注销账号专项接口验证。
运行方式：先启动 8081 端口的测试实例（childcare_demo_test），再执行本脚本。
本脚本独立于原 40 条集成/确认测试，用于验证账号注销权限、状态与会话失效。
"""
import json
import os
import sys
import time

from api_integration_tests import OUT_DIR, call, data_of, login

RESULTS = []


def record(case_id, title, expected, ok, actual):
    item = {
        "id": case_id,
        "module": "账号注销",
        "title": title,
        "expected": expected,
        "actual": actual,
        "passed": bool(ok),
    }
    RESULTS.append(item)
    print(("PASS " if ok else "FAIL ") + case_id + " " + title + ("" if ok else " -> " + actual))


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    sys_admin = login("sysadmin1")
    dept_admin = login("deptadmin1")
    parent = login("parent1")

    suffix = time.strftime("%m%d%H%M%S")
    username = "cancel" + suffix
    password = "Test@123456"
    st, p, _ = call("POST", "/api/auth/register", body={
        "username": username, "realName": "注销测试家长", "password": password, "confirmPassword": password
    })
    target = data_of(st, p) or {}
    target_id = target.get("id")
    st, p, _ = call("POST", "/api/auth/login", body={"username": username, "password": password})
    target_token = (data_of(st, p) or {}).get("token")
    if not target_id or not target_token:
        raise RuntimeError("注销测试账号准备失败: %s %s" % (st, p))

    # D-01 家长和科室管理员都不能注销账号
    st1, p1, _ = call("POST", "/api/admin/users/%s/deactivate" % target_id, token=parent)
    st2, p2, _ = call("POST", "/api/admin/users/%s/deactivate" % target_id, token=dept_admin)
    st3, p3, _ = call("GET", "/api/auth/me", token=target_token)
    ok = st1 == 403 and st2 == 403 and st3 == 200
    record("D-01", "只有系统管理员可以注销账号",
           "家长和科室管理员调用均返回 403，账号仍可正常使用", ok,
           "parent=%s，deptAdmin=%s，targetMeAfterDenied=%s" % (st1, st2, st3))

    # D-02 系统管理员不能注销当前登录账号
    st, p, _ = call("POST", "/api/admin/users/7/deactivate", token=sys_admin)
    ok = st == 400 and "当前登录账号" in (p.get("message") or "")
    record("D-02", "系统管理员不能注销当前登录账号",
           "HTTP 400，提示不能注销当前登录账号", ok,
           "HTTP %s，message=%s" % (st, p.get("message")))

    # D-03 不存在的账号
    st, p, _ = call("POST", "/api/admin/users/999999/deactivate", token=sys_admin)
    ok = st == 404 and p.get("code") == 404
    record("D-03", "注销不存在的账号返回 404",
           "HTTP 404，提示账号不存在", ok,
           "HTTP %s，message=%s" % (st, p.get("message")))

    # D-04 注销成功
    st, p, _ = call("POST", "/api/admin/users/%s/deactivate" % target_id, token=sys_admin)
    d = data_of(st, p) or {}
    ok = (st == 200 and p.get("code") == 0 and d.get("status") == 0
          and d.get("statusLabel") == "已注销" and d.get("username") == username)
    record("D-04", "系统管理员注销普通账号成功",
           "HTTP 200，状态变为 0/已注销", ok,
           "HTTP %s，status=%s，statusLabel=%s" % (st, d.get("status"), d.get("statusLabel")))

    # D-05 注销后旧令牌立即失效
    st, p, _ = call("GET", "/api/auth/me", token=target_token)
    ok = st == 401 and p.get("code") == 401
    record("D-05", "注销后原登录令牌立即失效",
           "使用被注销账号的原令牌访问返回 401", ok,
           "HTTP %s，message=%s" % (st, p.get("message")))

    # D-06 注销后不能登录
    st, p, _ = call("POST", "/api/auth/login", body={"username": username, "password": password})
    ok = st == 403 and p.get("code") == 403 and "注销" in (p.get("message") or "")
    record("D-06", "注销后的账号不能登录",
           "HTTP 403，提示账号已注销", ok,
           "HTTP %s，message=%s" % (st, p.get("message")))

    # D-07 管理员账号列表仍保留注销记录
    st, p, _ = call("GET", "/api/admin/users", token=sys_admin)
    users = data_of(st, p) or []
    row = next((u for u in users if u.get("id") == target_id), None)
    ok = (st == 200 and row is not None and row.get("status") == 0
          and row.get("statusLabel") == "已注销" and row.get("username") == username)
    record("D-07", "注销后的账号在用户列表保留并显示已注销",
           "用户列表仍能找到账号，状态为 0/已注销", ok,
           "HTTP %s，row=%s" % (st, row))

    # D-08 重复注销被拒绝
    st, p, _ = call("POST", "/api/admin/users/%s/deactivate" % target_id, token=sys_admin)
    ok = st == 400 and "已经注销" in (p.get("message") or "")
    record("D-08", "重复注销同一账号被拒绝",
           "HTTP 400，提示账号已经注销", ok,
           "HTTP %s，message=%s" % (st, p.get("message")))

    # D-09 注销行为写入审计日志
    st, p, _ = call("GET", "/api/admin/audit-logs?type=USER_DEACTIVATE&limit=20", token=sys_admin)
    logs = data_of(st, p) or []
    ok = st == 200 and any(l.get("target") == username and l.get("eventType") == "USER_DEACTIVATE" for l in logs)
    record("D-09", "注销行为写入审计日志",
           "操作日志存在 USER_DEACTIVATE 事件，对象为新账号", ok,
           "HTTP %s，logs=%s" % (st, len(logs)))

    passed = sum(1 for r in RESULTS if r["passed"])
    summary = {
        "total": len(RESULTS), "passed": passed, "failed": len(RESULTS) - passed,
        "passRate": round(passed * 100.0 / len(RESULTS), 2) if RESULTS else 0,
        "executedAt": time.strftime("%Y-%m-%d %H:%M:%S"),
        "results": RESULTS,
    }
    with open(os.path.join(OUT_DIR, "account-deactivation-results.json"), "w", encoding="utf-8") as f:
        json.dump(summary, f, ensure_ascii=False, indent=2)
    with open(os.path.join(OUT_DIR, "account-deactivation-results.txt"), "w", encoding="utf-8") as f:
        f.write("total=%d passed=%d failed=%d passRate=%.2f%%\n" %
                (summary["total"], passed, summary["failed"], summary["passRate"]))
        for r in RESULTS:
            f.write("%s | %s | %s | %s | %s\n" %
                    ("PASS" if r["passed"] else "FAIL", r["id"], r["title"], r["actual"], r["expected"]))
    print("===== SUMMARY =====")
    print("total=%d passed=%d failed=%d passRate=%.2f%%" %
          (summary["total"], passed, summary["failed"], summary["passRate"]))
    if passed != len(RESULTS):
        sys.exit(1)


if __name__ == "__main__":
    main()
