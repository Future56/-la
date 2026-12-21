#!/usr/bin/env python3
"""正式发版本地回归：三档标准视口五页 + 本次修复视口 + SOS 核心链路，单浏览器复用页面。"""
import argparse, functools, http.server, json, os, socketserver, sys, threading, time
from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PROF = {"uid":"u_demo","username":"demo","nickname":"晚风","inviteCode":"EMS589","onCall":True,
        "privacy":{"showStatus":True,"showStreak":True,"showHistory":True}}

class QuietHandler(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *args): pass

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--file', default='index.html')
    ap.add_argument('--name', default='')
    ap.add_argument('--code', type=int, default=0)
    ap.add_argument('--shot', default='/tmp/quench_formal_regression.png')
    args = ap.parse_args()
    t0 = time.time(); failures = []; passes = 0
    def check(name, cond, detail=''):
        nonlocal passes
        if cond: passes += 1
        else: failures.append(f'{name}: {detail}')

    os.chdir(ROOT)
    srv = socketserver.ThreadingTCPServer(('127.0.0.1', 0), functools.partial(QuietHandler, directory=ROOT))
    srv.daemon_threads = True; port = srv.server_address[1]
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    page_errors = []; net_errors = []
    try:
        with sync_playwright() as p:
            br = p.chromium.launch(executable_path='/usr/local/bin/chromium', headless=True,
                                   args=['--no-sandbox','--autoplay-policy=no-user-gesture-required'])
            ctx = br.new_context(viewport={'width':390,'height':844}, device_scale_factor=2, is_mobile=True, has_touch=True)
            page = ctx.new_page(); page.set_default_timeout(8000)
            page.on('pageerror', lambda e: page_errors.append(str(e)[:200]))
            page.on('console', lambda m: page_errors.append('console: ' + m.text[:200]) if m.type == 'error' else None)
            page.on('response', lambda r: net_errors.append(f'{r.status} {r.url.split("/")[-1][:40]}') if r.status >= 400 else None)
            page.route('**/api*', lambda r: r.fulfill(status=200, content_type='application/json',
                body=json.dumps({'ok':True,'data':{'profile':PROF,'now':0,'onCall':True,'onlineFriends':[],'onlineCount':0}}, ensure_ascii=False)))
            page.route('https://miaoda.feishu.cn/**', lambda r: r.fulfill(status=200, content_type='text/css', body=''))
            page.add_init_script("(() => {try{localStorage.setItem('zichi_auth_v2',JSON.stringify({token:'test',profile:%s,guest:false}));}catch(e){}})();" % json.dumps(PROF, ensure_ascii=False))
            page.goto(f'http://127.0.0.1:{port}/{args.file}?t={int(time.time()*1000)}', wait_until='commit', timeout=10000)
            page.wait_for_selector('.tabbar', state='visible', timeout=8000)
            page.wait_for_timeout(300)

            ver = page.evaluate("() => ({name:(typeof WEB_VERSION_NAME!=='undefined'?WEB_VERSION_NAME:'?'), code:(typeof WEB_VERSION_CODE!=='undefined'?WEB_VERSION_CODE:'?'), dev:(typeof DEV_MODE!=='undefined'?DEV_MODE:'?'), poll:(typeof SOS_POLL_ACTIVE_MS!=='undefined'?SOS_POLL_ACTIVE_MS:'?')})")
            if args.name: check('versionName', ver['name'] == args.name, str(ver))
            if args.code: check('versionCode', ver['code'] == args.code, str(ver))
            check('DEV_MODE=false', ver['dev'] is False, str(ver))
            check('formal poll=2000', ver['poll'] == 2000, str(ver))

            # 三档标准视口：五页切换 + 无横向溢出
            tabs = [('view-home','首页'), ('view-friends','好友'), ('view-sos','请帮帮我'), ('view-explore','探索'), ('view-me','我的')]
            for w, h in [(390,844), (320,568), (430,932)]:
                page.set_viewport_size({'width':w,'height':h}); page.wait_for_timeout(80)
                for view, label in tabs:
                    sel = '.tab-sos' if view == 'view-sos' else f"[data-view='{view}']"
                    page.locator(sel).click(); page.wait_for_timeout(100)
                    active = page.evaluate("(id) => document.getElementById(id).classList.contains('active')", view)
                    sw, cw = page.evaluate("() => [document.documentElement.scrollWidth, document.documentElement.clientWidth]")
                    check(f'{w}x{h} {label} active', active, view)
                    check(f'{w}x{h} {label} no overflow', sw <= cw + 1, f'{sw}>{cw}')

            # SOS 三入口与核心链路（390x844）
            page.set_viewport_size({'width':390,'height':844}); page.wait_for_timeout(80)
            page.locator('.tab-sos').click(); page.wait_for_selector('#view-sos .sos-calm-icons', state='visible', timeout=8000)
            page.wait_for_timeout(150)
            info = page.evaluate("""() => ({
              icons: document.querySelectorAll('#view-sos .sos-ico-item').length,
              legacy: document.querySelectorAll('.sos-calm-card').length,
              imgs: [...document.querySelectorAll('#view-sos .sos-calm-icons img')].map(i => ({ok:i.complete && i.naturalWidth>0, nw:i.naturalWidth, src:i.getAttribute('src')})),
              texts: [...document.querySelectorAll('#view-sos .sos-calm-icons .sos-ico-item b')].map(e=>e.textContent.trim())
            })""")
            check('SOS three entries', info['icons'] == 3, str(info))
            check('SOS entry labels', info['texts'] == ['缓口气','骂醒我','心理热线'], str(info['texts']))
            check('SOS no legacy card', info['legacy'] == 0, str(info['legacy']))
            check('SOS three icons loaded', len(info['imgs']) == 3 and all(i['ok'] and i['nw'] == 360 for i in info['imgs']), str(info['imgs']))

            # 心理热线
            page.locator('.sos-ico-item.hotline').click(); page.wait_for_timeout(350)
            hot = page.evaluate("() => ({show:document.getElementById('sheetMask').classList.contains('show'), tel:!!document.querySelector('#sheetBody a[href=\"tel:12356\"]')})")
            check('SOS hotline sheet', hot['show'] and hot['tel'], str(hot))
            page.evaluate("closeSheet()"); page.wait_for_timeout(200)

            # 缓口气
            page.locator('.sos-ico-item.calm').click(); page.wait_for_timeout(450)
            calm = page.evaluate("() => {const o=document.getElementById('calm15Overlay'); return {show:!!o && o.classList.contains('show'), copy:document.getElementById('calm15Copy')?.textContent||''};}")
            check('SOS calm overlay', calm['show'] and len(calm['copy'].strip()) > 0, str(calm))
            page.evaluate("closeSosCalm15(true)"); page.wait_for_timeout(200)
            check('SOS calm closes', page.evaluate("() => !document.getElementById('calm15Overlay') || !document.getElementById('calm15Overlay').classList.contains('show')"))

            # 骂醒我：短按不开，长按 1.5s 打开
            def wake_down():
                page.evaluate("() => document.getElementById('sosWakeBtn').dispatchEvent(new PointerEvent('pointerdown',{bubbles:true,cancelable:true,pointerId:7,pointerType:'touch',isPrimary:true,button:0}))")
            def wake_up():
                page.evaluate("() => document.getElementById('sosWakeBtn').dispatchEvent(new PointerEvent('pointerup',{bubbles:true,cancelable:true,pointerId:7,pointerType:'touch',isPrimary:true,button:0}))")
            wake_down(); page.wait_for_timeout(250); wake_up(); page.wait_for_timeout(250)
            check('SOS wake short press cancelled', page.evaluate("() => !document.getElementById('sosWakeOverlay') || !document.getElementById('sosWakeOverlay').classList.contains('show')"))
            wake_down(); page.wait_for_timeout(1750); wake_up(); page.wait_for_timeout(500)
            wake = page.evaluate("() => {const o=document.getElementById('sosWakeOverlay'); return {show:!!o && o.classList.contains('show'), text:(o?.innerText||'')};}")
            check('SOS wake long press opens', wake['show'] and '醒醒。' in wake['text'], wake['text'][:60])
            page.evaluate("closeSosWake()"); page.wait_for_timeout(300)
            check('SOS wake closes back', page.evaluate("() => document.getElementById('view-sos').classList.contains('active')"))

            # 关键视口布局回归（含本次修复的 390x776 + 16px 安全区）
            for w, h, sb in [(390,844,0), (390,776,16), (320,568,0), (430,932,0)]:
                page.set_viewport_size({'width':w,'height':h})
                page.evaluate("(v) => document.documentElement.style.setProperty('--safe-bottom', v)", f'{sb}px')
                page.wait_for_timeout(100)
                d = page.evaluate("""() => {
                  const R=e=>{if(!e)return null;const r=e.getBoundingClientRect();return {t:+r.top.toFixed(1),b:+r.bottom.toFixed(1)}};
                  const strip=R(document.querySelector('#view-sos .sos-calm-icons')), tab=R(document.querySelector('.tabbar-wrap'));
                  const sm=[...document.querySelectorAll('#view-sos .sos-calm-icons small')].map(e=>e.getBoundingClientRect().bottom);
                  return {strip,tab,stripGap:+(tab.t-strip.b).toFixed(1),smallGap:+(tab.t-Math.max(...sm)).toFixed(1),
                    sw:document.documentElement.scrollWidth,cw:document.documentElement.clientWidth,sh:document.documentElement.scrollHeight,ih:innerHeight};
                }""")
                tag = f'{w}x{h}' + (f'+sb{sb}' if sb else '')
                check(f'{tag} strip gap>=14', d['stripGap'] >= 14, str(d['stripGap']))
                check(f'{tag} small gap>=14', d['smallGap'] >= 14, str(d['smallGap']))
                check(f'{tag} no horizontal overflow', d['sw'] <= d['cw'] + 1, f"{d['sw']}>{d['cw']}")
                check(f'{tag} fits screen', d['sh'] <= h + 1, f"{d['sh']}>{h}")
                print(f"LAYOUT {tag} gapStrip={d['stripGap']} gapSmall={d['smallGap']} scrollH={d['sh']}/{d['ih']}")

            # 回到 390x844 截图
            page.set_viewport_size({'width':390,'height':844})
            page.evaluate("() => document.documentElement.style.setProperty('--safe-bottom','0px')")
            page.locator('.tab-sos').click(); page.wait_for_timeout(200)
            if args.shot:
                os.makedirs(os.path.dirname(os.path.abspath(args.shot)), exist_ok=True)
                page.screenshot(path=args.shot)
            br.close()
    except Exception as e:
        failures.append('exception: ' + str(e)[:300])
    finally:
        srv.shutdown()

    failures += ['pageerror: ' + e for e in page_errors[:5]]
    failures += ['network: ' + e for e in net_errors[:5]]
    if failures:
        for f in failures: print('  - ' + f)
        print(f'FORMAL_REGRESSION_FAIL ({len(failures)} fail, {passes} pass, {time.time()-t0:.1f}s)')
        return 1
    print(f'FORMAL_REGRESSION_PASS ({passes} checks, {time.time()-t0:.1f}s) shot={args.shot}')
    return 0

if __name__ == '__main__':
    sys.exit(main())
