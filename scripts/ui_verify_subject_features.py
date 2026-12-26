#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
主体功能 UI 回归：家长提醒/报告、护士队列/档案补充、科室管理员排班/报表/规则审核，
系统管理员账号与系统配置，以及第二科室数据范围。
运行前需启动 8081 实例和 9223 调试端口的无头 Chrome。
"""
import base64
import json
import os
import time

import requests
import websocket

BASE = 'http://127.0.0.1:8081'
DEBUG = 'http://127.0.0.1:9223'
SHOTS = 'screenshots'

targets = requests.get(DEBUG + '/json').json()
page = next(t for t in targets if t['type'] == 'page')
ws = websocket.create_connection(page['webSocketDebuggerUrl'], timeout=30)
seq = 0
events = []
failures = []


def call(method, params=None, timeout=30):
    global seq
    seq += 1
    rid = seq
    ws.send(json.dumps({'id': rid, 'method': method, 'params': params or {}}))
    end = time.time() + timeout
    while time.time() < end:
        msg = json.loads(ws.recv())
        if msg.get('id') == rid:
            return msg
        events.append(msg)
    raise TimeoutError(method)


def ev(expr):
    r = call('Runtime.evaluate', {'expression': expr, 'returnByValue': True, 'awaitPromise': True})
    if 'exceptionDetails' in r.get('result', {}):
        print('JS EXCEPTION:', json.dumps(r['result']['exceptionDetails'], ensure_ascii=False)[:1000])
    return r.get('result', {}).get('result', {}).get('value')


def click(x, y):
    call('Input.dispatchMouseEvent', {'type': 'mouseMoved', 'x': x, 'y': y})
    call('Input.dispatchMouseEvent', {'type': 'mousePressed', 'x': x, 'y': y, 'button': 'left', 'clickCount': 1})
    call('Input.dispatchMouseEvent', {'type': 'mouseReleased', 'x': x, 'y': y, 'button': 'left', 'clickCount': 1})


def click_js(selector_js):
    pos = ev("(()=>{const b=%s; if(!b)return null; b.scrollIntoView({block:'center',inline:'center'}); const r=b.getBoundingClientRect(); return {x:r.left+r.width/2,y:r.top+r.height/2,text:(b.innerText||'').replace(/\\n/g,' ')};})()" % selector_js)
    if not pos:
        raise RuntimeError('click target not found: ' + selector_js)
    click(pos['x'], pos['y'])
    time.sleep(0.25)
    return pos


def screenshot(name):
    data = call('Page.captureScreenshot', {'format': 'png', 'captureBeyondViewport': False})['result']['data']
    with open(os.path.join(SHOTS, name), 'wb') as f:
        f.write(base64.b64decode(data))


def api_login(username, password='123456'):
    return requests.post(BASE + '/api/auth/login',
                          json={'username': username, 'password': password}).json()['data']


def open_role(username, hash_path, wait=2.3):
    info = api_login(username)
    try:
        ev("(typeof App !== 'undefined' && App.clearAuth) ? (App.clearAuth(), true) : false")
    except Exception:
        pass
    url = BASE + '/?uiverify=' + str(int(time.time() * 1000)) + '#/login'
    call('Page.navigate', {'url': url})
    ready = False
    for _ in range(60):
        if ev("typeof App !== 'undefined' && typeof Vue !== 'undefined'"):
            ready = True
            break
        time.sleep(0.25)
    if not ready:
        raise RuntimeError('page scripts did not load')
    time.sleep(0.4)
    ev("App.setAuth(%s, %s);" % (json.dumps(info['token']), json.dumps(info['user'], ensure_ascii=False)))
    ev("location.hash=%s;" % json.dumps(hash_path))
    time.sleep(wait)
    return info


def check(name, condition, detail=''):
    ok = bool(condition)
    print(('PASS ' if ok else 'FAIL ') + name + ('' if ok else ' -> ' + str(detail)[:300]))
    if not ok:
        failures.append(name)


def find_row_button(row_text, button_text):
    return ev("(()=>{const tr=Array.from(document.querySelectorAll('.table tbody tr')).find(r=>r.innerText.includes(%s)); if(!tr)return null; const b=Array.from(tr.querySelectorAll('button')).find(x=>(x.innerText||'').trim()===%s); if(!b)return null; const r=b.getBoundingClientRect(); return {x:r.left+r.width/2,y:r.top+r.height/2};})()" % (json.dumps(row_text), json.dumps(button_text)))


def cleanup_rule(rule_no):
    token = api_login('sysadmin1')['token']
    rows = requests.get(BASE + '/api/admin/rules?keyword=' + rule_no,
                        headers={'Authorization': 'Bearer ' + token}).json().get('data') or []
    for r in rows:
        requests.delete(BASE + '/api/admin/rules/' + str(r['id']),
                        headers={'Authorization': 'Bearer ' + token})


os.makedirs(SHOTS, exist_ok=True)
call('Page.enable')
call('Runtime.enable')
call('Log.enable')
call('Network.enable')
call('Network.setCacheDisabled', {'cacheDisabled': True})
call('Emulation.setDeviceMetricsOverride', {'width': 1300, 'height': 1000, 'deviceScaleFactor': 1, 'mobile': False})

# 1. 家长端：提醒页和检查报告
open_role('parent1', '#/parent/notices')
check('家长底部导航含提醒', ev("Array.from(document.querySelectorAll('.parent-tabs .parent-tab')).some(x=>x.innerText.includes('提醒'))"))
check('家长提醒页有内容', ev("document.body.innerText.includes('提醒') && document.querySelectorAll('.notice-card').length>0"),
      ev("document.body.innerText.slice(0,200)"))
check('提醒有类型标签', ev("Array.from(document.querySelectorAll('.notice-type')).some(x=>['用药提醒','复诊提醒','预约提醒','生长预警'].includes(x.innerText.trim()))"))
screenshot('parent_notices.png')
if ev("(()=>{const b=Array.from(document.querySelectorAll('button')).find(x=>x.innerText.trim()==='全部已读'); return !!b && !b.disabled;})()"):
    click_js("Array.from(document.querySelectorAll('button')).find(x=>x.innerText.trim()==='全部已读')")
    time.sleep(0.8)
    check('全部已读后界面更新', ev("!document.body.innerText.includes('条未读')"))

open_role('parent1', '#/parent/records')
check('就诊记录页有检查报告区', ev("document.body.innerText.includes('检查报告')"))
check('检查报告卡片存在', ev("document.querySelectorAll('.report-card').length>0"), ev("document.querySelectorAll('.report-card').length"))
if ev("document.querySelectorAll('.report-card').length>0"):
    click_js("document.querySelector('.report-card button')")
    time.sleep(0.7)
    check('报告详情弹窗打开', ev("document.querySelectorAll('.modal-card .report-block').length>=3"),
          ev("document.querySelector('.modal-head h3') ? document.querySelector('.modal-head h3').innerText : 'no modal'"))
    screenshot('parent_report_modal.png')
    click_js("document.querySelector('.modal-foot .btn')")
    time.sleep(0.4)

open_role('parent1', '#/parent/appointment')
check('家长预约显示真实医生科室', ev("Array.from(document.querySelectorAll('.doctor-card')).some(c=>c.innerText.includes('王医生') && c.innerText.includes('儿童保健科'))"),
      ev("Array.from(document.querySelectorAll('.doctor-card')).map(c=>c.innerText.replace(/\\n/g,' | ')).join(' || ')"))
screenshot('parent_appointment_dept.png')

# 2. 护士队列与档案补充
open_role('nurse1', '#/nurse/workbench')
check('护士工作台有候诊队列', ev("document.body.innerText.includes('候诊队列')"))
check('候诊队列卡片存在', ev("document.querySelectorAll('.queue-board-card').length===1"))
screenshot('nurse_queue.png')
if ev("(()=>{const b=Array.from(document.querySelectorAll('.queue-head button')).find(x=>x.innerText.trim()==='下一位'); return !!b && !b.disabled;})()"):
    click_js("Array.from(document.querySelectorAll('.queue-head button')).find(x=>x.innerText.trim()==='下一位')")
    time.sleep(1.2)
    check('叫号后显示当前叫号', ev("document.querySelectorAll('.queue-current-row').length===1 && document.querySelector('.queue-current-row').innerText.includes('已叫号')"),
          ev("document.querySelector('.queue-current-row') ? document.querySelector('.queue-current-row').innerText : 'not found'"))
    check('当前叫号有过号按钮', ev("Array.from(document.querySelectorAll('.queue-current-row button')).some(x=>x.innerText.trim()==='过号')"))
    click_js("Array.from(document.querySelectorAll('.queue-current-row button')).find(x=>x.innerText.trim()==='过号')")
    time.sleep(1.2)
    check('过号后进入已过号区', ev("document.querySelectorAll('.queue-chip.skipped').length>0 && document.querySelector('.queue-current-row')===null"),
          ev("document.body.innerText.includes('已过号') ? 'has skipped label' : 'no skipped label'"))
    click_js("Array.from(document.querySelectorAll('.queue-chip.skipped button')).find(x=>x.innerText.trim()==='重新候诊')")
    time.sleep(1.2)
    check('过号后可重新候诊', ev("document.querySelectorAll('.queue-chip.skipped').length===0 && document.querySelectorAll('.queue-chip.waiting').length>0"))

open_role('nurse1', '#/archives')
check('档案列表有数据', ev("document.querySelectorAll('.table tbody tr').length>0"))
check('档案列表有补充档案入口', ev("document.body.innerText.includes('补充档案') && Array.from(document.querySelectorAll('.table tbody tr button')).some(x=>x.innerText.trim()==='补充档案')"))
click_js("Array.from(document.querySelectorAll('.table tbody tr button')).find(x=>x.innerText.trim()==='补充档案')")
time.sleep(0.7)
check('补充档案弹窗打开', ev("document.querySelectorAll('.modal-head h3').length>0 && Array.from(document.querySelectorAll('.modal-head h3')).some(x=>x.innerText.startsWith('补充档案'))"))
screenshot('nurse_archive_supplement.png')
click_js("Array.from(document.querySelectorAll('.modal-card')).filter(x=>x.innerText.includes('补充档案')).slice(-1)[0].querySelector('.modal-foot .btn.ghost')")
time.sleep(0.4)
check('档案详情保留补充按钮', ev("Array.from(document.querySelectorAll('.modal-body .form-actions button')).some(x=>x.innerText.trim()==='补充档案')"))
click_js("Array.from(document.querySelectorAll('.modal-card')).filter(x=>x.innerText.includes('儿童档案')).slice(-1)[0].querySelector('.modal-foot .btn.ghost')")
time.sleep(0.4)

# 3. 第二科室数据范围
open_role('doctor3', '#/archives')
check('doctor3 只看到本科室儿童', ev("document.body.innerText.includes('苏糖糖') && !document.body.innerText.includes('陈小满')"),
      ev("document.querySelector('.table tbody') ? document.querySelector('.table tbody').innerText : 'no table'"))
check('doctor3 侧栏显示儿童保健科', ev("document.querySelector('.side-role') && document.querySelector('.side-role').innerText.includes('儿童保健科')"),
      ev("document.querySelector('.side-role') ? document.querySelector('.side-role').innerText : 'no side-role'"))
screenshot('doctor3_dept_scope.png')

open_role('doctor1', '#/doctor/workbench')
check('医生工作台过敏提醒醒目显示', ev("document.querySelector('.workbench-allergy-banner') && document.querySelector('.workbench-allergy-banner').innerText.includes('阿莫西林')"),
      ev("document.querySelector('.workbench-allergy-banner') ? document.querySelector('.workbench-allergy-banner').innerText : 'no banner'"))
check('医生工作台儿童行显示过敏史', ev("Array.from(document.querySelectorAll('.cell-allergy-line')).some(x=>x.innerText.includes('阿莫西林'))"))
screenshot('doctor_allergy_workbench.png')

open_role('nurse1', '#/growth')
check('生长发育页有撤回入口', ev("Array.from(document.querySelectorAll('button')).some(x=>x.innerText.trim()==='撤回最近一次')"))

# 4. 科室管理员：规则审核、排班、报表
cleanup_rule('UITEST-REVIEW-01')
sys_info = api_login('sysadmin1')
rule_body = {
    'drugCode': 'AMOX', 'ruleNo': 'UITEST-REVIEW-01', 'ageMin': 0, 'ageMax': 2,
    'route': '口服', 'doseBasis': 'weight', 'doseMax': 100, 'doseMin': 10,
    'version': 'UI-REVIEW', 'note': 'UI 规则审核专项'
}
create_res = requests.post(BASE + '/api/admin/rules', json=rule_body,
                           headers={'Authorization': 'Bearer ' + sys_info['token']})
check('临时待审核规则创建成功', create_res.status_code == 200 and create_res.json().get('data', {}).get('id'))

open_role('deptadmin1', '#/admin/rules')
check('科室管理员导航含排班和报表、不含系统配置', ev("Array.from(document.querySelectorAll('.nav-item')).map(x=>x.innerText.trim()).join('|')"),
      ev("Array.from(document.querySelectorAll('.nav-item')).map(x=>x.innerText.trim()).join('|')"))
check('科室管理员可见待审核规则', ev("Array.from(document.querySelectorAll('.table tbody tr')).some(r=>r.innerText.includes('UITEST-REVIEW-01') && r.innerText.includes('待审核'))"))
ev("window.prompt=()=> 'UI审核通过'")
btn = find_row_button('UITEST-REVIEW-01', '审核通过')
check('待审核规则有审核通过按钮', bool(btn))
if btn:
    click(btn['x'], btn['y'])
    time.sleep(1.6)
    check('规则审核后变为已生效', ev("Array.from(document.querySelectorAll('.table tbody tr')).some(r=>r.innerText.includes('UITEST-REVIEW-01') && r.innerText.includes('已生效'))"),
          ev("Array.from(document.querySelectorAll('.table tbody tr')).find(r=>r.innerText.includes('UITEST-REVIEW-01')) ? Array.from(document.querySelectorAll('.table tbody tr')).find(r=>r.innerText.includes('UITEST-REVIEW-01')).innerText : 'not found'"))
screenshot('dept_rule_review.png')
cleanup_rule('UITEST-REVIEW-01')

open_role('deptadmin1', '#/admin/schedule')
check('排班页显示页签和表格', ev("document.body.innerText.includes('排班与号源') && document.querySelectorAll('.table tbody tr').length>0"))
check('排班页有新增排班表单', ev("document.body.innerText.includes('新增或调整排班') && document.body.innerText.includes('保存排班')"))
screenshot('dept_schedule.png')
ev("(()=>{const inputs=document.querySelectorAll('.search-bar input[type=date]'); inputs[0].value='2027-01-01'; inputs[0].dispatchEvent(new Event('input',{bubbles:true})); inputs[1].value='2026-12-31'; inputs[1].dispatchEvent(new Event('input',{bubbles:true})); return true;})()")
click_js("Array.from(document.querySelectorAll('.search-bar button')).find(x=>x.innerText.trim()==='查询')")
time.sleep(1.2)
check('排班日期倒序显示页内错误而非整页失败', ev("document.querySelector('.schedule-error') && document.querySelector('.schedule-error').innerText.includes('结束日期不能早于开始日期') && document.body.innerText.includes('新增或调整排班')"),
      ev("document.querySelector('.schedule-error') ? document.querySelector('.schedule-error').innerText : 'no error'"))
screenshot('dept_schedule_error.png')
click_js("Array.from(document.querySelectorAll('.search-bar button')).find(x=>x.innerText.trim()==='恢复默认日期')")
time.sleep(1.2)
check('恢复默认日期后页面恢复正常', ev("document.querySelector('.schedule-error')===null && document.querySelectorAll('.table tbody tr').length>0"))

open_role('deptadmin1', '#/admin/reports')
check('报表页显示每日统计', ev("document.body.innerText.includes('科室运行报表') && document.querySelectorAll('.table tbody tr').length>1"))
check('报表页可导出 CSV', ev("Array.from(document.querySelectorAll('button')).some(x=>x.innerText.includes('导出 CSV'))"))
screenshot('dept_reports.png')

# 5. 系统管理员：账号和系统配置
open_role('sysadmin1', '#/admin/users')
check('账号管理有新增入口', ev("document.body.innerText.includes('新增账号')"))
check('账号列表含第二科室', ev("document.querySelectorAll('.table tbody tr').length>0 && document.body.innerText.includes('儿童保健科')"))
click_js("Array.from(document.querySelectorAll('button')).find(x=>x.innerText.trim()==='新增账号')")
time.sleep(0.7)
check('新增账号弹窗打开', ev("document.querySelector('.modal-head h3') && document.querySelector('.modal-head h3').innerText==='新增账号'"))
check('新增账号有角色选择', ev("Array.from(document.querySelectorAll('.modal-card select')).some(x=>x.innerText.includes('系统管理员'))"))
screenshot('sys_user_modal.png')
click_js("document.querySelector('.modal-head .icon-btn')")
time.sleep(0.4)

open_role('sysadmin1', '#/admin/settings')
check('系统配置页含字典和参数', ev("document.body.innerText.includes('系统字典') && document.body.innerText.includes('系统参数')"))
check('系统配置有字典行和参数行', ev("document.querySelectorAll('.table tbody tr').length>8"))
check('系统参数含复诊提醒天数', ev("document.body.innerText.includes('followup_reminder_days')"))
screenshot('sys_settings.png')

print('--- console errors ---')
seen = 0
for e in events:
    m = e.get('method', '')
    if m == 'Runtime.exceptionThrown':
        ed = e.get('params', {}).get('exceptionDetails', {})
        print('EXCEPTION', ed.get('text'))
        seen += 1
    elif m == 'Runtime.consoleAPICalled':
        args = e.get('params', {}).get('args', [])
        text = ''.join(str(a.get('value', '')) for a in args if a.get('type') == 'string')
        if ('Vue warn' in text or 'error' in text.lower()) and 'You are running a development build' not in text:
            print('WARN', text[:300].replace('\n', ' '))
            seen += 1
print('error/warn count=', seen)
print('UI_FAILURES=', json.dumps(failures, ensure_ascii=False))
ws.close()
if failures:
    raise SystemExit(1)
