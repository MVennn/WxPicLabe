# ALBUM-FILENAME-BUTTON

> **一句话**：选图页（旧全屏 `AlbumPreviewUI` 与灰度底部半屏 `LocalMediaPickerUI`）在「原图」右边注入一个同款开关「文件名」，勾着才补文件名、不勾就走微信原生发送；状态只由手动点击改变。

## 1. 需求

- 位置：微信选图页底部「原图」右边，原图左移。页实现有两个，按运行到哪个分别挂：旧全屏 `com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI`，灰度底部半屏 `com.tencent.mm.plugin.picker.LocalMediaPickerUI`（8.0.80/8.0.81 APK 都包含她，灰度开关只决定展示哪一种）。
- 观感：跟随「原图」组件的设计语言（同字号 / 同颜色 / 同圆点图标 / 同水平基线）。
- 显隐：跟随模块配置 —— 总开关 `feature_img_label` 关 → 完全不注入；「仅选中的会话生效」开着时，名单外的会话不注入。
- 语义：勾选 = 这一批补文件名；不勾 = 微信原生发送（图照发、不带文字）。
- 持久化：退出相册、重启微信都不复位，只有手动点它才变。

## 2. 实证：微信 8.0.80 的「原图」不是 CheckBox

静态取证（原 `.work/evidence/agent-album-ui.md`，已清理）+ 运行时视图树（`debug.wxpiclabel.uidump=1`）一致：

```text
RelativeLayout (底栏, gravity=bottom, 高 72px)
 ├ LinearLayout  w5x  「发送后合并展示」行（默认 GONE，勾原图时变 INVISIBLE —— 占位 68px）
 ├ LinearLayout  r0   合并提示行（默认 GONE）
 ├ RelativeLayout km6  原图行  rules= BELOW(r0) + CENTER_IN_PARENT
 │   ├ WeImageView km5  26×72 圆点图标（勾选态换 src：raw/radio_checked ↔ raw/radio_off_white）
 │   ├ TextView    km9  「原图」 rules= RIGHT_OF(km5) + CENTER_VERTICAL
 │   └ TextView    km8  原图体积提示（默认 GONE）
 └ （本模块注入）LinearLayout  文件名行
```

两条结论直接决定实现方式：

1. **不能克隆参数**：原图行是 `CENTER_IN_PARENT`，照抄 LayoutParams 插进同一个父容器，两个视图会叠在同一位置（第一版就是这么叠的）。
2. **不能跟底栏一起居中**：勾上「原图」后底栏被 w5x 撑到 140px，居中的子视图会整体上跳 34px（第一版点一下原图，按钮就往上跑）。

### 2.1 微信 8.0.81 灰度半屏页（`LocalMediaPickerUI`）

界面从全屏换成带“最近项目”的半屏 Activity（资源入口 `LocalMediaPickerUI.e8`），底部栏由 `LocalMediaPickerSendBarView`（FrameLayout）承载。中央 `原图` 行不是直接挂底栏，而是底栏中间 `FrameLayout` 里的 `RelativeLayout`（`.work` 资源布局 `res/p/ery.xml`）：WeCheckBox + TextView「原图」+ 体积提示（默认 GONE），整行 width=`wrap_content`。直接按旧页方式给它的父 `FrameLayout` 传 `RelativeLayout.LayoutParams` 会丢掉 `RIGHT_OF` 规则；因此新页把「文件名」行作为这个 `RelativeLayout` 的子项，`RIGHT_OF 原图` + `CENTER_VERTICAL` + `leftMargin=12dp`，随原图行一起被居中。旧页的 `barParams` + `applyOffset` 保持不改。

发送链方面，8.0.81 有两条：一条仍走 `SendImgProxyUI → gc0.a1 → ls5.p#c`（旧接管链）；另一条在 ChattingUI 的 `un.t0` 创建 `ls5.d`（`DeferredPickerImgSender`），逐张 `wb0.d` 经 `ac0.w.ik → jc0.m2.X → jc0.j.e` 发送，完全绕过 `ls5.p#c`/`gc0.c1#vk`。`hookDeferredSender` 在 `ls5.d.invokeSuspend` 初始态接管，逐张重置 g/d/e/m 重驱动原 suspend lambda，待尾部 `m.run` 后恢复 Badge 并 `sendLabel`（补发文件名）。这是「开关能显示但发图不跟随文件名」的实际断点。

## 3. 实现

`feature/imglabel/AlbumMemoryToggle.java`：

| 环节 | 做法 | 为什么 |
| --- | --- | --- |
| 注入时机 | 分别挂 `AlbumPreviewUI` 与 `LocalMediaPickerUI` 的**构造器**（两个 hook 标记互相独立，任一类缺失不影响另一个），300ms 后首试，找不到「原图」就每 400ms 重试，最多 6 次 | 两个选择页是独立 Activity，旧页 hook 不会跑到新页；构造器钩子在视图树挂好后由调度器轮询，晚到的类/晚 inflate 的底栏仍能补挂 |
| 找原图 | 视图树里按文本精确匹配「原图」/「Full Image」 | 抗混淆、抗资源 id 漂移；文案来自微信语言设置 |
| 造行 | `LinearLayout[ImageView(自绘 DotIcon) + TextView("文件名")]`，字号/颜色/字体/内边距/行高照抄原图 | res/raw 下是 svg，只有微信自己的 SVG 渲染器能画；自绘圆点不依赖微信资源 |
| 定位 | 旧页：`RIGHT_OF(原图行) + ALIGN_TOP/ALIGN_BOTTOM(原图行)` 加到底栏兄弟层；新半屏页：在原图 `RelativeLayout` 内加子行 `RIGHT_OF(原图 TextView) + CENTER_VERTICAL`；两处 `leftMargin=12dp` | 旧页底栏是相对布局容器，沿用已验证规则；新页中央容器是 `FrameLayout`，跨父类 LayoutParams 会丢规则，只能加在原图相对布局内部 |
| 居中 | 旧页：布局后按实测宽度算 `dx = (底栏宽 - (原图宽 + 间距 + 本行宽)) / 2 - 原图行.left`，两行同时 `translationX`；新页：原图 `RelativeLayout` 为 wrap_content，新子行随它一起布局扩张、由外层 `FrameLayout` 居中，不调用 `applyOffset` | 只动渲染属性，不改微信的 LayoutParams（微信自己会改原图行参数，硬改会被覆盖）；新页直接靠同一 relative 容器扩张，最简单且不会覆盖 `translationX` |
| 点击 | 整行 clickable，点一次翻转状态并重绘图标 | 与微信「点整行切换」的手感一致 |

图标 `DotIcon`：未选 = 白色圆环（20dp，1.4dp 描边）；已选 = 微信绿 `#07C160` 实心 + 白色对勾。

## 4. 状态与闸门

| 项 | 值 |
| --- | --- |
| 存储 | 微信进程自己的 `SharedPreferences("wxpiclabel_state")`，键 `album_memory_on` |
| 默认 | `true`（保持「装上就能用」的历史行为，不勾才是用户主动选择） |
| 为什么不用 remote preferences | 目标进程侧只读，模块 App 跨 uid 不可写；勾选态必须能在微信里写 |
| 持久化 | `apply()` 落盘，退出相册 / 杀进程 / 重启微信都保持；只有点击会改 |

三道闸（任何一道不放行都退回微信原生发送）：

1. `featureEnabled()` —— 功能总开关（`feature_img_label`）；
2. `scopeAllowed(talker)` —— 会话白名单（`docs/IMG-LABEL-CHAT-SCOPE.md`）；
3. `memoryOn()` —— 本次新增的「文件名」勾选态。

闸门落点：接管入口 `on5.f#a` 拦截、兜底队列 `flushFallback`、兜底武装 `armFromParams`（未勾时**连文字都不算**，避免 `RepeatCounter` 白涨次数）。

## 5. 显隐规则

| 条件 | 结果 |
| --- | --- |
| `feature_img_label = false` | 不注入（用户明确要求：开关不开发，按钮不出现） |
| 总开关开 + 「仅选中的会话生效」关 | 所有会话都注入 |
| 总开关开 + 仅选中开 + 当前会话在名单 | 注入 |
| 总开关开 + 仅选中开 + 当前会话不在名单 | 不注入（那里功能本来就不生效） |
| 取不到会话 id | 白名单模式下保守隐藏（不注入）；白名单关闭时放行 |

会话 id 取法（`albumScopeAllows`）：**灰度半屏页从自身 Intent 的标准 Parcelable extra 取**，取不到时回退老全屏页的 `GalleryUI_ToUser`。

灰度半屏页（8.0.81 `com.tencent.mm.plugin.picker.LocalMediaPickerUI`）自身 Intent 不含 `Chat_User`，`local_media_picker_session_token` 只是随机 token。前四版曾尝试反射 `ActivityThread.mActivities` 遍历存活聊天页 `Chat_User`（改 `getMethod`→`getDeclaredField`）、hook `cv4.x.Tj` 存缓存——真机日志证明全是错误数据源：灰度页 `talker=null` 被隐藏。反汇编确证正确来源：talker 在灰度页**自己的 Intent** 里——标准 Parcelable extra `local_media_picker_feature_arguments`（`ChattingLocalMediaPickerFeatureArguments`）的 `getToUser()` 即会话 username，显示侧与发送侧 `y14.k1` 同源。

现行方案（`talkerOfGrayPicker`）：`it.setExtrasClassLoader(act.getClassLoader())`（关键，否则自定义 Parcelable 反序列化 ClassNotFound）→ `getParcelableExtra("local_media_picker_feature_arguments")` → 反射 `getToUser()` 取 talker。诊断日志 `albumScopeAllows: act=… src=grayArgs talker=… allowed=…`（Xposed 日志过滤 `WxPicLabel`）。

真机验证（2026-12-17，微信 8.0.81）：名单内 `talker=hq123789kq allowed=true`（开关显示）、名单外 `talker=wxid_… allowed=false`（开关隐藏），`src=grayArgs` 确认走新数据源。注：extra key/类名/`getToUser()` 属微信内部 API，仅 3240 确证；880 该 extra 兼容性未验，老全屏页仍走旧兜底。

## 6. 验收

2026-12-17 微信 8.0.81 灰度半屏页只做静态适配验证（当前 `adb devices` 无设备，未真机发图）：

| 验证点 | 结果 | 证据 |
| --- | --- | --- |
| 新旧选择页/发送栏存在 | ✅ | 双版本 DEX 索引均有 `LocalMediaPickerUI`（`<init>` 可钩）与 `LocalMediaPickerSendBarView` |
| 新页发送仍进旧链 | ✅ 静态调用链 | `LocalMediaPickerUI` 发送 → `x14.d.a` 加 Intent 字段 → `SendImgProxyUI$$a.run` 新分支 `gc0.a1` 预构建 → `ls5.p.c`；旧表 `ls5.p#c` 命中 |
| 新页开关注入编译 | ✅ | 改动后独立 `javac` 对旧 classpath 编译通过；release 构建/单测状态见本轮验证记录 |
| 半屏/全屏观感、点击、实际发图文案 | ⏳ 未真机验证 | 需要带灰度微信 8.0.81 的设备复测；代码只保证按布局规则挂载，不宣称观感已验收 |

历史模拟器 emulator-5554（Android 12 / 微信 8.0.80 / 900×1600）：

| 验证点 | 结果 | 证据 |
| --- | --- | --- |
| 注入位置与观感 | ✅ 预览(1) \| ○原图 ○文件名 \| 发送(1) | 截图（原 `.work/adbtmp/u4crop.png`，已清理） |
| 与原图不重叠 | ✅ 两行同一水平线、间距 12dp | 几何日志 `src=412,0,487,72 mine=502,0,600,72 dx=-56` |
| 勾原图后不上跳 | ✅ 底栏 72→140 时两行 box 同步（`src=…68,487,140` / `mine=…68,600,140`） | 同上日志 |
| 点击切换 | ✅ 每次点击一条 `filename toggle: true/false` | logcat |
| 不勾 → 不发文件名 | ✅ `fallback: memory off, drop 1`，聊天里只有图 | 截图（原 `.work/adbtmp/u5crop.png`，已清理） |
| 退出相册保持 | ✅ 状态落 SharedPreferences，重开仍是上次的勾选 | 代码路径 |
| 开关关闭不注入 | ✅ `debug.wxpiclabel.albumtoggle=0` 时不出现 | 排障开关 |

## 7. 风险与回退

| 风险 | 影响 | 处理 |
| --- | --- | --- |
| 微信改底栏结构（原图行不再是 RelativeLayout / 换了新 Activity / 文案变了） | 注入失败 | 全程 try/catch；找不到「原图」只打日志；仅新旧两页分别挂构造器，未知页不猜、不破坏旧页功能 |
| 微信给底栏加子视图 | 位移计算仍按实测宽度，自动适配 | `onGlobalLayout` 每次布局重算 |
| 用户想彻底关掉 | 功能总开关一关即不注入 | 无需回退代码 |
| 注入本身出问题 | 想临时停 | `setprop debug.wxpiclabel.albumtoggle 0`（重启微信生效） |
