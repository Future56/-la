# 熄 QUENCH 版本履历（CHANGELOG）

> 本文件是项目的**正式版本履历**，逐版记录相对上一版的功能差异。
> 与 Git tag / GitHub Release 一一对应；每次发版必须先更新本文件，再打 tag。

---

## v4.12.2（2026-12-19）

**相对 v4.12.1 的新增与修复**

1. **新增：手机本地通知提醒**
   - Android 端新增 `NotificationChannel` + `AlarmManager` 本地通知；
   - 默认每晚 **20:00** 弹出「熄 QUENCH」提醒，文案：`今晚还没熄火，来守护你的火苗吧。`；
   - 支持系统重启后自动恢复提醒（`BootReceiver`）；
   - 新增 JS 通知桥 `window.quench.showNotification(title, message)`，后续可在网页内按需触发；
   - Android 13+ 首次启动会请求 `POST_NOTIFICATIONS` 权限。
2. **新增：版本履历文件 `CHANGELOG.md`**
   - 从 v4.10 → v4.12.2 逐版记录功能差异，替代零散的 README 版本表；
   - 发版流程改为：先写履历 → 打 Git tag → 再构建 APK。
3. **修复：构建脚本未同步 `dist/index.html`**
   - `android/build-apk.sh` 现在会把 `index.html` 同步到 `dist/index.html`，避免旧版网页被误部署。

**版本信息**

- Android `versionCode = 11`
- 网页 `WEB_VERSION_CODE = 11`
- 正式版：`index.html`；测试版：`dev.html`（`4.12-dev11 / code 29`）

---

## v4.12.1（2026-12-19）

**相对 v4.12 的新增**

1. **新增：安装 / 更新后首次启动自动展示本次更新内容**
   - `MainActivity` 新增 `installChangelogShown` 标记与 `showInstallChangelogIfNeeded()`；
   - 首次启动弹出「本次更新内容」对话框，标题为 `本次更新内容`，正文为「已更新到 v<version>」+ 内置 `CHANGELOG_TEXT`；
   - 同一版本只弹一次，断网也能显示；
   - 安装 / 更新到新 `versionCode`（11、12、13…）时，本地记录仍是旧值，会再次触发一次新版本更新内容弹窗。

**版本信息**

- Android `versionCode = 10`
- 网页 `WEB_VERSION_CODE = 10`
- 正式版：`index.html`；测试版：`dev.html`（`4.12-dev11 / code 29`）

---

## v4.12（2026-12-19）

**相对 v4.10 的新增与重构**

1. **小小熄 IP 定稿「比例优化版」3D 软胶形象与全套状态素材重制**
   - 全部状态/头像/SOS 统一为纯黑豆子眼（无眼白、无眉毛、无高光），统一朝左前 3/4 侧身；
   - 破戒/恳求/呼救态保留小透明泪滴；
   - 新增 12 个 3D 版文件：四态 `mascot-daily/urge/held/relapse.webp` + 坐姿 `mascot-rescued.webp`、五枚头像 `avatar-normal/tired/energy/fallen/streak.webp`、`sos-beg.webp` 恳求按钮图、`scene-sos-full.webp` 9:16 深酒红沉溺泥潭呼救场景；
   - 定稿母图存 `assets/character/xiaoxiaoxi-3d-master.png`。
2. **同行页「请帮帮我」全面重构**
   - 同行页改为呼救中心 + 精简好友列表，去掉右上角多余装饰小人；
   - 全屏等待场景改为深酒红泥潭沉溺意象（无恶魔、无火海，仅有泥潭/雾丝与余烬微光）。
3. **同行 SOS 呼救与双向陪伴反馈**
   - 新增云端 SOS 状态机、在线心跳与临时会话接口；
   - 已接通页支援动作与双方消息均补齐双向反馈（居中 flash + 音效/震动，拉一把同步拉动动画）。
4. **我的页四格统计回归矢量图标**
   - 统计四格改用 2D 内联 SVG 矢量图标（钴蓝渐变圆角底 + 奶油脸黑豆眼），不再使用 3D 头像图片。
5. **守住了 / 破戒了 / 缓过来了情绪剧场新节奏**
   - 守住了 / 缓过来了剧场单行动画 .72s、相邻间隔 440–540ms；
   - 破戒剧场文字改用 1.08s 缓慢由下往上上浮；
   - 守住了剧场顶部图标每次进入随机二选一：3D 眯眼笑头像或平面吹灭火焰图；
   - 破戒剧场最后诱因面板与「我记住了」按钮同在 2700ms 上浮。
6. **破戒语义色统一为危机酒红**
   - `--red:#7B1220` / `--red-deep:#4D0C16` / `--red-soft:rgba(123,18,32,.10)`；
   - 统计四格“破戒”数字、日历破戒格与图例、补记弹层「我破戒了 / 确认破戒」、首页「我破戒了」长按按钮与好友破戒文案全部走酒红，守住 / 连续仍为钴蓝。
7. **SOS 已接通页聊天窗下方去拥挤**
   - 默认只保留三枚动作按钮一行 + 输入行一行；
   - 5 条快捷短语收进输入行左侧「短语」浮层面板（2 列网格、发送/收起/点外部自动关闭）。

**版本信息**

- Android `versionCode = 9`
- 网页 `WEB_VERSION_CODE = 9`
- 正式版：`index.html`；测试版：`dev.html`（`4.12-dev11 / code 29`）

---

## v4.10（2026-12-17）

**相对 v4.2 的新增**

1. **破戒白天阴天灰粉主题**
   - 破戒态使用阴天灰粉配色，区别于守住态的暖白。
2. **首页结果卡可改今日状态**
   - 首页结果卡支持直接修改今日状态。
3. **破戒剧场强化**
   - 破戒反馈剧场节奏与文案强化。

**版本信息**

- Android `versionCode = 8`
- 网页 `WEB_VERSION_CODE = 8`
- 正式版：`index.html`；测试版：`dev.html`
