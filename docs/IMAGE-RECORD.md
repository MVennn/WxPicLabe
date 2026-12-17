# 发送记录：台账、回传与可编辑记录页

> **一句话**：发送记录的数据正本（逐次台账 + 聚合计数）、跨进程回传协议、改名/改次数/删除的语义与记录页的搜索、时间筛选、按批次分组的界面口径。

记录页面上看到的一切，来源只有一个：**微信进程** `wxpiclabel_repeat.xml` 里的台账。
模块 App 既写不进去，也不能直接读，所以它只做两件事——发令牌请求，和在本机缓存一份快照 + 一层编辑覆盖。

## 数据模型（微信进程侧）

文件：`getSharedPreferences("wxpiclabel_repeat", MODE_PRIVATE)`，类：`feature/imglabel/RepeatCounter.java`。

| 键 | 值 | 用途 |
| --- | --- | --- |
| `n:<名字>` | `次数|毫秒时间戳` | 聚合表。**只**用于 `+N` 文案，跟记录页的行数无关 |
| `e:<seq>` | `时间|次数|批次|名字` | 逐次台账，一行 = 一次真实发出的文件名 |
| `__seq` | 递增计数器 | 台账行号，永不复用（编辑/删除都靠它定位） |
| `__edits` | 毫秒时间戳 | 已应用到的编辑令牌，用来判断动作串是否重放过 |
| `__migrated` | `1` | 旧版本只有聚合表、没有台账，迁移只做一次 |
| `__reset` | 毫秒时间戳 | 已应用到的「清空记录」令牌 |

- `MAX_ENTRIES = 300`：聚合表上限，超了按最后时间淘汰最旧的名字。
- `MAX_EVENTS = 600`：台账上限，超了按时间淘汰最旧的行；记录页最多也就展示这么多。
- 名字在台账里存**原名**（`RepeatCounter.baseLabel` 会剥掉发送时的 ` +2` 后缀，但只在
  「后缀全是数字、且原名确实存在聚合表里、且整串不在表里」时才剥，用户真有张图叫 `日报 +2` 不会被误剥）。
- 所有键都用**防御式读取**（`RepeatCounter` 里的 `strOf/longOf/boolOf` 走 `getAll()` 判实际类型）：
  手工注入或旧版本留下的错类型（例如把 `__migrated` 写成字符串）不会再抛 ClassCastException
  被 `catch (Throwable)` 吞掉、进而把整份台账静默清空。
- 旧数据迁移：`ensureMigrated` 把 `n:` 表按 `1..count` 合成事件，**写进真台账**（`seq` 是真号），
  批次写成 `m`（`RepeatCounter.BATCH_MIGRATED`）。所以迁移出来的行**可编辑**，只是时间只有
  聚合表里的「最后一次发送」——同名的多条事件时间相同，界面按 10 分钟窗口分组而不是按批次。

## 回传协议（微信进程 → 模块 App）

两条通道要分清，混用会解析失败：

| 通道 | 内容 | 分片单位 | 外壳 |
| --- | --- | --- | --- |
| `/friends` | 好友名单 | 200 条一片 | Provider 加 `{"fetchedAt":..,"friends":[..]}` |
| `/records` | 整份记录文档 | **3000 个字符**一片 | 无外壳，原样拼接 |

- 文档结构（`RecordExporter.buildDoc`，字段名故意短，键名长度直接变成切片数）：

  ```json
  {"at":1700000000000,"v":2,"edited":"1700000000000",
   "records":[{"label":"日报","count":3,"last":1700000000000}],
   "events":[{"s":12,"t":1700000000000,"l":"日报","n":3,"b":"b1700000000000-1"}]}
  ```

- 切片用 UTF-16 code unit 计，切点落在**代理对中间**时回退一个字，不会把 emoji 缝成半个。
- Provider（`app/FriendBridgeProvider.kt`）的 `insert` 只在 `isFriends` 时套外壳；
  records 分支 `sb.toString()` 直接落 `records_json`，`records_at` 记写入时刻。
- **推送是自愈的**（`WxPicLabelModule#pushRecords`）。旧逻辑只有「批次结束 / 兜底 / 三个令牌变化」
  四处触发，一次失败就永久停在旧快照上——模块 App 的 provider 被系统冻过一次，记录页就再也读不到新数据。
  现在的做法：
  - `RecordExporter.push` 返回 `boolean`，任一分片 insert 抛异常就返回 false；
  - `recordsDirty` **初值 true**：微信进程一起来（`startFallbackPoller`）就先补推一次，不需要用户点刷新、也不需要再发图；
  - 推失败置脏并退避重试：`recordsRetryAt = now + min(60s, 5s × (1 + 失败次数))`，
    轮询（700 ms 一次）里 `retryRecordsPush()` 到点再推，成功后清脏、失败计数归零；
  - 每次 `noteSent` 也置脏，批末那次推失败还有轮询兜着。
  - `pushRecords` 是 `synchronized` 的：回传是**分片** insert，批末推送、令牌推送、重试三路并发会把两个快照的片
    拼成一份烂 JSON，必须串行。
- 模块 App 侧 `RecordStore.read` 解析成 `Book(at, edited, rows, events)`；
  `events` 缺失（**微信进程里跑的还是旧模块**）时用 `synth(rows)` 按聚合表合成占位事件
  （`seq = 0`、`batch = "m"`）。这类行是唯一的「只读」来源：没有 `seq` 就没有动作能定位到它。
  页面照样能看，点它会弹一张说明卡（不是静默无反应），并且**重启一次微信**让新模块进进程后，
  `ensureMigrated` 会把同一份历史升级成带 `seq` 的可编辑条目。

## 编辑语义（模块 App → 微信进程）

编辑动作不直接跨进程写数据，而是**追加一串动作、换令牌**，由微信进程轮询重放：

1. 记录页点「改文件名 / 改第几次 / 删除这条」→ `RecordEdits.commit(ctx, op)`。
2. `RecordEdits` 先把**同一个 seq 的旧动作剔掉**再追加——`StringSet` 无序，不剔的话改名 A、改名 B 谁生效看哈希。
3. 写本机副本 `wxpiclabel_record_edits.xml`，同时 `ModulePreferences.edit` 写
   `img_label_record_edits`（动作集合）与 `img_label_record_edits_token`（毫秒时间戳）。
4. 微信进程 `checkRecordEdits()`（`startFallbackPoller` 里 700 ms 一次）比对令牌 →
   `RepeatCounter.applyEdits(ops)` → `markEditsApplied(令牌)` → `pushRecords("edits")` 回推新快照。

动作串语法（`|` 分隔，`RepeatCounter.applyEdits` 与 `RecordEdits.apply` 口径必须一致）：

| 动作 | 含义 |
| --- | --- |
| `d|<seq>` | 删除该次记录 |
| `l|<seq>|<新名字>` | 改这条事件的文件名（只改台账，不动聚合表的键） |
| `n|<seq>|<次数>` | 把这条事件改成「第 N 次」 |

- **幂等**：动作自带 seq，重放多少遍结果一样；`__edits` 只是省一次的快捷判断。
- **反推聚合表**：`applyEdits` 改完对受影响的每个名字跑 `rebuildCounters`——
  取台账里该名字剩余事件的最大 `n`，为 0 就删掉 `n:<名字>`。所以删掉最近一次，下次发同名图就是第 N 次；
  全删干净就是第 1 次。
- **动作串上限 200 条**：`RecordEdits.trim(ctx, liveSeqs)` 在每次刷新拿到新快照后调用，
  丢掉「seq 已经不在台账里」的旧动作（那说明微信进程早就重放并淘汰了）。
- 改名只影响记录页展示与后续 `+N` 判断的输入，不会给微信里的那张图改名。

## 记录页结构（`ui/ImgLabelRecordScreen.kt`）

四级信息，从粗到细：

1. **概览卡**：`共 N 条记录` + `记录更新于 MM-dd HH:mm:ss`，点一下写 `img_label_record_dump` 令牌刷新；
   刷新中显示「正在读取记录…」，`LaunchedEffect` 每 400 ms 轮询一次、最多 15 次（6 秒），读到 `at` 变了就停。
   微信进程不回传时 6 秒就收回提示 —— 旧逻辑死等 18 秒，界面上像卡住。
   概览的副标题优先级：**筛选态先报命中数**（`筛出 N 条 · 按时间段全展开`）> 刷新中 > 空/更新时间。
   **诊断行已在 2026-11 从界面移除**（`record_diag_*` 七条文案一并删掉）：它是排障期临时加的，
   正常状态下总是在说「回传了 N 字、M 个文件名」，对用户没有信息量；读不到时下面的空态文案已经说明问题。
   同样的判定改由 logcat 承担，排障时看 `RecordStore.Book` 的 `chars` / `error` / `hasEvents` /
   `rawRows` / `rawEvents` / `topKeys` / `path` 这几个字段（三层兜底的证据都在里面）。
   概览卡在刷新中的那 6 秒仍然显示「正在读取记录…」，只有一次快照都还没有时才会出现。
2. **筛选节**：一个**裸放的** `AppSearchField`（[UI.md](UI.md) 第 9 章 9.2，不进卡 —— 卡底色 + 框底色会框套框）
   覆盖四种查法（都忽略大小写）：
   - 文件名 `contains`（`IMG_0204` / `周报`）；
   - `第几次` 精确相等（输入 `3` 命中「第 3 次」那些行）；
   - 时间片段 `contains`（`14:51`、`11-09`、`11-09 14:51`）；
   - **纯数字只按文件名与次数理解**，不再去撞时间串 —— 否则搜 `3` 会被 `15:31` 这种时分数一起命中，
     十行全中，看着像筛选失灵。
   搜索框下面是独立的**时间范围卡**（全部 / 今天 / 近 7 天 / 近 30 天，`ChoiceDialogSpec` 四档，零点按本机时区算）——
   搜索与条件不同框，分区标题是「筛选」。
   搜不到时按「本来就没有」和「搜索筛掉了」分两句话说（`record_empty_body` / `record_empty_search`），
   共用一句用户就分不清是数据没了还是关键词打错了。
3. **只读提示卡**（仅当存在 `seq = 0` 的行时出现）：`N 条是旧版记录，只能查看` +
   副标题「重启一次微信即可自动升级为可编辑」，点开是说明弹层（单按钮「知道了」）。
4. **按时间段**：同一批发送折叠成一张卡，组头就是**那个时间段的时间戳**，点一下展开/收起那一堆图。
   - 分组键：真实批次 `ev.batch`；**没有批次时**（`batch` 为空，或等于迁移占位 `m`）按
     `at / 600000` 折成 10 分钟一格。迁移条目必须走这条兜底：它们批次全是 `m`，
     按批次分组会把整段历史挤成一组，用户看到的就是「根本没有分组」。
   - 组头时间文本：单条 `MM-dd HH:mm:ss`；同日多条 `MM-dd HH:mm–HH:mm:ss`；
     跨日 `MM-dd HH:mm – MM-dd HH:mm`。**组头永远是时间戳**（那就是「调出那一堆图」的入口），
     旧版来源只体现为摘要后缀 `N 张 · 旧版`。
   - 组内按时间正序，行摘要 `第 N 次 · HH:mm:ss`；只读行显示 `第 N 次 · HH:mm:ss · 只读`。
   - **长按组头 = 弹出操作菜单**：锚定组头的 `ChoiceDialogSpec` 提供「复制」与「删除整段」。
     - 「复制」：`RecordCopy.text` 把该组所有重命名（含只读旧版行）按原顺序写入系统剪贴板，一行一条。
       仅当重复追加次数开关开启、该条记录 `n >= 2`、且它的发送时刻 `at` 落在当前时段设置内时，
       行尾才追加 ` +N`；否则只复制基础重命名。复制后 Toast 报告条数。
     - 「删除整段」：`ConfirmDialogSpec` 二次确认 → 对该组所有可编辑行一次提交 `d|seq`
       （`RecordEdits.commitAll`：一次写盘、一次换令牌；微信侧一次 `applyEdits` 后统一 `rebuildCounters`）→
       Toast + 请求刷新。组里只有旧版聚合行时弹说明卡（`cancelText = ""`）。长批次发歪一次就是一百多条，
       逐条点「删除这条」不现实。
   - 非筛选态默认只展开**最新一组**（`expanded == null` 的含义），手动展开/收起后按用户的选择走。
   - **筛选态（`needle` 非空或时间范围不是「全部」）全部命中组自动展开**（`filterClosed` 记录用户手动收起的组，
     换关键词即清空）。这是硬要求：只展开最新一组会把命中但非最新的组折起来，组头写着「3 张」却一行都看不见 ——
     用户看到的就是「搜不到记录」。
5. **操作卡**：
   - 「从剪贴板导入」：把复制出的重命名一行一条放入剪贴板，点操作卡后读取 `primaryClip`，由
     `RecordImport.parseText` 解析（空行忽略、CRLF 归一；只认行尾规范的 ` +N`：N≥2、无前导零、int 可解析，
     N 存为该记录的追加次数 `n`，其它内容原样作为重命名、`n=0`）。空文本或超过 600 条直接 Toast 拒绝；
     确认后用唯一批次 id 与导入时刻生成一条 `i|批次ID|导入时间|payload`，经 `RecordEdits.commitAll` 落盘并请求刷新。
     导入追加到现有记录末尾、不覆盖旧记录；同一批的事件取同一导入时刻并归为一组。之后复制仍按
     「重复追加次数开关 + 当前时段是否包含该记录时刻」判定是否追加 ` +N`；导入动作重放时由微信侧按批次幂等，
     不会重复追加同一批。
     在微信端回传快照前，页面会把本页已提交、但 `edited` 尚未确认的批次按导入时间临时合成只读行，
     计入「共 N 条」并按时间分组显示；回传的 `batch = i批次ID` 命中后由快照替换，同一批不会重复，
     已确认的旧 token 也不再生成预览。同步期间长按的「删除整段」只提示稍后再删，复制仍按同一规则可用。
   - 「清空发送记录」：`ConfirmDialogSpec` 二次确认 → 写 `img_label_repeat_reset` 令牌、
     清空动作串、再写一次 `img_label_record_edits_token`，然后请求刷新。

行点击 → `ChoiceDialogSpec`（改文件名 / 改「第几次」/ 删除这条）→ `TextInputDialogSpec`
（`numeric = true`、`maxChars = 3`、`validate` 限 1..999；校验不过不关弹窗、错误提示显示在输入框下方）。
只读行点击 → `ConfirmDialogSpec` 说明卡（`cancelText = ""` 时只画一颗按钮）。两种都是原地弹窗，
所以两种行都画朝下箭头（`docs/UI.md` §4）。

### 列表实现（2026-11 换成 `LazyColumn`）

整页是一个 `LazyColumn` + 扁平行：组头、组内的一行、组与组之间的 12dp 各算一个 item（`RecordRow` 三个子类型），
600 条台账进页面只组合可见的十几行，展开一组的开销与总条数无关。

- **item key = 组键 + 组内下标 + `seq`**（`buildRecordRows` 里现算）。不能只用 `seq`：迁移条目的 `seq` 恒为 0，
  同组两条就会撞 key，`LazyColumn` 撞 key 直接抛异常白屏（`docs/PITFALLS.md` §33）。
- 组卡横跨多个 item，背景与圆角由 `GroupCardSlice` 逐段自绘：首段圆上两角、末段圆下两角，
  中段只铺底色（圆角为 0 时 squircle 着色器本来就返回纯色，省一层离屏合成）。
- `openKeys` / 扁平行表 / 时间下界都在 `remember` 里，滚动引起的重组不再重算这些。

## 排障

| 现象 | 先看什么 |
| --- | --- |
| 记录页一直「正在读取记录…」 | 界面不再有诊断行（2026-11 移除），看 logcat：`RecordStore` 读到 `at == 0` = 微信进程没推（令牌没到，见 `docs/PITFALLS.md` 第 20 条，或微信进程里没有模块）；`error != null` = provider 拼片出错 |
| 记录一直是旧的、点刷新也没变 | 模块 App 的 provider 冻过一次就会这样。新版本已自愈（进程起来先补推 + 失败退避重试），仍不更新看模块日志有没有 `reason=retry retry-pending` 连续刷 |
| `Book.chars > 0` 但列表空 | 文档到了但 `records`/`events` 都为空：微信进程侧台账是空的（`wxpiclabel_repeat.xml` 丢了），发一张图就会重建 |
| `Book.topKeys` 是 `fetchedAt,friends` 这类陌生键 | 拿到的是**另一种文档**（好友名单被写进了 `records_json`，或旧模块的字段名）。强制停止微信再打开，让它用当前模块重推一次；键名仍不对就是模块版本没跟上 |
| `Book.path == "salvage"`（详见下方一句） | 分片没拼全 / 文档被截断，解析器按原文正则救回能救的部分（此时 `events` 多半也缺，行是只读的）。同样是重启微信重推 |
| 记录页有行、点进去只弹「旧版记录只能查看」 | 微信进程里跑的还是旧模块（回传的文档没有 `events`）。装了新包要**重启一次微信**让模块进进程 |
| 记录页有条目但都显示「旧版」 | `__migrated` 已置位但台账被清空过；发一张新图就会产生带批次的新行 |
| 改了「第几次」没生效 | 模块日志看 `checkRecordEdits` 是否换了令牌；`img_label_record_edits_token` 没变说明 `ModulePreferences.edit` 没落盘 |
| 改名后行数没变但 `+N` 变了 | 正常：改名只动台账展示，`rebuildCounters` 会按剩余最大次数重算聚合表 |
| 真台账整份消失、只剩「旧记录」 | `wxpiclabel_repeat.xml` 里有键被写成别的类型（手工注入、旧版本残留）。`strOf/longOf/boolOf` 已按实际类型转换，正常不该再发生；先备份文件再看 `events()` 返回的条数 |
| 删了最近一次，下次发还是原次数 | 台账里该名字还有更大的 `n`（删的是中间那条）；要归零就连着删干净的或直接清空记录 |

日志关键字：`records: snapshot N row(s) / M event(s) reason=`、`records: pushed N row(s) / M event(s) in K chunk(s)`、
`records: edit applied`、`records: note failed for <名字>`（台账写失败，通常是 `MAX_EVENTS` 淘汰或 prefs 只读）。

## 已知限制

- 台账上限 600 条，超过按时间淘汰最早的；记录页不会无限长。
- 迁移来的旧行可编辑但**时间不精确**：只有聚合表记的「最后一次发送」，同名的多条事件时间相同。
- `seq = 0` 的合成行永远只读：台账里没有对应条目，删除只能走「清空发送记录」或重启微信让模块升级。
- 记录页的编辑发生在**发出去之后**，不会追溯修改微信聊天里已发出的文字。
