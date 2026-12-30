package dev.pideck.nativeapp.watch

import dev.pideck.nativeapp.data.attempt
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.ConnectivityManager.NetworkCallback
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.pideck.nativeapp.data.Device
import dev.pideck.nativeapp.data.DeviceRepository
import dev.pideck.nativeapp.data.PendingUiRequest
import dev.pideck.nativeapp.data.PideckApi
import dev.pideck.nativeapp.data.PideckJson
import dev.pideck.nativeapp.data.PideckState
import dev.pideck.nativeapp.data.Prefs
import dev.pideck.nativeapp.data.SyncHealth
import dev.pideck.nativeapp.data.SessionStateStore
import dev.pideck.nativeapp.data.StateFetch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import javax.inject.Inject

/**
 * 后台实时同步（前台服务，`dataSync`）。
 *
 * 双模式：
 * - 实时模式：维护 `/api/events` SSE + 活跃会话 `/api/sessions/:id/stream`，每轮开头调一次
 *   `/api/state`（带 ETag）做对账；不拉 `messages/page`（宿主按轮次分页，一页可能十几 MB），
 *   只把状态摘要、事件时间与事件标记写进 [SyncPrefs]，回前台由 ChatViewModel 做一次小窗口合并刷新。
 * - 省电模式：沿用 12s 轮询 `/api/state`（响应已含 runtimes），只发通知。
 *
 * Android 硬边界（targetSdk 35）：`dataSync` 前台服务 24h 内累计最多 6h，超时系统会调
 * [onTimeout]，此时必须几秒内 `stopSelf()`，否则系统抛 `RemoteServiceException`。降级为
 * 12s 轮询看护 + 通知，并把原因写进 [SyncPrefs.degradedReason] 供设置页诊断。
 * Android 12+ 不允许从后台起前台服务，所以入口在「前台可见时自动启动」。
 * 进程被杀 / 重启 / 断网不可保证秒级实时（不做服务端推送）。
 */
@AndroidEntryPoint
class LiveSyncService : Service() {

    @Inject
    lateinit var api: PideckApi

    @Inject
    lateinit var repository: DeviceRepository

    @Inject
    lateinit var stateStore: SessionStateStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var networkCallback: NetworkCallback? = null
    private var reconnectWake: (() -> Unit)? = null
    /** 本轮至少有一台设备拿到有效 /api/state 或 SSE 连接（决定诊断与退避）。 */
    private var healthyRound = false

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannels(this)
        val notification = Notifications.liveSync(this, "准备同步")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                Notifications.ACTIVE_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(Notifications.ACTIVE_ID, notification)
        }
        registerNetworkCallback()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (job == null) job = scope.launch { syncLoop() }
        // START_STICKY 在进程被系统回收后会把 null intent 重放进来；此时若应用不在前台，
        // Android 12+ 禁止从后台起前台服务，START_STICKY 的重启会直接失败。用 START_NOT_STICKY，
        // 由 PiDeckApp 的前台可见入口负责拉起，避免无谓的重启失败与崩溃计数。
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Android 14+ `dataSync` 前台服务 6h/24h 超时：立刻降级，别让系统强杀并抛异常。 */
    override fun onTimeout(startId: Int, fgsType: Int) {
        SyncPrefs.markDegraded("系统前台服务 6 小时/24 小时上限已到，已降级为省电通知模式")
        SyncHealth.record(SyncHealth.Kind.Degraded, "前台服务 6h/24h 上限")
        SyncPrefs.applyMode(SyncMode.ECO)
        // 降级属用户可见的后台状态变化：让仍在前台的聊天页把待回答提问卡刷新出来。
        SyncPrefs.markEvent()
        stopSelf()
        super.onTimeout(startId, fgsType)
    }

    override fun onDestroy() {
        unregisterNetworkCallback()
        SyncPrefs.sseConnected.value = false
        SyncPrefs.reconnecting.value = false
        scope.cancel()
        super.onDestroy()
    }

    private fun registerNetworkCallback() {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : NetworkCallback() {
            override fun onAvailable(network: Network) {
                // 网络恢复时立刻打断当前退避等待重连，不等下一个 30s 窗口。
                reconnectWake?.invoke()
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    reconnectWake?.invoke()
                }
            }
        }
        attempt { manager.registerDefaultNetworkCallback(callback) }
        networkCallback = callback
    }

    private fun unregisterNetworkCallback() {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return
        networkCallback?.let { callback -> attempt { manager.unregisterNetworkCallback(callback) } }
        networkCallback = null
    }

    private suspend fun syncLoop() {
        val wasRunning = mutableMapOf<String, Boolean>()
        val titles = mutableMapOf<String, String>()
        val etags = mutableMapOf<String, String?>()
        val pendingByDevice = mutableMapOf<String, List<PendingUiRequest>>()
        val lastStateByDevice = mutableMapOf<String, PideckState>()
        val notifiedAsks = mutableSetOf<String>()
        var lastOfflineNoticeAt = 0L
        val startedAt = SystemClock.elapsedRealtime()
        var idlePolls = 0
        var backoff = 1_000L
        var wake: CompletableDeferred<Unit>? = null
        val notifiedStarted = mutableSetOf<String>()
        var lastFinishedNoticeAt = 0L
        reconnectWake = { wake?.complete(Unit) }

        while (true) {
            val nowWall = System.currentTimeMillis()
            try {
                val mode = SyncPrefs.syncMode
                val devices = attempt { repository.devices.first() }.getOrDefault(emptyList())
                var active = 0
                var pollFailed = false
                var streamConnected = false
                healthyRound = false
                val initialRunning = wasRunning.toMap()
                var watchJobs: List<Job> = emptyList()
                var hadReachableDevice = false
                var hadFailedDevice = false
                val reachableDevices = mutableSetOf<String>()

                for (device in devices) {
                    val token = attempt { repository.tokenOf(device.id) }.getOrNull()
                    // 两种模式都要拿一份 /api/state（带 ETag，没变化就是 304）：
                    // ECO 靠它发现提问卡和完成事件；LIVE 靠它做启动对账与 ETag 保活。
                    val stateFetch = attempt {
                        withTimeout(8_000) { api.state(device, token, etags[device.id]) }
                    }.getOrNull()
                    if (stateFetch is StateFetch.Fresh) {
                        hadReachableDevice = true
                        healthyRound = true
                        reachableDevices += device.id
                        etags[device.id] = stateFetch.etag
                        pendingByDevice[device.id] = stateFetch.state.pendingUiRequests
                        lastStateByDevice[device.id] = stateFetch.state
                        stateStore.put(device.id, stateFetch.state)
                        stateFetch.state.sessions.forEach { session ->
                            session.title.takeIf { it.isNotBlank() }?.let {
                                titles["${device.id}|${session.id}"] = it
                            }
                        }
                        SyncPrefs.markSync()
                    } else if (stateFetch is StateFetch.NotModified) {
                        hadReachableDevice = true
                        healthyRound = true
                        reachableDevices += device.id
                        SyncPrefs.markSync()
                    } else {
                        hadFailedDevice = true
                    }
                    val pending = pendingByDevice[device.id].orEmpty()

                    if (mode == SyncMode.LIVE) {
                        // 实时模式：SSE 是长期流，必须并发挂起、每轮只跑一个窗口（30s），
                        // 否则持续的 state 帧会让 withTimeout 永远不触发，/api/state 对账、
                        // 活跃会话流、通知与常驻通知更新都被阻塞。
                        val streams = mutableListOf(SseSubscription("events"))
                        val sessionIds = lastStateByDevice[device.id]?.runtimes.orEmpty()
                            .filter { it.status == "running" || it.status == "busy" }
                            .map { it.sessionId }.distinct() +
                            pending.map { it.sessionId }.distinct()
                        sessionIds.take(3).forEach { streams += SseSubscription("session:$it", it) }
                        watchJobs = watchJobs + streams.map { sub ->
                            scope.launch {
                                val flow: Flow<Any> = if (sub.sessionId == null) {
                                    api.stateEvents(device, token)
                                } else {
                                    api.sessionStream(device, token, sub.sessionId)
                                }
                                var gotFrame = false
                                try {
                                    withTimeout(LIVE_STREAM_WINDOW_MS) {
                                        flow.collect { frame ->
                                            gotFrame = true
                                            healthyRound = true
                                            hadReachableDevice = true
                                            SyncPrefs.markEvent(missed = !RunWatcher.appVisible)
                                            SyncPrefs.markSync()
                                            if (frame is String) {
                                                handleStateFrame(
                                                    device,
                                                    frame,
                                                    titles,
                                                    etags,
                                                    pendingByDevice,
                                                    lastStateByDevice,
                                                )
                                            }
                                        }
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    Log.w("PiDeckLiveSync", "${sub.label} 断开：${e::class.java.simpleName}: ${e.message}")
                                } finally {
                                    if (gotFrame) streamConnected = true else pollFailed = true
                                }
                            }
                        }
                    }
                }

                // 等待本轮并发 SSE 窗口结束；wake 触发（网络切换）时提前打断，立即重连。
                // ECO 模式没有 SSE 订阅，不必等 30s 窗口，否则轮询间隔会变成 30s + 12s。
                if (mode == SyncMode.LIVE && watchJobs.isNotEmpty()) {
                    wake = CompletableDeferred()
                    withTimeoutOrNull(LIVE_STREAM_WINDOW_MS) { wake?.await() }
                    wake = null
                    watchJobs.forEach { it.cancel() }
                    runCatching { withContext(NonCancellable) { watchJobs.forEach { it.join() } } }
                } else if (mode == SyncMode.LIVE) {
                    watchJobs.forEach { it.cancel() }
                }
                if (mode == SyncMode.LIVE) {
                    SyncPrefs.sseConnected.value = streamConnected
                }

                // 提问卡通知与「开始运行」统一在这里发一次（LIVE / ECO 共用，避免重复推送）。
                // 通知开关由 Prefs.notifyDone 统一控制；常驻同步通知是前台服务必需，不受它影响。
                if (!RunWatcher.appVisible && Prefs.notifyDone) {
                    for ((deviceId, asks) in pendingByDevice) {
                        for (ask in asks) {
                            val askKey = "$deviceId|${ask.sessionId}|${ask.requestId}"
                            if (!notifiedAsks.add(askKey)) continue
                            attempt {
                                Notifications.question(
                                    this,
                                    deviceId,
                                    ask.sessionId,
                                    titles["$deviceId|${ask.sessionId}"].orEmpty(),
                                    ask.title,
                                )
                            }
                        }
                    }
                }

                // 实时模式的运行态统一走 /api/state 快照：找出这轮从 running 变 idle 的会话发通知。
                if (mode == SyncMode.LIVE) {
                    for (device in devices) {
                        val pendingSessions = pendingByDevice[device.id].orEmpty().map { it.sessionId }.toSet()
                        val currentRunning = lastStateByDevice[device.id]?.runtimes.orEmpty()
                            .filter { it.status == "running" || it.status == "busy" }
                            .map { "${device.id}|${it.sessionId}" }.toSet()
                        for (key in initialRunning.keys) {
                            if (initialRunning[key] == true && key !in currentRunning) {
                                val sessionId = key.substringAfter("|")
                                val waitingForAnswer = sessionId in pendingSessions
                                val turnFailed = lastStateByDevice[device.id]?.sessions
                                    ?.firstOrNull { it.id == sessionId }?.status == "error"
                                if (!waitingForAnswer && !RunWatcher.appVisible && Prefs.notifyDone) {
                                    attempt {
                                        Notifications.finished(
                                            this,
                                            device.id,
                                            sessionId,
                                            titles[key].orEmpty(),
                                            failed = turnFailed,
                                        )
                                    }
                                }
                                if (!waitingForAnswer && nowWall - lastFinishedNoticeAt > FINISHED_NOTICE_COOLDOWN_MS) {
                                    lastFinishedNoticeAt = nowWall
                                    SyncHealth.record(
                                        if (turnFailed) SyncHealth.Kind.Failed else SyncHealth.Kind.Finished,
                                        titles[key].orEmpty().ifBlank { sessionId },
                                    )
                                }
                            }
                        }
                        for (runtime in lastStateByDevice[device.id]?.runtimes.orEmpty()) {
                            val key = device.id + "|" + runtime.sessionId
                            wasRunning[key] = runtime.status == "running" || runtime.status == "busy"
                        }
                    }
                }

                // ECO 模式：/api/state 已经带回了 runtimes，不必再单独轮询 /api/sessions/runtimes。
                if (mode == SyncMode.ECO) {
                    for (device in devices) {
                        val runtimes = lastStateByDevice[device.id]?.runtimes.orEmpty()
                        val pendingSessions = pendingByDevice[device.id].orEmpty().map { it.sessionId }.toSet()
                        for (runtime in runtimes) {
                            val key = device.id + "|" + runtime.sessionId
                            val running = runtime.status == "running" || runtime.status == "busy"
                            if (running) active++
                            if (wasRunning[key] == true && !running) {
                                val waitingForAnswer = runtime.sessionId in pendingSessions
                                val turnFailed = lastStateByDevice[device.id]?.sessions
                                    ?.firstOrNull { it.id == runtime.sessionId }
                                    ?.status == "error"
                                if (!waitingForAnswer && !RunWatcher.appVisible && Prefs.notifyDone) {
                                    val titleKey = "${device.id}|${runtime.sessionId}"
                                    titles[titleKey]?.let { title ->
                                        attempt {
                                            Notifications.finished(
                                                this,
                                                device.id,
                                                runtime.sessionId,
                                                title,
                                                failed = turnFailed,
                                            )
                                        }
                                    }
                                }
                                if (!waitingForAnswer && nowWall - lastFinishedNoticeAt > FINISHED_NOTICE_COOLDOWN_MS) {
                                    lastFinishedNoticeAt = nowWall
                                    SyncHealth.record(
                                        if (turnFailed) SyncHealth.Kind.Failed else SyncHealth.Kind.Finished,
                                        titles["${device.id}|${runtime.sessionId}"].orEmpty().ifBlank { runtime.sessionId },
                                    )
                                }
                                wasRunning.remove(key)
                            } else {
                                wasRunning[key] = running
                            }
                        }
                    }
                }

                // 已从 runtimes 列表里消失的旧 key 清掉，否则 LIVE 模式每轮都会对同一个
                // 消失的会话重复发「回复完成」，ECO 模式也会永久留着僵尸 running 状态。
                val liveRuntimeKeys = buildSet {
                    for (deviceId in reachableDevices) {
                        for (runtime in lastStateByDevice[deviceId]?.runtimes.orEmpty()) {
                            add("$deviceId|${runtime.sessionId}")
                        }
                    }
                }
                wasRunning.keys.removeAll { key ->
                    key.substringBefore("|") in reachableDevices && key !in liveRuntimeKeys
                }

                // 「开始运行」必须在 wasRunning 用本轮 /api/state 更新之后再判定，
                // 否则 initialRunning 与 wasRunning 完全相同，永远不会发通知。
                if (!RunWatcher.appVisible && Prefs.notifyDone) {
                    for ((key, running) in wasRunning) {
                        if (!running || key in initialRunning || !notifiedStarted.add(key)) continue
                        val deviceId = key.substringBefore("|")
                        val sessionId = key.substringAfter("|")
                        val title = titles[key].orEmpty().ifBlank { "会话" }
                        attempt {
                            Notifications.status(
                                this,
                                deviceId,
                                sessionId,
                                title,
                                SyncHealth.Kind.Started,
                                "任务已开始运行",
                            )
                        }
                    }
                }
                notifiedStarted.retainAll { wasRunning[it] == true }

                if (hadReachableDevice && hadFailedDevice && nowWall - lastOfflineNoticeAt > OFFLINE_NOTICE_COOLDOWN_MS) {
                    lastOfflineNoticeAt = nowWall
                    SyncHealth.record(SyncHealth.Kind.Offline, "部分设备未响应")
                }

                val liveAskKeys = buildSet {
                    for ((deviceId, asks) in pendingByDevice) {
                        for (ask in asks) add("$deviceId|${ask.sessionId}|${ask.requestId}")
                    }
                }
                notifiedAsks.retainAll(liveAskKeys)

                val runningCount = lastStateByDevice.values.sumOf { state ->
                    state.runtimes.count { it.status == "running" || it.status == "busy" }
                }
                attempt {
                    getSystemService(android.app.NotificationManager::class.java)
                        ?.notify(Notifications.ACTIVE_ID, Notifications.liveSync(this, descriptor(mode, runningCount)))
                }

                if (mode == SyncMode.ECO) {
                    SyncPrefs.sseConnected.value = false
                }

                if (!pollFailed && healthyRound) {
                    backoff = 1_000L
                    SyncPrefs.reconnecting.value = false
                } else {
                    SyncPrefs.reconnecting.value = true
                    if (hadFailedDevice && nowWall - lastOfflineNoticeAt > OFFLINE_NOTICE_COOLDOWN_MS) {
                        lastOfflineNoticeAt = nowWall
                        SyncHealth.record(SyncHealth.Kind.Offline, "连接失败，退避重连中")
                    }
                    backoff = (backoff * 2).coerceAtMost(30_000L)
                    val waitMs = backoff + Random.nextLong(0, 500L)
                    wake = CompletableDeferred()
                    withTimeoutOrNull(waitMs) { wake?.await() }
                    wake = null
                }

                idlePolls = when {
                    pollFailed || !healthyRound -> idlePolls
                    active == 0 && runningCount == 0 -> idlePolls + 1
                    else -> 0
                }
                val alive = SystemClock.elapsedRealtime() - startedAt
                if (mode == SyncMode.ECO && idlePolls >= 3 && alive > 90_000) {
                    stopSelf()
                    return
                }
                if (mode == SyncMode.ECO) {
                    wake = CompletableDeferred()
                    withTimeoutOrNull(POLL_INTERVAL_MS) { wake?.await() }
                    wake = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w("PiDeckLiveSync", "同步失败：${e::class.java.simpleName}: ${e.message}")
                SyncPrefs.reconnecting.value = true
                backoff = (backoff * 2).coerceAtMost(30_000L)
                val waitMs = backoff + Random.nextLong(0, 500L)
                wake = CompletableDeferred()
                withTimeoutOrNull(waitMs) { wake?.await() }
                wake = null
            }
        }
    }

    private data class SseSubscription(val label: String, val sessionId: String? = null)

    /** `/api/events` 的 state 帧就是一份完整 `/api/state`；只写摘要，不碰消息正文。 */
    private fun handleStateFrame(
        device: Device,
        raw: String,
        titles: MutableMap<String, String>,
        etags: MutableMap<String, String?>,
        pendingByDevice: MutableMap<String, List<PendingUiRequest>>,
        lastStateByDevice: MutableMap<String, PideckState>,
    ) {
        val state = attempt { PideckJson.decodeFromString(PideckState.serializer(), raw) }.getOrNull()
            ?: return
        pendingByDevice[device.id] = state.pendingUiRequests
        lastStateByDevice[device.id] = state
        stateStore.put(device.id, state)
        state.sessions.forEach { session ->
            session.title.takeIf { it.isNotBlank() }?.let { titles["${device.id}|${session.id}"] = it }
        }
        // /api/events 的帧没有 ETag，清掉旧值让下一次 /api/state 对账能拿新 ETag。
        etags[device.id] = null
    }

    private fun descriptor(mode: SyncMode, running: Int): String = when (mode) {
        SyncMode.LIVE -> if (running > 0) "实时同步中 · $running 个会话在跑" else "实时同步中 · 等待任务"
        SyncMode.ECO -> if (running > 0) "$running 个会话在等回复" else "正在等回复"
    }

    private companion object {
        const val POLL_INTERVAL_MS = 12_000L
        /** 实时模式每轮 SSE 窗口：到点重连，避免长连接被 NAT 静默掐断后无感知。 */
        const val LIVE_STREAM_WINDOW_MS = 30_000L
        const val OFFLINE_NOTICE_COOLDOWN_MS = 120_000L
        const val FINISHED_NOTICE_COOLDOWN_MS = 1_000L
    }
}
