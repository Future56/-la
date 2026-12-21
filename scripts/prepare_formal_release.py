#!/usr/bin/env python3
"""正式版元数据准备：dev.html -> index.html，并同步 Java/CHANGELOG/README。可重复运行（已准备则跳过）。"""
import json, os, re, shutil, sys, time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
os.chdir(ROOT)

def fail(msg):
    print('PREPARE_ERROR ' + msg, file=sys.stderr); sys.exit(1)

def read(p): return open(p, encoding='utf-8').read()
def write(p, s):
    os.makedirs(os.path.dirname(p) or '.', exist_ok=True)
    open(p, 'w', encoding='utf-8').write(s)

def java_escape(s):
    return s.replace('\\', '\\\\').replace('"', '\\"').replace('\n', '\\n')

def main():
    if len(sys.argv) != 4:
        fail('usage: prepare_formal_release.py <versionName> <versionCode> <notesFile>')
    version, code_s, notes_file = sys.argv[1], sys.argv[2], sys.argv[3]
    if not re.fullmatch(r'\d+\.\d+\.\d+', version): fail('versionName must be x.y.z')
    if not code_s.isdigit(): fail('versionCode must be integer')
    code = int(code_s)
    if not os.path.exists(notes_file): fail('missing notes file: ' + notes_file)
    notes = []
    for line in read(notes_file).splitlines():
        t = re.sub(r'^\s*[-•*]\s*', '', line).strip()
        if t: notes.append(t)
    if not notes: fail('notes file has no items')
    banned = re.compile(r'(界面|视觉|美化|配色|排版|响应式|图标|动画|样式|工程内部|GitHub|versionCode|构建脚本)')
    for n in notes:
        if banned.search(n): fail('notes must only contain user-facing functional changes/fixes: ' + n)

    dev = read('dev.html')
    idx = read('index.html')
    java_path = 'android/java/com/zichi/quench/MainActivity.java'
    java_src = read(java_path)
    m_code = re.search(r'const WEB_VERSION_CODE = (\d+);', idx)
    m_name = re.search(r'const WEB_VERSION_NAME = "([^"]+)";', idx)
    if not m_code or not m_name: fail('cannot parse current index.html version constants')
    old_code, old_name = int(m_code.group(1)), m_name.group(1)

    already = (f'const WEB_VERSION_CODE = {code};' in idx and f'const WEB_VERSION_NAME = "{version}";' in idx)
    if already:
        checks = [
            f'static final int VERSION_CODE = {code};' in java_src,
            f'static final String VERSION_NAME = "{version}";' in java_src,
            f'case {code}: return "{version}";' in java_src,
            f'case {code}:\n                return ' in java_src,
            f'## v{version}' in read('CHANGELOG.md'),
            f'**v{version}**：单文件 H5 + Android App（versionCode {code}）' in read('README.md'),
            os.path.exists('dist/index.html') and read('dist/index.html') == idx,
        ]
        if not all(checks):
            fail('index.html already at target but other metadata incomplete; restore backup or finish manually before retry')
        write(f'releases/formal/v{version}/notes.txt', '\n'.join('• ' + n for n in notes) + '\n')
        print(f'PREPARE_SKIP already prepared v{version}/{code} notes={len(notes)}')
        return

    if code <= old_code: fail(f'versionCode {code} must be > current {old_code}')
    # 备份将被修改的核心文件
    backup = f'/tmp/quench_release_backup_{version}_{time.strftime("%H%M%S")}'
    os.makedirs(backup, exist_ok=True)
    for f in ['index.html', 'dist/index.html', java_path, 'CHANGELOG.md', 'README.md', 'dev.html']:
        if os.path.exists(f):
            dst = os.path.join(backup, f); os.makedirs(os.path.dirname(dst), exist_ok=True)
            shutil.copy2(f, dst)

    # 1) index.html: 只允许三处正式常量差异
    new_idx = re.sub(r'const WEB_VERSION_CODE = \d+;', f'const WEB_VERSION_CODE = {code};', dev, count=1)
    new_idx = re.sub(r'const WEB_VERSION_NAME = "[^"]+";', f'const WEB_VERSION_NAME = "{version}";', new_idx, count=1)
    new_idx = re.sub(r'const SOS_POLL_ACTIVE_MS = \d+;', 'const SOS_POLL_ACTIVE_MS = 2000;', new_idx, count=1)
    def norm(s):
        s = re.sub(r'const WEB_VERSION_CODE = \d+;', 'const WEB_VERSION_CODE = X;', s, count=1)
        s = re.sub(r'const WEB_VERSION_NAME = "[^"]+";', 'const WEB_VERSION_NAME = X;', s, count=1)
        return re.sub(r'const SOS_POLL_ACTIVE_MS = \d+;', 'const SOS_POLL_ACTIVE_MS = X;', s, count=1)
    if norm(new_idx) != norm(dev): fail('index.html differs from dev.html beyond allowed constants')
    if f'const WEB_VERSION_CODE = {code};' not in new_idx or f'const WEB_VERSION_NAME = "{version}";' not in new_idx or 'const SOS_POLL_ACTIVE_MS = 2000;' not in new_idx:
        fail('failed to write formal constants into index.html')
    write('index.html', new_idx)
    write('dist/index.html', new_idx)

    # 2) MainActivity.java
    ns = re.sub(r'static final int VERSION_CODE = \d+;', f'static final int VERSION_CODE = {code};', java_src, count=1)
    ns = re.sub(r'static final String VERSION_NAME = "[^"]+";', f'static final String VERSION_NAME = "{version}";', ns, count=1)
    m = re.search(r'(private static String versionNameFor\(int code\) \{.*?)(            default: return "";)', ns, re.S)
    if not m: fail('versionNameFor block not found')
    if f'case {code}: return "{version}";' not in m.group(1):
        ns = ns[:m.start(2)] + f'            case {code}: return "{version}";\n' + ns[m.start(2):]
    m = re.search(r'(private static String changelogFor\(int code\) \{.*?)(            default:\n                return "";)', ns, re.S)
    if not m: fail('changelogFor block not found')
    if f'case {code}:' not in m.group(1):
        entries = ['• ' + n for n in notes]
        parts = [e + ('\n' if i < len(entries) - 1 else '') for i, e in enumerate(entries)]
        literals = ' +\n                        '.join('"' + java_escape(p) + '"' for p in parts)
        block = f'            case {code}:\n                return {literals};\n'
        ns = ns[:m.start(2)] + block + ns[m.start(2):]
    write(java_path, ns)

    # 3) CHANGELOG.md
    cl = read('CHANGELOG.md')
    if f'## v{version}' not in cl:
        section = f'## v{version}\n\n相对 v{old_name}：\n\n' + '\n'.join('- ' + n for n in notes) + '\n\n---\n\n'
        pos = cl.find('\n## v')
        if pos == -1: cl = cl.rstrip() + '\n\n' + section
        else: cl = cl[:pos+1] + section + cl[pos+1:]
        write('CHANGELOG.md', cl)

    # 4) README.md
    rd = read('README.md')
    rd, n = re.subn(r'当前版本 \*\*v\d+\.\d+\.\d+\*\*：单文件 H5 \+ Android App（versionCode \d+）',
                    f'当前版本 **v{version}**：单文件 H5 + Android App（versionCode {code}）', rd, count=1)
    if n != 1: fail('README current version pattern not found')
    if f'| v{version} |' not in rd:
        lines = rd.splitlines()
        last = max((i for i, l in enumerate(lines) if l.startswith('| v')), default=None)
        if last is None: fail('README version table not found')
        summary = '；'.join(n.rstrip('。') for n in notes)
        lines.insert(last + 1, f'| v{version} | {summary}；Android v{version}（versionCode {code}，签名 APK 正式发布） |')
        rd = '\n'.join(lines) + ('\n' if rd.endswith('\n') else '')
    write('README.md', rd)

    # 5) 元数据 & 更新说明单源副本
    os.makedirs(f'releases/formal/v{version}', exist_ok=True)
    write(f'releases/formal/v{version}/notes.txt', '\n'.join('• ' + n for n in notes) + '\n')
    write(f'releases/formal/v{version}/meta.json', json.dumps({
        'versionName': version, 'versionCode': code, 'previousVersion': old_name, 'previousCode': old_code,
        'notes': notes, 'backup': backup, 'preparedAt': time.strftime('%Y-%m-%d %H:%M:%S')
    }, ensure_ascii=False, indent=2) + '\n')
    print(f'PREPARE_OK v{version}/{code} prev=v{old_name}/{old_code} notes={len(notes)} backup={backup}')

if __name__ == '__main__':
    main()
