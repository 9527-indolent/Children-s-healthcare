#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
儿童智慧医护管理系统（课程演示版）接口集成/确认测试。
运行方式：先启动 8081 端口的测试实例（childcare_demo_test），再执行本脚本。
"""
import json
import os
import sys
import time
import urllib.error
import urllib.request
from datetime import date, datetime

BASE = os.environ.get("TEST_BASE_URL", "http://127.0.0.1:8081")
RESULTS = []
OUT_DIR = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "test-results")


def call(method, path, token=None, body=None, headers=None):
    url = BASE + path
    hdrs = {"Accept": "application/json"}
    if token:
        hdrs["Authorization"] = "Bearer " + token
    data = None
    if body is not None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        hdrs["Content-Type"] = "application/json;charset=UTF-8"
    if headers:
        hdrs.update(headers)
    req = urllib.request.Request(url, data=data, headers=hdrs, method=method)
    started = time.perf_counter()
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            raw = resp.read().decode("utf-8")
            status = resp.status
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8")
        status = e.code
    elapsed = (time.perf_counter() - started) * 1000
    try:
        payload = json.loads(raw)
    except Exception:
        payload = {"raw": raw}
    return status, payload, elapsed


def login(username, password="123456"):
    st, p, _ = call("POST", "/api/auth/login", body={"username": username, "password": password})
    if st != 200 or p.get("code") != 0:
        raise RuntimeError("login failed for %s: %s %s" % (username, st, p))
    return p["data"]["token"]


def record(case_id, level, module, title, expected, ok, actual, duration_ms=None):
    item = {
        "id": case_id, "level": level, "module": module, "title": title,
        "expected": expected, "actual": actual, "passed": bool(ok),
        "durationMs": round(duration_ms, 2) if duration_ms is not None else None
    }
    RESULTS.append(item)
    print(("PASS " if ok else "FAIL ") + case_id + " " + title + ("" if ok else " -> " + actual))


def data_of(st, p):
    return p.get("data") if st == 200 and p.get("code") == 0 else None


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    doctor = login("doctor1")
    nurse = login("nurse1")
    parent1 = login("parent1")
    parent2 = login("parent2")
    dept_admin = login("deptadmin1")
    sys_admin = login("sysadmin1")

    # I-01 登录成功
    st, p, ms = call("POST", "/api/auth/login", body={"username": "doctor1", "password": "123456"})
    d = data_of(st, p) or {}
    ok = st == 200 and p.get("code") == 0 and d.get("token") and d.get("user", {}).get("roleCode") == "DOCTOR"
    record("I-01", "集成测试", "认证与权限", "医生账号登录成功",
           "HTTP 200，返回 token 与 DOCTOR 角色", ok,
           "HTTP %s，roleCode=%s" % (st, d.get("user", {}).get("roleCode")), ms)

    # I-02 错误密码
    st, p, ms = call("POST", "/api/auth/login", body={"username": "doctor1", "password": "wrong-password"})
    ok = st == 401 and p.get("code") == 401 and "密码" in (p.get("message") or "")
    record("I-02", "集成测试", "认证与权限", "错误密码登录被拒绝",
           "HTTP 401，返回账号或密码错误提示", ok, "HTTP %s，message=%s" % (st, p.get("message")), ms)

    # I-03 未登录访问
    st, p, ms = call("GET", "/api/parent/home")
    ok = st == 401 and p.get("code") == 401
    record("I-03", "集成测试", "认证与权限", "未登录访问受保护接口被拒绝",
           "HTTP 401，统一返回未登录提示", ok, "HTTP %s，code=%s" % (st, p.get("code")), ms)

    # I-04 角色越权
    st1, p1, _ = call("GET", "/api/admin/users", token=parent1)
    st2, p2, _ = call("GET", "/api/doctor/workbench", token=nurse)
    ok = st1 == 403 and st2 == 403
    record("I-04", "集成测试", "认证与权限", "角色越权访问被拒绝",
           "家长访问管理接口、护士访问医生接口均返回 403", ok,
           "parent->admin=%s，nurse->doctor=%s" % (st1, st2))

    # I-05 当前用户
    st, p, ms = call("GET", "/api/auth/me", token=doctor)
    d = data_of(st, p) or {}
    ok = st == 200 and p.get("code") == 0 and d.get("username") == "doctor1" and d.get("roleCode") == "DOCTOR"
    record("I-05", "集成测试", "认证与权限", "登录后获取当前用户信息",
           "返回 doctor1 / DOCTOR", ok, "HTTP %s，username=%s，roleCode=%s" % (st, d.get("username"), d.get("roleCode")), ms)

    # I-06 档案检索与脱敏
    st, p, ms = call("GET", "/api/archives?keyword=%E9%99%88", token=nurse)
    d = data_of(st, p) or []
    found = [x for x in d if x.get("name") == "陈小满"]
    ok = st == 200 and p.get("code") == 0 and len(found) == 1 and "****" in found[0].get("guardianPhone", "")
    record("I-06", "集成测试", "电子健康档案", "档案检索与手机号脱敏",
           "按姓名检索命中陈小满，监护人手机号中间四位脱敏", ok,
           "命中=%d，phone=%s" % (len(found), found[0].get("guardianPhone") if found else "无"), ms)

    # I-07 档案查重
    st, p, ms = call("POST", "/api/archives/dedupe", token=nurse,
                     body={"name": "陈小满", "sex": "F", "birthDate": "2023-06-15", "guardianPhone": "13800001234"})
    d = data_of(st, p) or []
    ok = st == 200 and p.get("code") == 0 and any(x.get("name") == "陈小满" and x.get("score", 0) >= 80 for x in d)
    record("I-07", "集成测试", "电子健康档案", "建档查重命中高相似档案",
           "姓名/性别/出生日期/手机号一致，相似度达到 100", ok,
           "candidates=%s" % [(x.get("name"), x.get("score")) for x in d], ms)

    # I-08 新建档案 + 幂等
    create_body = {
        "name": "测试宝宝", "sex": "M", "birthDate": "2022-02-02", "birthWeek": 39,
        "guardianName": "测试家长", "guardianPhone": "13500009999",
        "heightCm": 105.0, "weightKg": 17.5,
        "allergies": [{"allergen": "测试过敏原", "severity": 1, "source": "门诊录入"}],
        "histories": [{"disease": "测试病史", "diagDate": "2024-01-01", "note": "测试数据"}],
        "force": False
    }
    key = "test-idem-" + str(int(time.time()))
    st, p, ms = call("POST", "/api/archives", token=nurse, body=create_body, headers={"Idempotency-Key": key})
    d = data_of(st, p) or {}
    new_archive_id = d.get("id")
    st2, p2, ms2 = call("POST", "/api/archives", token=nurse, body=create_body, headers={"Idempotency-Key": key})
    d2 = data_of(st2, p2) or {}
    ok = (st == 200 and p.get("code") == 0 and new_archive_id and d.get("archiveNo")
          and d2.get("archiveNo") == d.get("archiveNo") and d2.get("id") == new_archive_id)
    record("I-08", "集成测试", "电子健康档案", "新建档案并验证幂等返回",
           "首次建档成功；相同幂等键重复提交返回同一档案", ok,
           "archiveNo=%s，secondId=%s" % (d.get("archiveNo"), d2.get("id")), ms + ms2)

    # I-40 档案号年月格式
    expected_month = datetime.now().strftime("%Y%m")
    archive_no = d.get("archiveNo") or ""
    ok = archive_no.startswith("4401" + expected_month)
    record("I-40", "集成测试", "电子健康档案", "档案号使用当前建档年月生成",
           "档案号以 4401 + 当前年月 %s 开头" % expected_month, ok,
           "archiveNo=%s" % archive_no, 0)

    # I-09 疑似重复未确认
    st, p, ms = call("POST", "/api/archives", token=nurse, body=create_body,
                     headers={"Idempotency-Key": "test-dup-" + str(int(time.time()))})
    ok = st == 409 and "疑似" in (p.get("message") or "")
    record("I-09", "集成测试", "电子健康档案", "疑似重复档案未确认时被拦截",
           "相同姓名/性别/出生日期/手机号再次建档返回 409", ok,
           "HTTP %s，message=%s" % (st, p.get("message")), ms)

    # I-10 强制建档
    forced = dict(create_body)
    forced["force"] = True
    st, p, ms = call("POST", "/api/archives", token=nurse, body=forced,
                     headers={"Idempotency-Key": "test-force-" + str(int(time.time()))})
    d = data_of(st, p) or {}
    ok = st == 200 and p.get("code") == 0 and d.get("id") and d.get("id") != new_archive_id
    record("I-10", "集成测试", "电子健康档案", "确认后强制建立重复档案",
           "force=true 时允许建立第二条档案，生成不同档案号", ok,
           "HTTP %s，id=%s，archiveNo=%s" % (st, d.get("id"), d.get("archiveNo")), ms)

    # I-11 状态流转
    st, p, ms = call("POST", "/api/archives/%s/status" % new_archive_id, token=nurse,
                     body={"status": 2, "reason": "接口测试归档"})
    d = data_of(st, p) or {}
    st2, p2, ms2 = call("POST", "/api/archives/%s/status" % new_archive_id, token=nurse,
                        body={"status": 1, "reason": "非法回退"})
    ok = st == 200 and d.get("status") == 2 and st2 == 400
    record("I-11", "集成测试", "电子健康档案", "档案状态合法流转与非法回退拦截",
           "已建档→已归档成功；已归档→已建档被拒绝", ok,
           "合法变更=%s，非法变更=%s" % (st, st2), ms + ms2)

    # I-12 生长曲线
    st, p, ms = call("GET", "/api/growth/children/1/curve?indicator=weight", token=doctor)
    d = data_of(st, p) or {}
    ok = (st == 200 and p.get("code") == 0 and len(d.get("points", [])) >= 8
          and len(d.get("standards", {}).get("p3", [])) > 0 and d.get("latest", {}).get("levelLabel"))
    record("I-12", "集成测试", "生长发育", "查询儿童体重曲线与参考标准",
           "返回参考线、至少 8 个实测点及最新评估", ok,
           "points=%s，latest=%s" % (len(d.get("points", [])), d.get("latest", {}).get("levelLabel")), ms)

    # I-13 生长测量录入
    st, p, ms = call("POST", "/api/growth/children/3/records", token=nurse,
                     body={"measureDate": date.today().isoformat(), "heightCm": 65.5, "weightKg": 7.6, "headCm": 41.5})
    d = data_of(st, p) or {}
    ev = d.get("evaluation", {}).get("weight", {})
    ok = st == 200 and p.get("code") == 0 and ev.get("z") is not None and ev.get("percentile") is not None
    record("I-13", "集成测试", "生长发育", "录入生长测量并实时计算 Z 评分",
           "保存成功并返回体重 Z 评分与百分位", ok,
           "HTTP %s，z=%s，pct=%s" % (st, ev.get("z"), ev.get("percentile")), ms)

    # I-14 家长绑定隔离（生长）
    st1, p1, _ = call("GET", "/api/growth/children/1/curve?indicator=height", token=parent1)
    st2, p2, _ = call("GET", "/api/growth/children/2/curve?indicator=height", token=parent1)
    ok = st1 == 200 and st2 == 403
    record("I-14", "集成测试", "家长服务", "家长只能查看已绑定儿童的生长数据",
           "查看已绑定儿童成功，查看未绑定儿童返回 403", ok,
           "bound=%s，unbound=%s" % (st1, st2))

    # I-15 药品列表
    st, p, ms = call("GET", "/api/drugs", token=doctor)
    d = data_of(st, p) or []
    ok = st == 200 and len(d) >= 8
    record("I-15", "集成测试", "用药安全", "加载药品字典",
           "返回不少于 8 种演示药品", ok, "药品数=%d" % len(d), ms)

    # 药物校验：定义 items
    def items(entries):
        return [{"drugCode": c, "singleDose": d, "doseUnit": u, "freqPerDay": f, "days": days, "route": "口服"}
                for c, d, u, f, days in entries]

    # I-16 通过
    st, p, ms = call("POST", "/api/prescriptions/check", token=doctor,
                     body={"childId": 1, "items": items([("IBU", 100, "mg", 3, 3)])})
    d = data_of(st, p) or {}
    ok = st == 200 and d.get("level") == 0 and not d.get("rules")
    record("I-16", "确认测试", "用药安全", "剂量在安全范围内的处方校验通过",
           "level=0，无命中规则", ok, "level=%s，rules=%s" % (d.get("level"), len(d.get("rules", []))), ms)

    # I-17 软提示
    st, p, ms = call("POST", "/api/prescriptions/check", token=doctor,
                     body={"childId": 1, "items": items([("IBU", 150, "mg", 3, 3)])})
    d = data_of(st, p) or {}
    ok = st == 200 and d.get("level") == 1 and "R-IBU-01" in d.get("ruleIds", [])
    record("I-17", "确认测试", "用药安全", "日剂量超过上限但不超过 20% 返回软提示",
           "level=1，命中 R-IBU-01", ok, "level=%s，ruleIds=%s" % (d.get("level"), d.get("ruleIds")), ms)

    # I-18 剂量硬拦截
    st, p, ms = call("POST", "/api/prescriptions/check", token=doctor,
                     body={"childId": 1, "items": items([("IBU", 200, "mg", 3, 3)])})
    d = data_of(st, p) or {}
    ok = st == 200 and d.get("level") == 2 and "R-IBU-01" in d.get("ruleIds", [])
    record("I-18", "确认测试", "用药安全", "日剂量超过上限 20% 返回硬拦截",
           "level=2，命中 R-IBU-01", ok, "level=%s，ruleIds=%s" % (d.get("level"), d.get("ruleIds")), ms)

    # I-19 过敏硬拦截
    st, p, ms = call("POST", "/api/prescriptions/check", token=doctor,
                     body={"childId": 1, "items": items([("AMOX", 250, "mg", 3, 3)])})
    d = data_of(st, p) or {}
    titles = [r.get("title") for r in d.get("rules", [])]
    ok = st == 200 and d.get("level") == 2 and any("过敏" in (t or "") for t in titles)
    record("I-19", "确认测试", "用药安全", "命中禁用级过敏原返回硬拦截",
           "level=2，规则包含过敏史冲突", ok, "level=%s，titles=%s" % (d.get("level"), titles), ms)

    # I-20 重复用药
    st, p, ms = call("POST", "/api/prescriptions/check", token=doctor,
                     body={"childId": 1, "items": items([("IBU", 100, "mg", 3, 3), ("IBU", 100, "mg", 3, 3)])})
    d = data_of(st, p) or {}
    titles = [r.get("title") for r in d.get("rules", [])]
    ok = st == 200 and d.get("level") == 2 and any("重复用药" in (t or "") for t in titles)
    record("I-20", "确认测试", "用药安全", "同一成分重复出现返回硬拦截",
           "level=2，规则包含重复用药", ok, "level=%s，titles=%s" % (d.get("level"), titles), ms)

    # I-21 同类叠加
    st, p, ms = call("POST", "/api/prescriptions/check", token=doctor,
                     body={"childId": 1, "items": items([("IBU", 100, "mg", 3, 3), ("PARA", 150, "mg", 3, 3)])})
    d = data_of(st, p) or {}
    types = [r.get("type") for r in d.get("rules", [])]
    ok = st == 200 and d.get("level") == 1 and "SAME_CATEGORY" in types
    record("I-21", "确认测试", "用药安全", "同类不同成分叠加返回软提示",
           "level=1，规则包含 SAME_CATEGORY", ok, "level=%s，types=%s" % (d.get("level"), types), ms)

    # I-22 年龄禁忌
    st, p, ms = call("POST", "/api/prescriptions/check", token=doctor,
                     body={"childId": 4, "items": items([("IBU", 50, "mg", 3, 3)])})
    d = data_of(st, p) or {}
    types = [r.get("type") for r in d.get("rules", [])]
    ok = st == 200 and d.get("level") == 2 and "AGE" in types
    record("I-22", "确认测试", "用药安全", "低于最小使用月龄返回硬拦截",
           "level=2，规则包含 AGE", ok, "level=%s，types=%s" % (d.get("level"), types), ms)

    # I-23 开始接诊并验证硬拦截不能提交
    st, p, _ = call("GET", "/api/doctor/workbench", token=doctor)
    wb = data_of(st, p) or {}
    target = next((a for a in wb.get("appointments", []) if a.get("childId") == 1 and a.get("status") == 2), None)
    if not target:
        raise RuntimeError("未找到已签到的 child1 预约，无法继续就诊流程测试")
    st, p, _ = call("POST", "/api/consultations/start", token=doctor, body={"appointmentId": target["appointmentId"]})
    visit_id = (data_of(st, p) or {}).get("visitId")
    st, p, ms = call("POST", "/api/prescriptions/submit", token=doctor,
                     body={"visitId": visit_id, "items": items([("AMOX", 250, "mg", 3, 3)])})
    st2, p2, _ = call("GET", "/api/visits/%s" % visit_id, token=doctor)
    presc_count = len((data_of(st2, p2) or {}).get("prescriptions", []))
    ok = st == 409 and presc_count == 0
    record("I-23", "确认测试", "接诊与处方", "硬拦截处方提交被服务端拒绝且不落库",
           "提交返回 409，就诊记录中处方数仍为 0", ok,
           "HTTP %s，prescriptions=%s" % (st, presc_count), ms)

    # I-24 软提示提交缺少理由
    st, p, ms = call("POST", "/api/prescriptions/submit", token=doctor,
                     body={"visitId": visit_id, "items": items([("IBU", 150, "mg", 3, 3)])})
    ok = st == 400 and "理由" in (p.get("message") or "")
    record("I-24", "确认测试", "接诊与处方", "软提示处方未填写理由不能提交",
           "HTTP 400，提示填写继续用药理由", ok, "HTTP %s，message=%s" % (st, p.get("message")), ms)

    # I-25 软提示带理由提交
    st, p, ms = call("POST", "/api/prescriptions/submit", token=doctor,
                     body={"visitId": visit_id, "items": items([("IBU", 150, "mg", 3, 3)]),
                           "overrideReason": "家长知情同意，临床评估可继续"})
    d = data_of(st, p) or {}
    st2, p2, _ = call("GET", "/api/visits/%s" % visit_id, token=doctor)
    detail = data_of(st2, p2) or {}
    prescs = detail.get("prescriptions", [])
    ok = (st == 200 and d.get("prescriptionId") and len(prescs) == 1
          and prescs[0].get("checkLevel") == 1 and prescs[0].get("overrideReason"))
    record("I-25", "确认测试", "接诊与处方", "软提示处方填写理由后提交成功并留痕",
           "处方落库，checkLevel=1，overrideReason 有值", ok,
           "HTTP %s，prescriptions=%s，level=%s" % (st, len(prescs), prescs[0].get("checkLevel") if prescs else None), ms)

    # I-26 正常处方提交
    st, p, ms = call("POST", "/api/prescriptions/submit", token=doctor,
                     body={"visitId": visit_id, "items": items([("IBU", 100, "mg", 3, 3)])})
    st2, p2, _ = call("GET", "/api/visits/%s" % visit_id, token=doctor)
    presc_count = len((data_of(st2, p2) or {}).get("prescriptions", []))
    ok = st == 200 and presc_count == 2
    record("I-26", "确认测试", "接诊与处方", "校验通过的处方提交成功",
           "处方落库，就诊下处方数为 2", ok, "HTTP %s，prescriptions=%s" % (st, presc_count), ms)

    # I-27 完成接诊
    st, p, ms = call("POST", "/api/visits/%s/complete" % visit_id, token=doctor)
    st2, p2, _ = call("GET", "/api/doctor/workbench", token=doctor)
    wb = data_of(st2, p2) or {}
    completed = next((a for a in wb.get("appointments", []) if a.get("appointmentId") == target["appointmentId"]), None)
    ok = st == 200 and p.get("code") == 0 and completed and completed.get("status") == 4
    record("I-27", "确认测试", "接诊与处方", "完成接诊并结束预约",
           "visit 完成，预约状态变为已完成", ok,
           "HTTP %s，appointmentStatus=%s" % (st, completed.get("status") if completed else None), ms)

    # I-39 已完成就诊禁止修改诊断
    st, p, ms = call("PUT", "/api/visits/%s" % visit_id, token=doctor,
                     body={"chiefComplaint": "尝试修改", "diagnosis": "尝试修改诊断"})
    ok = st == 400 and "结束" in (p.get("message") or "")
    record("I-39", "确认测试", "接诊与处方", "已完成就诊的诊断内容不可修改",
           "再次修改诊断返回 400，提示就诊已结束", ok,
           "HTTP %s，message=%s" % (st, p.get("message")), ms)

    # I-28 预约与号源扣减
    st, p, _ = call("GET", "/api/slots?days=7", token=parent1)
    slots = data_of(st, p) or []
    today = date.today().isoformat()
    future = [s for s in slots if s.get("date", "") > today and s.get("remain", 0) > 0]
    if not future:
        raise RuntimeError("没有可用的未来号源")
    slot = future[0]
    st, p, ms = call("POST", "/api/appointments", token=parent1, body={"childId": 1, "slotId": slot["slotId"]})
    d = data_of(st, p) or {}
    st2, p2, _ = call("GET", "/api/slots?days=7", token=parent1)
    after = next((s for s in (data_of(st2, p2) or []) if s.get("slotId") == slot["slotId"]), None)
    ok = st == 200 and d.get("appointmentId") and after and after.get("remain") == slot["remain"] - 1
    record("I-28", "确认测试", "预约就诊", "家长预约成功并扣减号源",
           "返回预约号，号源余量减 1", ok,
           "HTTP %s，remain %s -> %s" % (st, slot.get("remain"), after.get("remain") if after else None), ms)
    appointment_id = d.get("appointmentId")

    # I-29 重复预约
    st, p, ms = call("POST", "/api/appointments", token=parent1, body={"childId": 1, "slotId": slot["slotId"]})
    ok = st == 409
    record("I-29", "确认测试", "预约就诊", "同一儿童重复预约同一号源被拒绝",
           "HTTP 409", ok, "HTTP %s，message=%s" % (st, p.get("message")), ms)

    # I-30 取消预约回补
    st, p, ms = call("POST", "/api/appointments/%s/cancel" % appointment_id, token=parent1,
                     body={"reason": "接口测试取消"})
    d = data_of(st, p) or {}
    st2, p2, _ = call("GET", "/api/slots?days=7", token=parent1)
    after = next((s for s in (data_of(st2, p2) or []) if s.get("slotId") == slot["slotId"]), None)
    ok = st == 200 and d.get("status") == 5 and after and after.get("remain") == slot["remain"]
    record("I-30", "确认测试", "预约就诊", "取消预约并回补号源",
           "预约状态变为已取消，号源余量恢复", ok,
           "HTTP %s，status=%s，remain=%s" % (st, d.get("status"), after.get("remain") if after else None), ms)

    # I-31 家长数据隔离（就诊记录）
    st, p, ms = call("GET", "/api/parent/children/2/visits", token=parent1)
    ok = st == 403
    record("I-31", "确认测试", "家长服务", "未绑定儿童的就诊记录不可见",
           "HTTP 403", ok, "HTTP %s，message=%s" % (st, p.get("message")), ms)

    # I-32 绑定儿童
    st1, p1, _ = call("POST", "/api/parent/binding", token=parent1,
                      body={"archiveNo": "4401202503000001", "phoneLast4": "0000"})
    st2, p2, ms = call("POST", "/api/parent/binding", token=parent1,
                       body={"archiveNo": "4401202503000001", "phoneLast4": "5678"})
    d = data_of(st2, p2) or {}
    ok = st1 == 400 and st2 == 200 and len(d.get("children", [])) == 2
    record("I-32", "确认测试", "家长服务", "绑定儿童时校验档案号与手机号后四位",
           "错误后四位返回 400；正确后绑定成功，家庭儿童数变 2", ok,
           "wrong=%s，correct=%s，children=%s" % (st1, st2, len(d.get("children", []))), ms)

    # I-33 规则修改与审计
    st, p, ms = call("GET", "/api/admin/rules", token=dept_admin)
    rules = data_of(st, p) or []
    ibu_rule = next((r for r in rules if r.get("ruleNo") == "R-IBU-01"), None)
    if not ibu_rule:
        raise RuntimeError("未找到 R-IBU-01")
    st, p, ms = call("PUT", "/api/admin/rules/%s" % ibu_rule["id"], token=dept_admin,
                     body={"ageMin": ibu_rule["ageMin"], "ageMax": ibu_rule["ageMax"],
                           "doseMax": 31, "doseMin": 10, "version": "V2026.1", "note": "接口测试调整上限至 31"})
    st2, p2, _ = call("GET", "/api/admin/audit-logs?type=RULE_UPDATE&limit=5", token=dept_admin)
    logs = data_of(st2, p2) or []
    ok = st == 200 and p.get("code") == 0 and any(l.get("target") == "R-IBU-01" for l in logs)
    record("I-33", "集成测试", "管理端", "管理员修改剂量规则并写入审计日志",
           "规则更新成功，操作日志出现 R-IBU-01 的规则修改记录", ok,
           "HTTP %s，logs=%s" % (st, len(logs)), ms)

    # I-34 用户与权限（严格版：账号与角色权限仅系统管理员可查）
    st, p, ms = call("GET", "/api/admin/users", token=sys_admin)
    users = data_of(st, p) or []
    st2, p2, _ = call("GET", "/api/admin/role-permissions", token=sys_admin)
    perms = data_of(st2, p2) or []
    st3, p3, _ = call("GET", "/api/admin/dashboard", token=dept_admin)
    dash = data_of(st3, p3) or {}
    st4, p4, _ = call("GET", "/api/admin/users", token=dept_admin)
    st5, p5, _ = call("GET", "/api/admin/role-permissions", token=dept_admin)
    ok = (st == 200 and len(users) >= 7 and len(perms) >= 20 and dash.get("children") is not None
          and st4 == 403 and st5 == 403)
    record("I-34", "集成测试", "管理端", "管理首页、账号与角色权限查询及严格权限边界",
           "系统管理员可查询账号、权限矩阵与仪表盘；科室管理员访问账号/角色权限接口返回 403", ok,
           "users=%s，permissions=%s，children=%s，deptUsers=%s，deptPermissions=%s"
           % (len(users), len(perms), dash.get("children"), st4, st5), ms)

    # I-35 退出登录使令牌失效
    st, p, _ = call("POST", "/api/auth/logout", token=sys_admin)
    st2, p2, ms = call("GET", "/api/auth/me", token=sys_admin)
    ok = st == 200 and st2 == 401
    record("I-35", "集成测试", "认证与权限", "退出登录后令牌立即失效",
           "注销成功；原令牌再访问返回 401", ok,
           "logout=%s，meAfterLogout=%s" % (st, st2), ms)

    # I-36 登录失败锁定
    statuses = []
    for i in range(5):
        st, p, ms = call("POST", "/api/auth/login", body={"username": "parent2", "password": "bad-password"})
        statuses.append(st)
    st, p, ms2 = call("POST", "/api/auth/login", body={"username": "parent2", "password": "123456"})
    ok = statuses[:4] == [401, 401, 401, 401] and statuses[4] == 423 and st == 423
    record("I-36", "集成测试", "认证与权限", "连续失败 5 次锁定账号 30 分钟",
           "前 4 次 401，第 5 次 423；锁定期间正确密码仍返回 423", ok,
           "attempts=%s，lockedLogin=%s" % (statuses, st), ms + ms2)

    # I-37 处方校验响应时间
    times = []
    for i in range(5):
        st, p, ms = call("POST", "/api/prescriptions/check", token=doctor,
                         body={"childId": 1, "items": items([("IBU", 100, "mg", 3, 3)])})
        times.append(ms)
    ok = max(times) < 1000
    record("I-37", "确认测试", "非功能测试", "用药安全校验响应时间不超过 1 秒",
           "5 次校验的最大耗时 < 1000ms", ok,
           "max=%.2fms，avg=%.2fms" % (max(times), sum(times) / len(times)), max(times))

    # I-38 生长曲线响应时间
    st, p, ms = call("GET", "/api/growth/children/1/curve?indicator=height", token=parent1)
    ok = st == 200 and ms < 3000
    record("I-38", "确认测试", "非功能测试", "生长曲线查询响应时间不超过 3 秒",
           "请求成功且耗时 < 3000ms", ok, "HTTP %s，%.2fms" % (st, ms), ms)

    passed = sum(1 for r in RESULTS if r["passed"])
    summary = {
        "total": len(RESULTS), "passed": passed, "failed": len(RESULTS) - passed,
        "passRate": round(passed * 100.0 / len(RESULTS), 2) if RESULTS else 0,
        "executedAt": time.strftime("%Y-%m-%d %H:%M:%S"),
        "baseUrl": BASE, "results": RESULTS
    }
    with open(os.path.join(OUT_DIR, "api-integration-results.json"), "w", encoding="utf-8") as f:
        json.dump(summary, f, ensure_ascii=False, indent=2)
    with open(os.path.join(OUT_DIR, "api-integration-results.txt"), "w", encoding="utf-8") as f:
        f.write("total=%d passed=%d failed=%d passRate=%.2f%%\n" %
                (summary["total"], passed, summary["failed"], summary["passRate"]))
        for r in RESULTS:
            f.write("%s | %s | %s | %s | %s | %s\n" %
                    ("PASS" if r["passed"] else "FAIL", r["id"], r["level"], r["module"], r["title"], r["actual"]))
    print("===== SUMMARY =====")
    print("total=%d passed=%d failed=%d passRate=%.2f%%" %
          (summary["total"], passed, summary["failed"], summary["passRate"]))
    if passed != len(RESULTS):
        sys.exit(1)


if __name__ == "__main__":
    main()
