import base64, json, time, requests, websocket

BASE = 'http://127.0.0.1:8081'
DEBUG = 'http://127.0.0.1:9223'
SHOTS = 'screenshots'

targets = requests.get(DEBUG + '/json').json()
page = next(t for t in targets if t['type'] == 'page')
ws = websocket.create_connection(page['webSocketDebuggerUrl'], timeout=30)
seq = 0
events = []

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
    pos = ev("(()=>{const b=%s; if(!b)return null; const r=b.getBoundingClientRect(); return {x:r.left+r.width/2,y:r.top+r.height/2,text:(b.innerText||'').replace(/\\n/g,' ')};})()" % selector_js)
    if not pos:
        raise RuntimeError('click target not found: ' + selector_js)
    click(pos['x'], pos['y'])
    return pos

def screenshot(path):
    data = call('Page.captureScreenshot', {'format': 'png', 'captureBeyondViewport': False})['result']['data']
    with open(path, 'wb') as f:
        f.write(base64.b64decode(data))

def login(username):
    return requests.post(BASE + '/api/auth/login', json={'username': username, 'password': '123456'}).json()['data']

def open_page(role):
    info = login(role)
    try:
        ev("(typeof App !== 'undefined' && App.clearAuth) ? (App.clearAuth(), true) : false")
    except Exception:
        pass
    url = BASE + '/?uiverify=' + str(int(time.time())) + '#/login'
    call('Page.navigate', {'url': url})
    ready = False
    for _ in range(40):
        if ev("typeof App !== 'undefined' && typeof Vue !== 'undefined'"):
            ready = True
            break
        time.sleep(0.25)
    if not ready:
        raise RuntimeError('page scripts did not load')
    time.sleep(0.5)
    ev("App.setAuth(%s, %s);" % (json.dumps(info['token']), json.dumps(info['user'], ensure_ascii=False)))
    default = 'dashboard'
    ev("location.hash='#/admin/%s';" % default)
    time.sleep(2.0)
    return info

def set_field(span_text, value):
    ok = ev("""(()=>{
      const label=Array.from(document.querySelectorAll('.modal-card .form-field')).find(l=>{
        const s=l.querySelector('span'); return s && s.innerText.trim()===%s;
      });
      if(!label) return false;
      const el=label.querySelector('input,select');
      if(!el) return false;
      el.value=%s;
      el.dispatchEvent(new Event(el.tagName==='SELECT'?'change':'input',{bubbles:true}));
      return true;
    })()""" % (json.dumps(span_text), json.dumps(str(value))))
    if not ok:
        raise RuntimeError('field not found: ' + span_text)
    time.sleep(0.1)

def rule_row_button(rule_no, button_text):
    return ev("(()=>{const tr=Array.from(document.querySelectorAll('.table tbody tr')).find(r=>r.innerText.includes(%s)); if(!tr)return null; const b=Array.from(tr.querySelectorAll('button')).find(x=>(x.innerText||'').trim()===%s); if(!b)return null; const r=b.getBoundingClientRect(); return {x:r.left+r.width/2,y:r.top+r.height/2};})()" % (json.dumps(rule_no), json.dumps(button_text)))

call('Page.enable')
call('Runtime.enable')
call('Log.enable')
call('Network.enable')
call('Network.setCacheDisabled', {'cacheDisabled': True})
call('Emulation.setDeviceMetricsOverride', {'width': 1300, 'height': 1000, 'deviceScaleFactor': 1, 'mobile': False})

# Department admin: no user menu, no add/delete buttons.
dept = open_page('deptadmin1')
print('DEPT menu=', ev("Array.from(document.querySelectorAll('.nav-item')).map(x=>x.innerText.trim())"))
click_js("Array.from(document.querySelectorAll('.nav-item')).find(x=>x.innerText.includes('药品规则'))")
time.sleep(1.8)
print('DEPT rules add buttons=', ev("Array.from(document.querySelectorAll('button')).filter(x=>x.innerText.includes('新增规则')||x.innerText.trim()==='删除').length"))
print('DEPT rules edit buttons=', ev("Array.from(document.querySelectorAll('.table tbody tr button')).filter(x=>x.innerText.trim()==='编辑').length"))
screenshot(SHOTS + '/admin_dept_rules.png')

# Direct navigation to users should be denied by the backend.
ev("location.hash='#/admin/users'")
time.sleep(1.2)
print('DEPT direct users error=', ev("document.body.innerText.includes('无权') ? 'forbidden' : 'no-error-marker'"))
ev("location.hash='#/admin/rules'")
time.sleep(1.2)

# System admin: all four menus, rule CRUD controls.
sys_admin = open_page('sysadmin1')
print('SYS menu=', ev("Array.from(document.querySelectorAll('.nav-item')).map(x=>x.innerText.trim())"))
click_js("Array.from(document.querySelectorAll('.nav-item')).find(x=>x.innerText.includes('药品规则'))")
time.sleep(2.0)
print('SYS add rules button=', ev("Array.from(document.querySelectorAll('button')).filter(x=>x.innerText.includes('新增规则')).length"))
print('SYS delete buttons=', ev("Array.from(document.querySelectorAll('.table tbody tr button')).filter(x=>x.innerText.trim()==='删除').length"))
screenshot(SHOTS + '/admin_sys_rules.png')

# Create a rule through the UI.
click_js("Array.from(document.querySelectorAll('button')).find(x=>x.innerText.includes('新增规则'))")
time.sleep(0.7)
print('MODAL title=', ev("document.querySelector('.modal-head h3').innerText"))
set_field('药品', 'IBU')
set_field('规则编号', 'UITEST-IBU-01')
print('MODAL route=', ev("Array.from(document.querySelectorAll('.modal-card .form-field')).find(l=>l.querySelector('span') && l.querySelector('span').innerText.trim()==='给药途径').querySelector('input').value"))
set_field('适用月龄下限', '0')
set_field('适用月龄上限', '5')
set_field('每日上限（mg）', '30')
set_field('每日下限（mg）', '10')
set_field('规则版本', 'VTEST.UI')
set_field('备注', '管理端界面专项验证规则')
screenshot(SHOTS + '/admin_sys_create_modal.png')
click_js("document.querySelector('.modal-foot .btn.primary')")
time.sleep(2.2)
print('AFTER CREATE row=', ev("(()=>{const tr=Array.from(document.querySelectorAll('.table tbody tr')).find(r=>r.innerText.includes('UITEST-IBU-01')); return tr?tr.innerText.replace(/\\n/g,' | '):'NONE';})()"))

# Query through the search box, then clear.
ev("(()=>{const i=document.querySelector('.search-bar .search-input'); i.value='UITEST-IBU-01'; i.dispatchEvent(new Event('input',{bubbles:true}));})()")
click_js("Array.from(document.querySelectorAll('.search-bar button')).find(x=>x.innerText.trim()==='查询')")
time.sleep(1.2)
print('AFTER SEARCH row count=', ev("document.querySelectorAll('.table tbody tr').length"))
ev("(()=>{const i=document.querySelector('.search-bar .search-input'); i.value=''; i.dispatchEvent(new Event('input',{bubbles:true}));})()")
click_js("Array.from(document.querySelectorAll('.search-bar button')).find(x=>x.innerText.trim()==='查询')")
time.sleep(1.2)

# Edit the rule through the UI.
edit = rule_row_button('UITEST-IBU-01', '编辑')
if not edit:
    raise RuntimeError('edit button missing')
click(edit['x'], edit['y'])
time.sleep(0.6)
set_field('每日上限（mg）', '31')
click_js("document.querySelector('.modal-foot .btn.primary')")
time.sleep(1.8)
print('AFTER EDIT row=', ev("(()=>{const tr=Array.from(document.querySelectorAll('.table tbody tr')).find(r=>r.innerText.includes('UITEST-IBU-01')); return tr?tr.innerText.replace(/\\n/g,' | '):'NONE';})()"))

# Delete the rule through the UI (confirm is replaced for headless verification).
ev("window.confirm=()=>true")
delete = rule_row_button('UITEST-IBU-01', '删除')
if not delete:
    raise RuntimeError('delete button missing')
click(delete['x'], delete['y'])
time.sleep(1.8)
print('AFTER DELETE row=', ev("(()=>{const tr=Array.from(document.querySelectorAll('.table tbody tr')).find(r=>r.innerText.includes('UITEST-IBU-01')); return tr?tr.innerText.replace(/\\n/g,' | '):'NONE';})()"))

# Leave no test rule behind even if the UI delete above failed.
cleanup = requests.get(BASE + '/api/admin/rules?keyword=UITEST-IBU-01', headers={'Authorization': 'Bearer ' + sys_admin['token']}).json().get('data') or []
for r in cleanup:
    requests.delete(BASE + '/api/admin/rules/' + str(r['id']), headers={'Authorization': 'Bearer ' + sys_admin['token']})
if cleanup:
    print('API cleanup removed', len(cleanup))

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
ws.close()
