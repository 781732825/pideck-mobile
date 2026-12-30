package dev.pideck.nativeapp.ui.chat

import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import dev.pideck.nativeapp.data.BusySendMode
import dev.pideck.nativeapp.data.ComposerMode
import dev.pideck.nativeapp.data.defaultTranslateTarget
import dev.pideck.nativeapp.data.SessionActivity
import dev.pideck.nativeapp.data.TimelineItem
import dev.pideck.nativeapp.data.Prefs
import dev.pideck.nativeapp.data.thinkingLabel
import dev.pideck.nativeapp.data.toTimelineItem
import dev.pideck.nativeapp.ui.theme.AppIconButton
import dev.pideck.nativeapp.data.PrivilegeControl
import dev.pideck.nativeapp.ui.theme.SelectChip
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    deviceId: String,
    onOpenSession: (String) -> Unit,
    onOpenSessions: () -> Unit,
    onOpenHome: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDevices: () -> Unit,
    focusLatest: Boolean = false,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    // 聊天页是新首页：左边不再是「返回设备列表」，而是能横向换会话的侧栏
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // 侧栏开着时返回键先收侧栏，而不是直接退出去
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    // 草稿按会话各自保存：换会话再回来，写了一半的内容还在
    var draft by remember(viewModel.sessionId) {
        mutableStateOf(ChatDrafts.get(deviceId, viewModel.sessionId))
    }

    // 并行问询面板点「插入输入框」：答案塞进草稿，面板随即收掉
    LaunchedEffect(viewModel.parallelInsert) {
        val text = viewModel.consumeParallelInsert() ?: return@LaunchedEffect
        draft = if (draft.isBlank()) text else draft.trimEnd() + System.lineSeparator() + text
        ChatDrafts.put(deviceId, viewModel.sessionId, draft)
    }

    // 两个过程相关开关（设置 → 通用）。关掉「过程组显示」就是桌面端那个开关关掉的样子：全部平铺。
    val groupProcess by Prefs.processGroupFlow.collectAsState()
    val expandInterim by Prefs.expandInterimFlow.collectAsState()

    // 拍平成「行」：连续的过程条目（思考 / 工具）合成一个过程组，正文回答单独成行。
    val rows = remember(viewModel.items, viewModel.live, viewModel.streaming, groupProcess) {
        buildChatRows(
            items = viewModel.items,
            live = viewModel.live?.toTimelineItem(streaming = viewModel.streaming),
            groupProcess = groupProcess,
        )
    }

    // 贴底判定 = 「用户没往上翻」。
    // 之前用 firstVisibleItemIndex >= count-2 判断，一追加新消息这个式子立刻变 false，
    // 于是流式回复永远不跟随（这就是「不会自动滚动」的根因）。
    // 现在只在两个时刻改标记：用户开始拖列表 → false；列表再也滚不动（真到底了）→ true。
    // 追加内容不算「用户滚动」，所以不会把标记打掉。
    var atBottom by remember { mutableStateOf(true) }
    // 「离开底部」只有一种成立方式：**用户自己滚动**，并且滚完确实还能往下滚。
    //
    // 以前是「一开始拖就把标记打掉」，于是贴底时手指往上顶一下（到底后的回弹）也会掉标记、
    // 冒出「回到底部」按钮 —— 明明就在底部。现在同时看两件事：
    //   正在滚动（`isScrollInProgress`，拖和甩都算）+ 还能往下滚（`canScrollForward`）。
    // 只有两个都为真才认定「用户翻上去了」；只要再也滚不动，就回到贴底。
    // 流式追加内容时 `canScrollForward` 会短暂为真，但那时没有用户在滚，不会误判。
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (moving, canForward) ->
                when {
                    moving && canForward -> atBottom = false
                    !canForward -> atBottom = true
                }
            }
    }

    // 贴底时把列表钉在最底部：scrollOffset 给一个大值，LazyList 会自己夹到最大滚动量，
    // 长消息也能看到末尾（只用 scrollToItem(index) 只会把这条的顶部对齐）。
    suspend fun stickToBottom() {
        val count = listState.layoutInfo.totalItemsCount
        if (count <= 0) return
        listState.scrollToItem(count - 1, scrollOffset = Int.MAX_VALUE / 4)
    }

    // 点通知直达（focusLatest=true）：历史加载完立刻钉到最新消息，不保留该会话上次的滚动位置。
    // 用 items.size 触发而不是 rows：骨架屏期间 rows 为空，等真正有内容了才滚。
    LaunchedEffect(focusLatest, viewModel.items.size) {
        if (focusLatest && viewModel.items.isNotEmpty() && !viewModel.loading) {
            atBottom = true
            withFrameNanos { }
            stickToBottom()
        }
    }

    // 只在「末尾那条变了」的时候跟随 —— 往上翻历史会往前面插条目，末尾没变就不会把人拽回底部。
    val lastKey = rows.lastOrNull()?.key
    // 跟随的判据不能只看正文长度：流式过程中先长的是思考块、工具入参/结果，
    // 正文还没开始动的时候高度已经在涨了，那时不跟就会「贴底也不跟」。
    val liveSignature = viewModel.live?.let { live ->
        live.text.length + live.reasoning.length +
            live.tools.sumOf {
                (it.input?.toString()?.length ?: 0) + (it.output?.toString()?.length ?: 0) +
                    (it.errorText?.length ?: 0)
            }
    } ?: 0
    // 流式期间每 250ms 补一次贴底 —— 过程组的高度变化（新工具卡、组自动展开）不都体现在
    // liveSignature 上，只靠它触发就会漏，表现就是「过程组不会自动贴底」。
    LaunchedEffect(viewModel.streaming) {
        while (viewModel.streaming) {
            if (atBottom) stickToBottom()
            kotlinx.coroutines.delay(250)
        }
    }
    LaunchedEffect(lastKey, liveSignature) {
        if (atBottom) {
            // 等这一帧布局量完再钉，否则钉的还是加高之前的底部
            withFrameNanos { }
            stickToBottom()
        }
    }
    // 键盘弹起 / 收起会压缩或放大视口。等这一轮布局量完再钉，否则钉的是「旧的底部」，
    // 键盘一冒出来内容就又跑到下面去了（这就是上一版键盘弹起不贴底的原因）。
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.viewportSize.height }.collect {
            if (atBottom) stickToBottom()
        }
    }

    // 滚到顶自动加载更早的一页（与顶部按钮并存，防重复触发）
    var scrollAnchor by remember { mutableStateOf<Pair<String, Int>?>(null) }
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()
            first != null && first.key == "load-older" && first.offset >= -40 &&
                !listState.isScrollInProgress && viewModel.hasOlder && !viewModel.loadingOlder &&
                viewModel.items.size < viewModel.historyWindowCap
        }.distinctUntilChanged().collect { atTopReady ->
            if (atTopReady) {
                kotlinx.coroutines.delay(180)
                if (!listState.isScrollInProgress && viewModel.hasOlder && !viewModel.loadingOlder &&
                    viewModel.items.size < viewModel.historyWindowCap) {
                    val anchor = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.key != "load-older" }
                        ?.let { it.key.toString() to it.offset }
                    scrollAnchor = anchor
                    viewModel.loadOlder()
                }
            }
        }
    }
    LaunchedEffect(viewModel.items) {
        val anchor = scrollAnchor ?: return@LaunchedEffect
        scrollAnchor = null
        withFrameNanos { }
        val info = listState.layoutInfo
        val target = info.visibleItemsInfo.firstOrNull { it.key == anchor.first }
        val delta = if (target != null) target.offset - anchor.second else 0
        if (delta != 0) listState.animateScrollBy(delta.toFloat())
    }

    // 切回前台时若整个 App 都是从后台回来的（ON_START 会先于 ON_RESUME），
    // 等 ON_RESUME 再读服务写下的轻量缓存，避免读到上一帧的旧状态。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onAppForeground()
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 模型表要提前拉：思考档位是从模型的 thinkingLevels 推出来的，
    // 以前只在点开模型选择时才拉，于是「思考」按钮要点一下模型才冒出来。
    // （这一次调用会等 ViewModel 里的设备就位再发请求 —— 以前它比设备读取先跑，
    //   直接空手回来，表现是「点开模型胶囊要点一下刷新才有列表」。）
    LaunchedEffect(Unit) { viewModel.loadModels() }
    // 上下文用量：进来先读一次，每轮跑完再对一次（用量只在运行时活着时拿得到）
    LaunchedEffect(Unit) { viewModel.refreshContext() }
    LaunchedEffect(viewModel.streaming) {
        if (!viewModel.streaming) viewModel.refreshContext()
    }

    val overlays = remember { ChatOverlays() }
    // 顶栏的模型 / 思考档位选择器
    // 兜底：万一首次拉取失败（主机刚起 / 断线），点开选择器时再补一次
    LaunchedEffect(overlays.model) {
        if (overlays.model && viewModel.availableModels.isEmpty()) viewModel.loadModels()
    }
    // 本会话的历史提问：点一条跳回那一段
    // 历史跳转：key = 要落到的提问，tick 让「再点同一条」也能重新滚、重新闪
    // 闪谁：key + tick（tick 只是为了让同一个 key 也能再触发一次动画）
    // 顶栏溢出口：导出 HTML / 权限预设 / 上下文用量
    // 图片附件：系统相册多选；粘贴走剪贴板
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents(),
    ) { uris -> viewModel.addImages(uris) }

    // Android 8/9 导出 HTML 需要写公共下载目录的权限（10+ 走 MediaStore 不需要）；
    // 先申请，拿到就接着导出。
    val context = LocalContext.current
    val storagePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) viewModel.exportHtml() else scope.launch { snackbar.showSnackbar("没有存储权限，导出不了") }
    }
    val requestExport: () -> Unit = {
        val needPermission = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        if (needPermission) {
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            viewModel.exportHtml()
        }
    }

    /**
     * 真正「发出去」的那一步：输入框的发送键与快捷消息的「直接发送」共用。
     *
     * 客户端接管的斜杠命令不发给宿主：`/compact` 交给运行时压缩、`/new` 回首页选工作区。
     */
    val submitText: (String, BusySendMode) -> Unit = { text, mode ->
        when {
            slashIntent(text)?.id == "compact" ->
                viewModel.compact(slashArgument(text, slashIntent(text)!!).ifBlank { null })

            slashIntent(text)?.id == "new" -> onOpenHome()
            // 还在跑：按用户选的档位投递（加入当前回合 / 排队 / 并行问）
            viewModel.streaming -> if (text.isNotBlank()) viewModel.sendWhileBusy(text, mode)
            else -> viewModel.send(text)
        }
    }
    val sendText: (String) -> Unit = { text -> if (text.isNotBlank()) submitText(text, viewModel.effectiveBusyMode) }

    // 往输入框塞东西（提示词模板 / 快捷消息）：已有内容就和它空一行接上，不要覆盖用户写到一半的草稿
    val insertIntoDraft: (String) -> Unit = { text ->
        val merged = if (draft.isBlank()) text else draft.trimEnd() + System.lineSeparator() + System.lineSeparator() + text
        draft = merged
        ChatDrafts.put(deviceId, viewModel.sessionId, merged)
    }

    // 长按消息 → 复制全文 / 复制代码块 / 自由复制
    // 思考 / 工具点开的那块浮窗（与「自由复制」同一套外壳）

    // 一次性提示统一走事件：状态里那份可能被下一条覆盖、或在显示期间被清空。
    LaunchedEffect(Unit) {
        viewModel.events.collect { snackbar.showSnackbar(it) }
    }

    // 右侧工作区面板要盖住顶栏与输入条，所以放在最外层 Box 里（内容区放不下它）
    Box(modifier = Modifier.fillMaxSize()) {
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            SessionDrawer(
                deviceId = deviceId,
                currentSessionId = viewModel.sessionId,
                onPickSession = onOpenSession,
                onOpenHome = {
                    scope.launch { drawerState.close() }
                    onOpenHome()
                },
                onOpenSessions = {
                    scope.launch { drawerState.close() }
                    onOpenSessions()
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                },
                onOpenDevices = {
                    scope.launch { drawerState.close() }
                    onOpenDevices()
                },
            )
        },
    ) {
    Scaffold(
        modifier = Modifier.statusBarsPadding(),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = viewModel.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // 顶栏状态胶囊：主 Agent 运行状态 / 宿主阶段（activity.phase）/ 待回答 / 失败，
                        // 取代原来只有「还有更早的消息」的一行，一眼看清主 Agent 在不在跑。
                        val runtime = viewModel.runtimeOfCurrent()
                        val activityPhase = runtime?.activity?.phase
                        val status = viewModel.sessionActivityStatus()
                        val statusText = when {
                            status == SessionActivity.Status.Waiting -> "等待你回答"
                            status == SessionActivity.Status.Running -> buildString {
                                append(runtime?.activity?.phaseLabel ?: "运行中")
                                if (activityPhase == "executing_tool" || activityPhase == "thinking") {
                                    runtime?.activity?.phaseStartedAt?.takeIf { it > 0L }?.let { started ->
                                        val sec = ((System.currentTimeMillis() - started) / 1000).coerceAtLeast(0)
                                        append(" · ${sec}s")
                                    }
                                }
                            }
                            status == SessionActivity.Status.Failed -> "上轮失败"
                            runtime != null && runtime.isStarting -> "启动运行时…"
                            status == SessionActivity.Status.Done -> "已完成"
                            viewModel.hasOlder -> "还有更早的消息"
                            else -> null
                        }
                        if (statusText != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatusDot(status = status, slot = 10.dp, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    AppIconButton(
                        icon = Icons.Default.Menu,
                        contentDescription = "会话列表",
                        onClick = { scope.launch { drawerState.open() } },
                        modifier = Modifier.padding(start = 6.dp),
                    )
                },
                actions = {
                    val todo = viewModel.workspaceTodo
                    if (todo != null && todo.todos.isNotEmpty()) {
                        Text(
                            "${todo.done}/${todo.todos.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                    }
                    AppIconButton(
                        icon = Icons.Filled.Splitscreen,
                        contentDescription = "工作区",
                        onClick = {
                            viewModel.loadWorkspace()
                            overlays.workspace = true
                        },
                        modifier = Modifier.padding(end = 2.dp),
                    )
                    // 主 Agent 一键停止：运行中常驻高亮，不用去溢出菜单里找。
                    if (viewModel.sessionActivityStatus() == SessionActivity.Status.Running ||
                        viewModel.sessionActivityStatus() == SessionActivity.Status.Waiting
                    ) {
                        AppIconButton(
                            icon = Icons.Default.Close,
                            contentDescription = "停止当前任务",
                            onClick = { viewModel.stop() },
                            modifier = Modifier.padding(end = 2.dp),
                        )
                    }
                    // 导出 / 权限预设 / 上下文：低频动作收进溢出菜单，顶栏只留最常用的两个图标
                    Box {
                        AppIconButton(
                            icon = Icons.Default.MoreVert,
                            contentDescription = "更多",
                            onClick = { overlays.more = true },
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        DropdownMenu(expanded = overlays.more, onDismissRequest = { overlays.more = false }) {
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("导出会话 HTML")
                                        Text(
                                            if (viewModel.exportBusy) "正在生成…" else "存到「下载/PiDeck」",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null) },
                                enabled = !viewModel.exportBusy,
                                onClick = {
                                    overlays.more = false
                                    requestExport()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("重启会话")
                                        Text(
                                            when {
                                                viewModel.restarting -> "正在重启，等它跑完…"
                                                else -> "上下文不丢，重载资源"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                enabled = !viewModel.restarting,
                                onClick = {
                                    overlays.more = false
                                    viewModel.restartRuntime()
                                },
                            )
                            // 权限位按后端分发：pi → 安全等级（安全门），dsh → 权限预设，acp / 生图生视频 → 不摆。
                            // 以前这里不分后端一律摆「权限预设」，调到 pi 会话上会写坏记录，后续对话起不来。
                            when (viewModel.securityControl) {
                                PrivilegeControl.SecurityLevel -> DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text("安全等级")
                                            Text(
                                                viewModel.securityLevelLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    },
                                    leadingIcon = { Icon(Icons.Default.Shield, contentDescription = null) },
                                    onClick = {
                                        overlays.more = false
                                        viewModel.refreshSecurity()
                                        overlays.security = true
                                    },
                                )
                                PrivilegeControl.PermissionPreset -> DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text("权限预设")
                                            Text(
                                                dev.pideck.nativeapp.data.PermissionPresets.labelOf(viewModel.permissionPreset),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    },
                                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                                    onClick = {
                                        overlays.more = false
                                        overlays.permission = true
                                    },
                                )
                                PrivilegeControl.None -> Unit
                            }
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("上下文用量与压缩")
                                        viewModel.contextUsage?.let { usage ->
                                            Text(
                                                if (usage.known) "${usage.percentLabel} · ${usage.detail}" else "暂未取到用量",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.DataUsage, contentDescription = null) },
                                onClick = {
                                    overlays.more = false
                                    viewModel.refreshContext()
                                    overlays.context = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("搜索本会话") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                onClick = {
                                    overlays.more = false
                                    overlays.search = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("供应商用量") },
                                leadingIcon = { Icon(Icons.Default.DataUsage, contentDescription = null) },
                                onClick = {
                                    overlays.more = false
                                    overlays.usage = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("主 Agent 预设") },
                                leadingIcon = { Icon(Icons.Default.SmartToy, contentDescription = null) },
                                onClick = {
                                    overlays.more = false
                                    overlays.agents = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("主机高级功能") },
                                leadingIcon = { Icon(Icons.Default.Extension, contentDescription = null) },
                                onClick = {
                                    overlays.more = false
                                    overlays.compat = true
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )

            // 模型 / 思考档位：桌面端在输入条里选，手机上顶栏下方排一排胶囊更省空间
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 模型胶囊吃掉剩余的宽度（内部封顶 188dp），而不是固定宽度占位：
                // 上下文胶囊一出现，固定宽度的 Row 就没位置给后面的历史按钮，
                // 会被整块挤出屏幕（实测「查了上下文，历史按钮不见了」）。
                if (!viewModel.isPiBackend) {
                    // 非 pi 后端（DSH / ACP / 图像视频）：模型与思考档位不归这里管 ——
                    // 宿主对 acp 会话根本不落 model/thinkingLevel，DSH 走它自己的模型体系。
                    // 摆一个点了不生效的选择器比不摆更误导，所以只留一个后端标记。
                    viewModel.backendLabel?.let { label ->
                        SelectChip(
                            text = label,
                            onClick = {},
                            icon = Icons.Default.Hub,
                            accent = true,
                            enabled = false,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                } else {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    SelectChip(
                        // 记录里没模型时不要把用户的选择误读成「未选」：手机新建的会话
                        // 记录本来就不带模型，实际跑的是电脑端的默认模型（运行时起来后会换成
                        // 真实名字，见 ChatViewModel.displayModel）
                        text = viewModel.displayModel?.shortLabel ?: "默认模型",
                        onClick = { overlays.model = true },
                        icon = Icons.Default.Memory,
                        trailing = Icons.Filled.KeyboardArrowDown,
                        accent = viewModel.displayModel == null,
                        modifier = Modifier.widthIn(max = 188.dp),
                    )
                }
                val levels = viewModel.thinkingLevels
                if (levels.isNotEmpty()) {
                    // 没选过档位就是跟随电脑端默认：别再显示成「不思考」—— 那是档位表的第一项，
                    // 与 pi 实际用的 high 差得远
                    val level = viewModel.displayThinking?.takeIf { it in levels }
                    SelectChip(
                        text = "思考 ${level?.let(::thinkingLabel) ?: "默认"}",
                        onClick = { overlays.thinking = true },
                        trailing = Icons.Filled.KeyboardArrowDown,
                        accent = level in setOf("high", "xhigh", "max"),
                    )
                }
                }
                // 上下文占用：只在使用量拿得到时出现，点开看明细并压缩
                val usage = viewModel.contextUsage
                if (usage != null && usage.known) {
                    SelectChip(
                        text = "上下文 ${usage.percentLabel}",
                        onClick = {
                            viewModel.refreshContext()
                            overlays.context = true
                        },
                        accent = usage.overflow || usage.contextPercent >= 85,
                    )
                }
                // 本会话的历史：列出问过的每一句，点一条滚回去
                AppIconButton(
                    icon = Icons.Default.History,
                    contentDescription = "本会话历史",
                    onClick = { overlays.history = true },
                    size = 34,
                )
            }
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                // 仅中间可变的提示/提问区滚动；计划操作栏与输入框固定在底部，
                // 键盘弹起或内容较多时「执行计划 / 退出计划」也不会被挤出屏幕。
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                // 提问卡、排队提示、统计行都在这段可滚区里。
                viewModel.pendingAsk?.let { request ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .clickable { overlays.askSheet = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.HelpOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "需要你回答",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = request.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = "打开回答",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
                if (viewModel.queuedTexts.isNotEmpty()) {
                    QueuedBanner(viewModel.queuedTexts)
                }
                viewModel.parallelAsk?.let { ask ->
                    ParallelAskCard(
                        ask = ask,
                        onInsert = { viewModel.insertParallelAnswer() },
                        onClose = { viewModel.closeParallelAsk() },
                    )
                }
                // 轻量「运行中」状态条：阶段 + 已用时 + 首字 + 工具数 + 呼吸灯，常驻在统计行上方。
                // 只在真的有实时输出时出现，不挤占非流式时的输入区。
                if (viewModel.streaming) {
                    RunningStatusLine(
                        stage = runningStage(viewModel.live),
                        startedAt = viewModel.turnStartedAtState,
                        ttftMs = viewModel.turnStats?.ttftMs,
                        toolCount = runningToolCount(viewModel.live),
                        note = viewModel.actionNote,
                    )
                }
                TurnStatsLine(stats = viewModel.turnStats, streaming = viewModel.streaming)
                // 切回前台的轻量同步提示条：后台有事件/暂停过一轮时显示一次，不闪空态。
                // 只在「已回到前台」这条提示上常驻，其余一次性 toast 走 eventFlow，不在此重复。
                viewModel.actionNote?.takeIf {
                    !viewModel.streaming && it.contains("已回到前台")
                }?.let { note ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Sync,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = note,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                }
                // 计划模式固定操作栏：执行/退出始终固定在底部，不随提示区滚动，也不被键盘挤出。
                if (viewModel.composerMode == ComposerMode.Plan) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (viewModel.planReady) "计划已生成，确认后执行" else "计划模式：只读分析，先出计划再执行",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        if (viewModel.planReady) {
                            TextButton(onClick = {
                                val text = draft
                                draft = ""
                                ChatDrafts.clear(deviceId, viewModel.sessionId)
                                viewModel.leavePlanMode()
                                submitText(text.ifBlank { "按上面的计划开始执行。" }, viewModel.effectiveBusyMode)
                            }) { Text("执行计划") }
                        }
                        TextButton(onClick = { viewModel.leavePlanMode() }) { Text("退出计划") }
                    }
                    // 失败重发入口：上轮报错且当前空闲时，把最后一条用户消息原样重发，
                    // 不用长按翻气泡菜单，也不用重新手打。
                    if (!viewModel.streaming && viewModel.error != null &&
                        viewModel.items.filterIsInstance<TimelineItem.UserMessage>().isNotEmpty()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .clickable {
                                    val last = viewModel.items.filterIsInstance<TimelineItem.UserMessage>().last()
                                    atBottom = true
                                    submitText(last.text, viewModel.effectiveBusyMode)
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Refresh,
                                    contentDescription = "重发",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "上轮未完成，点此重发",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "重发",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
                Composer(
                    value = draft,
                    onValueChange = { text ->
                        draft = text
                        ChatDrafts.put(deviceId, viewModel.sessionId, text)
                    },
                    sending = viewModel.streaming,
                    images = viewModel.images,
                    imageError = viewModel.imageError,
                    onAttach = { overlays.attach = true },
                    onRemoveImage = { viewModel.removeImage(it) },
                    onDismissImageError = { viewModel.dismissImageError() },
                    busyMode = viewModel.effectiveBusyMode,
                    busyModes = viewModel.busyModes,
                    onBusyModeChange = { viewModel.rememberBusySendMode(it) },
                    mode = viewModel.composerMode,
                    onModeChange = { viewModel.chooseComposerMode(it) },
                    onSend = { mode ->
                    val text = draft
                    draft = ""
                    ChatDrafts.clear(deviceId, viewModel.sessionId)
                    atBottom = true
                    submitText(text, mode)
                },
                onStop = { viewModel.stop() },
                mentionFiles = viewModel.mentionFiles,
                mentionIndexing = viewModel.mentionIndexing,
                hostCommands = viewModel.hostCommands,
                onNeedMention = { viewModel.buildMentionIndex() },
                onNeedCommands = { viewModel.ensureCommands() },
                onOpenPrompts = {
                    viewModel.closePromptPreview()
                    viewModel.openPromptLibrary()
                    viewModel.loadQuickMessages()
                    viewModel.loadLocalPrompts()
                    viewModel.loadHostTemplates()
                    overlays.prompts = true
                },
                promptError = viewModel.promptInsertError,
                onDismissPromptError = { viewModel.promptInsertError = null },
                onCommand = { entry ->
                    when (entry.builtin) {
                        // 客户端接管：新会话直接回首页，压缩把命令写回输入框（可以再补一句提示词）
                        "new" -> {
                            draft = ""
                            ChatDrafts.clear(deviceId, viewModel.sessionId)
                            onOpenHome()
                        }

                        else -> {
                            draft = "/${entry.insert} "
                            ChatDrafts.put(deviceId, viewModel.sessionId, draft)
                        }
                    }
                },
                )
            }
        },
    ) { inner ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
        ) {
            when {
                viewModel.loading && rows.isEmpty() -> HistorySkeleton()

                rows.isEmpty() -> Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 空态要分清四件事：真没有消息 / 还在读 / 拉取失败 / 服务端说拿不到。
                    // 以前不管哪种都写「这个会话还没有消息」—— 断网时用户只会以为会话被清空了。
                    val failure = viewModel.error ?: viewModel.unavailable
                    Text(
                        text = when {
                            failure != null -> failure
                            viewModel.loading -> "正在读取消息…"
                            else -> "这个会话还没有消息"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (failure != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                    )
                    if (failure == null) {
                        Text(
                            text = "在下面输入框里发第一条",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (viewModel.hasOlder) {
                        item(key = "load-older") {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                if (viewModel.loadingOlder) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    TextButton(onClick = {
                                        scrollAnchor = listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.key != "load-older" }
                                            ?.let { it.key.toString() to it.offset }
                                        viewModel.loadOlder()
                                    }) { Text("加载更早的消息") }
                                }
                            }
                        }
                    }
                    items(rows, key = { it.key }) { row ->
                        when (row) {
                            is ChatRow.Single -> when (val item = row.item) {
                                is TimelineItem.UserMessage -> UserBubble(
                                    item = item,
                                    onLongPress = { overlays.actionTarget = item },
                                    flashTick = if (item.key == overlays.flashKey) overlays.flashTick else 0,
                                )

                                is TimelineItem.AssistantMessage -> AssistantBlock(
                                    item = item,
                                    onLongPress = { overlays.actionTarget = item },
                                    onOpenDetail = { viewModel.closeTranslation(); overlays.detail = it },
                                )
                            }

                            is ChatRow.Process -> ProcessGroupBlock(
                                row = row,
                                // 「流式对话时展开中间过程」关掉时全程保持折叠（手动展开的不受影响）
                                autoOpen = expandInterim && row.streaming && row.key == lastKey,
                                onOpenDetail = { overlays.detail = it },
                            )
                        }
                    }
                }
            }

            if (!atBottom && rows.isNotEmpty()) {
                SmallFloatingActionButton(
                    onClick = {
                        atBottom = true
                        scope.launch { stickToBottom() }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = "回到最新",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(2.dp))
                        Text("回到最新", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

        }
    }
    }

    WorkspacePanel(
        visible = overlays.workspace,
        onDismiss = { overlays.workspace = false },
        viewModel = viewModel,
        // 文件树里的 @ 键：把 `@相对路径` 拼到输入框，跟桌面端同一个用法
        onInsertMention = { path ->
            val needsSpace = draft.isNotEmpty() && !draft.endsWith(" ")
            draft = draft + (if (needsSpace) " " else "") + "@" + path + " "
            ChatDrafts.put(deviceId, viewModel.sessionId, draft)
            overlays.workspace = false
            atBottom = true
        },
    )
    }



    overlays.actionTarget?.let { target ->
        MessageActionsSheet(
            item = target,
            onDismiss = { overlays.actionTarget = null },
            onFreeCopy = {
                overlays.actionTarget = null
                overlays.freeCopy = target
            },
            onEditMessage = {
                overlays.actionTarget = null
                (target as? TimelineItem.UserMessage)?.let(viewModel::openEditMessage)
            },
            onCopy = { text ->
                clipboard.setText(AnnotatedString(text))
                overlays.actionTarget = null
                scope.launch { snackbar.showSnackbar("已复制 ${text.length} 字") }
            },
        )
    }


    viewModel.editItem?.let {
        EditMessageDialog(viewModel)
    }

    // 历史跳转：滚到那一句并让它停稳。
    // 直接 scrollToItem 有两个坑 —— ① 顶上挂着「加载更早的消息」时行下标要 +1；
    // ② 行高要等布局量完才知道，量之前滚到的是估算位置。所以滚完校验一次，
    //    目标没贴到顶部就再来一遍（最多 3 次，够覆盖慢机型上的长列表）。
    LaunchedEffect(overlays.jumpKey, overlays.jumpTick) {
        val key = overlays.jumpKey ?: return@LaunchedEffect
        if (key.isEmpty()) return@LaunchedEffect
        repeat(3) {
            val leading = if (viewModel.hasOlder) 1 else 0
            val index = historyListIndex(rows, key, leading)
            if (index < 0) return@LaunchedEffect
            listState.scrollToItem(index)
            withFrameNanos { }
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
            val top = listState.layoutInfo.viewportStartOffset
            if (info != null && info.offset - top <= 1) return@LaunchedEffect
        }
    }
    // 高亮闪完就清掉，别让气泡一直亮着
    LaunchedEffect(overlays.flashKey, overlays.flashTick) {
        if (overlays.flashKey == null) return@LaunchedEffect
        kotlinx.coroutines.delay(1_800)
        overlays.flashKey = null
    }

    overlays.freeCopy?.let { target ->
        FreeCopyDialog(
            text = when (target) {
                is TimelineItem.UserMessage -> target.text
                is TimelineItem.AssistantMessage -> target.text
            },
            onCopyAll = { text ->
                clipboard.setText(AnnotatedString(text))
                overlays.freeCopy = null
                scope.launch { snackbar.showSnackbar("已复制 ${text.length} 字") }
            },
            onDismiss = { overlays.freeCopy = null },
        )
    }
    overlays.detail?.let { content ->
        DetailDialog(
            content = content,
            onCopyAll = { text ->
                clipboard.setText(AnnotatedString(text))
                overlays.detail = null
                viewModel.closeTranslation()
                scope.launch { snackbar.showSnackbar("已复制 ${text.length} 字") }
            },
            onDismiss = {
                overlays.detail = null
                viewModel.closeTranslation()
            },
            translation = if (content.translatable) viewModel.translation else null,
            onTranslate = if (content.translatable) {
                {
                    val open = viewModel.translation
                    viewModel.translate(
                        text = content.text,
                        target = open?.target ?: defaultTranslateTarget(content.text),
                    )
                }
            } else {
                null
            },
            onFlipTranslation = if (content.translatable) {
                { viewModel.flipTranslation() }
            } else {
                null
            },
            onCopyTranslation = { text ->
                clipboard.setText(AnnotatedString(text))
                scope.launch { snackbar.showSnackbar("已复制译文 ${text.length} 字") }
            },
        )
    }
    FilePreviewDialog(viewModel = viewModel)
    DiffDialog(viewModel = viewModel)
    ChatOverlayHost(
        viewModel = viewModel,
        overlays = overlays,
        listState = listState,
        clipboard = clipboard,
        snackbar = snackbar,
        scope = scope,
        insertIntoDraft = insertIntoDraft,
        sendText = sendText,
        onPickImage = { imagePicker.launch("image/*") },
        onScrolledAway = { atBottom = false },
        onOpenSession = onOpenSession,
        onJumpTo = { key ->
            atBottom = false
            overlays.jumpKey = key
            overlays.jumpTick += 1
            overlays.flashKey = key
            overlays.flashTick += 1
        },
    )
}
