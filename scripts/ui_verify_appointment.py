import base64, json, time, requests, websocket

BASE = 'http://127.0.0.1:8080'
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
        print('JS EXCEPTION:', json.dumps(r['result']['exceptionDetails'], ensure_ascii=False)[:800])
    return r.get('result', {}).get('result', {}).get('value')

def click(x, y):
    call('Input.dispatchMouseEvent', {'type': 'mouseMoved', 'x': x, 'y': y})
    call('Input.dispatchMouseEvent', {'type': 'mousePressed', 'x': x, 'y': y, 'button': 'left', 'clickCount': 1})
    call('Input.dispatchMouseEvent', {'type': 'mouseReleased', 'x': x, 'y': y, 'button': 'left', 'clickCount': 1})

def rect_of(selector_js):
    return ev("(()=>{const b=%s; if(!b)return null; b.scrollIntoView({block:'center',inline:'center'}); const r=b.getBoundingClientRect(); return {x:r.left+r.width/2,y:r.top+r.height/2,text:(b.innerText||'').replace(/\\n/g,' ')};})()" % selector_js)

def screenshot(path):
    data = call('Page.captureScreenshot', {'format': 'png', 'captureBeyondViewport': False})['result']['data']
    with open(path, 'wb') as f:
        f.write(base64.b64decode(data))

call('Page.enable')
call('Runtime.enable')
call('Log.enable')
call('Network.enable')
call('Network.setCacheDisabled', {'cacheDisabled': True})
call('Emulation.setDeviceMetricsOverride', {'width': 1300, 'height': 1200, 'deviceScaleFactor': 1, 'mobile': False})
call('Page.navigate', {'url': BASE + '/?uiverify=' + str(int(time.time())) + '#/login'})
time.sleep(1.5)
call('Page.reload', {'ignoreCache': True})
time.sleep(1.5)

login = requests.post(BASE + '/api/auth/login', json={'username': 'parent1', 'password': '123456'}).json()['data']
token = login['token']
ev("App.setAuth(%s, %s); location.hash='#/parent/appointment';" % (json.dumps(token), json.dumps(login['user'], ensure_ascii=False)))
time.sleep(2.5)

print('STEP 1 page=', ev("location.hash"))
print('dates=', ev("Array.from(document.querySelectorAll('.date-tab')).map(b=>b.innerText.replace(/\\n/g,' '))"))
print('selected=', ev("document.querySelector('.date-tab.selected').innerText.replace(/\\n/g,' ')"))

# all seven date tabs must be fully clickable (the last one used to be clipped)
tabs = ev("Array.from(document.querySelectorAll('.date-tab')).map(b=>{const r=b.getBoundingClientRect();return {t:b.innerText.replace(/\\n/g,' '),x:r.left+r.width/2,y:r.top+r.height/2,w:r.width,l:r.left,r:r.right,hit:(document.elementFromPoint(r.left+r.width/2,r.top+r.height/2)||{}).className};})")
print('all tabs geometry=', tabs)
target30 = ev("(()=>{const b=Array.from(document.querySelectorAll('.date-tab')).find(x=>x.innerText.includes('12/30')); const r=b.getBoundingClientRect(); const hit=document.elementFromPoint(r.left+r.width/2,r.top+r.height/2); return {x:r.left+r.width/2,y:r.top+r.height/2,hit:hit?hit.className:null};})()")
print('12/30 target=', target30)
click(target30['x'], target30['y'])
time.sleep(0.5)
print('selected after clicking 12/30=', ev("document.querySelector('.date-tab.selected').innerText.replace(/\\n/g,' ')"))

# choose 12/26
target = ev("(()=>{const b=Array.from(document.querySelectorAll('.date-tab')).find(x=>x.innerText.includes('12/26')); const r=b.getBoundingClientRect(); return {x:r.left+r.width/2,y:r.top+r.height/2};})()")
click(target['x'], target['y'])
time.sleep(0.6)
print('STEP 2 selected after clicking 12/26=', ev("document.querySelector('.date-tab.selected').innerText.replace(/\\n/g,' ')"))

# click first available slot
slot = ev("(()=>{const b=Array.from(document.querySelectorAll('.slot-btn')).find(x=>!x.disabled); const r=b.getBoundingClientRect(); return {x:r.left+r.width/2,y:r.top+r.height/2,text:b.innerText.replace(/\\n/g,' ')};})()")
print('STEP 3 slot=', slot)
click(slot['x'], slot['y'])
time.sleep(0.8)
print('STEP 4 modal=', ev("document.querySelector('.modal-mask') ? document.querySelector('.modal-mask').innerText.replace(/\\n/g,' | ').slice(0,260) : 'NONE'"))
screenshot(SHOTS + '/appointment_fix_confirm_modal.png')

# confirm booking in the modal
confirm = rect_of("Array.from(document.querySelectorAll('.modal-foot .btn')).find(b=>b.innerText.indexOf('确认预约')>=0)")
print('STEP 5 confirm button=', confirm)
click(confirm['x'], confirm['y'])
time.sleep(2.2)
print('STEP 6 success banner=', ev("document.querySelector('.success-banner') ? document.querySelector('.success-banner').innerText.replace(/\\n/g,' | ') : 'NONE'"))
print('STEP 7 appointment rows=', ev("Array.from(document.querySelectorAll('.appt-row')).map(r=>r.innerText.replace(/\\n/g,' | '))"))
screenshot(SHOTS + '/appointment_fix_success.png')

# verify date tabs still respond after booking
target2 = ev("(()=>{const b=Array.from(document.querySelectorAll('.date-tab')).find(x=>x.innerText.includes('12/27')); const r=b.getBoundingClientRect(); return {x:r.left+r.width/2,y:r.top+r.height/2};})()")
click(target2['x'], target2['y'])
time.sleep(0.6)
print('STEP 8 selected after post-booking date click=', ev("document.querySelector('.date-tab.selected').innerText.replace(/\\n/g,' ')"))

# cancel the new appointment through the UI
cancel_btn = rect_of("Array.from(document.querySelectorAll('.appt-row button')).find(b=>b.innerText.trim()==='取消')")
print('STEP 9 cancel button=', cancel_btn)
click(cancel_btn['x'], cancel_btn['y'])
time.sleep(0.6)
print('STEP 10 cancel modal=', ev("document.querySelector('.modal-mask') ? document.querySelector('.modal-mask').innerText.replace(/\\n/g,' | ').slice(0,180) : 'NONE'"))
confirm_cancel = rect_of("Array.from(document.querySelectorAll('.modal-foot .btn')).find(b=>b.innerText.indexOf('确认取消')>=0)")
click(confirm_cancel['x'], confirm_cancel['y'])
time.sleep(2.2)
print('STEP 11 after cancel rows=', ev("Array.from(document.querySelectorAll('.appt-row')).map(r=>r.innerText.replace(/\\n/g,' | '))"))
print('STEP 12 after cancel home appointments=', requests.get(BASE + '/api/parent/home', headers={'Authorization': 'Bearer ' + token}).json()['data']['appointments'])

print('--- console errors ---')
seen = 0
for e in events:
    m = e.get('method', '')
    if m == 'Runtime.exceptionThrown':
        ed = e.get('params', {}).get('exceptionDetails', {})
        print('EXCEPTION', ed.get('text'), 'line', ed.get('lineNumber'))
        seen += 1
    elif m == 'Runtime.consoleAPICalled':
        args = e.get('params', {}).get('args', [])
        text = ''.join(str(a.get('value', '')) for a in args if a.get('type') == 'string')
        if 'Vue warn' in text or 'weekLabel' in text or 'shortDate' in text:
            print('WARN', text[:300].replace('\n', ' '))
            seen += 1
print('error/warn count=', seen)
ws.close()
