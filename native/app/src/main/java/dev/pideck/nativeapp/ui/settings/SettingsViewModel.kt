package dev.pideck.nativeapp.ui.settings

import dev.pideck.nativeapp.data.attempt
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.pideck.nativeapp.data.CrashLog
import dev.pideck.nativeapp.data.Device
import dev.pideck.nativeapp.data.DeviceRepository
import dev.pideck.nativeapp.data.PideckApi
import dev.pideck.nativeapp.data.Prefs
import dev.pideck.nativeapp.data.StateCache
import dev.pideck.nativeapp.data.SyncHealth
import dev.pideck.nativeapp.data.ThemeMode
import dev.pideck.nativeapp.data.UpdateCenter
import dev.pideck.nativeapp.data.UpdateState
import dev.pideck.nativeapp.watch.LiveSyncWatcher
import dev.pideck.nativeapp.watch.SyncMode
import dev.pideck.nativeapp.watch.SyncPrefs
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DeviceRepository,
    @ApplicationContext private val context: Context,
    private val api: PideckApi,
) : ViewModel() {

    private val deviceId: String = savedStateHandle["deviceId"] ?: ""

    var theme by mutableStateOf(Prefs.theme)
        private set

    var notifyDone by mutableStateOf(Prefs.notifyDone)
        private set

    /** 重启后恢复上次的收起状态（false = 一律全部收起）。 */
    var collapseRestore by mutableStateOf(Prefs.collapseRestore)
        private set

    /** 连续的过程条目要不要合并成「过程组」（桌面端同名开关）。 */
    var processGroupDisplay by mutableStateOf(Prefs.processGroupDisplay)
        private set

    /** 流式对话时要不要自动展开最新那一组。 */
    var expandInterimStream by mutableStateOf(Prefs.expandInterimStream)
        private set

    /** 启动时要不要自动查一次新版。 */
    var autoCheckUpdate by mutableStateOf(Prefs.autoCheckUpdate)
        private set

    /** 检查更新的状态（唯一来源在 [UpdateCenter]，这里只是转给界面看）。 */
    val updateState: UpdateState get() = UpdateCenter.state

    val currentVersion: String get() = UpdateCenter.currentVersion

    var device by mutableStateOf<Device?>(null)
        private set

    var hostVersion by mutableStateOf<String?>(null)
        private set

    var deviceCount by mutableIntStateOf(0)
        private set

    var sessionCount by mutableIntStateOf(0)
        private set

    /** 上一次崩溃的栈（`filesDir/last-crash.txt`）；没有就是 null。声明须在 init 之前。 */
    var crashLog by mutableStateOf<String?>(null)
        private set

    /** 后台实时同步设置：模式与常驻通知开关（由 SyncPrefs 持久化）。 */
    var syncMode by mutableStateOf(SyncPrefs.syncMode)
        private set
    var liveNotification by mutableStateOf(SyncPrefs.liveNotification)
        private set
    var lastSyncAt by mutableLongStateOf(SyncPrefs.lastSyncAt.value)
        private set
    var lastEventAt by mutableLongStateOf(SyncPrefs.lastEventAt.value)
        private set
    var sseConnected by mutableStateOf(SyncPrefs.sseConnected.value)
        private set
    var reconnecting by mutableStateOf(SyncPrefs.reconnecting.value)
        private set
    var degradedReason by mutableStateOf(SyncPrefs.degradedReason.value)
        private set
    var selfTestResult by mutableStateOf<String?>(null)
        private set

    /** 实时模式前台服务 6h/24h 的粗略估算：按进程启动以来累计的常驻同步时间算。 */
    fun fgsBudgetHours(): String {
        val elapsed = System.currentTimeMillis() - LiveSyncWatcher.startedAtMillis
        val hours = TimeUnit.MILLISECONDS.toMinutes(elapsed.coerceAtLeast(0)) / 60.0
        return "%.1f".format(hours)
    }

    fun runConnectionSelfTest() {
        selfTestResult = "测试中…"
        viewModelScope.launch {
            val devices = attempt { repository.devices.first() }.getOrDefault(emptyList())
            if (devices.isEmpty()) {
                selfTestResult = "没有已配对的设备"
                SyncHealth.record(SyncHealth.Kind.Offline, "连接自测：无设备")
                return@launch
            }
            val target = device ?: devices.first()
            val token = repository.tokenOf(target.id)
            val started = System.currentTimeMillis()
            val result = attempt { api.rawGet(target, token, "/api/state") }
            val cost = System.currentTimeMillis() - started
            val ok = result.isSuccess
            selfTestResult = if (ok) {
                "${target.name.ifBlank { target.baseUrl }} 正常（${cost}ms）"
            } else {
                "${target.name.ifBlank { target.baseUrl }} 失败：${result.exceptionOrNull()?.message ?: "未知错误"}"
            }
            SyncHealth.record(
                if (ok) SyncHealth.Kind.Finished else SyncHealth.Kind.Offline,
                "连接自测：${selfTestResult}",
            )
        }
    }

    init {
        // Prefs 的镜像值可能还没读完（Application 里是异步灌的），先取一次再订
        viewModelScope.launch {
            Prefs.awaitLoaded()
            theme = Prefs.themeFlow.first()
            notifyDone = Prefs.notifyFlow.first()
            collapseRestore = Prefs.collapseRestore
            processGroupDisplay = Prefs.processGroupFlow.first()
            expandInterimStream = Prefs.expandInterimFlow.first()
            autoCheckUpdate = Prefs.autoCheckUpdate
        }
        // 后台同步的诊断状态是进程内 StateFlow，进设置页订阅、离开自动随 ViewModel 清掉。
        viewModelScope.launch {
            SyncPrefs.awaitLoaded()
            syncMode = SyncPrefs.syncMode
            liveNotification = SyncPrefs.liveNotification
        }
        viewModelScope.launch { SyncPrefs.syncModeFlow.collectLatest { syncMode = it } }
        viewModelScope.launch { SyncPrefs.liveNotificationFlow.collectLatest { liveNotification = it } }
        viewModelScope.launch { SyncPrefs.lastSyncAt.collectLatest { lastSyncAt = it } }
        viewModelScope.launch { SyncPrefs.lastEventAt.collectLatest { lastEventAt = it } }
        viewModelScope.launch { SyncPrefs.sseConnected.collectLatest { sseConnected = it } }
        viewModelScope.launch { SyncPrefs.reconnecting.collectLatest { reconnecting = it } }
        viewModelScope.launch { SyncPrefs.degradedReason.collectLatest { degradedReason = it } }
        viewModelScope.launch {
            val devices = attempt { repository.devices.first() }.getOrDefault(emptyList())
            deviceCount = devices.size
            // 传进来的 deviceId 找不到时不要静默跳到第一台：设置页会显示别的设备的地址、
            // 用量与会话数，用户还以为自己在看当前设备。宁可空着（界面会显示「未选择设备」）。
            device = devices.firstOrNull { it.id == deviceId }
            val cached = device?.let { StateCache.get(it.id) }
            hostVersion = cached?.version
            sessionCount = cached?.sessions?.size ?: 0
        }
        crashLog = attempt { CrashLog.read(context) }.getOrNull()
    }

    fun clearCrashLog() {
        CrashLog.clear(context)
        crashLog = null
    }

    fun chooseTheme(mode: ThemeMode) {
        theme = mode
        viewModelScope.launch { Prefs.setTheme(context, mode) }
    }

    fun toggleNotifyDone(enabled: Boolean) {
        notifyDone = enabled
        viewModelScope.launch { Prefs.setNotifyDone(context, enabled) }
    }

    fun chooseCollapseRestore(enabled: Boolean) {
        collapseRestore = enabled
        viewModelScope.launch { Prefs.setCollapseRestore(context, enabled) }
    }

    fun chooseProcessGroupDisplay(enabled: Boolean) {
        processGroupDisplay = enabled
        viewModelScope.launch { Prefs.setProcessGroupDisplay(context, enabled) }
    }

    fun chooseExpandInterimStream(enabled: Boolean) {
        expandInterimStream = enabled
        viewModelScope.launch { Prefs.setExpandInterimStream(context, enabled) }
    }

    fun toggleAutoCheckUpdate(enabled: Boolean) {
        autoCheckUpdate = enabled
        viewModelScope.launch { Prefs.setAutoCheckUpdate(context, enabled) }
    }

    /** 手点「检查更新」：不管之前查过什么都重来一次。 */
    fun checkUpdate() {
        viewModelScope.launch { UpdateCenter.check(force = true) }
    }

    fun chooseSyncMode(mode: SyncMode) {
        syncMode = mode
        viewModelScope.launch {
            SyncPrefs.setSyncMode(context, mode)
            LiveSyncWatcher.ensureStarted(context)
        }
    }

    fun toggleLiveNotification(enabled: Boolean) {
        liveNotification = enabled
        viewModelScope.launch {
            SyncPrefs.setLiveNotification(context, enabled)
            LiveSyncWatcher.ensureStarted(context)
        }
    }

    fun clearDegraded() {
        SyncPrefs.clearDegraded()
        degradedReason = null
    }

    fun removeDevice(id: String) {
        viewModelScope.launch { repository.remove(id) }
    }
}
