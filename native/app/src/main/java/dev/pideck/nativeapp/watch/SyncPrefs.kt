package dev.pideck.nativeapp.watch

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.syncPrefsStore by preferencesDataStore("pideck_sync_prefs")

/** 后台同步模式：省电（12s 轮询只通知）/ 实时（常驻服务 + SSE）。 */
enum class SyncMode(val id: String, val label: String) {
    ECO("eco", "省电通知模式"),
    LIVE("live", "实时同步模式"),
    ;

    companion object {
        fun parse(raw: String?): SyncMode = entries.firstOrNull { it.id == raw } ?: ECO
    }
}

/** 常驻通知开关：Android 上前台服务必须有可见通知，关掉就等于关掉实时同步。 */
internal val KEY_LIVE_NOTIFICATION = booleanPreferencesKey("live_notification")
internal val KEY_SYNC_MODE = stringPreferencesKey("sync_mode")

/**
 * 后台实时同步的偏好与轻量诊断状态。
 *
 * 只存开关和状态摘要（时间 / SSE / 事件标记），**不存消息正文**：
 * 聊天正文可能几十 MB，落盘既慢又占空间，而且回前台要按服务端最新页对齐，
 * 缓存正文反而容易显示旧内容。
 *
 * 默认值：省电模式、常驻通知开（切到实时模式时用户已经知道会有常驻通知）。
 */
object SyncPrefs {
    @Volatile
    var syncMode: SyncMode = SyncMode.ECO
        private set

    @Volatile
    var liveNotification: Boolean = true
        private set

    val syncModeFlow = MutableStateFlow(SyncMode.ECO)
    val liveNotificationFlow = MutableStateFlow(true)

    /** 诊断状态（进程内即可，重启后从 0 开始）。 */
    val lastSyncAt = MutableStateFlow(0L)
    val lastEventAt = MutableStateFlow(0L)
    val sseConnected = MutableStateFlow(false)
    val reconnecting = MutableStateFlow(false)
    val degradedReason = MutableStateFlow<String?>(null)
    val missedEvents = MutableStateFlow(false)
    val activeSessionId = MutableStateFlow<String?>(null)

    /** onTimeout / 降级时同步改掉内存镜像（DataStore 落盘在协程里做）。 */
    fun applyMode(mode: SyncMode) {
        syncMode = mode
        syncModeFlow.value = mode
    }

    private var loaded = false
    private val loadedFlow = MutableStateFlow(false)

    fun load(context: Context, scope: CoroutineScope) {
        if (loaded) return
        loaded = true
        scope.launch {
            context.syncPrefsStore.data.collectLatest { data ->
                val mode = SyncMode.parse(data[KEY_SYNC_MODE])
                val notification = data[KEY_LIVE_NOTIFICATION] ?: true
                syncMode = mode
                liveNotification = notification
                syncModeFlow.value = mode
                liveNotificationFlow.value = notification
                loadedFlow.value = true
            }
        }
    }

    suspend fun setSyncMode(context: Context, mode: SyncMode) {
        syncMode = mode
        syncModeFlow.value = mode
        context.syncPrefsStore.edit { it[KEY_SYNC_MODE] = mode.id }
    }

    suspend fun setLiveNotification(context: Context, enabled: Boolean) {
        liveNotification = enabled
        liveNotificationFlow.value = enabled
        context.syncPrefsStore.edit { it[KEY_LIVE_NOTIFICATION] = enabled }
    }

    fun markSync(now: Long = System.currentTimeMillis()) {
        lastSyncAt.value = now
    }

    fun markEvent(now: Long = System.currentTimeMillis(), missed: Boolean = true) {
        lastEventAt.value = now
        if (missed) missedEvents.value = true
    }

    /** 回前台读完缓存后调用，避免重复小窗口刷新。 */
    fun consumeMissedEvents(): Boolean {
        val missed = missedEvents.value
        missedEvents.value = false
        return missed
    }

    /** 服务 onTimeout / 降级时记一条用户可见的原因。 */
    fun markDegraded(reason: String) {
        degradedReason.value = reason
        sseConnected.value = false
        reconnecting.value = false
    }

    fun clearDegraded() {
        degradedReason.value = null
    }

    suspend fun awaitLoaded() {
        loadedFlow.first { it }
    }
}
