# 熄 QUENCH · LOGO 与小小熄形象规范（专项基准）

> 维护范围：**仅 LOGO / 品牌图标 与 IP「小小熄」形象素材**（母图、状态图、头像、SOS 场景图、图标校色）。
> 页面布局、交互、云函数、发版流程等不在本专项内，以 `docs/开发问题与规则.md` 为准。
> 最后核对：2026-12-19（正式版 v4.12.2；测试版 `dev.html` v4.12-dev11）。

> **v4.12 3D 形象存档标记**：2026-12-19 已为当前最新 3D 小小熄形象打 Git 标签 `xiaoxiaoxi-3d-v4.12`，完整文件与 SHA-256 清单见 `docs/小小熄3D形象_v4.12_存档标记.md`；未来若更换形象需要原样恢复，执行该文档中的 `git checkout xiaoxiaoxi-3d-v4.12 -- assets/xiaoxiaoxi assets/character/xiaoxiaoxi-3d-master.png assets/xiquench-icon.png` 并核对 SHA-256。禁止删除该标签。

## 1. 唯一身份基准

- 定稿母图：`assets/character/xiaoxiaoxi-3d-master.png`（1373×1717，画布资源 `https://aka.doubaocdn.com/s/ScJaqPBwBk` / `https://aka.doubaocdn.com/s/zo1wDdUDGE`）。
- 任何新增/重做的状态图、头像、场景图，都必须把母图一起作为参考图提交，不允许只凭文字描述生成。
- `assets/character/` 下其余 30 余张为历史探索稿，**只存档、不引用**；`assets/xiaoxiaoxi/` 与 `assets/xiquench-icon.png` 才是线上物料。

## 2. 九色品牌色板（唯一来源，不得新增旧色）

| 用途 | 色值 |
| --- | --- |
| 主钴蓝（卫衣/底/主按钮） | `#346FCF` |
| 深钴蓝（渐变终点/暗部） | `#2856A8` |
| 亮钴蓝（渐变起点） | `#4C84DF` |
| 品牌橙（胸口小火苗/点缀） | `#F65B22` |
| 深橙（暗部火/余烬） | `#C84316` |
| 奶油（脸/手脚/浅底） | `#FBEDD0` |
| 暖白（QUENCH 字/烟/高光底） | `#FEF7E7` |
| 奶油阴影 | `#EBCFA6` |
| 藏青（豆子眼/深字） | `#0D2242` |

禁用旧色：旧蓝 `#2f63c6 / #3f77e0 / #244f9f / #326BCB`、旧黄 `#f9e7a2 / #efcf8c / #fff4ce / #F9E7A2 / #FDEAB4 / #FDEAB5`、旧橙红 `#ee542f`、旧深蓝 `#17223f`、酒红 `#35232A / #b27f8c / #9c4a53`。

## 3. 角色设定（定稿）

- 比例：2.2 头身；光滑圆润、无尖角的大兜帽；无呆毛、无抽绳、无口袋、无徽章、无裤鞋。
- 材质：哑光轻 3D 软胶（不是油画/厚涂，也不是粗描边 2D、日系大眼）。
- 脸/手脚：暖奶油米色 `#FBEDD0`，暗部 `#EBCFA6`（不照搬 LOGO 的旧黄）。
- 服装：钴蓝圆润连帽长卫衣 `#346FCF`，暗部 `#2856A8`。
- 胸标：**画面右侧**（角色左胸）极小橙色火苗 `#F65B22` + 暖白 `QUENCH` `#FEF7E7`。
- 角色本体**不带火焰**（无胸口火、无手中火、无嘴边白气、无恶魔影子）；呼救全屏场景不再出现恶魔/怪物/火海，改用深酒红泥潭、暗色烟雾丝缕包裹下沉的克制氛围（仅余烬微光点缀）。

## 4. 画法铁律（每张图生成后先肉眼对照母图核验）

1. **眼神**：只用纯色实心深藏青近黑豆子眼 `#0D2242`；闭眼态只用极简黑色弧线。禁止眼白、瞳孔分层、眼睛高光、眉毛、睫毛、腮红、鼓腮、汗珠。
2. **朝向**：所有状态、头像、SOS 图统一朝画面**左侧**的左前 3/4 侧身，胸口火苗 + QUENCH 在画面右侧；禁止镜像朝右或正面直视。
3. **情绪**：只靠嘴形、姿态、泪滴与构图区分；小透明泪滴仅破戒 / 恳求 / 呼救三态保留。
4. **素材规格**：头像一律 360×360 方图 + `cover`；透明全身图只进 `MASCOT_ART` / 场景；新增状态需同步 `MASCOT`、`MASCOT_ART`、`MASCOT_WORDS` 与预加载。
5. **响应式复核**：改 `.mascot` / `.mascot.is-fallen` / `.peer-hero-mascot` / `.sos-*` 尺寸须在 390/375/360/320 四档、正常态 + 破戒态下检查不压状态行、目标胶囊与按钮文字。
6. **落地后必做**：Playwright 读 computed color + 逐页截图；把问题登记进 `docs/开发问题与规则.md`；日常小版本只同步 `dist/dev.html`、`dist/assets/xiaoxiaoxi/`、`dist/assets/xiquench-icon.png` 并部署 CloudBase 测试版，不动正式版 `index.html` / `version.json` / `app-update.json` / APK、不 push GitHub。
7. **统计与结果图标**：我的页顶部四格统计按 2026-12-19 最新用户要求使用同一套 2D 内联 SVG 矢量图标（钴蓝渐变圆角底 + 奶油脸黑豆眼，38×38、320 下 34×34），不再使用 3D 头像图片，禁止变形脸/兔耳/旧 puff；“守住了”结果块保持钴蓝氛围，“破戒”结果块按 2026-12-19 用户最新要求用危机/等待页的深酒红+暗褐+余烬橙氛围色；两枚均需 74×74、22px 圆角，平面小人脸统一靠左并与守住结果块同位置同尺寸（左/上余量偏差 ≤1.5px），右侧留给氛围元素。
8. **呼救页克制氛围**：同行页“请帮帮我”主卡只保留中间 SOS 主图，不再放右上角第二只小小熄；全屏等待场景禁止恶魔群/怪物头/火海扑压，统一深酒红泥潭沉溺感。

## 5. 当前线上物料清单（正式版 v4.12.2 / 测试版 v4.12-dev11）

| 文件 | 说明 |
| --- | --- |
| `assets/xiquench-icon.png` | 512×512 品牌图标，已按九色板校色（脸 `#FBEDD0`、烟 `#FEF7E7`、火 `#F65B22`、蓝底 `#346FCF` 同族）；同文件用于 favicon / apple-touch-icon / 登录页 logo / 品牌头像 |
| `assets/xiaoxiaoxi/mascot-daily.webp` | 日常态透明全身 |
| `assets/xiaoxiaoxi/mascot-urge.webp` | 冲动来袭态透明全身 |
| `assets/xiaoxiaoxi/mascot-held.webp` | 守住了（闭眼笑）透明全身 |
| `assets/xiaoxiaoxi/mascot-relapse.webp` | 破戒（坐地含泪）透明全身 |
| `assets/xiaoxiaoxi/mascot-rescued.webp` | 被拉一把（坐地闭眼安心）透明全身 |
| `assets/xiaoxiaoxi/avatar-normal.webp`、`avatar-tired.webp`、`avatar-energy.webp`、`avatar-fallen.webp`、`avatar-streak.webp` | 360×360 五枚头像（暖米白底）；`avatar-streak` 为最长连续统计专用（微笑+右上橙色四角星光） |
| `assets/xiaoxiaoxi/sos-beg.webp` | 720×720 含泪合十恳求，同行页「请帮帮我」主按钮 |
| `assets/xiaoxiaoxi/scene-sos-full.webp` | 900×1600 深酒红沉溺泥潭呼救场景（下半身陷入暗酒红泥潭、伸手求救+泪滴，无恶魔/怪物/火海） |

## 6. 待办 / 决策记录（2026-12-19 更新）

| 事项 | 结论 / 现状 |
| --- | --- |
| LOGO 图形是否重绘 | **用户 2026-12-19 明确：Logo 不用变动**——图形保持旧扁平吹气剪影，不重绘；只做色板校色与物料同步 |
| `../brand/` 7 个导出物 | ✅ 已校色（不改图形）：奶油脸 `#FDEAB4→#FBEDD0`、纸色 `#F5F5EB→#FEF7E7`、ink `#111B34→#0D2242`、coral→`#F65B22`；`brand-board` 色卡标签改为 `COBALT / CREAM / EMBER / NIGHT / WARM` |
| Android 图标 | ✅ 已重生成：`android/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png`（48/72/96/144/192）与 `android/assets/www/assets/xiquench-icon.png`（512），用校色后的圆角图标导出，下次打 APK 生效 |
| `README.md` 品牌段 | ✅ 已改为九色板描述（LOGO 不变） |
| 破戒语义色 | ✅ 2026-12-19 起 `--red` 家族 = 危机酒红 `#7B1220 / #4D0C16`（`--red-soft`/`--red-line` 同族），守住/连续仍为钴蓝；旧玫红 `#f43f5e/#be123c`、旧酒红 `#9c4a53`、旧藏青 `#161d2e/#232e46/#39415a`、旧绿奶油 `#eefaf2/#fff1d0/#c8ecd7` 已清除 |

无遗留待确认项。
9. **剧场形象**：守住了（encourage）剧场顶部图标每次进入在 `assets/xiaoxiaoxi/avatar-energy.webp`（3D 眯眼笑 + 蓝星光）与 `quenchTpl` 平面矢量吹灭火焰图之间随机二选一；不改用 `avatar-normal.webp`；破戒/缓过来了剧场继续无头像。
