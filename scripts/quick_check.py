#!/usr/bin/env python3
"""QUENCH 日常轻量自检：单浏览器、单页面 resize 测量，默认只测目标视口 + 主视口回归。
用法示例:
  timeout 45s python3 scripts/quick_check.py
  timeout 45s python3 scripts/quick_check.py --views 390x776:16,390x844:0 --shot /tmp/quench.png
"""
import argparse, functools, http.server, json, os, socketserver, sys, threading, time
from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PROF = {"uid":"u_demo","username":"demo","nickname":"晚风","inviteCode":"EMS589","onCall":True,
        "privacy":{"showStatus":True,"showStreak":True,"showHistory":True}}

class QuietHandler(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *args): pass

def parse_views(s):
    views = []
    for item in s.split(','):
        item = item.strip()
        if not item: continue
        size, _, sb = item.partition(':')
        w, h = size.lower().split('x')
        views.append((int(w), int(h), int(sb or 0), size.lower()))
    if not views: raise ValueError('empty views')
    return views

MEASURE_JS = r"""() => {
  const q = s => document.querySelector(s);
  const R = e => { if(!e) return null; const r=e.getBoundingClientRect(); return {t:+r.top.toFixed(1), b:+r.bottom.toFixed(1), w:+r.width.toFixed(1), h:+r.height.toFixed(1)}; };
  const stripEl=q('#view-sos .sos-calm-icons'), tabEl=q('.tabbar-wrap'), orbEl=q('#view-sos .sos-orb-face');
  const smalls=[...document.querySelectorAll('#view-sos .sos-calm-icons small')].map(e=>e.getBoundingClientRect().bottom);
  const strip=R(stripEl), tab=R(tabEl), orb=R(orbEl);
  return {
    ver: (typeof WEB_VERSION_NAME!=='undefined' ? WEB_VERSION_NAME : '?'),
    code: (typeof WEB_VERSION_CODE!=='undefined' ? WEB_VERSION_CODE : '?'),
    sw: document.documentElement.scrollWidth, cw: document.documentElement.clientWidth,
    sh: document.documentElement.scrollHeight, ih: innerHeight,
    strip, tab, orb,
    icons: document.querySelectorAll('#view-sos .sos-ico-item').length,
    stripGap: (strip && tab) ? +(tab.t - strip.b).toFixed(1) : null,
    smallGap: (tab && smalls.length) ? +(tab.t - Math.max(...smalls)).toFixed(1) : null
  };
}"""

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--views', default='390x776:16,390x844:0', help='w x h[:safe-bottom], 逗号分隔')
    ap.add_argument('--shot', default='/tmp/quench_check_latest.png', help='截图路径；--no-shot 可关闭')
    ap.add_argument('--shot-view', default='first', help='要截图的视口 size（如 390x776）或 first/none')
    ap.add_argument('--no-shot', action='store_true')
    ap.add_argument('--file', default='dev.html')
    args = ap.parse_args()
    views = parse_views(args.views)
    t0 = time.time()
    errors, failures = [], []

    os.chdir(ROOT)
    handler = functools.partial(QuietHandler, directory=ROOT)
    srv = socketserver.ThreadingTCPServer(('127.0.0.1', 0), handler)
    srv.daemon_threads = True
    port = srv.server_address[1]
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    shot_path = None if args.no_shot else args.shot
    shot_view = views[0][3] if args.shot_view == 'first' else args.shot_view

    try:
        with sync_playwright() as p:
            br = p.chromium.launch(executable_path='/usr/local/bin/chromium', headless=True,
                                   args=['--no-sandbox','--autoplay-policy=no-user-gesture-required'])
            w0, h0, _, _ = views[0]
            ctx = br.new_context(viewport={'width':w0,'height':h0}, device_scale_factor=2, is_mobile=True, has_touch=True)
            page = ctx.new_page()
            page.set_default_timeout(8000)
            page.on('pageerror', lambda e: errors.append('pageerror: ' + str(e)[:180]))
            page.on('console', lambda m: errors.append('console: ' + m.text[:180]) if m.type == 'error' else None)
            page.on('response', lambda r: failures.append(f'HTTP {r.status} {r.url.split("/")[-1][:40]}') if r.status >= 400 else None)
            page.route('**/api*', lambda r: r.fulfill(status=200, content_type='application/json',
                body=json.dumps({'ok':True,'data':{'profile':PROF,'now':0,'onCall':True,'onlineFriends':[],'onlineCount':0}}, ensure_ascii=False)))
            page.route('https://miaoda.feishu.cn/**', lambda r: r.fulfill(status=200, content_type='text/css', body=''))
            page.add_init_script("(() => {try{localStorage.setItem('zichi_dev_auth_v1',JSON.stringify({token:'test',profile:%s,guest:false}));}catch(e){}})();" % json.dumps(PROF, ensure_ascii=False))
            url = f'http://127.0.0.1:{port}/{args.file}?t={int(time.time()*1000)}'
            page.goto(url, wait_until='commit', timeout=10000)
            page.wait_for_selector('.tab-sos', state='visible', timeout=8000)
            page.locator('.tab-sos').click()
            page.wait_for_selector('#view-sos .sos-calm-icons', state='visible', timeout=8000)
            page.wait_for_timeout(120)

            for w, h, sb, key in views:
                page.set_viewport_size({'width': w, 'height': h})
                page.evaluate("(v) => document.documentElement.style.setProperty('--safe-bottom', v)", f'{sb}px')
                page.wait_for_timeout(100)
                d = page.evaluate(MEASURE_JS)
                ok = True
                if d['strip'] is None or d['tab'] is None:
                    failures.append(f'{key}: missing SOS layout elements'); ok = False
                else:
                    if d['stripGap'] is None or d['stripGap'] < 14: failures.append(f'{key}: folder gap {d["stripGap"]} < 14'); ok = False
                    if d['smallGap'] is None or d['smallGap'] < 14: failures.append(f'{key}: small text gap {d["smallGap"]} < 14'); ok = False
                if d['sw'] > d['cw'] + 1: failures.append(f'{key}: horizontal overflow {d["sw"]}>{d["cw"]}'); ok = False
                print(f"{'PASS' if ok else 'FAIL'} {key}" + (f" sb{sb}" if sb else "") +
                      f" ver={d['ver']}/{d['code']} orb={d['orb']['w'] if d['orb'] else '-'}" +
                      f" gapStrip={d['stripGap']} gapSmall={d['smallGap']} scrollH={d['sh']}/{d['ih']}")
                if shot_path and key == shot_view:
                    os.makedirs(os.path.dirname(os.path.abspath(shot_path)), exist_ok=True)
                    page.screenshot(path=shot_path, full_page=False)
            br.close()
    except Exception as e:
        failures.append('exception: ' + str(e)[:300])
    finally:
        srv.shutdown()

    if errors: failures += errors[:5]
    if failures:
        for f in failures: print('  - ' + f)
        print(f"RESULT: FAIL ({len(failures)} issue, {time.time()-t0:.1f}s)")
        return 1
    extra = f" shot={shot_path}" if shot_path else ''
    print(f"RESULT: PASS ({len(views)} views, {time.time()-t0:.1f}s){extra}")
    return 0

if __name__ == '__main__':
    sys.exit(main())
