#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
严格版管理端权限与系统管理员药品规则增删改查专项验证。
运行方式：先启动 8081 端口的测试实例（childcare_demo_test），再执行本脚本。
"""
import json
import os
import sys
import time
import urllib.error
import urllib.request

BASE = os.environ.get("TEST_BASE_URL", "http://127.0.0.1:8081")
RESULTS = []
OUT_DIR = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "test-results")


def call(method, path, token=None, body=None):
    url = BASE + path
    hdrs = {"Accept": "application/json"}
    if token:
        hdrs["Authorization"] = "Bearer " + token
    data = None
    if body is not None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        hdrs["Content-Type"] = "application/json;charset=UTF-8"
    req = urllib.request.Request(url, data=data, headers=hdrs, method=method)
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8")
        try:
            payload = json.loads(raw)
        except Exception:
            payload = {"raw": raw}
        return e.code, payload


def login(username, password="123456"):
    st, p = call("POST", "/api/auth/login", body={"username": username, "password": password})
    if st != 200 or p.get("code") != 0:
        raise RuntimeError("login failed for %s: %s %s" % (username, st, p))
    return p["data"]["token"]


def data_of(st, p):
    return p.get("data") if st == 200 and p.get("code") == 0 else None


def record(case_id, title, expected, ok, actual):
    item = {
        "id": case_id, "level": "专项验证", "module": "管理端权限与药品规则",
        "title": title, "expected": expected, "actual": actual, "passed": bool(ok)
    }
    RESULTS.append(item)
    print(("PASS " if ok else "FAIL ") + case_id + " " + title)


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    dept = login("deptadmin1")
    sys_admin = login("sysadmin1")

    st, p = call("GET", "/api/admin/users", token=dept)
    record("A-01", "科室管理员不能访问账号管理", "HTTP 403", st == 403, "HTTP %s，%s" % (st, p.get("message")))

    st, p = call("GET", "/api/admin/role-permissions", token=dept)
    record("A-02", "科室管理员不能访问角色权限列表", "HTTP 403", st == 403, "HTTP %s，%s" % (st, p.get("message")))

    st, p = call("GET", "/api/admin/drugs", token=dept)
    record("A-03", "科室管理员不能访问药品下拉选项", "HTTP 403", st == 403, "HTTP %s，%s" % (st, p.get("message")))

    st_users, pu = call("GET", "/api/admin/users", token=sys_admin)
    st_perms, pp = call("GET", "/api/admin/role-permissions", token=sys_admin)
    st_drugs, pd = call("GET", "/api/admin/drugs", token=sys_admin)
    users = data_of(st_users, pu) or []
    perms = data_of(st_perms, pp) or []
    drugs = data_of(st_drugs, pd) or []
    sys_has_rule = any(x.get("roleCode") == "SYS_ADMIN" and x.get("permissionCode") == "drug:rule" for x in perms)
    ok = st_users == 200 and st_perms == 200 and st_drugs == 200 and len(users) >= 7 and len(drugs) >= 8 and sys_has_rule
    record("A-04", "系统管理员可查询账号、角色权限与药品列表",
           "三个接口均 200；账号≥7，药品≥8；系统管理员权限含 drug:rule", ok,
           "users=%s，permissions=%s，drugs=%s，sysHasRule=%s" % (len(users), len(perms), len(drugs), sys_has_rule))

    st_rules, prules = call("GET", "/api/admin/rules", token=dept)
    st_dash, pdash = call("GET", "/api/admin/dashboard", token=dept)
    rules = data_of(st_rules, prules) or []
    dash = data_of(st_dash, pdash) or {}
    ok = st_rules == 200 and st_dash == 200 and len(rules) >= 10 and dash.get("children") is not None
    record("A-05", "科室管理员仍可查看管理首页、规则与审计",
           "规则列表与仪表盘均可读取", ok,
           "rules=%s，children=%s" % (len(rules), dash.get("children")))

    create_body = {
        "drugCode": "IBU", "ruleNo": "TEST-IBU-01", "ageMin": 0, "ageMax": 5,
        "route": "口服", "doseBasis": "weight", "doseMax": 30, "doseMin": 10,
        "version": "VTEST.1", "note": "专项验证临时规则"
    }
    rule_id = None
    try:
        st, p = call("POST", "/api/admin/rules", token=dept, body=create_body)
        record("A-06", "科室管理员不能新增药品规则", "HTTP 403", st == 403, "HTTP %s，%s" % (st, p.get("message")))

        st, p = call("POST", "/api/admin/rules", token=sys_admin, body=create_body)
        d = data_of(st, p) or {}
        rule_id = d.get("id")
        record("A-07", "系统管理员新增药品规则", "HTTP 200 并返回新规则 id",
               st == 200 and rule_id is not None, "HTTP %s，id=%s" % (st, rule_id))

        st, p = call("GET", "/api/admin/rules?keyword=TEST-IBU-01", token=sys_admin)
        found = data_of(st, p) or []
        ok = st == 200 and any(x.get("ruleNo") == "TEST-IBU-01" and x.get("ageMin") == 0 and x.get("ageMax") == 5 for x in found)
        record("A-08", "按规则编号查询新规则", "查询结果包含 TEST-IBU-01", ok, "HTTP %s，命中=%s" % (st, len(found)))

        st, p = call("POST", "/api/admin/rules", token=sys_admin, body=create_body)
        record("A-09", "重复规则编号被拒绝", "HTTP 409", st == 409 and "编号" in (p.get("message") or ""),
               "HTTP %s，%s" % (st, p.get("message")))

        overlap = dict(create_body)
        overlap["ruleNo"] = "TEST-IBU-02"
        overlap["ageMax"] = 10
        st, p = call("POST", "/api/admin/rules", token=sys_admin, body=overlap)
        record("A-10", "同药品同途径年龄范围重叠被拒绝", "HTTP 409", st == 409 and "年龄" in (p.get("message") or ""),
               "HTTP %s，%s" % (st, p.get("message")))

        invalid = dict(create_body)
        invalid["ruleNo"] = "TEST-IBU-03"
        invalid["ageMin"] = 0
        invalid["ageMax"] = 0
        invalid["doseMax"] = 0
        st, p = call("POST", "/api/admin/rules", token=sys_admin, body=invalid)
        record("A-11", "非法剂量/月龄数据被拒绝", "HTTP 400", st == 400,
               "HTTP %s，%s" % (st, p.get("message")))

        if rule_id is not None:
            st, p = call("PUT", "/api/admin/rules/%s" % rule_id, token=dept,
                         body={"ageMin": 0, "ageMax": 5, "doseMax": 31, "doseMin": 10,
                               "version": "VTEST.2", "note": "科室管理员调整既有规则"})
            record("A-12", "科室管理员可调整既有规则", "HTTP 200", st == 200,
                   "HTTP %s，%s" % (st, p.get("message")))

            st, p = call("DELETE", "/api/admin/rules/%s" % rule_id, token=dept)
            record("A-13", "科室管理员不能删除规则", "HTTP 403", st == 403,
                   "HTTP %s，%s" % (st, p.get("message")))

        st, p = call("POST", "/api/admin/rules", token=sys_admin, body=dict(
            create_body, drugCode="NO_SUCH_DRUG", ruleNo="TEST-NO-01"))
        record("A-14", "不存在的药品被拒绝", "HTTP 400", st == 400,
               "HTTP %s，%s" % (st, p.get("message")))
    finally:
        if rule_id is not None:
            st, p = call("DELETE", "/api/admin/rules/%s" % rule_id, token=sys_admin)
            record("A-15", "系统管理员删除药品规则", "HTTP 200 且规则消失",
                   st == 200, "HTTP %s，%s" % (st, p.get("message")))
            st, p = call("GET", "/api/admin/rules?keyword=TEST-IBU-01", token=sys_admin)
            found = data_of(st, p) or []
            record("A-16", "删除后查询不到临时规则", "查询结果为空", st == 200 and len(found) == 0,
                   "HTTP %s，命中=%s" % (st, len(found)))

        st, p = call("GET", "/api/admin/audit-logs?type=RULE_CREATE&limit=10", token=sys_admin)
        logs = data_of(st, p) or []
        ok = st == 200 and any(l.get("target") == "TEST-IBU-01" for l in logs)
        record("A-17", "规则新增写入审计日志", "审计日志出现 TEST-IBU-01 的 RULE_CREATE 记录", ok,
               "HTTP %s，命中=%s" % (st, sum(1 for l in logs if l.get("target") == "TEST-IBU-01")))

    passed = sum(1 for x in RESULTS if x["passed"])
    summary = {
        "total": len(RESULTS), "passed": passed, "failed": len(RESULTS) - passed,
        "results": RESULTS
    }
    with open(os.path.join(OUT_DIR, "admin-rule-results.json"), "w", encoding="utf-8") as f:
        json.dump(summary, f, ensure_ascii=False, indent=2)
    with open(os.path.join(OUT_DIR, "admin-rule-results.txt"), "w", encoding="utf-8") as f:
        f.write("total=%s passed=%s failed=%s\n" % (summary["total"], summary["passed"], summary["failed"]))
        for r in RESULTS:
            f.write("%s %s | %s | %s\n" % ("PASS" if r["passed"] else "FAIL", r["id"], r["title"], r["actual"]))
    print("total=%s passed=%s failed=%s" % (summary["total"], summary["passed"], summary["failed"]))
    sys.exit(0 if summary["failed"] == 0 else 1)


if __name__ == "__main__":
    main()
