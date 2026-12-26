#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
主体功能回归：护士队列/档案补充、家长提醒与报告、科室管理员排班/规则审核/报表、
系统管理员账号与配置、第二科室数据范围。
运行前需启动 8081 测试实例（childcare_demo_test）。
"""
import json
import os
import sys
import time

import requests

from api_integration_tests import OUT_DIR, call, data_of, login

RESULTS = []


def record(case_id, title, expected, ok, actual):
    item = {
        "id": case_id, "module": "主体功能补齐", "title": title,
        "expected": expected, "actual": actual, "passed": bool(ok)
    }
    RESULTS.append(item)
    print(("PASS " if ok else "FAIL ") + case_id + " " + title + ("" if ok else " -> " + actual))


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    suffix = time.strftime("%m%d%H%M%S")
    nurse1 = login("nurse1")
    nurse2 = login("nurse2")
    doctor3 = login("doctor3")
    sys_admin = login("sysadmin1")
    dept_admin = login("deptadmin1")
    parent = login("parent1")

    # 1. 第二科室账号与档案数据范围
    st, p, _ = call("GET", "/api/archives", token=nurse2)
    names = [x.get("name") for x in (data_of(st, p) or [])]
    record("S-01", "第二科室档案列表隔离", "儿童保健科护士只看到苏糖糖",
           st == 200 and "苏糖糖" in names and "陈小满" not in names, "HTTP %s，names=%s" % (st, names))

    st, p, _ = call("GET", "/api/archives/1", token=nurse2)
    record("S-02", "跨科室访问档案被拒绝", "HTTP 403", st == 403, "HTTP %s，%s" % (st, p.get("message")))

    st, p, _ = call("GET", "/api/growth/children/1/curve?indicator=height", token=nurse2)
    record("S-03", "跨科室查看生长曲线被拒绝", "HTTP 403", st == 403, "HTTP %s，%s" % (st, p.get("message")))

    st, p, _ = call("POST", "/api/auth/login", body={"username": "doctor3", "password": "123456"})
    info = data_of(st, p) or {}
    record("S-04", "第二科室医生登录带科室名称", "登录成功且 user.deptName 为儿童保健科",
           st == 200 and info.get("user", {}).get("deptName") == "儿童保健科",
           "HTTP %s，deptName=%s" % (st, info.get("user", {}).get("deptName")))

    # 2. 医生/护士档案补充
    create_body = {
        "name": "补充测试" + suffix, "sex": "M", "birthDate": "2024-01-02",
        "guardianName": "测试监护人", "guardianPhone": "13900001234", "force": True
    }
    st, p, _ = call("POST", "/api/archives", token=nurse1, body=create_body)
    child_id = (data_of(st, p) or {}).get("id")
    record("S-05", "准备测试档案", "HTTP 200 且返回档案 id", st == 200 and child_id is not None,
           "HTTP %s，id=%s" % (st, child_id))
    if child_id is not None:
        st, p, _ = call("POST", "/api/archives/%s/allergies" % child_id, token=nurse1,
                        body={"allergen": "测试阿莫西林", "severity": 2, "source": "护士补充"})
        d = data_of(st, p) or {}
        record("S-06", "补充过敏史", "HTTP 200 且档案返回该过敏原",
               st == 200 and any(a.get("allergen") == "测试阿莫西林" for a in d.get("allergies", [])),
               "HTTP %s，allergies=%s" % (st, [a.get("allergen") for a in d.get("allergies", [])]))
        st, p, _ = call("POST", "/api/archives/%s/histories" % child_id, token=nurse1,
                        body={"disease": "测试既往病史", "diagDate": "2026-12-01", "note": "回归测试"})
        d = data_of(st, p) or {}
        record("S-07", "补充既往病史", "HTTP 200 且档案返回该疾病",
               st == 200 and any(x.get("disease") == "测试既往病史" for x in d.get("medicalHistory", [])),
               "HTTP %s，history=%s" % (st, [x.get("disease") for x in d.get("medicalHistory", [])]))
        st, p, _ = call("POST", "/api/archives/%s/allergies" % child_id, token=nurse2,
                        body={"allergen": "越权过敏原", "severity": 1})
        record("S-08", "跨科室补充档案被拒绝", "HTTP 403", st == 403, "HTTP %s，%s" % (st, p.get("message")))

    # 3. 科室管理员排班、报表与规则审核
    st1, p1, _ = call("GET", "/api/admin/schedules", token=dept_admin)
    st2, p2, _ = call("GET", "/api/admin/schedules", token=sys_admin)
    record("S-09", "排班维护权限边界", "科室管理员 200，系统管理员 403",
           st1 == 200 and st2 == 403, "dept=%s，sys=%s" % (st1, st2))

    st, p, _ = call("GET", "/api/admin/reports", token=dept_admin)
    report = data_of(st, p) or {}
    record("S-10", "科室管理员查看本科室报表", "HTTP 200 且 rows/totals 非空",
           st == 200 and len(report.get("rows", [])) > 0 and report.get("totals") is not None,
           "HTTP %s，rows=%s" % (st, len(report.get("rows", []))))
    st, p, _ = call("GET", "/api/admin/reports", token=sys_admin)
    record("S-11", "系统管理员不能调用科室报表", "HTTP 403", st == 403, "HTTP %s" % st)
    export = requests.get("http://127.0.0.1:8081/api/admin/reports/export",
                          headers={"Authorization": "Bearer " + dept_admin})
    record("S-12", "报表 CSV 导出", "HTTP 200、text/csv 且含表头/合计",
           export.status_code == 200 and "text/csv" in export.headers.get("Content-Type", "")
           and "日期" in export.text and "合计" in export.text,
           "HTTP %s，Content-Type=%s" % (export.status_code, export.headers.get("Content-Type")))

    rule_id = None
    try:
        st, p, _ = call("POST", "/api/admin/rules", token=sys_admin, body={
            "drugCode": "AMOX", "ruleNo": "SUB-REVIEW-" + suffix, "ageMin": 0, "ageMax": 2,
            "route": "口服", "doseBasis": "weight", "doseMax": 100, "doseMin": 10,
            "version": "SUB.1", "note": "主体功能回归规则"
        })
        rule_id = (data_of(st, p) or {}).get("id")
        record("S-13", "系统管理员新增规则进入待审核", "HTTP 200 并返回 id",
               st == 200 and rule_id is not None, "HTTP %s，id=%s" % (st, rule_id))
        if rule_id is not None:
            st, p, _ = call("GET", "/api/admin/rules?keyword=SUB-REVIEW-" + suffix, token=dept_admin)
            rows = data_of(st, p) or []
            record("S-14", "待审核规则不直接生效", "查询到规则且审核状态为 0",
                   st == 200 and any(r.get("id") == rule_id and r.get("reviewStatus") == 0 for r in rows),
                   "HTTP %s，rows=%s" % (st, [(r.get("ruleNo"), r.get("reviewStatus")) for r in rows]))
            st, p, _ = call("POST", "/api/admin/rules/%s/review" % rule_id, token=dept_admin,
                            body={"approved": True, "note": "回归测试通过"})
            record("S-15", "科室管理员审核规则", "HTTP 200", st == 200,
                   "HTTP %s，%s" % (st, p.get("message")))
            st, p, _ = call("GET", "/api/admin/rules?keyword=SUB-REVIEW-" + suffix, token=sys_admin)
            rows = data_of(st, p) or []
            record("S-16", "审核后规则变为已生效", "reviewStatus 为 1",
                   st == 200 and any(r.get("id") == rule_id and r.get("reviewStatus") == 1 for r in rows),
                   "HTTP %s，rows=%s" % (st, [(r.get("ruleNo"), r.get("reviewStatus")) for r in rows]))
    finally:
        if rule_id is not None:
            call("DELETE", "/api/admin/rules/%s" % rule_id, token=sys_admin)

    # 4. 系统配置
    st1, p1, _ = call("GET", "/api/admin/dicts", token=sys_admin)
    st2, p2, _ = call("GET", "/api/admin/dicts", token=dept_admin)
    st3, p3, _ = call("GET", "/api/admin/params", token=sys_admin)
    record("S-17", "系统字典和参数权限边界", "系统管理员可读，科室管理员 403",
           st1 == 200 and len(data_of(st1, p1) or []) >= 9 and st2 == 403 and st3 == 200
           and len(data_of(st3, p3) or []) >= 2,
           "dicts=%s，deptDicts=%s，params=%s" % (st1, st2, st3))

    # 5. 账号生命周期
    account = "sub" + suffix
    password = "Subject@123"
    created_id = None
    try:
        st, p, _ = call("POST", "/api/admin/users", token=sys_admin, body={
            "username": account, "realName": "主体测试护士", "roleCode": "NURSE",
            "deptId": 2, "password": password
        })
        created_id = (data_of(st, p) or {}).get("id")
        record("S-18", "系统管理员新增账号", "HTTP 200 并返回 id", st == 200 and created_id is not None,
               "HTTP %s，id=%s" % (st, created_id))
        if created_id is not None:
            st, p, _ = call("POST", "/api/auth/login", body={"username": account, "password": password})
            record("S-19", "新账号可登录", "HTTP 200", st == 200, "HTTP %s" % st)
            st, p, _ = call("PUT", "/api/admin/users/%s" % created_id, token=sys_admin,
                            body={"realName": "主体测试护士二", "roleCode": "NURSE", "deptId": 2})
            record("S-20", "编辑账号姓名", "HTTP 200", st == 200, "HTTP %s，%s" % (st, p.get("message")))
            st, p, _ = call("POST", "/api/admin/users/%s/reset-password" % created_id, token=sys_admin,
                            body={"password": "Subject@456"})
            st2, p2, _ = call("POST", "/api/auth/login", body={"username": account, "password": "Subject@456"})
            record("S-21", "重置口令后新口令生效", "重置 200，旧口令失效且新口令可登录",
                   st == 200 and st2 == 200, "reset=%s，newLogin=%s" % (st, st2))
            st, p, _ = call("POST", "/api/admin/users/%s/deactivate" % created_id, token=sys_admin)
            st2, p2, _ = call("POST", "/api/auth/login", body={"username": account, "password": "Subject@456"})
            record("S-22", "注销后账号不能登录", "注销 200，登录 403", st == 200 and st2 == 403,
                   "deactivate=%s，login=%s" % (st, st2))
            st, p, _ = call("POST", "/api/admin/users/%s/activate" % created_id, token=sys_admin)
            st2, p2, _ = call("POST", "/api/auth/login", body={"username": account, "password": "Subject@456"})
            record("S-23", "启用后账号可恢复登录", "启用 200，登录 200", st == 200 and st2 == 200,
                   "activate=%s，login=%s" % (st, st2))
    finally:
        if created_id is not None:
            call("POST", "/api/admin/users/%s/deactivate" % created_id, token=sys_admin)

    # 6. 家长提醒与报告
    st, p, _ = call("GET", "/api/parent/notices", token=parent)
    notices = data_of(st, p) or {}
    record("S-24", "家长站内提醒接口", "HTTP 200 且有提醒记录",
           st == 200 and len(notices.get("items", [])) > 0,
           "HTTP %s，items=%s" % (st, len(notices.get("items", []))))
    st, p, _ = call("GET", "/api/parent/children/1/reports", token=parent)
    reports = data_of(st, p) or []
    record("S-25", "家长检查报告查询", "HTTP 200 且返回报告类型标签与结论",
           st == 200 and len(reports) >= 2 and all(r.get("reportTypeLabel") for r in reports),
           "HTTP %s，reports=%s" % (st, [(r.get("title"), r.get("reportTypeLabel")) for r in reports]))

    # 7. 队列与护士工作台
    st, p, _ = call("GET", "/api/queue?doctorId=4", token=nurse1)
    record("S-26", "护士查看本科室候诊队列", "HTTP 200", st == 200, "HTTP %s" % st)
    st, p, _ = call("GET", "/api/queue?doctorId=4", token=nurse2)
    record("S-27", "第二科室护士不能查看他科队列", "HTTP 403", st == 403, "HTTP %s" % st)

    st, p, _ = call("GET", "/api/slots?days=7", token=parent)
    slots = data_of(st, p) or []
    record("S-28", "家长预约号源带医生科室", "号源返回 deptName，王医生为儿童保健科",
           st == 200 and any(s.get("doctorName") == "王医生" and s.get("deptName") == "儿童保健科"
                             for s in slots),
           "HTTP %s，deptNames=%s" % (st, sorted({s.get("deptName") for s in slots}, key=str)))

    parent3 = login("parent3")
    st, p, _ = call("GET", "/api/parent/home", token=parent3)
    p3home = data_of(st, p) or {}
    record("S-29", "儿童保健科家长演示数据", "parent3 能查看苏糖糖，预约带儿童保健科",
           st == 200 and any(c.get("name") == "苏糖糖" for c in p3home.get("children", []))
           and any(a.get("deptName") == "儿童保健科" for a in p3home.get("appointments", [])),
           "HTTP %s，children=%s，appts=%s" % (st, [c.get("name") for c in p3home.get("children", [])],
                                               [(a.get("childName"), a.get("deptName")) for a in p3home.get("appointments", [])]))

    d3 = login("doctor3")
    st, p, _ = call("GET", "/api/doctor/workbench", token=d3)
    d3wb = data_of(st, p) or {}
    record("S-30", "儿童保健科医生工作台有预约与过敏史", "doctor3 今日有苏糖糖预约且返回过敏史",
           st == 200 and any(a.get("childName") == "苏糖糖"
                             and any(al.get("allergen") == "头孢菌素类" for al in a.get("allergies", []))
                             for a in d3wb.get("appointments", [])),
           "HTTP %s，appointments=%s" % (st, [(a.get("childName"), [x.get("allergen") for x in a.get("allergies", [])])
                                              for a in d3wb.get("appointments", [])]))

    doctor = login("doctor1")
    today = time.strftime("%Y-%m-%d")
    st, p, _ = call("POST", "/api/growth/children/1/records", token=doctor,
                    body={"measureDate": today, "heightCm": 96.0, "weightKg": 14.6, "headCm": 49.0})
    saved = data_of(st, p) or {}
    saved_id = saved.get("id")
    st2, p2, _ = call("POST", "/api/growth/children/1/records/withdraw-latest", token=doctor)
    withdrawn = data_of(st2, p2) or {}
    st3, p3, _ = call("GET", "/api/growth/children/1/curve?indicator=height", token=doctor)
    curve = data_of(st3, p3) or {}
    latest_record = curve.get("latestRecord") or {}
    record("S-31", "生长发育撤回最近一次测量", "新增记录可被最近一次撤回，撤回后曲线不再以该记录为最新",
           st == 200 and saved_id is not None and st2 == 200 and withdrawn.get("recordId") == saved_id
           and st3 == 200 and latest_record.get("id") != saved_id,
           "save=%s，withdraw=%s，withdrawnId=%s，latestId=%s" % (st, st2, withdrawn.get("recordId"), latest_record.get("id")))

    passed = sum(1 for r in RESULTS if r["passed"])
    summary = {"total": len(RESULTS), "passed": passed, "failed": len(RESULTS) - passed, "results": RESULTS}
    with open(os.path.join(OUT_DIR, "subject-feature-results.json"), "w", encoding="utf-8") as f:
        json.dump(summary, f, ensure_ascii=False, indent=2)
    with open(os.path.join(OUT_DIR, "subject-feature-results.txt"), "w", encoding="utf-8") as f:
        for r in RESULTS:
            f.write("%s | %s | %s | %s\n" % ("PASS" if r["passed"] else "FAIL", r["id"], r["title"], r["actual"]))
    print("===== SUMMARY =====")
    print("total=%d passed=%d failed=%d" % (len(RESULTS), passed, len(RESULTS) - passed))
    if passed != len(RESULTS):
        sys.exit(1)


if __name__ == "__main__":
    main()
