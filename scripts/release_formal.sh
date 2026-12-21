#!/usr/bin/env bash
# QUENCH 正式版一键发版流水线：prepare -> check -> build -> deploy -> smoke
# 用法: bash scripts/release_formal.sh <versionName> <versionCode> [step]
# step: all(默认) | prepare | check | build | deploy | smoke
set -euo pipefail
cd "$(dirname "$0")/.."
VERSION="${1:?usage: release_formal.sh <versionName> <versionCode> [step]}"
CODE="${2:?usage: release_formal.sh <versionName> <versionCode> [step]}"
STEP="${3:-all}"
NOTES="releases/notes/v${VERSION}.txt"
HOST="https://zichi-d6g4hl1uo44213fbe-1325799323.tcloudbaseapp.com"

[ -f "$NOTES" ] || { echo "ERROR: 缺少发版说明 $NOTES" >&2; exit 1; }
[ -f "$NOTES" ] && grep -q '^[^[:space:]]' "$NOTES" || { echo "ERROR: 发版说明为空 $NOTES" >&2; exit 1; }

step_prepare() {
  local t0=$(date +%s)
  python3 scripts/prepare_formal_release.py "$VERSION" "$CODE" "$NOTES"
  echo "STEP_PREPARE_OK $(( $(date +%s) - t0 ))s"
}

step_check() {
  local t0=$(date +%s)
  python3 - <<'PY'
import re
s=open('index.html',encoding='utf-8').read()
m=re.findall(r'<script(?![^>]*src=)[^>]*>([\s\S]*?)</script>',s)
open('/tmp/quench_release_inline.js','w',encoding='utf-8').write('\n'.join(m))
PY
  node --check /tmp/quench_release_inline.js
  timeout 90s python3 scripts/formal_regression.py --name "$VERSION" --code "$CODE" --shot /tmp/quench_formal_regression.png
  echo "STEP_CHECK_OK $(( $(date +%s) - t0 ))s"
}

step_build() {
  local t0=$(date +%s)
  mkdir -p dist/assets && cp -a assets/. dist/assets/
  RELEASE_NOTES_FILE="$NOTES" bash android/build-apk.sh
  echo "STEP_BUILD_OK $(( $(date +%s) - t0 ))s"
}

step_deploy() {
  local t0=$(date +%s)
  local files=(
    "index.html|index.html"
    "dist/app-update.json|app-update.json"
    "dist/version.json|version.json"
    "dist/downloads/quench-v${VERSION}.apk|downloads/quench-v${VERSION}.apk"
  )
  # 本次新增/修改且被正式页面引用的素材（未改的跳过；线上已一致时 deploy_test.sh 会自动跳过）
  python3 - <<'PY' > /tmp/quench_changed_assets.txt
import re, subprocess
idx=open('index.html',encoding='utf-8').read()
ref=set(re.findall(r'assets/[A-Za-z0-9_./-]+\.(?:webp|png|jpg|jpeg|mp3|wav)', idx))
out=subprocess.check_output(['git','status','--porcelain','--','assets'], text=True)
for line in out.splitlines():
    p=line[3:].strip()
    if ' -> ' in p: p=p.split(' -> ')[-1]
    if p in ref: print(p)
PY
  while IFS= read -r a; do [ -n "$a" ] && files+=("$a|$a"); done < /tmp/quench_changed_assets.txt
  for pair in "${files[@]}"; do
    src="${pair%%|*}"; remote="${pair##*|}"
    echo ">> deploy $remote"
    bash scripts/deploy_test.sh "$src" "$remote"
  done
  echo "STEP_DEPLOY_OK $(( $(date +%s) - t0 ))s"
}

step_smoke() {
  local t0=$(date +%s)
  timeout 90s python3 scripts/release_online_smoke.py --version "$VERSION" --code "$CODE" --notes-file "$NOTES" --shot /tmp/quench_formal_online.png
  echo "正式链接: $HOST/"
  echo "测试链接: $HOST/dev.html"
  echo "APK 下载: $HOST/downloads/quench-v${VERSION}.apk"
  echo "STEP_SMOKE_OK $(( $(date +%s) - t0 ))s"
}

case "$STEP" in
  prepare) step_prepare ;;
  check) step_check ;;
  build) step_build ;;
  deploy) step_deploy ;;
  smoke) step_smoke ;;
  all)
    T0=$(date +%s)
    step_prepare; step_check; step_build; step_deploy; step_smoke
    echo "RELEASE_FORMAL_OK v$VERSION/$CODE total=$(( $(date +%s) - T0 ))s"
    ;;
  *) echo "ERROR: unknown step $STEP" >&2; exit 2 ;;
esac
