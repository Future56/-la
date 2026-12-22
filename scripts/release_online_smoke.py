#!/usr/bin/env python3
"""正式发版线上校验：线上哈希/清单/APK 一致性 + 正式版游客态关键页面快速冒烟。"""
import argparse, hashlib, json, os, re, sys, time, urllib.request
from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HOST_DEFAULT = 'https://zichi-d6g4hl1uo44213fbe-1325799323.tcloudbaseapp.com'

def fetch(url, timeout=25):
    req = urllib.request.Request(url, headers={'Cache-Control':'no-cache','Pragma':'no-cache','User-Agent':'QUENCH-ReleaseCheck'})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read()

def md5(b): return hashlib.md5(b).hexdigest()

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--version', required=True)
    ap.add_argument('--code', type=int, required=True)
    ap.add_argument('--notes-file', required=True)
    ap.add_argument('--host', default=HOST_DEFAULT)
    ap.add_argument('--shot', default='/tmp/quench_formal_online.png')
    args = ap.parse_args()
    os.chdir(ROOT)
    t0 = time.time(); failures = []; passes = 0
    def check(name, cond, detail=''):
        nonlocal passes
        if cond: passes += 1
        else: failures.append(f'{name}: {detail}')
    cb = str(int(time.time()))
    notes = open(args.notes_file, encoding='utf-8').read().strip()

    # 1) 线上 index.html 与本地正式版一致
    local_idx = open('index.html','rb').read()
    online_idx = fetch(f'{args.host}/index.html?cb={cb}')
    check('online index md5', md5(online_idx) == md5(local_idx), f"{md5(online_idx)} != {md5(local_idx)}")
    # 2) 清单内容与版本一致
    online_upd = fetch(f'{args.host}/app-update.json?cb={cb}')
    online_ver = fetch(f'{args.host}/version.json?cb={cb}')
    try:
        upd = json.loads(online_upd); ver = json.loads(online_ver)
        check('app-update version', upd.get('versionCode') == args.code and upd.get('versionName') == args.version, str({k:upd.get(k) for k in ['versionCode','versionName']}))
        check('version.json version', ver.get('versionCode') == args.code and ver.get('versionName') == args.version, str({k:ver.get(k) for k in ['versionCode','versionName']}))
        check('manifests notes match', upd.get('notes','').strip() == notes and ver.get('notes','').strip() == notes)
        check('apkUrl', upd.get('apkUrl','').endswith(f'/downloads/quench-v{args.version}.apk'), str(upd.get('apkUrl')))
    except Exception as e:
        failures.append('manifest parse: ' + str(e)[:160]); upd = {}
    # 3) 线上 APK 与本地 dist 一致
    local_apk_path = f'dist/downloads/quench-v{args.version}.apk'
    if os.path.exists(local_apk_path):
        local_apk = open(local_apk_path,'rb').read()
        try:
            online_apk = fetch(f'{args.host}/downloads/quench-v{args.version}.apk?cb={cb}', timeout=40)
            check('online apk md5', md5(online_apk) == md5(local_apk), f"{md5(online_apk)} != {md5(local_apk)}")
            print(f"APK md5={md5(local_apk)} size={len(local_apk)}")
        except Exception as e:
            failures.append('online apk fetch: ' + str(e)[:160])
    else:
        failures.append('missing local APK: ' + local_apk_path)

    # 4) 正式版游客态冒烟
    page_errors = []; net_errors = []
    try:
        with sync_playwright() as p:
            br = p.chromium.launch(executable_path='/usr/local/bin/chromium', headless=True,
                                   args=['--no-sandbox','--autoplay-policy=no-user-gesture-required'])
            ctx = br.new_context(viewport={'width':390,'height':844}, device_scale_factor=2, is_mobile=True, has_touch=True)
            page = ctx.new_page(); page.set_default_timeout(10000)
            page.on('pageerror', lambda e: page_errors.append(str(e)[:200]))
            page.on('console', lambda m: page_errors.append('console: ' + m.text[:200]) if m.type == 'error' else None)
            page.on('response', lambda r: net_errors.append(f'{r.status} {r.url.split("/")[-1][:40]}') if r.status >= 400 else None)
            page.route('https://miaoda.feishu.cn/**', lambda r: r.fulfill(status=200, content_type='text/css', body=''))
            page.goto(f'{args.host}/index.html?release={args.code}&cb={cb}', wait_until='commit', timeout=15000)
            # 新用户首启：先展示启动进入页（约 2s）后自动弹出注册/登录层；等它出现再点游客入口
            page.wait_for_timeout(400)
            try:
                page.wait_for_selector('#authGuest', state='visible', timeout=5000)
                page.locator('#authGuest').click()
            except Exception:
                pass
            page.wait_for_selector('.tabbar', state='visible', timeout=10000)
            page.wait_for_timeout(400)
            v = page.evaluate("() => ({name:WEB_VERSION_NAME, code:WEB_VERSION_CODE, dev:DEV_MODE, poll:SOS_POLL_ACTIVE_MS})")
            check('online formal version', v['name'] == args.version and v['code'] == args.code and v['dev'] is False and v['poll'] == 2000, str(v))
            for view, label in [('view-home','首页'), ('view-friends','好友'), ('view-explore','探索'), ('view-me','我的')]:
                page.locator(f"[data-view='{view}']").click(); page.wait_for_timeout(120)
                active = page.evaluate("(id) => document.getElementById(id).classList.contains('active')", view)
                sw, cw = page.evaluate("() => [document.documentElement.scrollWidth, document.documentElement.clientWidth]")
                check(f'online {label} active', active); check(f'online {label} overflow', sw <= cw + 1, f'{sw}>{cw}')
            page.locator("[data-view='view-home']").click(); page.wait_for_timeout(150)
            if args.shot:
                os.makedirs(os.path.dirname(os.path.abspath(args.shot)), exist_ok=True)
                page.screenshot(path=args.shot)
            br.close()
    except Exception as e:
        failures.append('browser: ' + str(e)[:250])
    failures += ['pageerror: ' + e for e in page_errors[:5]]
    failures += ['network: ' + e for e in net_errors[:5]]
    if failures:
        for f in failures: print('  - ' + f)
        print(f'ONLINE_SMOKE_FAIL ({len(failures)} fail, {passes} pass, {time.time()-t0:.1f}s)')
        return 1
    print(f'ONLINE_SMOKE_PASS ({passes} checks, {time.time()-t0:.1f}s) version={args.version}/{args.code} shot={args.shot}')
    return 0

if __name__ == '__main__':
    sys.exit(main())
