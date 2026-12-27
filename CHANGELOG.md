# Changelog

## [Unreleased]

- 修复 微信 8.0.81 新灰度链路大批量发图时文件名文字滞后并粘成相邻两条（2026-12-18）：`UiSender` 的 `done` 在 `performClick()` 返回时即回调，只表示点击受理，不代表文字消息已入库；下一张图立刻启动时会在高负载下抢先插入，实际会话变成「图 N → 图 N+1 → 文字 N → 文字 N」。发送成功 hook 现同时计数文字消息；每张点击前记 `textSent` 基线，点击后等到本次文字发送成功事件，才 `noteSent`、记录 done 并放行下一张（上限 15 秒，超时失败关闭）。真机一批 20 张实测：20/20 逐张等待 318～406ms 后 done，下一张均在上一张 done 后启动，无超时、无失败、无重复或漏发。
- 修复 微信 8.0.81 新灰度链路多图发送在首图文字完成后闪退（2026-12-18）：新链路把原 `ls5.d` suspend lambda 按单元素重驱，但只复位 `g/d/e`，首张完成后 Kotlin 已把继承自 `lg6.d` 的 `intercepted` 写成终止哨兵；第二张再次结束调用 `releaseIntercepted()` 时把哨兵强转 `DispatchedContinuation`，协程线程抛 `ClassCastException`，被微信未捕获异常处理器转为 `System.exit(1)`。现每张重驱前把 `intercepted` 复位为 null，并用宿主 `completion` 字段声明的 `Continuation` 类型恢复原协程完成回调。Android 17 / 微信 8.0.81 真机 2 张实发通过，两张均逐张补发对应文字，无进程退出或异常日志。

## [1.1.0] - 2026-12-17

- 修复 微信 8.0.81 发送范围白名单在灰度半屏相册误显/隐藏文件名开关（2026-12-17）：灰度页 `LocalMediaPickerUI` 自身 Intent 不含会话 talker，旧版反射存活聊天页取 `Chat_User` 恒为 null，导致白名单开启时选中的好友也隐藏开关。改为从灰度页自身 Intent 的标准 Parcelable extra `local_media_picker_feature_arguments` 取 `getToUser()`（与发送侧同源），真机验证名单内显示、名单外隐藏。
- 修复 微信 8.0.81 发送范围选择页好友与群聊无法刷新到最新（2026-12-17）：好友/群聊导出挂点从 8.0.80 漂移到 8.0.81（存储 `k4→l4`、getter `Fj→Sj`、服务 key `gp3.c4→h2`、定位器 `fi5.n0→dn5.n0`），改为按版本探测式定位，名单可正常拉取最新好友与群聊。
- 优化 发送设置各级页面与弹窗文案（2026-12-17）：按 `docs/DESIGN-SYSTEM.md` §5.5–§5.6、§7 与 `docs/NAMING.md` 统一标题、状态副标题、确认/校验/空态/Toast 及英文表述；清理内部术语、口语问句、中文角引号与省略号、英文 `(s)`/`can not` 等写法，补齐成功/失败提示的对象、后果与下一步，次数显示与匹配原文件名两个已有副标题改为随开关状态切换。
- 修复：微信 8.0.81 灰度半屏发送链不再用 1.5 秒固定等待赌图片上传完成；m.run 返回后改等同一真实图片发送成功事件（驱动前计数基线，最多 180 秒），确认前不发文件名文字也不记成功，超时失败关闭并停止本批余下文字。
- 新增 发送记录导入支持自定义归位时间（2026-12-17）：导入前弹出与追加次数「新建时段」同款的滚轮弹层，单组年/月/日/时:分五列滑动选择（列头固定单位标签、按权重自适应列宽，四位数年份不截断；默认当前分钟，年份 2000–2099，换月/年自动夹到月末）；整批记录统一归位到所选历史时刻，影响时间分组、筛选及复制时的追加时段，仍保留原始 +N 次数。新 `j|批次ID|提交时刻|归位时刻|归位时刻|payload` 与旧 `i|` 共存，待同步预览按提交时刻去重但展示历史时刻，微信端按同一批次幂等。
- 新增 发送记录长按时间分区可复制该组全部重命名（2026-12-17）：改为「复制 / 删除整段」菜单；复制一行一条，跟随外层「重复图片追加次数」开关，仅第 2 次起且发送时刻落在当前追加时段内追加 ` +N`；删除仍走原确认与旧版说明。
- 新增 发送记录支持从剪贴板导入（2026-12-17）：一行一条，解析复制出的规范 ` +N` 为累计次数，单批上限 600 行；以 `i|批次ID|导入时刻|逐条编码` 入队，微信进程按 `IMPORT_DONE` 幂等追加且清空后不重放，入口在记录页操作区，导入前确认。
- 修复 导入发送记录后页面仍显示「共 0 条记录」且无时间分组（2026-12-17）：导入动作要等微信进程处理并回传快照后才进入 `book.events`，回传前 `RecordEdits.apply` 只计算删除/改名/次数，展示层因此为空。现在 `RecordImportPreview.merge` 把尚未确认的导入批次合成 `seq=0`、`batch=i批次ID` 的只读行，立即参与总数、搜索与时段分组；按已回传批次和令牌时间窗去重，快照到达后无缝替换，已处理后被删除的旧批次不会被后续普通编辑复活；同步中的分组删除只提示稍后再删，复制仍可用。
- 修复 8.0.81 灰度半屏页文件名开关已显示但发送不跟文件名：新增 `hookDeferredSender` 识别并接管新 `ls5.d`（DeferredPickerImgSender）路径；旧 `ls5.p#c` 接管链不会在 Deferred 路径被调用。现在对原列表逐张预计算 Draft/Badge，重置单元素 g 与原 suspend lambda 重驱动，待每张的 `m.run` 完成后恢复 Badge 并补发文件名文字（2026-12-17）。
- 修复 微信灰度半屏“最近项目”图片选择页下文件名开关不显示、发图不带文件名（2026-12-17）：新增对独立 Activity `com.tencent.mm.plugin.picker.LocalMediaPickerUI` 的构造器挂载，与旧全屏 `AlbumPreviewUI` 各自标记、互不依赖；识别底部栏 `LocalMediaPickerSendBarView` 的 `FrameLayout` 中央容器，把文件名行作为“原图”`RelativeLayout` 的右侧子项，不再把相对布局规则交给 FrameLayout；灰度半屏页仍走 `SendImgProxyUI` → 前置协程 `gc0.a1` → `ls5.p#c`，复用既有接管/批次/成功信号钩子，`WX_TARGETS` 无需改映射。8.0.80/8.0.81 都含此页，灰度由服务端开关决定。
- 新增 微信发送链自动重定位（2026-12-16）：未知宿主版本不再只能等人工改 `WX_TARGETS`。`DexDiscovery` 流式解析 APK 的 `classes*.dex`，用日志常量锚点 + 原型/字段结构硬校验定位批次入口、接管入口、成功信号、服务定位器与 DTO；已知版本仍先走内置表，未知版本读宿主缓存或后台扫描（按 versionCode/APK 指纹校验），部分成功只装可用项、不猜着挂载；未适配项弹 Toast，并在「设置 → 发送设置 → 版本适配 → 适配状态」只显示「微信版本 · 已适配 / N 项未适配」与「未完成项」能力列表（文件名随图发送、选图批次处理、发送完成确认、发送服务读取）；类名/方法名/DTO/来源细节不进入 UI，只留日志与 docs；排障可用 `debug.wxpiclabel.autoscan=1` 强制重扫
- 修复 自动适配状态页标题、副标题与信息层级不合设计规范（2026-12-16）：按 `docs/DESIGN-SYSTEM.md` §7 与 `docs/NAMING.md`，分区名改为 2–5 字名词（版本适配、适配状态、未完成项），入口副标题改为「微信 8.0.81 · 已适配 / 微信 8.0.82 · 2 项未适配」状态模板（中文 ≤20 字、英文 ≤60 字符）；刷新动作删去只复述标题的说明副标题，结果用 `LENGTH_SHORT` Toast「已刷新适配状态」；卡内只放可点刷新行，结果/空态/未完成能力统一用 `CardNote`；`versionCode`、APK 指纹、`类名#方法`、DTO、内部失败原因与 SDK 术语全部移出界面，只留日志/桥接快照/开发文档
- 修复 微信 8.0.81（versionCode 3240）下勾选相册「文件名」仍整批原样发图（2026-12-16）：8.0.81 重编了发送链混淆名，旧钩子全部落空而相册开关挂在稳定的 `AlbumPreviewUI` 上仍可见。新增 `WxPicLabelModule.WX_TARGETS` 双版本对照表（保留 8.0.80），接管入口 → `ls5.p#c`，批次入口 → `gc0.c1#vk`，发送成功信号 → `ur5.y#Sj`，服务定位器 → `dn5.n0#c`，params DTO → `tb0.k`；四个钩子各自按「类存在 + 方法名 + 参数类型」选第一个命中的版本
- 新增 重复次数可以画进图片本体（2026-12-01）：打开「次数画进图片」（`img_label_repeat_badge`，出厂关）后，第 2 次起的 `+2`、`+3` 直接压在图上，附言照旧带 ` +2`（图内与附言两处同时有）；落点由九宫格 `img_label_repeat_badge_pos`（默认右下角，可选左/右/上/下/正中）决定。图里画不出来时（解码失败、条目不可改写、走兜底队列）自动退回附言追加，次数照记不丢。两开关互锁（开角标自动开次数、关次数自动关角标），只开角标也会照常计数；日志等级调「调试」时每批弹一次自检提示，正式使用零噪音
- 修复 接管期间又发的下一批被交回微信整批发出去（2026-11-23）：后续批改为排进 `queuedBatches`，当前批收工时由 `releaseBatchRefs` 串行接手，图与文字仍逐张交替；队列上限 24 批，超限才退回「交回微信原样发」
- 新增 发送记录页长按时间段删除整段（2026-11-23）：`ConfirmDialogSpec` 二次确认后一次提交整段 `d|seq`（`RecordEdits.commitAll`，一次写盘一次换令牌）；旧版聚合段没有逐条明细，弹说明卡
- 修复 一次选 >90 张图后文字成段粘连、同一文件名发两遍（2026-11-23）：接管批闸 `takeoverUntil` 是「批开始 + 180 秒」固定时间窗，单张确认约 2 秒，90 张左右正好耗尽 —— 窗口一过 `db0.u#Vj` 的 `armFromParams` 把正在重放的图重新算一遍文字（新表 → 计数 +2）排进兜底队列，`flushFallback` 也不再让路，同一条文字被接管线程与兜底队列各发一遍，图还留在在途上传里。现在三处批闸改看 `replayActive` 状态（`takeoverUntil` 只留作僵尸兜底）；等不到确认的退化分支先 `drainInFlight` 等上传排空再发文字，排空期间看到新事件就复位 `sentMisses`；长批次每 10 张（`BATCH_DRAIN_EVERY`）主动排空一次，文字不再抢在图片前面落位

## [1.0.0] - 2026-11-14

- 优化 发图热路径不再整份拷贝计数台账（2026-11-14）：`RepeatCounter` 每张图要走 4 次 `SharedPreferences.getAll()`（`rawOf` 每次把 300+ 条台账与 600 条事件全拷成新 map 再取一个键，连发 50 张约 7MB 临时对象），`trimEventsIfNeeded` 还会把 ≤600 条事件无条件解析成 `Event`。现在 `strOf` / `longOf` / `boolOf` 直连 `getString` / `getLong` / `getBoolean`（类型写错仍回落原实现，防御不变），裁剪改成进程内已校准计数短路、每 16 次计数才真扫一遍；`__seq` 改为清空记录时保留不重置，供序号不复用与 `applyEdits` 判重依赖
- 优化 接管批次改「每批一份入口上下文 + CAS 独占位」：原来入口 `Method` / `this` / 参数存在三个 `volatile` 字段里，跨批共享，第二张图并发拦进来会把上一批的入口覆盖掉（重放的是别人的图）。现在每批建 `ReplayCtx` 挂 `ThreadLocal`，并用 `AtomicBoolean` 抢独占位；抢不到不是丢文字，而是转兜底队列排队补发
- 优化 拦截线程不再等跨进程 binder 读配置：`cfgPrefs()` 的 3s TTL 到期改为把重附着 hop 到 `wxpiclabel-poller` 线程、本次调用继续用旧快照（拿不到就沿用上一次，仍 fail-closed）；`scopeAllowed` 每张图只取一次 prefs 快照，作用域名单按「附着时间戳 + key」缓存，不再每次 `getStringSet` 新拷一份；`labelOf(String)` 去掉 `new File(path).getName()`，`resolveContentUri` 加 `LruCache(64)`
- 修复 单张图静默丢文件名（`UiSender` 丢唤醒）：`step()` 在 `synchronized (QUEUE)` 内 peek 到空队列，却在锁外把 `draining` 置回 false —— 主干此时看到 `draining == true` 不再调度，`sendLabel` 的 `latch.await(10s)` 白等 10 秒后按失败收场。现在「空队列 → 关 draining」搬进同一个临界区；顺带把逐条消息都要走的三件套反射改成静态缓存、诊断 `Log.i` 收进 `GLog.isDebug()` 门控、`findRightOfInput` 的 `int[2]` 改复用
- 修复 钩子可能把微信带崩或永久失效：`on5.f#a` 只按名字与参数类型定位，从不校验返回值，若某版本不是 `void` 就直接 `return null` 让宿主拆箱 NPE；`markHooked` 又全部写在 `hook()` 之前，类没找到 / 反射失败也照样标记，之后永远不再尝试（相册底栏开关就此消失）。现在非 `void` 直接跳过并打日志，标记一律后置到挂载成功之后，拦截回调体整体包 `try/catch`
- 修复 连发两批图时兜底队列串批 / 吞文字：`pendingDrafts` 只有一份全局状态，`armFromParams` / `armDeferred` / 接管批末三处各自整表替换 —— 队列补发到第 i 格时被换成新批，`pendingIndex` 仍是 i，新批前 i 格就被当成「已发过」跳过；接管批末又无条件 `pendingDrafts = null`，把接管期间排进来的下一批一起清掉。现在消费前校验「手里这份还是不是当前表」、新批追加到队尾且不重置序号、批末不再清别人的队列（本批文字在 `startReplay` 开头已取走）
- 修复 用户随手填的通配规则能卡死微信进程：`TextFilter` 把通配编译成正则再 `matches()`，`*a*a*a*a*b` 这种形状在几十个字符上就指数回溯。现在改成双指针 + 回溯点匹配（最坏 O(长度 × 星号数)，无正则回溯），文本侧大小写折叠每段只做一次；`TextFilterTest` 加两条回归（顺序语义 + 病态模式 2 秒上限）
- 新增 跨进程回传协议收口到 `core/BridgeProtocol.kt` 单一常量源，并加只读探针 `/status`（schema / 模块版本 / features / 两条回传的时间与规模共八列）；records 与 friends 载荷统一带 `v` 与 `at`，读侧 `v > SCHEMA` 走 lenient 解析并标 `unsupported` 而不是猜结构。好友回传补上退避重试（与记录回传同口径 `min(60s, 5s × (1 + 失败次数))`），分片 `insert` 返回 null 就整份放弃；Provider 加 `MAX_CHUNKS` / `MAX_CHUNK_CHARS` 闸门，末片改按前缀清扫残留分片（原来只清 `0..total-1`，上一批更长时高位分片永久残留）
- 优化 发送记录页从 `verticalScroll + 双层 for` 换成 `LazyColumn` 扁平行：600 条台账原来首帧就把每一行都组合、测量一遍（每行还各挂一个 `remember` 锚点 + `onGloballyPositioned`），现在只组合可见的十几行，展开一组的开销与总行数无关；`openKeys` / 扁平行表 / 时间下界都进 `remember`，滚动引起的重组不再重算这些。组卡横跨多个 item，按「首段圆上两角 / 中段直边 / 末段圆下两角」逐段自绘，圆角与底色仍取 `CardDefaults.CornerRadius` / `defaultColors()`（`insideMargin` 实测为 0dp，所以切片与整卡逐像素一致）
- 优化 UI 帧路径减分配：概览卡光场每帧的两次 `map` + `listOf` + `forEachIndexed` 换成局部 `val` 与直调（每帧少 8–10 个短命对象），卡片滚出屏幕或窗口不在 `STARTED` 时不再累加时间、不触发重绘
- 修复 日志导出的 `StringBuilder` 并发写：读线程拼一段、调用线程 `toString()`，读线程 `join(1000)` 超时后仍在 append，导出内容可能被截断。现在读写都在同一个锁里

## [0.8.2] - 2026-11-13

- 优化 构建 `debug` 变体默认按「性能」构建（2026-11-13）：`isDebuggable = false` + `isMinifyEnabled` + `isShrinkResources`，与 `release` 共用同一套 `app/proguard-rules.pro`。此前 debug 包 `debuggable=true`，ART 不做 AOT、Compose 的 lambda 未内联，实机左右切页明显掉帧 —— 这也是本仓「只出 release」的由来；现在 debug 变体同样能测出真实流畅度。要断点 / `run-as` / 可读混淆栈时用 `gradlew :app:assembleDebug -Pwx.debuggable=true -Pwx.minifyDebug=false` 退回（`docs/BUILD.md` §2.1）
- 优化 构建口径同步到 `build.cmd` 与 `README.md`：`build.cmd debug` 不再标注「实机掉帧」，与 release 同口径构建；`.cmd` 注释里写清退回真可调试包的命令。文档里的单测命令随之统一成 `build.cmd :app:testReleaseUnitTest`（纯 JVM 单测与变体无关，编 debug 单测等于白跑一遍 R8），`docs/IMG-LABEL-RENAME.md` 与 `docs/IMG-LABEL-TEXT-FILTER.md` 一并订正
- 优化 把常驻 700ms 兜底轮询、记录回传与反射方法查找搬出微信主线程：`startFallbackPoller()` 改跑 `HandlerThread("wxpiclabel-poller")`，只有必须读 View 的 `flushFallback()` 用 `main.post` + `AtomicBoolean flushPending` CAS 合并回主线程；`pushRecords` 统一 hop 到 worker，`SystemProperties.get`、消息 `getType`、`Reflect.findMethod/findField` 全部按 Class 缓存 Method（含查无哨兵）；本地台账 9 处 `.commit()` 改 `.apply()`，跨进程 Provider 末片拼 JSON 的 `.commit()` 保留
- 修复 发完图片上滑 / 使用微信时掉帧（功能总开关出厂默认关闭也会卡）：轮询唯一闸门原来只判 `mainProcess`、不读 `featureEnabled()`，每轮 6 个 check + 两次 prop 反射 + 3s TTL 跨进程重附着都压在主线程；相册 `OnGlobalLayoutListener` 只 add 不 remove 且每次布局拼 kids 字符串并 `Log.i`。现在监听只挂一个常驻实例、默认零分配，输入框查找走 WeakReference 缓存快路径。详见 `docs/PITFALLS.md` §29

## [0.8.1] - 2026-11-12

- 修复 `build.cmd` 把调用方环境里已失效的 `ANDROID_SDK_ROOT` 当成 SDK 用（本机该变量指向安装器留下的空目录，日志一直打印假路径，只靠 `local.properties` 兜底才编得过）；现在目录不存在就打印一行说明并丢弃，回落到 `sdk.dir`
- 修复 构建 CI 的 build job 换掉 `android-actions/setup-android@v3`：它默认安装的 `tools` 包已从 SDK 仓库下架，job 会死在 setup 阶段；现在直接调 runner 预置的 `sdkmanager` 安装 `platforms;android-37.0` 与 `build-tools;35.0.0`、`36.0.0`（`docs/BUILD.md`）
- 文档 门面跟进 `README.md`：功能表补「文字过滤」（黑白名单，判定压在重复计数之前）、「发送记录」（可搜索、按时间段分组、改文件名 / 改第几次 / 删条目）两行，把「发送图片文件名」行改回它在设置页里的真名「增加 文件名」并注明出厂关闭、相册底栏有同款开关；「重复图片计数」改成「重复图片追加次数」并注明只累计设定时段内；「仅勾选的会话生效」注明出厂关闭（关 = 所有会话）；进度条与常亮拆成两个开关单列；补「从源码构建」一节（`build.cmd` 默认 release 开 R8，产物路径）
- 文档 `docs/BUILD.md` 的 minSdk 由 26 订正为 27，与 `app/build.gradle.kts` 一致；`AGENTS.md` 补 release 默认产物路径（`app\\build\\outputs\\apk\\release\\app-release.apk`）
- 文档 `docs/DESIGN-SYSTEM.md` 新增 §0.3「组件取用与参考来源」：官方件与自绘件的分层取用表（页面骨架 / 开关 / 行与箭头 / 弹层 / 图标 / 底栏 / 文字色七行，逐行写明为什么自绘）、新页面的三个参照顺序（本仓最像的一页 → Miuix 官方渲染 → 宿主 App 界面），以及配置类页面一律以「方案设置」为母版的口径

## [0.8.0] - 2026-11-11

- 调整 新建时段改成上下滑动的滚轮（iOS 闹钟那种），不再手打 `15:30-17:30`：弹层里四根 `NumberPicker`（开始 时/分、结束 时/分），上下滑即可，循环滚动，24 点用 `24:00` 表示；初始值取当前整点起两小时；手打要切输入法、还要教用户分隔符与格式，滚轮给不出非法输入，所以校验只剩「起止相同」「与已有段重叠」两条。新增 `TimeRangeDialogSpec`，与 `TextInputDialogSpec` 同壳（`docs/DESIGN-SYSTEM.md` §4.1、§5.1，`docs/UI.md` §8）
- 新增 发送设置 → 重复图片 → 追加次数设置：` +N` 只累计**落在设定时段里发出去**的图，时段外发的连计数表都不碰，所以「今天三点半前发过一次、三点半后再发」不会变成 +2；默认全天追加（升级后行为不变），可加多段（跨零点也认），删空即恢复全天；发送记录里这类条目显示「未累计 · 时间」，仍可查看与编辑（`docs/IMG-LABEL-SEND-SETTINGS.md` §12）

## [0.7.0] - 2026-11-10

- 修复 贴底弹层让位在输入法动画期间上下来回弹（真机表现：「以频繁弹在屏幕上下为标准，偶尔才落得好」）：全局布局回调在键盘滑入 / 滑出的**每一帧**都会触发，上一版逐帧采纳量到的中间值，让位目标连续变化，卡片跟着抖。现在回调里只重置 90ms 计时器、等布局停下来再采纳终值一次，采纳时带 8px 死区，根视图高为 0 时跳过（视图未挂窗口量出的 0 是假值），首帧仍同步量一次

- 修复 贴底输入弹层被软键盘挡住下半截（真机上「新建规则」弹层只露出上半截，「取消 / 确定」整排压在键盘底下点不到）：弹层宿主 `ui/AppDialogHost.kt` 此前只抬导航条、完全不管键盘。现在让位量取「键盘实际挡住窗口多少像素」（根视图高 − (可见区 bottom − 根视图屏幕 y)），resize / pan 宿主里差 ≈ 0 不会让第二次，只有真被盖住时才抬；让位走 160ms 动画、高度上限用目标值。**不用** `WindowInsets.ime` —— 它在 resize / pan 宿主里报的是全量键盘高，再减一次会把卡片顶飞到上半屏。全模块弹层都走同一个宿主，改一次全覆盖（`docs/DESIGN-SYSTEM.md` §5.3）

- 调整 重命名规则页按黑白名单页的思路重做：原来是一整块 260dp 文本框 + 一排保存/导入/导出/复制/粘贴，规则表长什么样、有几条、哪条错了全靠自己读文本；现在规则逐条成行（左原名 → 右新名，行尾 ✕ 删单条），底部「新建规则」走贴底输入弹层（空值、多行、格式不对、与原规则重名四种情况都挡在弹层里，校验复用 `RenameRules.parse`，不另立一套解析），「清空规则」走二次确认；导入改成「就地合并」——同一原名已存在就跳过并回报「新增 N 条、跳过 M 条」，不再整表覆盖；入口行副标题按规则条数实时显示（`docs/IMG-LABEL-RENAME.md`）
- 移除 发送记录页的「回传报告」诊断行与配套 7 条文案：它是排障期临时加的，正常状态下总是在说「回传了 N 字、M 个文件名」，对用户没有信息量；记录读不到时的空态文案已经说明问题，诊断能力保留在 logcat
- 调整 搜索框收成全 App 唯一实现 `ui/AppSearchField.kt`：此前记录页与选择会话页各写一份 `BasicTextField`，内边距一个 10dp 一个 12dp、一处漏了 `keyboardOptions`、两处都没传 `cursorBrush`（默认纯黑，深色主题下光标看不见），也没有清空按钮；现在统一 12dp 圆角 + 44dp 高 + 页内 15sp + 主色光标 + 右端细 ✕ 清空 + 键盘搜索键收键盘，占位文案兼作无障碍标签
- 调整 搜索框独立成块 —— 记录页与选择好友与群聊页原来把搜索框塞在卡里（卡有底色、框也有底色，两层壳叠成框套框，边界发脏），记录页还让它与「时间范围」同框，看着像同一个控件的两半；现在搜索框裸放页面，左右与卡同宽（`CardHMargin`）、上下 4dp，记录页把筛选拆成一节：`SmallTitle`「筛选」+ 裸搜索框 + 独立的时间范围卡（`docs/UI.md` §9.2、`docs/DESIGN-SYSTEM.md` 4.2）
- 修复 选择好友与群聊页搜不到时整页空白（看不出是「名单空」还是「搜索筛掉了」）：补「名单里没有匹配的会话」空态，与「名单还没读取」共用同一套判定；记录页同样的两句话保持独立
- 文档 `docs/UI.md` 新增 §9「输入框与搜索框」：形态参数表、页内摆放口径（不进卡、左右与卡同宽）、空结果三件套（命中数/区分两种空态/退出搜索的路径）、反面清单；§7 硬规则补第 10 条「页内搜索只走 `AppSearchField`，弹层输入只走 `TextInputDialogSpec`」

- 文档 新增 `docs/DESIGN-SYSTEM.md`（两仓共用界面设计规范）：把 GSAuxiliary 15 页与本仓 12 页的现有做法反向提炼成一套可执行规则 —— 页面骨架与三种留白口径、九种行型的选型表与代码形态、可编辑字段三形态（行内选择器 / 行入口 + 弹层 / 页内搜索）、五种弹层 spec 与 200dp / 420dp 尺寸、行尾图标几何与箭头三档语义、副标题两类模板与长度、空态三件套、Toast 三档、危险动作着色三档、无障碍最小集、提交前 20 项自检；`docs/UI.md` 顶部加指针，跨仓共性以新规范为准

## [0.6.0] - 2026-11-10

- 新增 发送设置 → 黑白名单：关键字命中与否决定这张图带不带文字发出，图片照原顺序照发；判定压在重复计数之前，被筛掉的图不涨 ` +N`、不进记录；关键字支持子串与 `*` `?` 整段通配，可同时匹配发送文字与原文件名（`docs/IMG-LABEL-TEXT-FILTER.md`）
- 调整 黑白名单页定稿：名单用一个开关（关 = 白名单，开 = 黑名单），副标题跟着换一句话说清此刻怎么发，旧配置读到 `off` 自动写回白名单；关键字改成一条一行的列表，右端 ✕ 删单条、底部「新建关键字」走贴底输入弹层（空值挡在弹层里）、「清空关键字」走贴底二次确认；新建与清空都是即改即存，页面上没有保存按钮，动作反馈统一走 Toast；关键字区拆成两张卡（规则列表一张、新建与清空一张）来分层，此前三行糊成一块 —— 中途试过的 0.5dp 行间分隔线已移除，本仓所有页面都不在卡内画线，靠分卡与行高分隔；行尾 ✕ 换成规范里的细描边叉（40dp 触控区、贴右缘、中性色，此前是 18dp 红色填充叉），新建行的 ＋ 改用与 ✕ 同画布同笔画的 `AppIcons.PlusThin`（不再用 24dp 网格的填充加号，两颗图标现在等大、同列）（`docs/IMG-LABEL-TEXT-FILTER.md` §7、`docs/UI.md` §4）

## [0.5.2] - 2026-11-09

- 修复 关掉「桌面图标」后每次覆盖安装 / 更新又自动出现在桌面：alias 在 manifest 改为 `android:enabled="false"`（全新安装默认隐藏），打开图标改走 `COMPONENT_ENABLED_STATE_ENABLED`；隐藏状态写进**独立**本地镜像 `launcher_icon_state`（缺省 false，不写 `ConfigKeys.GROUP`），由静态 `PackageReplacedReceiver`（`ACTION_MY_PACKAGE_REPLACED`，`exported=false`）+ `WxPicApp.onCreate` 两路按镜像重放；设置页开关状态源改读同一份镜像。现象 → 根因 → 怎么避见 `docs/PITFALLS.md` 第 21 条
- 修复 记录页「回传 N 字但 0 个文件名 / 0 条记录」：解析器原来只有一条严格路径，文档形状一变（分片没拼全 / 顶层键不同 / 元素不是对象）就整份读成空表且不留证据。现在 `RecordStore.read` 三层兜底——严格读 → 别名键与数组元素读（`label|name|l`、`count|n|c`、`last|t|at`，元素支持三元/五元数组）→ 直接在原文上按 `{"label":…,"count":…,"last":…}` / `{"s":…,"t":…,"l":…,"n":…,"b":…}` 形状正则回捞（转义自己还原），后两层只要捞到东西就按结果展示
- 新增 诊断行按 `Book` 新字段分支到七态，把「为什么空」直接写在页面上：结构不符时报**顶层键名**与原始条目数（`回传 17171 字，但一条都解析不出来（顶层键 fetchedAt,friends；原始 0 / 0 项）`）、空文档单列一态、靠原文回捞时明确写「已按原文回捞 X 个文件名 / Y 条」
- 修复 刷新中的那 6 秒把诊断行整段藏起来（每次进页都退回「0 个文件名 0 条记录」的空白态，像读不到）—— 只有一次快照都还没有时才显示「正在读取记录…」
- 文档 `docs/IMAGE-RECORD.md` 诊断一节改成七态判定表，排障表补「顶层键不对」「已按原文回捞」两行

## [0.5.1] - 2026-11-09

- 修复 记录再次读不到新数据：模块侧推送**一次失败就永久停在旧快照**（原先只有批次结束 / 兜底 / 三个令牌变化四处触发，失败不重试）。现在 `RecordExporter.push` 返回成功与否，微信进程**启动即补推一次**，失败按 `min(60s, 5s × (1+失败次数))` 退避重试，每次记台账也置脏——用户不用点刷新、也不用再发一张图
- 修复 三路推送（批末 / 令牌 / 重试）可能并发分片 insert，把两份快照的片拼成烂 JSON —— `pushRecords` 加锁串行
- 新增 记录页概览下的**诊断行**：直接说清「回传 N 字 · M 个文件名 / K 条记录」/「微信进程还没回传过记录」/「回传内容解析失败：<异常>」/「回传的是旧版文档」；解析异常不再被静默吞成空表（`RecordStore.Book` 增加 `chars` / `error` / `hasEvents`）
- 文档 `docs/IMAGE-RECORD.md` 补「推送是自愈的」与诊断行四态，排障表新增三行

## [0.5.0] - 2026-11-09

- 新增 发送记录按时间段分组：同一批发出的图折成一张卡，**组头就是那个时间段的时间戳**，点一下展开/收起那一堆图；组头时间按同日/跨日两种写法拼（`11-09 14:51–14:51:45` / `11-09 14:51 – 11-09 16:02`），旧版来源只体现为摘要后缀「N 张 · 旧版」
- 新增 记录行原地编辑（点行 → 锚定小菜单）：**改文件名**、**改「第几次」**（1..999 校验，预填当前次数）、**删除这条**（二次确认，只删记录、不动微信里已经发出去的图）；动作写进模块侧动作串（`d|seq` / `l|seq|名字` / `n|seq|次数`），跨进程回放，随时可改可删
- 新增 记录页搜索与筛选：一个框覆盖文件名 / 「第几次」/ 时间片段（`14:51`、`11-09 14:51`），纯数字只按文件名与次数理解；下面一行时间范围四档（全部 / 今天 / 近 7 天 / 近 30 天）；**筛选态全部命中组自动展开**，概览改报「筛出 N 条 · 按时间段全展开」
- 修复 筛选态只展开最新一组「搜不到记录」：命中但非最新的组只剩组头、行全折着（组头写着 3 张却一行看不见）—— 筛选态改为全展开，并记住用户手动收起的组
- 修复 旧版记录（微信进程里跑旧模块、回传文档没有 `events`）整段历史挤成一组，看着像「根本没有分组」——迁移条目批次是占位 `m`，改为按 `at / 600000` 折成 10 分钟一格兜底
- 修复 记录页「正在读取记录…」死等 18 秒像卡住 —— 轮询上限 45 → 15 次（6 秒）自动收
- 调整 弹层按 `docs/UI.md` §4 的选型表收敛：锚定小菜单用 `ChoiceDialogSpec`（必须给 `anchor`）、二次确认用 `ConfirmDialogSpec`（`anchor` 恒空、居中）、贴底输入用 `TextInputDialogSpec`；改名页的保存/复制/粘贴、名单页的刷新去掉「→」（都是点了就地生效，不换界面），名单页展开卡改成「˅」
- 优化 底栏拖动的每个拖动事件都新起一个协程做动画 —— 改为状态直接累加、松手再回弹，左右切页不再被协程调度拖慢

## [0.4.0] - 2026-11-06

- 调整 功能名与副标题按 `docs/NAMING.md` 收敛：功能卡片由「发送图片文件名」改为「**增加 文件名 开关**」（§2 判定为新增类 → §3 三段式），副标题改成只说位置「相册底栏原图右边」（规则四）；发送设置页六个开关 / 入口的复述型副标题全部删掉，只留「已选 N 个」状态与「清空」的范围说明；`strings.xml` 按引用集裁掉 14 条死文案
- 调整 `docs/NAMING.md` §5 对照表补齐二级页清单（开关 / 入口 / 破坏性操作三类各留什么副标题）

- 定位 由「发一图一文」扩为「微信 · 发图功能扩展模块」：门面仍是「logo + 标题 + 一行粗体定位 + 标语 + 徽章」五元素（标语位保持口号，不塞功能清单），免责声明与关于页统一按「接管相册批量发送、按选图顺序逐张发」表述，删掉早已回滚的「引用条」说法
- 补齐 开源鸣谢与第三方组件声明：README 鸣谢表与随 APK 分发的 NOTICE 都补齐到 Miuix / AndroidLiquidGlass(backdrop) / Jetpack Compose·AndroidX / Kotlin / Material Icons / HyperIsland（含 MIT 全文与派生说明），与姊妹项目 GSAuxiliary 同口径
- 修正 README 的两处过期描述：minSdk 26 → 27（安卓 8.1+）、自测日志关键字 `selection via key=` → `takeover: intercepted`

- 新增 发送进度提示：发图批次期间用系统 Toast 显示「正在发送 3/12」（当前/总数），复用同一个 Toast 实例原地更新文本，不会排一长串；只在主进程跑（`:push`/`:tools` 子进程各弹一个会把 Toast 队列排死，进度永远停在 1/N）
- 新增 发送期间屏幕常亮：给前台 Activity 加 `FLAG_KEEP_SCREEN_ON`，整批发完自动解除，不用 WakeLock、不需要宿主权限
- 新增 发送提示两个开关（`img_label_progress_toast` / `img_label_keep_screen_on`，默认开）进「发送设置」二级页与配置快照
- 修复 一批里有两张等不到发送确认后，`sentMisses` 永不清零 → 之后每一批都不再等事件、图片一股脑重放，上传全压在微信发送队列里（表现：图越多越慢、发完手动发文字还在转圈）—— 每批开始归零
- 修复 发送成功事件的计数基线取在重放之后，事件在 `on5.f#a` 同步段落地时一律白等满 12 秒 —— 快照改为重放前取，轮询 60ms → 20ms
- 修复 白名单外的会话发图也会白涨 `RepeatCounter` 的 +N 计数（算完又被兜底队列丢弃）—— `armFromParams` 先过白名单再算名单
- 优化 `UiSender` 输入框 / 发送键按 Activity 实例缓存：命中不再走 3~4 遍全树递归（主线程 O(视图数)，聊天越长越卡）
- 优化 点击时机自适应：内容落进输入框就点（实测 120 ms → 9~13 ms），点完等输入框被清空就取下一条（150 ms → ~0），实测一组图文从 ~2.7 s 降到 ~1.17 s
- 优化 批次收尾：本批有未确认的图先 `drainInFlight` 等上传排空再撒手，避免用户紧接着发的文字排在图片上传后面转圈
- 修复 `disclaimer_accepted` 仍在 `ALL_KEYS` 里（PITFALLS 第 15 条说已移除，实际漏了一处）→ 移出，备份/重置不再碰同意态
- 恢复 自测通道 `debug.wxpiclabel.text`（精简轮误删，排错手册第 7 节一直写着）并新增 `debug.wxpiclabel.hud`
- 修复 模块 App 改的配置微信进程永远读不到：目标进程侧 remote preferences 是附着那一刻的快照，`cfgPrefs()` 改为每 3 s 重附着 —— 此前「刷新名单」令牌写进去微信进程根本看不见（只有重启微信才会被发现），所有配置改动都要重启微信才生效
- 新增 好友选择页进页自动刷新名单（不再依赖手动点）；新增独立「刷新名单」行（带「正在刷新名单…」反馈与「名单更新于 11-06 13:21」时间戳）
- 新增 重命名规则（发送设置 → 重命名规则）：一行一条 `原名 -> 新名`（也接受 `=>` / `=` / 制表符，`#` 注释），按文件名精确匹配后替换发出去的文字，计数键跟着新名字走；支持从文件导入、导出到文件、复制到剪贴板、从剪贴板粘贴（整表一个字符串，一行一条就是文件全文）
- 新增 发送记录（发送设置 → 发送记录）：列出每个名字发过几次、最后一次发送时间，可清空；计数表在微信进程的 prefs 里（跨 uid 读不到），由新增的 `/records` 回传通道经 FriendBridgeProvider 分片推送，进页自动拉一次、每批发完再推一份
- 修复 三级页可预测手势返回动画错乱：原来三级页（好友选择）直接顶掉二级页内容，手势把整层二级页往右推、露出的是首页，提交后又把二级页推回来 —— 改为三级页单独一层、两条独立进度，手势只推动最上面那一层（与 GSAuxiliary 同一套做法）
- 修复 「已选 X 个」点击无任何反应：原来这一行被当成刷新入口，现在点击展开**已选名单**（显示勾了谁，再点一行即取消勾选），刷新职责拆给独立的「刷新名单」行

## [0.3.0] - 2026-11-06

- 新增 相册「文件名」开关：微信相册选图页底部「原图」右边多一个同款开关（原图左移、整体居中、间距 12dp），勾着才补文件名、不勾就退回微信原生发送；状态存在微信进程自己的偏好文件里，退出相册 / 重启微信都不复位，只有手动点击才变（`docs/ALBUM-FILENAME-BUTTON.md`）
- 新增 相册开关的显隐跟随模块配置：功能总开关关闭时完全不注入；「仅选中的会话生效」开着时，名单外的会话不注入
- 新增 排障开关 `debug.wxpiclabel.albumtoggle=0`（不注入）与 `debug.wxpiclabel.uidump=1`（打视图树）
- 修复 相册开关第一版与原图完全重叠：原图行是 `CENTER_IN_PARENT`，照抄 LayoutParams 会叠在同一个位置 —— 改为自绘圆点行 + 相对原图行定位
- 修复 勾一下「原图」按钮就往上跳 34px：底栏被「发送后合并展示」行从 72px 撑到 140px，居中子视图会整体上移 —— 改为上下都对齐原图行、只做整对水平平移
- 调整 未勾「文件名」时兜底队列连文字都不算（不再白涨 `RepeatCounter` 的 +N 次数）
- 优化 实机左右切页卡顿：release 开 R8（`isMinifyEnabled` + `isShrinkResources` + `localeFilters = [zh, en]`），新增 `app/proguard-rules.pro` 保住模块入口 / Application / Activity / Provider / libxposed 服务通道 / `ConfigKeys`；`build.cmd release` 出正式包（1.2 MB、单 dex，此前只有 debug 12.2 MB）。同一份 UI 代码在 debug 包上掉帧、release 上顺 —— 两包在模拟器帧数据一致，差异是 debuggable 带来的 CPU 开销
- 优化 `ui/Routing.kt` 二级页滑动：进度从组合期移到 `graphicsLayer` 的 lambda，300 ms 滑动期间不再每帧重组整页（MainScreen → HomeScaffold → 当前板块整棵树），组合期只留一个 `derivedStateOf` 门槛布尔
- 修复 功能开关出厂默认是「开」：`DEFAULT_IMG_LABEL` 改 `false` —— 装完模块、什么都不改，微信行为与原生完全一致；子参数 `img_label_repeat_count` 保持默认开（只在总开关打开后才有意义）。口径与 GSAuxiliary 2.11.2 起一致，理由见 `docs/CONFIG-MEMORY.md` §1
- 新增 首次连接补齐出厂默认键：`ModulePreferences.ensureRemoteDefaults()` 在框架连上时（`migrateLocalToRemote` 之后）把 `ConfigKeys.DEFAULTS` 里远端没有的键补写一份，只补不覆盖、幂等；备份与调试导出不再是「只有用户动过的那几个键」的残缺表
- 修复 `disclaimer_accepted` 被放进 `ALL_KEYS` / `DEFAULTS`：备份文件会把「已同意」带到另一台机器（换机即绕过免责声明），「重置模块」还会清掉同意态 → 移出两个表，只走本地文件（`getLocalBoolean`）
- 调整 功能判定的失败方向随之变为 fail-closed：`cfgBool()` 拿不到 remote preferences（框架未连接 / 读取异常）时回落 `DEFAULT_IMG_LABEL`，默认值翻成 `false` 之后**模块没连上 LSPosed 就不接管**。此前是 fail-open（照样接管），属隐式行为变更，排错手册第 1 节已把「开关是打开的吗」列为第一条
- 新增 `docs/CONFIG-MEMORY.md`：配置记忆正本（出厂默认 / 首次补齐 / 重置与备份边界 / 三层职责 / fail-closed 推论）
- 重构 清除 GSAuxiliary 残留、目录按五层重整：删掉 98 个证券业务源文件（约 2.65 万行：feature/aistare、dock、filter、home、ipoclean、market、navbar、stgfilter、stgsnap、stockbar、strategyquote、strategyselect、uiclean、watchlist、zxcopy 与 core/zxcopy、QuickConfig、QuoteModels 等）；路由砍到「首页 + 免责声明 + 开源声明 + 发送设置」两层；strings.xml 各语言 305 → 113 条；ids.xml 17 个证券视图 tag 清零；入口类留在包根，业务下沉 feature/imglabel/（UiSender、RepeatCounter），反射工具归 util/
- 调整 build.cmd 不再写死邻仓 SDK 路径：环境变量 → 仓内 .work/android-sdk → local.properties 依次解析，且脚本改为纯 ASCII（cmd.exe 按 OEM 代码页读 .cmd）
- 新增 「发送设置」（功能页「发送图片文件名」下的二级页）：**同名**图片重复发送时在文字后追加 ` +2`、` +3`…… —— 认名字不认内容，第二天重新截的同名图照样接着数；计数落在微信进程自己的 SharedPreferences（remote preferences 目标进程侧只读、模块 App 跨 uid 不可写），设置页给「清空发送记录」，靠毫秒令牌单向通知微信进程清空
- 调整 「发送图片文件名」总开关**真正生效**：关掉后模块完全不接管，退回微信原生批量发送（此前这个开关只改界面、不影响行为）
- 修复 微信 8.0.80 发送入口失效：删除按类名反射的 `WeChatSender`（8.0.80 已无 `modelmulti` 包），改为视图层发送器 `UiSender`（EditText + 「发送」按钮，纯框架 API）
- 修复 连发多条只出去最后一条：`UiSender` 内部串行队列，点击前校验输入框内容
- 修复 选图结果取不到路径：`key_send_raw_image_path` 在 8.0.80 不存在，改用 `key_select_image_list` 等真实 key，并兼容 String / Uri / String[] 三种形态
- 修复 选图返回 content:// Uri 时把媒体库 ID 当文件名发出去（发 `27` 而不是 `mmexport1793877171364`）：改走 ContentResolver 解析 `_data`/`_display_name`
- 调整 补发时机：由「固定 3 秒后连发 N 条」改为「盯会话条数，每多一条消息补一条文件名」，多图时可做到图后紧跟名字（一次性插入时退化为批量）
- 新增 自测通道：`debug.wxpiclabel.text` 发文字、`debug.wxpiclabel.album` 合成一次选图返回、`debug.wxpiclabel.uri` 合成 Uri 型选图返回、`debug.wxpiclabel.bgsend` 强制走后台聊天页发一条
- 新增 严格交替：图片入库钩子里同步发对应文件名（`sendLabelBlocking`），形成 图1 → 文件名1 → 图2 → 文件名2；连续超时两次自动退化。**真机两次复测证明相册窗口内拿不到聊天输入框，改为默认关闭（`debug.wxpiclabel.strict=1` 才开）**
- 修复 相册卡「正在发送中」/文字全丢：入库钩子默认只记 `defer label#k`，不阻塞发图线程；回到聊天后由轮询 + onResume 两路触发 `flushLabels` 补发
- 新增 间隔现场可调：`debug.wxpiclabel.settle`（首条延迟）/ `debug.wxpiclabel.gap`（步进），默认 1500 / 1500 ms
- 新增 探针 `debug.wxpiclabel.map`（f9 setter→getter 映射）、`debug.wxpiclabel.recipe`（真实文本消息构造序列）
- 新增 接管发送（相册只当选图器）：拦 `on5.f#a` 不放行，调它的回调让相册收工，再逐张重放整条入口并插文件名，实现 图1→文件名1→图2→文件名2
- 修复 接管后图片不上传：只重放 `db0.u#Vj` 时上传编排不执行，改为整条入口逐张重放
- 修复 接管线程操作 View 抛 `Animators may only be run on Looper threads`：`UiSender.send` 非主线程一律 post 到主线程
- 调整 功能页只留本模块功能：`FEATURE_CATALOG` 19 条证券功能 → 1 条「发送图片文件名」，新增 `ConfigKeys.IMG_LABEL`（并登记进 `FEATURE_KEYS`/`SNAPSHOT_KEYS`）与中英文案，实机功能页只剩这一条
- 重构 门面/结构与 GSAuxiliary 对齐：源码改为 app/core/feature/ui/util 分层，构建改 Kotlin+Compose+Miuix，资源与 Manifest 整份照搬（SettingsActivity + 桌面 alias + DebugConfigProvider），主题 Theme.WxPic；APK 11.8 MB，设置页实机可打开
- 重构 代码精简：删除旧 `Batch`/`QuoteContent`、`g9` 入库钩子与闸门、`xa0.b0#Oj`/`db3.g5`/`db0.u#e` 探针、`b3.a` 与自建 f9 通道、各类探针与自测属性，只保留「`on5.f#a` 接管 + `xm5.y#Fj` 节拍 + `UiSender`」；每一环失败都退回微信原生发送并把文件名交给兜底队列（3900+ 行 → 1527 行）
- 新增 文字引用图片（实验，默认关 `debug.wxpiclabel.quote=1` 才开）：借 `ChatFooter#R(f9,ga5.i)` 挂引用状态，实测引用条能显示但渲染成「引用内容不存在」（svrid 未回填），已回退为普通文字
- 新增 发送节奏可调：`intogap` / `gap` / `preclick` / `postclick` / `confirmgap`，默认全 0（事件驱动 + 点击回调驱动，靠 `sameRetry` 兜住 setText 未生效）
- 新增 按「单张发送成功」事件驱动打文件名：挂 `xm5.y#Fj(f9)`（`album_media_send_succ`），转圈消失才插文字，替代固定延时猜测；等不到该事件连续 2 次自动退回固定延时
- 调整 不显示发送进度提示（`UiSender.showProgress` 保留但接管流程不再调用）
- 修复 Vj/e 钩子挂在壳 loader 上不生效：改用 `application.getClassLoader()`（Tinker `DelegateLastClassLoader`）重装，实测命中
- 调整 批次武装提前到 `db0.u#Vj`（发送准备入口）读 `qa0.k` 的选图列表，不再依赖晚到的选图结果回调
- 新增 `UiSender` 后台聊天页发送：相册/预览页置顶、聊天页在下面时照样能 setText + 点「发送」
- 修正 发送链路认知：`xa0.b0#Oj(f9,String)` 是 HD 缩略图刷新（不是发图），真发送入口是 `s61/b0` / `q61.j1#k`；证据 `.work/evidence/agent-static.md`、`agent-dex-scan.md`（已清理）

- 定位 微信 8.0.80 消息落库走 WCDB native，Java 层 SQLite 三路 Hook 只抓到 WorkManager 表，改为发送前插引用的设计（见 docs/PITFALLS.md 第 5 条）
- 修复 微信 8.x 下 MsgInfoStorage 类名被混淆导致落库 Hook 全落空：新增按特征（参数类型 MsgInfo + 方法名 insert/insertInner/b）扫描 com.tencent.mm.storage.* 的兜底路径
- 调整 仓库门面 —— README 改为系列仓七段式（居中标题 + 徽章 + 这是什么 / 环境要求 / 安装 / 反馈 / 免责声明 / 开源鸣谢 / 许可证），去掉引言块
- 新增 CONTRIBUTING / SECURITY / LICENSE / NOTICE / .github（Issue 模板 + CI）与 `assets/` logo
- 新增 docs/DISCLAIMER、docs/TROUBLESHOOTING、docs/VERSIONING、docs/PITFALLS，docs 索引按四类重组
- 新增 tools/README.md（脚本总表）

## 0.1.0 — 2026-11-05

- 首个可用版本：微信发图时按选图顺序在每张图后发一条文字消息（图片文件名）；0.1.0 的引用条 / 跳回原图为当时设计，现已改为纯文字（见 [未发布] 修复条目）。
- 四个 Hook 点（0.1.0 初版，后续补偿挂三路 + 自测通道）：选图结果、图片压缩（绑定原图路径 → imgPath）、消息落库认领、svrId 回填。
- 现代 Xposed API 102（`io.github.libxposed:api`，compileOnly），静态作用域 `com.tencent.mm`。
- 无 UI；Hook 点类名随微信版本漂移时只降级不崩溃。
