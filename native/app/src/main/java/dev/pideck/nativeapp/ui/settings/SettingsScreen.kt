package dev.pideck.nativeapp.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import dev.pideck.nativeapp.BuildConfig
import dev.pideck.nativeapp.ui.theme.AppButton
import dev.pideck.nativeapp.ui.theme.AppButtonStyle
import dev.pideck.nativeapp.ui.theme.AppIconButton
import dev.pideck.nativeapp.ui.theme.SelectChip
import dev.pideck.nativeapp.data.HostCompat
import dev.pideck.nativeapp.data.cleartextHintFor
import dev.pideck.nativeapp.data.SyncHealth
import dev.pideck.nativeapp.data.ThemeMode
import dev.pideck.nativeapp.data.UpdateCheck
import dev.pideck.nativeapp.data.UpdateState
import dev.pideck.nativeapp.ui.common.openNotificationSettings
import dev.pideck.nativeapp.ui.common.openUrl
import dev.pideck.nativeapp.watch.Notifications
import dev.pideck.nativeapp.watch.SyncMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.TimeUnit
import java.util.Locale

/**
 * 设置项的下拉选择器：一枚和首页同款的胶囊，点开是带勾的菜单。
 *
 * 设置页原来用一排 `FilterChip` 表示选项，选项一多就换行、和下面的说明文字挤在一起；
 * 统一成下拉之后，行高固定、当前值一眼可读（胶囊上就是当前值）。
 */
@Composable
private fun <T> DropdownSetting(
    value: T,
    options: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        SelectChip(
            text = label(value),
            onClick = { expanded = true },
            trailing = Icons.Filled.KeyboardArrowDown,
            modifier = Modifier.fillMaxWidth(),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 200.dp),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    trailingIcon = if (option == value) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

/**
 * 设置页。只放「手机上真的会调」的东西：
 * 主题、跑完通知、当前连接与设备管理、版本信息。
 *
 * 技能 / 扩展现在有独立的子页（宿主 `/api/skills`、`/api/extensions` 是全局接口，
 * 0.5.x 早期只有 dsh 会话级私有接口时的「回桌面端看」判断已经不成立了）。
 * 用量额度仍未做（`/api/usage/:provider`，默认关闭，价值一般）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onManageDevices: () -> Unit,
    onOpenSkills: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = LocalContext.current
    // 用户可能去系统设置里关掉了通知：每次回前台重查一次，别让提示停在过期状态。
    var notificationsEnabled by remember {
        mutableStateOf(
            androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled(),
        )
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        notificationsEnabled =
            androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    AppIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        onClick = onBack,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SectionTitle("外观")
            DropdownSetting(
                value = viewModel.theme,
                options = ThemeMode.entries.toList(),
                label = { it.label },
                onSelect = { viewModel.chooseTheme(it) },
            )
            Text(
                "深色是默认口味，和桌面端同一套基色。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))
            SectionTitle("通知")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("跑完时通知我", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "回复是电脑上在跑。开着这个，手机在后台也能收到「跑完了」，点通知直接进那个会话；App 在前台时不打扰你。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = viewModel.notifyDone, onCheckedChange = { viewModel.toggleNotifyDone(it) })
            }
            if (!notificationsEnabled) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "系统里这个 App 的通知是关掉的 —— 跑完和提问都不会提醒你。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { openNotificationSettings(context) }) { Text("去打开") }
                }
            }

            Spacer(Modifier.height(12.dp))
            SectionTitle("过程组")
            DropdownSetting(
                value = viewModel.processGroupDisplay,
                options = listOf(true, false),
                label = { if (it) "合并成过程组" else "全部平铺" },
                onSelect = { viewModel.chooseProcessGroupDisplay(it) },
            )
            Text(
                "一轮内的连续思考与工具调用合并成「过程组」，组头一句话概括、点开看明细。关掉之后每条内容各自平铺，长回合会很长。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            DropdownSetting(
                value = viewModel.expandInterimStream,
                options = listOf(true, false),
                label = { if (it) "流式输出时自动展开" else "流式输出时保持折叠" },
                onSelect = { viewModel.chooseExpandInterimStream(it) },
            )
            Text(
                "开着时，正在跑的那一组会自动展开，跟着流式看它在干什么；关掉则全程折叠、省渲染。手动点开/收起的那一组不受影响。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))
            SectionTitle("会话列表")
            DropdownSetting(
                value = viewModel.collapseRestore,
                options = listOf(true, false),
                label = { if (it) "恢复上次状态" else "一律全部收起" },
                onSelect = { viewModel.chooseCollapseRestore(it) },
            )
            Text(
                "项目分组的收起/展开每次都写盘。选「恢复上次状态」就沿用退出时的样子；选「全部收起」则每次打开 App 从收起来开始。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))
            SectionTitle("连接")
            InfoRow("地址", viewModel.device?.baseUrl ?: "还没配对设备")
            cleartextHintFor(viewModel.device?.baseUrl)?.let { hint ->
                Text(
                    hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            InfoRow("桌面端版本", viewModel.hostVersion ?: "未知（回会话列表刷新一次）")
            HostCompat.hint(viewModel.hostVersion)?.let { hint ->
                Text(
                    hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            InfoRow("已配对设备", "${viewModel.deviceCount} 台")
            InfoRow("会话数", "${viewModel.sessionCount}")
            Spacer(Modifier.height(6.dp))
            AppButton(
                text = "管理设备 / 添加新设备",
                onClick = onManageDevices,
                style = AppButtonStyle.Tonal,
                icon = Icons.Default.Dns,
                fillWidth = true,
            )

            Spacer(Modifier.height(12.dp))
            SectionTitle("技能与扩展")
            AppButton(
                text = "管理技能 / 扩展",
                onClick = onOpenSkills,
                style = AppButtonStyle.Tonal,
                icon = Icons.Default.Extension,
                fillWidth = true,
            )
            Text(
                "宿主上的技能与扩展开关（与桌面端共用同一份配置）。只能开关，不能新建或删除 —— 增删要在桌面端做。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))
            SectionTitle("后台实时同步")
            DropdownSetting(
                value = viewModel.syncMode,
                options = SyncMode.entries.toList(),
                label = { it.label },
                onSelect = { viewModel.chooseSyncMode(it) },
            )
            Text(
                "省电通知模式：后台每 12 秒轮询一次，只推送「跑完 / 需要回答」；实时同步模式：常驻通知 + SSE 实时连接，回前台先看本地状态摘要，仅后台有事件时补拉最新一页。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("常驻通知", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Android 前台服务必须有可见通知。关掉后实时同步无法工作，会自动退回省电通知模式。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = viewModel.liveNotification,
                    onCheckedChange = { viewModel.toggleLiveNotification(it) },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppButton(
                    text = "通知设置",
                    onClick = { openNotificationSettings(context) },
                    style = AppButtonStyle.Ghost,
                    modifier = Modifier.weight(1f),
                )
                AppButton(
                    text = "电池设置",
                    onClick = { Notifications.openBatterySettings(context) },
                    style = AppButtonStyle.Ghost,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                "想要后台持续收数据，请允许通知、关闭电池优化，并保持常驻通知不被划掉。Android 14+ 的 dataSync 前台服务 24 小时内最多运行 6 小时，到时会自动降级；厂商杀后台、重启或断网时无法保证实时在线（进程被杀后不做秒级推送）。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
            if (viewModel.degradedReason != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "降级提示：${viewModel.degradedReason}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { viewModel.clearDegraded() }) { Text("知道了") }
                }
            }
            InfoRow("上次同步", formatSyncTime(viewModel.lastSyncAt))
            InfoRow("实时连接", when {
                viewModel.sseConnected -> "已连接（SSE）"
                viewModel.reconnecting -> "断线重连中"
                viewModel.syncMode == SyncMode.LIVE -> "未连接"
                else -> "省电轮询（未使用 SSE）"
            })
            InfoRow("最近事件", formatSyncTime(viewModel.lastEventAt))
            val powerManager = context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
            val batteryOptimized = if (powerManager != null) {
                !powerManager.isIgnoringBatteryOptimizations(context.packageName)
            } else {
                null
            }
            SyncHealth.setBatteryOptimized(batteryOptimized)
            InfoRow("电池优化", SyncHealth.batteryHint())
            InfoRow(
                "前台服务额度",
                "6h/24h 上限（实时模式累计约 ${viewModel.fgsBudgetHours()} 小时，到时自动降级）",
            )
            val events = SyncHealth.snapshot()
            if (events.isNotEmpty()) {
                Text(
                    "最近同步事件",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 8.dp),
                )
                for (event in events.take(6)) {
                    Text(
                        "${formatSyncTime(event.at)} · ${event.kind.label} · ${event.detail}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppButton(
                    text = "连接自测",
                    onClick = { viewModel.runConnectionSelfTest() },
                    style = AppButtonStyle.Ghost,
                    icon = Icons.Filled.Sync,
                    modifier = Modifier.weight(1f),
                )
                AppButton(
                    text = "复制诊断",
                    onClick = {
                        val lastSync = formatSyncTime(viewModel.lastSyncAt)
                        val lastEvent = formatSyncTime(viewModel.lastEventAt)
                        val text = buildString {
                            appendLine("PiDeck Android ${viewModel.currentVersion} · 宿主 ${viewModel.hostVersion ?: "未知"}")
                            appendLine("设备数 ${viewModel.deviceCount} · 会话数 ${viewModel.sessionCount}")
                            appendLine("同步模式 ${viewModel.syncMode.label} · 常驻通知 ${viewModel.liveNotification}")
                            appendLine("上次同步 $lastSync · 最近事件 $lastEvent")
                            appendLine("实时连接 ${if (viewModel.sseConnected) "已连接" else if (viewModel.reconnecting) "重连中" else "未连接"}")
                            appendLine("电池优化 ${SyncHealth.batteryHint()}")
                            if (viewModel.selfTestResult != null) appendLine("连接自测 ${viewModel.selfTestResult}")
                            appendLine("前台服务额度 6h/24h（实时模式累计约 ${viewModel.fgsBudgetHours()} 小时）")
                            for (event in SyncHealth.snapshot()) {
                                appendLine("${formatSyncTime(event.at)} ${event.kind.label} ${event.detail}")
                            }
                            viewModel.degradedReason?.let { appendLine("降级：$it") }
                            appendLine("通知权限 $notificationsEnabled · 崩溃记录 ${if (viewModel.crashLog == null) "无" else "有"}")
                        }
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                    },
                    style = AppButtonStyle.Ghost,
                    icon = Icons.Default.ContentCopy,
                    modifier = Modifier.weight(1f),
                )
            }

            if (viewModel.selfTestResult != null) {
                Text(
                    "连接自测：${viewModel.selfTestResult}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            SectionTitle("诊断")
            // 闪退现场一没就只剩一句描述。这里给出栈，用户直接复制粘贴就能定位。
            val crash = viewModel.crashLog
            if (crash == null) {
                InfoRow("崩溃记录", "没有记录（最近一次启动正常）")
            } else {
                Text(
                    crash.lineSequence().take(14).joinToString(separator = "\n"),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                        )
                        .padding(10.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppButton(
                        text = "复制栈",
                        onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(crash)) },
                        style = AppButtonStyle.Ghost,
                        icon = Icons.Default.ContentCopy,
                    )
                    AppButton(
                        text = "清除",
                        onClick = { viewModel.clearCrashLog() },
                        style = AppButtonStyle.Ghost,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            SectionTitle("更新")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("启动时自动检查", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "开着时，每次打开 App 去 GitHub 看一眼有没有新版本（一条请求，查不到不提示）。关掉之后只有下面这个按钮会发请求。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = viewModel.autoCheckUpdate,
                    onCheckedChange = { viewModel.toggleAutoCheckUpdate(it) },
                )
            }
            val update = viewModel.updateState
            val context = LocalContext.current
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppButton(
                    text = "检查更新",
                    onClick = { viewModel.checkUpdate() },
                    style = AppButtonStyle.Tonal,
                    icon = Icons.Default.Refresh,
                    enabled = update !is UpdateState.Checking,
                )
                Text(
                    dev.pideck.nativeapp.data.UpdateCenter.describeState(update),
                    style = MaterialTheme.typography.labelMedium,
                    color = when (update) {
                        is UpdateState.Available -> MaterialTheme.colorScheme.primary
                        is UpdateState.Failed -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            // 有新版本才出现这两个出口：想去页面看说明就去页面，想直接装就直接下 APK。
            // 直链指向 Release 附件（CI 签的包），不是 8080 那边的本地包 —— 两者签名不同、不能互相覆盖升级。
            (update as? UpdateState.Available)?.let { available ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppButton(
                        text = "看这一版改了什么",
                        onClick = { openUrl(context, available.release.pageUrl) },
                        style = AppButtonStyle.Ghost,
                    )
                    available.release.apkUrl?.let { apk ->
                        AppButton(
                            text = "直接下 APK",
                            onClick = { openUrl(context, apk) },
                            style = AppButtonStyle.Ghost,
                        )
                    }
                }
            }
            Text(
                "更新源是 GitHub Releases（${UpdateCheck.REPO}）。这里不自动装包：下载完点开系统安装器，覆盖安装即可，数据都在。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )

            Spacer(Modifier.height(12.dp))
            SectionTitle("关于")
            InfoRow("App 版本", "${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）")
            InfoRow("包名", BuildConfig.APPLICATION_ID)
            InfoRow("说明", "这是和 PiDeck 共存的原生客户端：桌面端在跑，这边只做「看 + 发」。")
            Spacer(Modifier.height(18.dp))
            Text(
                "技能、扩展、用量这些是会话级的东西，回桌面端看更清楚。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun formatSyncTime(ts: Long): String {
    if (ts <= 0L) return "尚无记录"
    val now = System.currentTimeMillis()
    val ago = (now - ts) / 1000L
    val relative = when {
        ago < 60 -> "刚刚"
        ago < 3600 -> "${ago / 60} 分钟前"
        ago < 86400 -> "${ago / 3600} 小时前"
        else -> "${ago / 86400} 天前"
    }
    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ts))
    return "$time（$relative）"
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(92.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Suppress("unused")
private val dot = @Composable {
    Surface(modifier = Modifier.size(8.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primary) {}
}

@Suppress("unused")
private val divider = @Composable { HorizontalDivider() }

@Suppress("unused")
private val bg = @Composable { Modifier.background(MaterialTheme.colorScheme.surface) }
