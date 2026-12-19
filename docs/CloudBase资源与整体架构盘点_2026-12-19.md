# 「熄 QUENCH」整体架构与 CloudBase 资源消耗盘点

> 盘点时间：2026-12-19 18:20（UTC+8）｜只读盘点，未修改代码、未部署、未改动任何 CloudBase 资源。
> 数据来源：CloudBase CLI 3.10.1（环境级 API Key，只读查询）、`DescribeBillingInfo`、`DescribeEnvAccountCircle`、`DescribeCreditsUsage`、`DescribeCreditsUsageDetail`、`DescribeBaasPackageList`、`tcb db execute`（只读 SQL）、`tcb hosting list`、`tcb gateway route/domain list`、`tcb fn list/detail`、项目源码与官方计费文档。

---

## 一、结论速览

1. **当前套餐**：CloudBase 个人版（`baas_personal`），环境 `zichi-d6g4hl1uo44213fbe`（ap-shanghai），计费周期 **2026-12-16 21:36:49 → 2027-01-16 23:59:59**，**资源点模式**，套餐额度 **40,000 点/周期**。官方刊例价 39.9 元/月，活动价 19.9 元/月（连续包月）；1000 点 ≈ 1 元。
2. **已用**：**7,250.73 点（18.13%）**，剩余约 **32,749 点（81.87%）**（按 40,000 − 已用估算，接口无单独"余额"字段）。
3. **消耗结构**：HTTP 网关 41.1% ｜ PostgreSQL 33.0% ｜ 云函数 25.2% ｜ 日志 CLS 0.7% ｜ 静态托管 ≈0%。**数据库、云函数、网关三者合计 99.3%**；静态托管容量/流量几乎不花钱。
4. **能撑多久**：
   - 按计费周期内平均（2,532 点/天）→ 约 **15.8 天**用尽，即 **2027-01-01 前后**；
   - 按 12-19 实测强度（4,818 点/天，且 PG/CLS 当日数据未出全）→ 再 **6.8 天**用尽，即 **12 月 26 日前后**；
   - 按 12-18 强度（1,724 点/天）→ 再 **19 天**，即 **1 月 7 日前后**；
   - 按 12-17 低活跃（576 点/天）→ 可撑 **57 天**，能覆盖本周期。
5. **根因不是"用户量"，而是轮询**：只要登录后页面在前台，`index.html` 每 3 秒调一次 `sos.poll`（`dev.html` 每 1.2 秒），每 30 秒再调一次 `friend.notifications`/`notify.poll`。实测**一个前台常驻页面 ≈ 1,050 次 API/小时 ≈ 110–230 点/小时**；按 8 小时/天算，**1 个活跃用户每天约 900–1,800 点**，4 万点大约只够 **20–45 个"用户·天"**——即 1 个每天开 8 小时的中度用户就能吃掉大半额度。12-19 14:00–16:00 每小时约 10,700 次 API 请求（按 3s 轮询折算 ≈ 8–9 个前台页面，按 1.2s 轮询折算 ≈ 3–4 个测试端）单小时就烧 1,100+ 点。
6. **超限后果**：当前 `EnableOverrun=false`（未开启超限按量）。按官方规则，套餐未到期但资源点耗尽且未开按量 → **超限停服**（环境服务停止、数据保留）；套餐 2027-01-16 到期未续费 → 到期停服进入隔离期。资源点余额低于 10%（约 4,000 点）时系统会邮件 + 控制台告警。
7. **最优先动作**：把 `sos.poll` 从"所有登录用户全程 3s 轮询"改成**仅 SOS 进行中/等待接听时轮询**、空闲时降频或改 30–60s；测试版 1.2s 轮询只在短时联调打开、不要挂后台；同时压缩 `sos.poll` 返回体（现在每次都回传好友头像 dataURL）。

---

## 二、整体架构

### 2.1 一览

```
┌────────────────────────────── 客户端 ──────────────────────────────┐
│  ① Web 单文件 SPA（H5）                                            │
│     index.html（正式 v4.12.5，258.8 KB）+ dev.html（测试 v4.12-dev18，317 KB）│
│     assets/ 图片·webp·音效（57 个文件，8.57 MB）                    │
│     本地 localStorage 存打卡记录，登录态存 session token（30 天）    │
│  ② Android App（v4.12.5 / versionCode 14，WebView 壳）              │
│     内置打包的 index.html（appassets.androidplatform.net 本地加载） │
│     启动查 app-update.json → 应用内下载 /downloads/quench-v4.12.5.apk│
│     AlarmManager 每 ~15 分钟 notify.poll（后台通知）+ 每晚 20:00 本地提醒 │
└───────────────┬────────────────────────────────────────────────────┘
                │ HTTPS POST JSON {action, token, env?}
                ▼
┌──────────────── CloudBase 环境 zichi-d6g4hl1uo44213fbe（ap-shanghai）────────────────┐
│ 静态网站托管（默认域名 zichi-…-1325799323.tcloudbaseapp.com）                          │
│   index.html / dev.html / version.json / app-update.json / assets/ / downloads/ 14 个 APK │
│                                                                                      │
│ HTTP 网关 zichi-…-1325799323.ap-shanghai.app.tcloudbase.com                           │
│   路由 /api → 云函数 api（Nodejs24.11，1 GB 内存，15s 超时，Event 型，无常驻并发，无定时触发器）│
│                                                                                      │
│ 云函数 api（单文件 index.js，55 KB，无第三方依赖）                                      │
│   25 个 action：init / auth.register·login·logout·me / user.update                     │
│   checkin.sync·clear / friend.list·send·accept·reject·remove·cheer·notifications·markRead│
│   sos.poll·start·claim·action·message·end / notify.poll·ack / dev.reset                │
│        │ 每个请求 1 次会话校验（sessions JOIN users）+ 各 action 若干条 SQL              │
│        │ 走 API Key（服务端环境变量 TCB_API_KEY）HTTP 调用：                              │
│        ▼ https://zichi-…api.tcloudbasegateway.com/v1/rdb/rest/rpc/zichi_exec            │
│ CloudBase PostgreSQL（postgres-b64skgsq，PG 17.11，SHARED 租户，13 MB）                  │
│   RPC 桥接函数 public.zichi_exec(q text, p jsonb)                                        │
│   正式表 11 张 + 测试表 11 张（dev_ 前缀，由请求体 env:"dev" 通过 AsyncLocalStorage 切表）  │
│   users / sessions / checkins / friend_requests / friendships / friend_cheers            │
│   sos_sessions / sos_messages / sos_actions / notification_events / app_meta             │
│ CloudBase 日志 CLS（7 天保留）｜桶 7a69-…（对象存储，当前用量 0）                          │
└──────────────────────────────────────────────────────────────────────────────────────┘
```

### 2.2 关键链路

- **认证**：自建账号体系（用户名+密码，scrypt+随机盐；session token 48 位 hex，30 天有效），全部存于 PostgreSQL；**未使用 CloudBase Auth**（账单 Auth 用量为 0），`auth.*` 表是平台元数据（极小）。
- **打卡同步**：本地 `localStorage` 为主，登录后 `checkin.sync` 双向合并；正式/测试数据按 `dev_` 表前缀完全隔离。
- **在线好友 / 同行 SOS / 通知**：**无 WebSocket、无服务端定时任务**，全部靠客户端轮询：
  - 正式版 `index.html`：`sos.poll` **每 3 秒**（登录且页面可见时全程执行）；`friend.notifications` 每 30 秒。
  - 测试版 `dev.html`：`sos.poll` **每 1.2 秒**；`notify.poll` 每 30 秒；`friend.notifications` 每 30 秒。
  - Android 后台：`NotificationPollReceiver` 每 ~15 分钟 `notify.poll`（+ 有事件时 `notify.ack`）；每晚 20:00 为本地通知。
- **一次 `sos.poll` 的放大效应**（实测 12-19）：每个前端请求平均触发 **6.39 次安全网关（DB RPC）调用**、1.13 次云函数调用、约 0.25 GBs 计算、约 9.2 KB 出流量。`handleSosPoll` 每次都执行：会话校验（JOIN）→ `UPDATE users.last_seen_at` → `expireStaleSos`（两条 UPDATE）→ 自己的会话查询 → 来援查询 → 在线好友查询（**返回好友 avatar dataURL**）→ 可选动作查询。
- **头像**：以 JSONB dataURL 存在 `users.avatar`（正式库 26 个用户中 8 个有头像，平均 3.7 KB、最大 20.5 KB），`getOnlineFriends` 每次 poll 都把在线好友头像原样返回。
- **数据体量**（只读 SQL，2026-12-19 18:20）：正式 `users` 26 行、`dev_users` 约 145 行；`dev_sos_sessions` 139、`dev_sessions` 187、`dev_notification_events` 285；全部业务表合计 < 2 MB，整库 13 MB。
- **静态托管**（`tcb hosting list`）：共 **81 个文件、51.73 MB**——`downloads/` 14 个 APK 42.59 MB（含 v4.3–v4.10、v4.12–v4.12.5）、`assets/` 57 个文件 8.57 MB、根目录 4 个文件 0.56 MB（index.html 258.8 KB、dev.html 317.1 KB、version.json、app-update.json）、`__auth/` 5 个平台页 4.6 KB、`cloud-admin/` 2.7 KB。
- **AK/SK 安全**：`TCB_API_KEY`（服务端 API Key）放在本地 `cloudbaserc.json` 的 envVariables 中；该文件已被 `.gitignore` 排除，未进 Git。`android/keystore/` 同样被忽略。

---

## 三、CloudBase 资源与套餐额度

| 项目 | 值 | 来源 |
|---|---|---|
| 环境 | `zichi-d6g4hl1uo44213fbe`，别名 zichi，ap-shanghai，状态 NORMAL | `tcb env list` / `env detail` |
| 套餐 | 个人版 `baas_personal`，PREPAYMENT，资源点模式（EnvDeductionMode=credits） | `DescribeBillingInfo` |
| 计费周期 | 2026-12-16 21:36:49 → 2027-01-16 23:59:59（31.1 天） | `DescribeEnvAccountCircle` |
| 套餐资源点 | **40,000 点/月**（`ResourceLimit.Credits.MaxSize=40000, TimeUnit=m`） | `DescribeBaasPackageList` |
| 价格 | 刊例 39.9 元/月；活动价 19.9 元/月（连续包月）；1000 点 = 1 元 | 官方计费文档、`DescribeBaasPackageList` |
| 免费额度 | 无（FreeQuota 为空；非免费体验版） | `DescribeBillingInfo` |
| 自动续费 | IsAutoRenew = true（`DescribeBillingInfo`） | `DescribeBillingInfo` |
| 超限按量 | **EnableOverrun = false** → 资源点耗尽即超限停服 | `DescribeBillingInfo` + 官方套餐说明 |
| 账户余额 | FeeStatus = positive | `DescribeBillingInfo` |
| 环境 QPS 上限 | 500 QPS | `DescribeBillingInfo` / 套餐 |
| 套餐其他能力上限 | 静态托管容量 1 GB、CDN 流量 10 GB/月、云函数 150 个、云函数资源 15 万 GBs/月、云函数外网出流 4 GB/月、调用 20 万次/月、QPS 500、Auth 用户 200 | `ResourceLimit` |
| 云函数 api | Nodejs24.11，1024 MB，15s 超时，Event 型，无常驻并发，AddTime 12-16 21:48:53，ModTime 12-19 17:42:20 | `tcb fn list/detail`、`cloudbaserc.json` |
| HTTP 网关 | 1 条路由 `/api` → SCF api；默认域名 `zichi-…-1325799323.ap-shanghai.app.tcloudbase.com`；EnableSafeDomain=true，EnableAuth=false | `tcb gateway route/domain list` |
| 静态托管 | 桶 `2e88-static-zichi-…`，域名 `zichi-…-1325799323.tcloudbaseapp.com`，index=index.html，状态 online，81 文件 51.73 MB | `tcb hosting detail/list` |
| PostgreSQL | `postgres-b64skgsq`，PG 17.11，SHARED 租户，13 MB / 13,604,531 B，max_connections=2048，当前连接 14（6 个业务后端） | `tcb db execute` |
| PG 累计统计 | xact_commit 335,952；tup_returned 18,271,174；tup_fetched 1,325,863；tup_ins 5,481；tup_upd 45,048；blks_hit 2,707,271；blks_read 621；deadlocks 0 | `pg_stat_database`（自建库起累计） |
| CLS 日志 | 日志集 tcb-logset-zichi-…，保留 7 天，按量计费 | `env detail` |

> 说明：环境级 API Key 无法调用账号级的 `tcb env usage` / `tcb env info`（被 CLI 拒绝 ACCOUNT_SCOPE_UNAVAILABLE），因此套餐/用量通过 `tcb api tcb Describe*`（只读）获取，等价于控制台账单口径。

---

## 四、资源点消耗明细（2026-12-16 21:36 → 2026-12-19 约 18:20）

### 4.1 累计与模块占比

**账单口径累计：7,250.73 点（`DescribeCreditsUsage`，DeductValue = OriginCredits = 7,250.73；无资源包抵扣）。**

| 模块 | 消耗（点） | 占比 | 计费项 / 用量原始值 | 官方单价 | 折算人民币（1000 点=1 元） |
|---|---:|---:|---|---|---:|
| HTTP 网关 Gateway | **2,977.18** | 41.06% | 安全调用（SecureCalls）283,725 次 = 2,837.25 点；标准 HTTP 调用 46,633 次 = 139.93 点 | 安全调用 100 点/万次；HTTP 调用 30 点/万次 | 2.98 元 |
| PostgreSQL | **2,393.96** | 33.02% | 计算 HourlyCU 25,196 核秒 ≈ 7.00 核·小时 = 2,393.67 点；存储 0.29 点 | CPU 342 点/(核·小时)；容量 0.5 点/GB/小时 | 2.39 元 |
| 云函数 SCF | **1,825.76** | 25.18% | 资源使用 12,665 GBs = 1,407.01 点；外网出流量 461,132 KB（≈450 MB）= 351.81 点；调用 50,311 次 = 66.94 点 | 0.11108 点/GBs；800 点/GB；13.3 点/万次 | 1.83 元 |
| 日志 CLS | **53.81** | 0.74% | 写流量 67.9 MB = 22.14；索引流量 94.7 MB = 30.88；索引存储 42.7 MB = 0.46；日志存储 31.2 MB = 0.33 | 410 点/GB 流量；16.5 点/GB/天 存储 | 0.05 元 |
| 静态网站托管 HOSTING | **0.02** | ≈0.00% | 容量计费值 6 MB = 0.02 点；**流量 Flux = 0** | 存储 4.54 点/GB/天；流量 460 点/GB | ≈0 元 |
| 其他 16 个模块 | 0 | 0% | COS、EO、STORAGE_EO、Auth、FLEXDB、TDSQL、CBF、EKS、CI、AI Token、SMS、Workflow、VM、StableIP、TCB_CI、Other 均为 0 | — | 0 |
| **合计** | **7,250.73** | 100% | | | **≈7.25 元等值** |

### 4.2 每日趋势（点）

| 日期 | 合计（点） | 网关 | PostgreSQL | 云函数 | CLS | 标准 HTTP 调用（次） | 安全调用（次） | 云函数调用（次） | 出流量（KB） |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 12-16（21:36 起 ~2.5h） | 132.86 | 2.39 | 128.26 | 1.54 | 0.67 | 50 | 224 | 51 | 280 |
| 12-17（全天） | 575.88 | 9.63 | 555.86 | 5.26 | 5.11 | 1,219 | 596 | 185 | 952 |
| 12-18（全天） | 1,723.63 | 145.94 | 1,438.96 | 90.70 | 48.03 | 3,225 | 13,625 | 2,566 | 21,575 |
| 12-19（00:00–17:00 已出账） | 4,818.36 | 2,819.22 | 270.88* | 1,728.26 | 0* | 42,139 | 269,280 | 47,509 | 438,325 |
| **合计** | **7,250.73** | **2,977.18** | **2,393.96** | **1,825.76** | **53.81** | **46,633** | **283,725** | **50,311** | **461,132** |

\* 12-19 的 PostgreSQL 小时明细只出到 01:00、CLS 只能到 12-18（官方说明用量统计延迟 ≤2 天）。按前几天活跃时段 PG ≈ 130–145 点/小时测算，12-19 补齐后大概率再增加约 1,000–1,500 点（全天约 6,000 点左右，最终以出账为准）。

**12-19 小时级峰值**（出账到 17:00）：

| 时段 | 合计点/小时 | 标准调用/小时 | 安全调用/小时 | 云函数调用/小时 | 说明 |
|---|---:|---:|---:|---:|---|
| 00:00–01:59 | 232.77 / 219.65 | 1,049 / 1,051 | 5,465 / 5,575 | 887 / 888 | 约等于 1 个 `index.html` 3s 轮询页面常驻（≈1,050 次/小时），其中 PG 占 128–143 点/小时 |
| 10:00 | 16.50 | 190 | 960 | 166 | 上午零星使用 |
| 11:00–13:00 | 142.51 → 209.73 → 447.72 | 1,374 → 2,212 → 4,344 | 8,650 → 12,880 → 27,922 | 1,350 → 2,050 → 4,216 | 开始测试/多端在线 |
| 14:00–16:00 | **1,065.44 / 1,124.83 / 1,122.76** | 10,499 / 10,673 / 10,721 | 66,632 / 70,447 / 70,681 | 10,064 / 10,663 / 10,707 | 峰值：≈10,700 次 API/小时（3s 轮询≈9 个前台页，1.2s 轮询≈3–4 个测试端），单小时约 1.1 元 |
| 17:00 | 235.02（仅 SCF 部分出账） | — | — | 6,500 | 网关/DB 明细待出账 |

### 4.3 单次请求成本（按 12-19 实测拆解，标准 HTTP 调用 42,139 次）

| 计费项 | 用量 | 点数 | 折合每次 API 请求 |
|---|---:|---:|---:|
| 网关标准调用 | 42,139 次 | 139.93 | 0.0033 点 |
| 网关安全调用（DB RPC，6.39 次/请求） | 269,280 次 | 2,837.25 | 0.0673 点 |
| 云函数调用（1.13 次/请求） | 47,509 次 | 66.94 | 0.0016 点 |
| 云函数资源使用（0.252 GBs/次 ≈ 1024 MB × ~246 ms） | 11,979 GBs | 1,407.01 | 0.0334 点 |
| 云函数外网出流量（9.2 KB/次） | 438,325 KB | 351.81 | 0.0083 点 |
| **小计（不含 PG/CLS）** | | **4,802.94** | **0.1140 点/次** |
| PostgreSQL（12-18 峰值日折算参考） | — | — | 约 0.05–0.45 点/次（随当天 DB 计算量波动） |

**结论：当前架构下一次前端 API 请求 ≈ 0.10–0.16 点（≈0.1–0.16 厘钱）；4 万点 ≈ 25–40 万次 API 请求/月。** 其中**约 64% 来自"云函数→数据库"的安全网关调用（39%）+ 云函数本身（25%）**，与轮询次数线性相关。

### 4.4 轮询的真实代价（按 0.105 点/次估算，含 PG 时更高）

| 来源 | 频率 | 每小时请求 | 约合点/小时 | 连续 8 小时 |
|---|---|---:|---:|---:|
| `index.html` 的 `sos.poll`（所有登录且前台用户） | 每 3 秒 | 1,200 | ~126 点（00:00 实测含 PG 为 233 点） | **~1,000–1,860 点** |
| `index.html` 的 `friend.notifications` | 每 30 秒 | 120 | ~12.6 点 | ~100 点 |
| `dev.html` 的 `sos.poll` | 每 1.2 秒 | 3,000 | ~315 点（含 PG 可达 ~500 点） | **~2,500–4,000 点** |
| `dev.html` 的 `notify.poll` + `friend.notifications` | 每 30 秒 | 240 | ~25 点 | ~200 点 |
| Android 后台 `notify.poll` | 约每 15 分钟 | 4 | ~0.4 点 | ~3.4 点（可忽略） |

---

## 五、能支撑多久

**基准**：额度 40,000 点/周期；截至 12-19 18:20 已用 7,250.73 点（18.13%），剩余约 32,749 点；周期已过 2.86 天，剩余 28.2 天。

| 情景假设 | 日耗（点/天） | 当前余额还能撑 | 预计耗尽日（从 12-19 起） | 能否撑到 1-16 周期末 |
|---|---:|---:|---|---|
| ① 维持 12-19 测试高峰强度（未含 12-19 未出账的 PG/CLS，实际更高） | 4,818 | **6.8 天** | **约 12-26** | 否，缺口约 12,000–16,000 点以上 |
| ② 维持 12-18 强度（活跃测试但非峰值） | 1,724 | 19.0 天 | 约 1-07 | 否 |
| ③ 按本周期自然日均（7,250.73 ÷ 2.86 天） | 2,532 | 12.9 天 | 约 1-01 | 否 |
| ④ 降回 12-17 低活跃水平 | 576 | 56.9 天 | 约 2-14（已跨周期） | **是**，本周期约耗 17,800 点 |
| ⑤ 只保留打卡/好友的日常使用、轮询按需（估计 < 10 次请求/用户/天） | 每用户 < 2 点/天 | — | — | 是；4 万点可支撑上万个"用户·天" |

**用户级换算（更直观）**：
- 1 个普通用户在前台打开 `index.html`：3s 轮询 + 30s 通知轮询 ≈ 1,320 次/小时 × 0.105 点 ≈ **140 点/小时**；每天用 8 小时 ≈ **1,100 点/天** → 40,000 点约等于 **36 个"用户·天"/月**，即 **1 个每天用 8 小时的用户就能吃掉整月额度的 85%**；若有 3–5 个这类用户，10 天内就会耗尽。
- Android App 前台等价（WebView 同样跑 3s 轮询），只有退到后台才降到每 15 分钟一次。

**风险提示**：
- 当前 `EnableOverrun=false`：耗尽后环境**超限停服**，所有接口（登录、同步、好友、SOS）都会不可用，且 **SOS 呼救恰是最依赖实时轮询的功能**。
- 官方提示用量统计延迟 ≤2 天，**12-19 实际已消耗高于 4,818 点**；待补账后"还能撑几天"会更短。
- 套餐到期日 2027-01-16 23:59:59；`DescribeBillingInfo` 显示 IsAutoRenew=true（自动续费），但环境详情接口中该字段为 false，**建议到控制台"套餐管理"确认自动续费状态**，避免到期被隔离。
- 资源点低于 10%（约 4,000 点）才有告警；按当前日均强度，从 4,000 点烧到 0 仅约 1–2 天，留给处理的时间窗口很短。

---

## 六、节省成本 / 防超额建议（按优先级）

### P0：减少轮询（预计省 70%–90% 的云函数+网关+PG 消耗）
1. **`sos.poll` 按需启动**：现在 `boot()` 对所有登录用户无条件 `startSosPolling()`。改为只在：① 本人在呼救会话中（calling/waiting/incoming/connected）；② 用户停留在"同行"页或主动开启接收呼救；③ 应用回到前台后的 1–2 分钟内轮询；其余时间不轮询或 30–60s 低频保活。
2. **空闲时退避**：无会话且无 incoming 时把间隔改成 15–30s；有会话时再回到 2–3s；连续无变化可指数退避到 60s。
3. **测试版 1.2s 轮询只保留在联调**：`dev.html` 的 `sos.poll` 1.2s + `notify.poll` 30s 在同一环境同一资源点池里跑，务必联调完就关标签页；不要挂着测试页过夜（12-19 00:00–02:00 就是一个常驻页面烧掉约 450 点）。大批量测试建议放到单独的环境/免费体验版，不要和正式环境共用 40,000 点。
4. `friend.notifications` 30s 轮询可降到 60–120s，或在无新消息时退避；`dev.html` 已有 `notify.poll`，与 `friend.notifications` 可合并为一个接口。

### P1：压缩每次请求的"固定税"（预计再省 20%–35%）
5. **压缩 `sos.poll` 返回体**：`getOnlineFriends` 每次返回好友 `avatar`（dataURL，均值 3.7 KB、最大 20.5 KB；现在平均每次调用出流 9.2 KB）。改成只返回 `avatarVersion/hash`，客户端本地缓存，或把头像压缩到 ≤ 10 KB / 改为托管静态图。出流单价 800 点/GB，出流降一半即可省下 SCF 出流费的一半。
6. **减少每请求 DB RPC 次数（现在 6.39 次/请求）**：
   - `handleSosPoll` 每轮都执行 `UPDATE users.last_seen_at` 和 `expireStaleSos` 的**两条 UPDATE**——改为：`last_seen_at` 仅在距上次更新 >60s 时才写；过期清理用"每 N 次 poll 或检查条件才执行"或降到单独的低频任务；
   - `authUser` 目前 `SELECT u.* ... JOIN sessions` 每次都把 `avatar` JSONB 一起读出（3.7 KB/次），改为只查必要列（uid/nickname/username/invite_code/on_call/privacy/streak 等），或增加短时缓存；
   - 把"会话校验 + last_seen + 自己的会话 + 在线好友"合并成 **1 个 RPC 函数**（`zichi_exec` 已支持传参 SQL，可建一个 `sos_poll_bundle` 函数一次返回多段 JSON），把 6.4 次安全网关调用压到 1–2 次。仅这一项按 12-19 口径可省 **约 2,000 点/天**的网关费。
7. **云函数内存 1024 MB → 512 MB**（若压测确认超时/延迟可接受）：资源使用量按 GBs 计费，内存减半、耗时若不变即省一半内存费（12-19 峰值日 1,407 点 → 约 700 点）；此项是次要优化，优先做 5、6。

### P2：额度管理
8. **不开启 `EnableOverrun`（保持现状）**，避免意外按量扣费；同时关注资源点提醒：低于 10%（4,000 点）时系统会邮件+控制台告警。
9. **升级时机**：若确实需要公测放量，先看压测后的真实日耗再决定——标准版 199 元/月 = 330,000 点（同等点数按 1:1 折 330 元，性价比更高），或在控制台购买资源包（10 元/1 万点）。但按目前轮询设计，升级只是延迟问题：330,000 点 / 4,818 点/天 ≈ 68 天，且 3–5 个真实用户同时在线仍然吃力；**先改 P0，再评估是否需要升级**。
10. **静态托管**：容量/流量成本极低（51.73 MB ≈ 0.05 GB，按 4.54 点/GB/天算约 0.23 点/天、每月个位数点；账单目前只计量了 6 MB/0.02 点；流量 460 点/GB，即使月流量 10 GB 也才 4,600 点）。`downloads/` 里 14 个历史 APK 占 42.59 MB，可删除旧版本，但不是省钱重点。提醒：账单明细里 HOSTING 流量当前为 0，无法确认是否已计量/出账，控制台"套餐用量"页核对一次即可。
11. **确认自动续费**：`DescribeBillingInfo` 显示 IsAutoRenew=true，但环境详情接口显示 false；到期前在控制台确认，避免 2027-01-16 后进入隔离期。
12. 日志 CLS 当前仅 0.7%，保留 7 天设置没问题；可在控制台确认日志量增长趋势即可。

---

## 七、数据口径与"查不到"的项目

**口径**：
- 资源点与原始用量均来自 `tcb api tcb DescribeCreditsUsageDetail`（StartDate/EndDate 按天拆分，12-19 单日查询返回小时级明细），并用 `DescribeCreditsUsage` 交叉校验：各模块合计 = 7,250.73 = DescribeCreditsUsage.DeductValue。
- 12-19 数据仅覆盖到当日 17:00–18:20 前已出账部分（Gateway/SCF 到 17:00，PostgreSQL 到 01:00，CLS 到 12-18），**非完整日**。
- 官方说明：各资源用量统计存在更新周期，统计延迟不超过 2 天。

**明确不可得（已在报告中标注，未猜测）**：
- 静态托管/CDN 实际访问流量：账单明细 `HOSTING.Flux = 0`、`COS.Flux = 0`、`EO = 0`，与已知有人访问 dev.html/index.html 的事实不一致，可能尚未出账或未纳入资源点计量，**真实流量无法确认**。
- 页面 PV/UV、APK 下载次数、接口按 action 的调用分布：无对应只读接口；报告中的 action 归因来自代码阅读 + 请求频次推算。
- PostgreSQL 实时 CPU/内存监控曲线：`tcb env info` 需要账号级凭证（当前为环境级 API Key，被拒），只有账单侧"核秒"汇总。
- 账户余额（现金）、优惠券/资源包/发票：需账号级凭证，不可得；"剩余资源点"是用 40,000 − 已用估算，接口无余额字段。
- `tcb env usage` 直接输出：被 CLI 以 ACCOUNT_SCOPE_UNAVAILABLE 拒绝；已改用同源的 `DescribeCreditsUsage*` 接口取得等价数据。

**未做的事（只读边界）**：未修改任何代码、未部署、未重启/改配云函数、未改数据库、未改网关/托管配置、未调用任何写接口。