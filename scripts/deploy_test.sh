#!/usr/bin/env bash
# QUENCH 测试版快速发布：自带超时、线上 md5 校验、成功即停；默认同步 dev.html -> dist/dev.html
set -u
cd "$(dirname "$0")/.."
ENV_ID="${TCB_ENV_ID:-zichi-d6g4hl1uo44213fbe}"
HOST="${TCB_HOST:-https://zichi-d6g4hl1uo44213fbe-1325799323.tcloudbaseapp.com}"
API_HOST="${TCB_API_HOST:-zichi-d6g4hl1uo44213fbe.ap-shanghai.tcb-api.tencentcloudapi.com}"
TRY_TIMEOUT="${TRY_TIMEOUT:-25}"
MAX_TRIES="${MAX_TRIES:-3}"
TCB_BIN="${TCB_BIN:-/home/user/.npm-global/bin/tcb}"
LOG="${TCB_DEPLOY_LOG:-/tmp/quench_deploy.log}"

SRC="${1:-dev.html}"
REMOTE="${2:-$(basename "$SRC")}"
if [ "$SRC" = "dev.html" ]; then
  mkdir -p dist && cp dev.html dist/dev.html
  UPLOAD_FILE="dist/dev.html"
else
  UPLOAD_FILE="$SRC"
fi
[ -f "$UPLOAD_FILE" ] || { echo "ERROR: missing $UPLOAD_FILE"; exit 1; }
LOCAL_MD5="$(md5sum "$UPLOAD_FILE" | awk '{print $1}')"
URL="$HOST/$REMOTE"

online_md5() {
  curl -fsS --max-time 10 -H "Cache-Control: no-cache" -H "Pragma: no-cache" "$URL?cb=$(date +%s%N)" 2>/dev/null | md5sum | awk '{print $1}'
}

# 线上已是目标版本则直接结束，避免重复上传
ONLINE_NOW="$(online_md5 || true)"
if [ "$ONLINE_NOW" = "$LOCAL_MD5" ]; then
  echo "DEPLOY_SKIP already up to date md5=$LOCAL_MD5"
  exit 0
fi

# 快速健康探测（最多 3 次，每次 3 秒，不阻塞发布）
probe_ok=0
for i in 1 2 3; do
  code="$(curl -sS -o /dev/null -w '%{http_code}' --connect-timeout 2 --max-time 3 "https://$API_HOST/" 2>/dev/null || true)"
  if [ -n "$code" ] && [ "$code" != "000" ]; then probe_ok=1; break; fi
done
[ "$probe_ok" = "1" ] && echo "API probe ok" || echo "API probe slow, trying upload anyway"

for i in $(seq 1 "$MAX_TRIES"); do
  echo "--- attempt $i/$MAX_TRIES $(date +%T) ---"
  timeout --kill-after=3s "${TRY_TIMEOUT}s" "$TCB_BIN" hosting deploy "$UPLOAD_FILE" "$REMOTE" -e "$ENV_ID" >"$LOG" 2>&1
  rc=$?
  echo "tcb_exit=$rc $(date +%T)"
  ONLINE="$(online_md5 || true)"
  echo "local=$LOCAL_MD5 online=${ONLINE:-unreachable}"
  if [ "$ONLINE" = "$LOCAL_MD5" ]; then
    if [ "$rc" != "0" ]; then echo "DEPLOY_OK despite tcb timeout (online md5 verified) md5=$LOCAL_MD5 attempts=$i"; else echo "DEPLOY_OK md5=$LOCAL_MD5 attempts=$i"; fi
    exit 0
  fi
  [ "$rc" != "0" ] && tail -n 3 "$LOG" 2>/dev/null | sed 's/^/  tcb: /'
  sleep 1
done
echo "DEPLOY_FAILED local=$LOCAL_MD5 attempts=$MAX_TRIES"
exit 1
