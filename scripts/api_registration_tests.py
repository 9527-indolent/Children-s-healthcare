#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
家长自助注册专项接口验证。
运行方式：先启动 8081 端口的测试实例（childcare_demo_test），再执行本脚本。
本脚本独立于 40 条集成/确认测试，用于验证新增的注册功能和管理员可见性。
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
        "module": "家长注册",
        "title": title,
        "expected": expected,
        "actual": actual,
        "passed": bool(ok),
    }
    RESULTS.append(item)
    print(("PASS " if ok else "FAIL ") + case_id + " " + title + ("" if ok else " -> " + actual))


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    suffix = time.strftime("%m%d%H%M%S")
    username = "reg" + suffix
    password = "Test@123456"
    real_name = "注册测试家长"

    # R-01 注册成功，且请求中即使伪造 roleCode 也只能得到家长角色
    st, p, _ = call("POST", "/api/auth/register", body={
        "username": username, "realName": real_name, "password": password,
        "confirmPassword": password, "roleCode": "SYS_ADMIN"
    })
    d = data_of(st, p) or {}
    ok = st == 200 and p.get("code") == 0 and d.get("roleCode") == "PARENT" and d.get("username") == username
    record("R-01", "家长自助注册成功且角色固定为家长",
           "HTTP 200，返回 PARENT 角色；伪造的 roleCode 被忽略", ok,
           "HTTP %s，roleCode=%s，message=%s" % (st, d.get("roleCode"), p.get("message")))

    # R-02 新账号可以正常登录
    st, p, _ = call("POST", "/api/auth/login", body={"username": username, "password": password})
    d = data_of(st, p) or {}
    token = d.get("token")
    ok = st == 200 and p.get("code") == 0 and token and d.get("user", {}).get("roleCode") == "PARENT"
    record("R-02", "新注册账号可以登录",
           "HTTP 200，返回 token 且角色为 PARENT", ok,
           "HTTP %s，roleCode=%s" % (st, d.get("user", {}).get("roleCode")))

    # R-03 新账号的当前用户信息
    st, p, _ = call("GET", "/api/auth/me", token=token)
    d = data_of(st, p) or {}
    ok = st == 200 and p.get("code") == 0 and d.get("username") == username and d.get("realName") == real_name
    record("R-03", "新账号的姓名与账号信息正确",
           "返回注册时填写的账号和姓名", ok,
           "HTTP %s，username=%s，realName=%s" % (st, d.get("username"), d.get("realName")))

    # R-04 重复账号被拒绝
    st, p, _ = call("POST", "/api/auth/register", body={
        "username": username, "realName": real_name, "password": password, "confirmPassword": password
    })
    ok = st == 409 and p.get("code") == 409
    record("R-04", "重复账号注册被拒绝",
           "HTTP 409，提示账号已被注册", ok,
           "HTTP %s，message=%s" % (st, p.get("message")))

    # R-05 两次密码不一致被拒绝
    st, p, _ = call("POST", "/api/auth/register", body={
        "username": username + "x", "realName": real_name,
        "password": password, "confirmPassword": password + "x"
    })
    ok = st == 400 and p.get("code") == 400 and "不一致" in (p.get("message") or "")
    record("R-05", "两次密码不一致被拒绝",
           "HTTP 400，提示两次密码不一致", ok,
           "HTTP %s，message=%s" % (st, p.get("message")))

    # R-06 非法账号格式被拒绝
    st, p, _ = call("POST", "/api/auth/register", body={
        "username": "ab", "realName": real_name, "password": password, "confirmPassword": password
    })
    ok = st == 400 and p.get("code") == 400
    record("R-06", "非法账号格式被拒绝",
           "账号少于 4 位时返回 HTTP 400", ok,
           "HTTP %s，message=%s" % (st, p.get("message")))

    # R-07 系统管理员在账号列表中可以看到新注册账号
    admin_token = login("sysadmin1")
    st, p, _ = call("GET", "/api/admin/users", token=admin_token)
    users = data_of(st, p) or []
    target = next((u for u in users if u.get("username") == username), None)
    ok = (st == 200 and p.get("code") == 0 and target is not None
          and target.get("roleCode") == "PARENT" and target.get("roleName") == "家长"
          and bool(target.get("createdAt")))
    record("R-07", "系统管理员账号列表可见新注册账号",
           "用户列表包含新账号，角色为家长并带注册时间", ok,
           "users=%s，target=%s" % (len(users), target))

    # R-08 注册行为写入操作日志
    st, p, _ = call("GET", "/api/admin/audit-logs?type=REGISTER&limit=20", token=admin_token)
    logs = data_of(st, p) or []
    ok = st == 200 and p.get("code") == 0 and any(
        l.get("target") == username and l.get("eventType") == "REGISTER" for l in logs)
    record("R-08", "注册行为写入审计日志",
           "操作日志存在 REGISTER 事件，对象为新账号", ok,
           "HTTP %s，logs=%s" % (st, len(logs)))

    passed = sum(1 for r in RESULTS if r["passed"])
    summary = {
        "total": len(RESULTS), "passed": passed, "failed": len(RESULTS) - passed,
        "passRate": round(passed * 100.0 / len(RESULTS), 2) if RESULTS else 0,
        "executedAt": time.strftime("%Y-%m-%d %H:%M:%S"),
        "results": RESULTS,
    }
    with open(os.path.join(OUT_DIR, "registration-results.json"), "w", encoding="utf-8") as f:
        json.dump(summary, f, ensure_ascii=False, indent=2)
    with open(os.path.join(OUT_DIR, "registration-results.txt"), "w", encoding="utf-8") as f:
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
