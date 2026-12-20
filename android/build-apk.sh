#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ANDROID_DIR="$ROOT/android"
TOOLS="${ANDROID_TOOLS:-/home/user/android-tools}"
JAVA_HOME="$TOOLS/jdk17"
SDK="$TOOLS/android-sdk"
BT="$SDK/build-tools/34.0.0"
AJ="$SDK/platforms/android-34/android.jar"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

VERSION_CODE="$(grep -oE 'VERSION_CODE[[:space:]]*=[[:space:]]*[0-9]+' "$ANDROID_DIR/java/com/zichi/quench/MainActivity.java" | grep -oE '[0-9]+$')"
VERSION_NAME="$(grep -oE 'VERSION_NAME[[:space:]]*=[[:space:]]*"[^"]+"' "$ANDROID_DIR/java/com/zichi/quench/MainActivity.java" | head -1 | sed -E 's/.*"([^"]+)"/\1/')"
echo "Building 熄 QUENCH Android v$VERSION_NAME ($VERSION_CODE)"

# 1) 同步网页资源到 APK assets
WWW="$ANDROID_DIR/assets/www"
rm -rf "$WWW"
mkdir -p "$WWW/assets/xiaoxiaoxi" "$WWW/assets/sos"
cp "$ROOT/index.html" "$WWW/index.html"
cp "$ROOT/index.html" "$ROOT/dist/index.html"
for f in sfx-good-nature.wav sfx-bad-loud.wav sfx-blow.wav xiquench-icon.png; do
  cp "$ROOT/assets/$f" "$WWW/assets/$f"
done
# v4.12 起页面使用 3D 小小熄 webp 素材（含子目录），需完整带入 APK 本地资源
cp "$ROOT/assets/xiaoxiaoxi/"*.webp "$WWW/assets/xiaoxiaoxi/"
# v4.12-dev12 起呼救链路使用本地音乐与音效（等待/陪伴音乐、拉你一把、敲敲门、呼吸引导）
cp "$ROOT/assets/sos/"*.mp3 "$WWW/assets/sos/"

# 2) 编译资源
DIST="$ANDROID_DIR/build"
rm -rf "$DIST"
mkdir -p "$DIST/classes" "$DIST/dex"
"$BT/aapt2" compile --dir "$ANDROID_DIR/res" -o "$DIST/res.zip"
mkdir -p "$DIST/gen"
"$BT/aapt2" link \
  -o "$DIST/base.apk" \
  -I "$AJ" \
  --manifest "$ANDROID_DIR/AndroidManifest.xml" \
  -A "$ANDROID_DIR/assets" \
  --min-sdk-version 24 \
  --target-sdk-version 34 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  --auto-add-overlay \
  --java "$DIST/gen" \
  "$DIST/res.zip"

# 3) 编译 Java 并转 dex
find "$ANDROID_DIR/java" -name '*.java' > "$DIST/sources.txt"
find "$DIST/gen" -name '*.java' >> "$DIST/sources.txt"
javac -encoding UTF-8 --release 11 -classpath "$AJ" -d "$DIST/classes" @"$DIST/sources.txt"
find "$DIST/classes" -name '*.class' > "$DIST/classes.txt"
"$BT/d8" --lib "$AJ" --min-api 24 --output "$DIST/dex" @"$DIST/classes.txt"
(cd "$DIST/dex" && zip -q -j "$DIST/base.apk" classes.dex)

# 4) 对齐与签名
"$BT/zipalign" -f 4 "$DIST/base.apk" "$DIST/aligned.apk"
KS_PROPS="$ANDROID_DIR/keystore/keystore.properties"
STORE_FILE="$(grep '^storeFile=' "$KS_PROPS" | cut -d= -f2-)"
STORE_PASS="$(grep '^storePassword=' "$KS_PROPS" | cut -d= -f2-)"
KEY_ALIAS="$(grep '^keyAlias=' "$KS_PROPS" | cut -d= -f2-)"
KEY_PASS="$(grep '^keyPassword=' "$KS_PROPS" | cut -d= -f2-)"
if [ "${STORE_FILE#/}" = "$STORE_FILE" ]; then STORE_FILE="$ANDROID_DIR/$STORE_FILE"; fi
OUT_DIR="$ROOT/releases/android"
mkdir -p "$OUT_DIR"
APK_NAME="熄QUENCH-v$VERSION_NAME.apk"
OUT_APK="$OUT_DIR/$APK_NAME"
"$BT/apksigner" sign \
  --ks "$STORE_FILE" \
  --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$STORE_PASS" \
  --key-pass "pass:$KEY_PASS" \
  --out "$OUT_APK" \
  "$DIST/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs "$OUT_APK" | head -12

# 5) 更新清单与热部署产物
HOST="https://zichi-d6g4hl1uo44213fbe-1325799323.tcloudbaseapp.com"
mkdir -p "$ROOT/dist/downloads"
cp "$OUT_APK" "$ROOT/dist/downloads/quench-v$VERSION_NAME.apk"
DEFAULT_NOTES=$'• 探索全新改版为《深夜的房间》：走完布置房间、遇见访客、按住光点冲浪、岔路口手势选择和第二天早上五个环节，不同选择会遇见不同访客、走向 5 种结局，并生成睡眠 / 精力 / 情绪 / 自我信任四项状态、模式发现与「如果—那么」便签；新增 4 只访客图鉴、约 2 分钟的「冲动剖面舱」三维画像（可重测对比）与「夜航手账」。\n• 「请帮帮我」页改为「找好友 / 缓口气 / 心理热线」三入口：新增「缓口气」15 秒全屏陪伴，跟着微光与语音鼓励缓一缓，可提前结束；15 秒后仍未缓过来会给出请帮帮我、找好友、心理热线 12356 和先回首页的兜底选择；心理热线可一键拨打 12356。\n• 陪伴新增三档状态反馈：「我还在撑 / 好一点了 / 已经好多了」，求助端一键告诉对方自己的状态，协助端同步收到反馈提示；协助端点的歌和「醒一醒」按发送顺序排队播放，不互相打断，点歌卡片 5 秒后自动收成小唱片，点小唱片可重新展开且不打断播放。\n• 调整陪伴结束与安卓震动：求助端改为按住中央微光 3 秒结束陪伴（带圆弧进度和震动反馈，松手可取消）；安卓手机在陪伴按住 / 松手、冲浪与岔路口等操作中恢复震动提示。\n• 调整称呼与记录页：全站「同行」统一称为「好友」；「我的」页新增「诱因分析」入口，按次数展示全部诱因与占比，无记录时显示温和的空状态。'
NOTES="${RELEASE_NOTES:-$DEFAULT_NOTES}"
python3 - "$ROOT/dist/app-update.json" "$VERSION_CODE" "$VERSION_NAME" "$HOST" "$NOTES" <<'PY'
import json,sys
out,code,name,host,notes=sys.argv[1],int(sys.argv[2]),sys.argv[3],sys.argv[4],sys.argv[5]
data={
  "versionCode": code,
  "versionName": name,
  "apkUrl": f"{host}/downloads/quench-v{name}.apk",
  "notes": notes,
  "force": False
}
open(out,"w",encoding="utf-8").write(json.dumps(data,ensure_ascii=False,indent=2)+"\n")
print("update manifest written", out)
PY
python3 - "$ROOT/dist/version.json" "$VERSION_CODE" "$VERSION_NAME" "$NOTES" <<'PYVER'
import json,sys
out,code,name,notes=sys.argv[1],int(sys.argv[2]),sys.argv[3],sys.argv[4]
data={
  "versionCode": code,
  "versionName": name,
  "notes": notes
}
open(out,"w",encoding="utf-8").write(json.dumps(data,ensure_ascii=False,indent=2)+"\n")
print("web version manifest written", out)
PYVER
ls -lh "$OUT_APK" "$ROOT/dist/app-update.json" "$ROOT/dist/version.json"