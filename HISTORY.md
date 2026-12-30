# PiDeck 手机客户端 · 项目全程演进史

> 从 2026-10-28 第一行提交到 2026-12-31（`d8515d2`），共 **535 个提交**、**46 个 tag**。
> 本文是「自初始至现在的全部变更、完善与优化」的总览；逐版细目在 [CHANGELOG.md](CHANGELOG.md)，
> 当前能力与构建方式在 [README.md](README.md) / [native/README.md](native/README.md)。
>
> 当前状态：**0.5.80**（`versionCode 580`）、Android 全原生 Kotlin + Compose，包名 `top.caoayu.pideck`，
> 适配桌面端 **0.16.0**，495 条 JVM 单测，release 开启 R8，APK 约 3.28MB。

---

## 一、总览：七个阶段

| 阶段 | 时间 | 版本 / 提交区间 | 主题 |
|---|---|---|---|
| 1. TypeScript 协议核心 + Capacitor 壳 | 2026-10-28 ~ 11-01 | `dbc8e45` ~ `204996d`（0.1.0 ~ 0.1.10） | 从零搭起手机端，验证 HTTP/SSE 协议、配对、问答卡、通知与多设备 |
| 2. Flutter add-to-app 视图迁移与回退 | 2026-11-01 ~ 11-03 | `c1bbfa3` ~ `238660c`（0.1.19 ~ 0.3.0） | 逐页迁到 Flutter 试错，最终删掉混合栈 |
| 3. Vendor 桌面端 Web + Capacitor 壳 | 2026-11-03 ~ 11-04 | `85e1464` ~ `110e953`（0.4.0 ~ 0.4.12） | 直接打包桌面端网页版，补原生能力与安全区 |
| 4. 全原生 Kotlin/Compose 重写 | 2026-11-04 | `ab6582a` ~ `2d938eb`（0.1.3-native ~ 0.1.24-native） | 评估后另起 `native/`，24 个开发版重建协议层与全部界面 |
| 5. 原生版正式发线与能力补齐 | 2026-11-04 ~ 11-30 | `8bebfb2` ~ `109cefa`（0.5.0 ~ 0.5.79） | 覆盖 0.5.0–0.5.79 全部功能、性能、视觉与宿主版本对账 |
| 6. 配对修复、长期保活与对话加速 | 2026-12-13 ~ 12-30 | `d4639a1` ~ `e32e990` | 修配对端口；pageSize=1 + 窗口合并；双模式常驻同步；运行态总览与通知粒度 |
| 7. 工程体检、R8、拆文件与无障碍 | 2026-12-30 ~ 12-31 | `bf5da22` ~ `d8515d2`（0.5.80） | Lint 清零 + CI、Android 8/9 导出、R8、明文策略、拆大文件、回归守卫、Gitee 同步 |

---

## 二、阶段 1：TypeScript 协议核心 + Capacitor 壳（0.1.0 ~ 0.1.10）

- `dbc8e45` 项目起点：TS 协议核心（`src/`）+ Capacitor Android 壳（`app/`），打通桌面端 HTTP/SSE 协议、配对与会话列表。
- 问答卡修复：无选项 / 多选失效 / 提交失败（`87a564b`）；同步兜底轮询补会话列表（`bc0aca1`）；静默断流看门狗与回前台强制重连（`c5a1859`）。
- 聊天体验：Markdown 渲染、语法高亮、任务清单与上下文用量（`a5ab5d5`）；窄屏双侧抽屉手势互斥（`983abab`）；运行态行右侧吞吐指标（`78f9a7f`）。
- 后台与通知：任务完成 / 提问通知 + 原生后台看护服务（`e00d71d`）、后台问答卡提醒（`b967e4e`），结束状态区分出错/中断/停止（`3fea9b7`）。
- 配对与安全：扫码与相册选图（`4ae0ca7`）、配对握手不发送 token、关闭 Android 备份（`0ce7d21`）、导出 HTML 不再把 token 放进 URL（`b541f2b`）。
- 多设备：一机连最多 5 台 PiDeck + 聚合视图（`f2947dd`）；设置页、新建会话选工作区、空态快捷提示词（`98f6d67`）。
- 工程化：发布签名配置与非商用许可证（`df700e0`）、GitHub Actions 出签名包（`4bc3b4c`）、CI/JDK/路径空格修复、启动动画与首次空态引导。

## 三、阶段 2：Flutter 混合栈试错（0.1.19 ~ 0.3.0）

- 接入 Flutter add-to-app（`c1bbfa3`），逐个迁移设置页、聊天页、侧栏、顶栏与附属面板（0.1.21 ~ 0.1.35）。
- 数据面下沉到 Dart：帧流、历史、待答请求、发送/停止、工作区数据、导出与回显对账（0.2.10 ~ 0.2.15）。
- Material 3 整套重做、主题跟随系统、右侧工作区抽屉、流式探针测 Dart 直连 SSE（0.2.1 ~ 0.2.9）。
- 实测后判定混合栈不划算，`9a645df` 删掉 Flutter，界面回到 WebView 一套（0.3.0）；期间同步修掉桌面网页版外壳的系统栏占位、返回手势与本地静态缓存。

## 四、阶段 3：Vendor 桌面端 Web + Capacitor 壳（0.4.0 ~ 0.4.12）

- `85e1464` 重建为「vendor 桌面端 Web 客户端 + Capacitor 壳」（破坏性升级 0.4.0）。
- 原生补齐：原生 SSE 分流（`2329183` / `029da98`）、通知权限、扫码取景、返回手势分层关闭、系统栏按实测嵌入量让位。
- 通知直达对应会话（`0356095`）、退回启动页仍能收通知（`dd4ddd4`）、多设备看护（`445354f`）、回合统计行（`0465774`）、移动端动效层（`a9acf43`）。
- `ab6582a` 写下《全原生 Android 重写评估》（`docs/native-android-evaluation.md`），决定彻底转向 Kotlin + Compose。

## 五、阶段 4：全原生 Kotlin/Compose 从零重写（0.1.3-native ~ 0.1.24-native）

2026-11-04 一天内完成 24 个开发版并定版 0.5.0：

- 工程骨架 + 协议层 + 配对 + 会话列表（`c2e849f`）；修浮点时间戳导致整份 `/api/state` 解不出来、网络请求切 IO 线程（`ae1dd6c`、`713c51a`）。
- 聊天页时间线、流式渲染、Composer 发送/停止（`fdd2ef5`）、发送与流式自动贴底（`a394b21`、`516c9d1`）。
- 订阅会话流显示别处发起的回复（`611698c`）、后台看护服务 + 跑完通知（`35bf543`）、扫码配对（`0449d90`）。
- 工作区抽屉（待办 / 改动 / 文件，`96ac743`）、设置页与可折叠（`66f57ee`）、会话列表按项目分组折叠（`ce2a956`）。
- 冷启动直进上次会话（`e85db85`）、流式贴底与状态栏跟随主题（`3e83517`）、折叠状态落盘与长按复制/重命名/只看项目（`00da88b`）。
- 启动动画 + 首页选工作区发起会话（`3919597`）、思考块去重、模型/思考档位选择（`637856f`）、工作区改右侧栏（`32e588f`）。
- 图片附件（相册多选 / 剪贴板，压缩后作 file parts，`40945ce`）、代码语法着色 + diff 整行渲染（`c744125`）、会话搜索与 Markdown 解析缓存（`5080e14`）、改动页行级 diff（`ec88b4d`）。
- `8bebfb2` 恢复发布签名、`4d6ae9b` 正式包换回 `top.caoayu.pideck` 与旧包就地覆盖升级。

## 六、阶段 5：原生版正式发线与功能补齐（0.5.0 ~ 0.5.79）

### 6.1 核心交互与界面（0.5.1 ~ 0.5.34）

- AI 提问卡（单选/多选/自定义/是否/批量信封）、过程组折叠、子任务面板（0.5.1）；文件树二级目录与 `@` 引用（0.5.2）；思考并入过程组（0.5.4）。
- 侧栏 300dp 与矩形按钮对齐桌面端（0.5.6）、工作区卡片边框与每组先露 5 条（0.5.7）、历史记录跳转并高亮提问（0.5.8 / 0.5.30）。
- 输入条收成单张卡片（0.5.10）、草稿按会话保留（0.5.11）、卡片按压反馈裁剪到圆角（0.5.13）。
- 导出会话 HTML、权限预设、上下文用量与压缩、`@` 递归索引、`/` 接宿主命令（0.5.15 ~ 0.5.16）、运行中呼吸点（0.5.17）、语义色状态灯（0.5.18）。
- 运行中发送三选：加入当前回合 / 排队下一轮 / 并行问询匿名会话（0.5.22）；新建会话可选 Agent 后端 Pi/DSH/ACP（0.5.25）、首页与抽屉后端标记（0.5.26 ~ 0.5.28）。
- 统计行：首字等待、流式 tok/s、匀速 tok/s、缓存命中率，口径逐次对齐桌面端并改用宿主 `runtime/state` 结算值（0.5.31 ~ 0.5.36）；上下文弹层缓存命中率（0.5.33）。
- 侧栏「活动 / 聊天 / 项目」三段与液态玻璃选择块（0.5.37 ~ 0.5.38）；技能/扩展开关、提示词库、快捷消息与本机模板（0.5.39）。

### 6.2 稳定性、兼容性与体验（0.5.35 ~ 0.5.79）

- 令牌库 `AEADBadTag` 自重建、授权失效显式提示与崩溃栈落盘（0.5.38）；归档旧 WebView/Flutter 产物并重写 CI（0.5.41）。
- 老问题集中修复（0.5.41）：会话行与相对时间、设备读取/状态/DI 统一；新增首页/聊天/会话列表 ViewModel 行为测试与 `FakePideckApi`（0.5.42 ~ 0.5.43）。
- 后台问答卡通知且不再误报「回复完成」（0.5.44）；过程组时序、组头实时命令、挂载预算与两个显示开关（0.5.45 ~ 0.5.46）；思考/工具展开浮窗与「翻译」（0.5.47 ~ 0.5.48）。
- 检查更新（GitHub Releases）+ 首页新版本横条（0.5.50）；工具结果图片缩略图（0.5.51）；工作区下拉内新建工作区（0.5.52）。
- 会话列表接 `/api/events` 推流，运行态与问答卡实时到达（0.5.53）；编辑并重发走 `pi fork`（0.5.54）；自建 `RunWatchService` 与看护轮询（0.5.55 ~ 0.5.61）。
- 工作区面板液态玻璃分段条、左右滑动换页与回跳修复（0.5.73 ~ 0.5.74）；过程组思考行默认露内容开头、运行中思考置底、流式中铺正文结束后收成头部（0.5.76 ~ 0.5.78）。
- 宿主适配基线逐档对账：0.10.0（0.5.36）、0.11.0（0.5.51）、0.13.2（0.5.75）、0.14.1（0.5.79），每次核对路由集合、字段、流帧与投影，并更新 `HostCompat` 与 `HostCompatTest`。

## 七、阶段 6：配对修复、保活与对话加速（2026-12）

### 7.1 配对 URL 端口修复（`d4639a1`）

- `PairingLink.parse` 改为 `parsedFromUri`：只有 URI 明确带端口时才带端口，`DEEP_LINK_DEFAULT_PORT=8765` 仅用于 `pideck://pair` 深链。
- 修复公网 `https://pideck.kun.pp.ua/?token=...` 被自动拼成 `:8765` 导致连不上的问题；实测公网 443 → 200，`:8765` 超时，公网可正常配对。

### 7.2 浏览器对比调研 → 最近窗口与快速加载（`e54131b`、`1eb74cd`）

- 实测宿主 `messages/page` 的 `pageSize` 按「用户轮次」截断：`pageSize=40` 拉 6746~7323 条 / 12~47MB / 32~43s；`pageSize=1` 约 1096~1250 条 / 1.5~10MB / 4.7~7.7s。
- 客户端改造：首屏与翻页 `pageSize=1`；新增 `HistoryWindow`（`mergeLatest` / `prependOlder` / `shouldSkip`，300 条软上限），移植网页版窗口合并/跳过替换，不再整页丢弃已翻出的历史；顶部按钮 + 滚到顶自动加载；滚动位置锚点（`withFrameNanos` + `animateScrollBy`）；`refreshCacheStat` 只统计已加载窗口并标「估算」。
- 审批 UI：长计划文本与提问卡抽成可滚动 `ModalBottomSheet`（`AskCardSheet`），底部固定「执行计划 / 退出计划」栏；`bottomBar` 加 360dp 上限与可滚保护。
- 削减重复重拉：合并 `ON_RESUME`/`ON_START` 双触发为 `DisposableEffect + LifecycleEventObserver`；去掉 send 600ms 二次拉与 SSE 收尾重复拉；fork/compact 显式重置窗口。

### 7.3 长期保活与后台双模式（`e54131b` ~ `e32e990`）

- 新增 `SyncPrefs`（DataStore `pideck_sync_prefs`：模式、常驻通知、上次同步/事件时间、SSE 状态、重连、降级原因、missedEvents）。
- 新增常驻 `LiveSyncService`（`foregroundServiceType="dataSync"`，`START_NOT_STICKY`）：
  - **省电模式 ECO（默认）**：12s 轮询 `/api/state`（带 ETag），空闲 90s 才退出；
  - **实时模式 LIVE**：每轮 `/api/state` 对账 + `/api/events` + 最多 3 条活跃/待回答会话 `/stream`，每轮 30s 窗口并发挂起多流；
  - 指数退避重连 1s→30s+抖动、`ConnectivityManager.NetworkCallback` 网络切换唤醒；
  - `onTimeout()`（Android 14+ dataSync 6h/24h 上限）记 `Degraded` 并降级回 ECO + 提示用户。
- 前后台状态机：`PiDeckApp` 接 `ProcessLifecycleOwner` → `LiveSyncWatcher`；后台 30s 后停 UI 侧 SSE/轮询，由服务接管；回前台先读 `StateCache` 秒渲染，仅 `missedEvents` 或落后时小窗口合并刷新。
- 轻量缓存只存状态摘要/时间/事件标记，不存消息正文。
- 设置页新增「后台实时同步」独立区块：模式切换、常驻通知开关、通知/电池设置跳转、上次同步/SSE/降级/电池优化/FGS 额度/最近事件/连接自测/复制诊断，说明 6h/24h 与进程被杀边界。
- 多轮审计修复：实时模式 `withTimeout` 被持续 SSE 帧阻塞、304 `NotModified` 误判设备失败、电池优化 `null` 误报、`SyncHealth.record` 截断重复事件、`Started` 通知判定顺序、LIVE 僵尸 runtime key 清理、`healthyRound` 判定与 ECO 空闲窗口，连续 4 轮全绿（471 tests）。

### 7.4 流式最终消息消失修复与运行态总览（`de84d8b` ~ `1710cac`）

- 修复发完消息最终回复消失：`shouldSkip` 加 `force` 与 `previousPageSize` 基准，流式判据改为 `live?.finished == false`，send/监听收尾一次性强制合并。
- 流式可视化：运行中状态条（阶段/用时/首字/工具数/呼吸灯）、骨架屏、回前台同步提示条。
- 运行态总览（P0）：`RuntimeInfo` 解析 `activity{phase,totalStartedAt,phaseStartedAt,phaseLabel}`、`BUSY_STATUSES` 对齐网页版；`SessionActivity.statusOf(deviceId, sessionId)` 多设备防串；首页 `RuntimeSummaryCard` + 真实 `StatusDot`；聊天顶栏状态胶囊 + 一键停止；主机在线/版本/活跃 runtime 摘要。
- 交互体验：失败重发入口、「回到最新」浮按钮、会话列表按运行中/待回答/失败筛选与搜索、通知点击直达会话并定位最新（`focusLatest`，同会话 `launchSingleTop` 避免重建白拉历史）。
- 网页版兼容接口（P1）：`/api/agents` + 主 Agent 切换、`/api/sessions/:id/search`、`/api/usage/:provider`、`/api/dsh/plugins*`、`/api/launch-defaults`、`/api/sessions/:id/dsh/goal`、`dsh/skills`、子代理历史、`acp-config`、`runtime/activate`；对应搜索弹层、用量/Agent 选择弹层、四 tab 兼容面板与单测。
- 通知粒度与诊断（`c0c0458`）：`SyncHealth`（Started / Ask / Finished / Failed / Offline / Degraded，最近 12 条）、按事件发通知、电池优化状态、FGS 额度估算、最近事件、连接自测与复制诊断。

## 八、阶段 7：工程体检与架构收口（0.5.80，`bf5da22` ~ `d8515d2`）

分三批、每批连续三轮无问题验证并同步 `apk/` 与局域网 8080 下载页：

1. **Lint / 权限 / 文档（`bf5da22`）**：
   - `lintRelease` 4 errors → 0、21 warnings → 0，并接入 `.github/workflows/ci.yml`；
   - 补 `WRITE_EXTERNAL_STORAGE(maxSdkVersion="28")` 与导出前运行时权限，修 Android 8/9 导出 HTML 失败；补 `dataExtractionRules` / `fullBackupContent`；
   - 自适应图标补 `monochrome`、删未用 `brand` 颜色与 coil 依赖；版本号/单测数/README/CHANGELOG 对齐 0.5.80；`versionCode 579→580`。
2. **R8 与宿主基线（`5e74280`）**：
   - release 开 `isMinifyEnabled=true` + `isShrinkResources=true`，APK 15.5MB → 3.28MB（三个 dex 51MB → 单个 4.7MB），核对 35 个 `@Serializable` serializer 全部保留；
   - `HostCompat.BASELINE` 0.14.1 → **0.16.0**，补齐 0.14.1→0.16.0 接口对账说明。
3. **网络策略 / 拆大文件 / 无障碍（`b5c1122`）**：
   - `network_security_config.xml` 显式化明文策略（用户可填任意 http 设备地址，无法按域名收紧）+ 配对/设置页明文提示；
   - `ChatScreen.kt` 3039 行拆成页面主体 + `ChatMessageParts.kt` + `ChatComposerParts.kt`；`ChatViewModel.kt` 拆出 `ChatCompatController.kt` / `ChatAttachmentController.kt`；`PideckApi.kt` 拆成接口 + `OkHttpPideckApi.kt` + `PideckCompatEndpoints.kt`；
   - `StatusDot` 补读屏描述（`statusLabel`），停止按钮补「停止当前任务」；新增 `StatusDotTest` / `UiRegressionGuardTest`（源码守卫：底部栏 360dp 上限、审批弹层、计划操作栏固定、`pageSize=1`、send 强制合并），单测 483 → **495**。
4. **远端同步与历史合入（`d8515d2`）**：合入 GitHub 侧 0.14.4 基线提交（内容已由本地 0.16.0 对账覆盖），`master` 与全部 46 个 tags 推送至 **Gitee**：`https://gitee.com/jd781732825/pideck_mobile.git`。GitHub 同步不再由本机直接推送，改由 Gitee 侧镜像。

---

## 九、关键工程约定与限制

- **协议**：所有数据来自桌面端 `/api/*`，不自己造协议；流式只有两条路（本端 `POST /api/chat` SSE、别处 `GET /api/sessions/:id/stream`），互斥不重复渲染。桌面端升级时解包 `resources/app.asar` 对账，更新 `HostCompat.BASELINE` 与测试。
- **缓存**：仅存状态摘要/时间/事件标记，不存消息正文；进程内界面状态（草稿、折叠）留内存或 DataStore，真正数据以桌面端为准。
- **后台边界**：`dataSync` 前台服务 24h 累计最多 6h（超时自动降级 ECO）；Android 12+ 后台启动 FGS 受限；厂商杀后台/重启/断网不可控；进程被杀后的秒级推送需服务端 FCM/UnifiedPush，本项目明确不做服务端改动。
- **发布与签名**：本地 `keys/` 不入库；新签名证书与旧正式包不同，覆盖安装前需卸载旧包。局域网下载页由 `scripts/serve-apk.py` 提供，APK 与 `SHA256SUMS.txt` / `index.html` 同步维护。
- **测试**：495 条纯 JVM 单测（含源码守卫与真桌面端联调的 `Live*` 用例，无设置/不可达时自动跳过）；无 Robolectric / Compose UI 测试，离线构建下 UI 回归以源码守卫覆盖。

## 十、后续可做（仅客户端）

1. 状态灯在首页、列表、对话页的实时重组与切后台回补（当前 `SessionActivity.statusOf/summaryOf` 读普通 map、HomeViewModel 无 SSE，状态变化需等下次刷新）。
2. 任务结束通知的微信式弹出效果（当前完成通知渠道 `IMPORTANCE_DEFAULT`，不弹横幅/不响铃/不震动；需新建 `IMPORTANCE_HIGH` 渠道并配声音/震动/点击直达）。
3. 需服务端配合但不在本项目范围：`since=<seq>` 增量、按原始条数分页、轻量消息视图、FCM/UnifiedPush 推送。
