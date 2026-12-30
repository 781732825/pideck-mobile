package dev.pideck.nativeapp.watch

import dev.pideck.nativeapp.data.attempt
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 后台同步入口 + App 前后台可见性。
 *
 * 双模式（[SyncPrefs.syncMode]）：
 * - 省电（默认）：12s 轮询 `/api/state`（带 ETag，304 不带 body），只发通知（[LiveSyncService] 的 ECO 模式）。
 * - 实时：常驻 `LiveSyncService`，维护 `/api/events` SSE 与状态摘要，回前台秒渲染。
 *
 * 前台可见时启动（Android 12+ 不允许后台启动前台服务）。实时模式 6h/24h 超时由
 * [LiveSyncService.onTimeout] 降级回省电模式，并记一条诊断原因。
 */
object LiveSyncWatcher {

    @Volatile
    var appVisible: Boolean = true
        internal set

    /** 进程启动时间：设置页用它估算 dataSync 前台服务 6h/24h 额度的已用时长。 */
    val startedAtMillis: Long = System.currentTimeMillis()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 由 PiDeckApp 的 ProcessLifecycleOwner.onStart 调用：前台可见时按模式自动启动。 */
    fun onForeground(context: Context) {
        appVisible = true
        ensureStarted(context)
    }

    /** 由 PiDeckApp 的 ProcessLifecycleOwner.onStop 调用：后台时确保按当前模式有看护。 */
    fun onBackground(context: Context) {
        appVisible = false
        ensureStarted(context)
    }

    /** 设置页切换模式时调用：立刻按新模式重建服务。 */
    fun ensureStarted(context: Context) {
        scope.launch {
            SyncPrefs.awaitLoaded()
            val mode = SyncPrefs.syncMode
            when (mode) {
                SyncMode.LIVE -> {
                    if (!SyncPrefs.liveNotification) {
                        // 通知被关掉时不能启动没有可见通知的 FGS：退回省电模式。
                        SyncPrefs.applyMode(SyncMode.ECO)
                        SyncPrefs.markDegraded("常驻通知已关闭，已退回省电通知模式")
                        startEco(context)
                        return@launch
                    }
                    SyncPrefs.clearDegraded()
                    startService(context, LiveSyncService::class.java)
                }
                SyncMode.ECO -> startEco(context)
            }
        }
    }

    /** 降级到 12s 轮询看护（运行中的 LiveSyncService 内部直接切到 ECO，不必另起服务）。 */
    fun startEco(context: Context) {
        SyncPrefs.sseConnected.value = false
        SyncPrefs.reconnecting.value = false
        startService(context, LiveSyncService::class.java)
    }

    fun start(context: Context) = ensureStarted(context)

    fun stop(context: Context) {
        attempt { context.stopService(Intent(context, LiveSyncService::class.java)) }
        attempt { context.stopService(Intent(context, RunWatchService::class.java)) }
    }

    private fun startService(context: Context, clazz: Class<*>) {
        val intent = Intent(context, clazz)
        attempt { ContextCompat.startForegroundService(context, intent) }
            .exceptionOrNull()
            ?.let { Log.w("PiDeckSync", "后台服务启动失败（多半是后台启动限制）", it) }
    }
}
