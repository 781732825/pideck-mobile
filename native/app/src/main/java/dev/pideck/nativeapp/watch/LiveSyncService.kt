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
import dev.pideck.nativeapp.data.SessionStateStore
import dev.pideck.nativeapp.data.StateFetch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import javax.inject.Inject

/**
 * 后台实时同步（前台服务，`dataSync`）。
 *
 * 双模式：
 * - 实时模式：维护 `/api/events` SSE + 活跃会话 `/api/sessions/:id/stream`，`/api/state`
 *   ETag 30s 对账；不拉 `messages/page`（宿主按轮次分页，一页可能十几 MB），只把状态摘要、
 *   事件时间与事件标记写进 [SyncPrefs]，回前台由 ChatViewModel 做一次小窗口合并刷新。
 * - 省电模式：沿用 12s 轮询 `/api/state` + `/api/sessions/runtimes`，只发通知。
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
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Android 14+ `dataSync` 前台服务 6h/24h 超时：立刻降级，别让系统强杀并抛异常。 */
    override fun onTimeout(startId: Int, fgsType: Int) {
        SyncPrefs.markDegraded("系统前台服务 6 小时/24 小时上限已到，已降级为省电通知模式")
        SyncPrefs.applyMode(SyncMode.ECO)
        LiveSyncWatcher.startEco(this)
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
        val startedAt = SystemClock.elapsedRealtime()
        var idlePolls = 0
        var backoff = 1_000L
        var failures = 0
        var wake: CompletableDeferred<Unit>? = null
        reconnectWake = { wake?.complete(Unit) }

        while (true) {
            try {
                val mode = SyncPrefs.syncMode
                val devices = attempt { repository.devices.first() }.getOrDefault(emptyList())
                var active = 0
                var pollFailed = false
                var streamConnected = false
                val initialRunning = wasRunning.toMap()

                for (device in devices) {
                    val token = attempt { repository.tokenOf(device.id) }.getOrNull()
                    if (mode == SyncMode.ECO) {
                        val stateFetch = attempt {
                            withTimeout(8_000) { api.state(device, token, etags[device.id]) }
                        }.getOrNull()
                        if (stateFetch is StateFetch.Fresh) {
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
                        }
                    }
                    val pending = pendingByDevice[device.id].orEmpty()
                    val pendingSessions = pending.map { it.sessionId }.toSet()

                    if (!RunWatcher.appVisible && Prefs.notifyDone) {
                        for (ask in pending) {
                            val askKey = "${device.id}|${ask.sessionId}|${ask.requestId}"
                            if (!notifiedAsks.add(askKey)) continue
                            attempt {
                                Notifications.question(
                                    this,
                                    device.id,
                                    ask.sessionId,
                                    titles["${device.id}|${ask.sessionId}"].orEmpty(),
                                    ask.title,
                                )
                            }
                        }
                    }

                    if (mode == SyncMode.LIVE) {
                        // 实时模式：订阅 /api/events，收到帧就写事件标记与轻量状态；
                        // 与 /api/state 的 ETag 对账分开做，避免事件帧的 collect 把轮询卡住。
                        var gotFrame = false
                        var liveConnected = false
                        attempt {
                            withTimeout(20_000) {
                                api.stateEvents(device, token).collect { raw ->
                                    gotFrame = true
                                    liveConnected = true
                                    failures = 0
                                    SyncPrefs.markEvent(missed = !RunWatcher.appVisible)
                                    SyncPrefs.markSync()
                                    handleStateFrame(device, raw, titles, etags, pendingByDevice, lastStateByDevice)
                                }
                            }
                        }
                        if (!gotFrame) pollFailed = true
                        streamConnected = streamConnected || liveConnected
                        if (streamConnected) {
                            val reconcile = attempt {
                                withTimeout(8_000) { api.state(device, token, etags[device.id]) }
                            }.getOrNull()
                            if (reconcile is StateFetch.Fresh && reconcile.etag != null) {
                                etags[device.id] = reconcile.etag
                                pendingByDevice[device.id] = reconcile.state.pendingUiRequests
                                lastStateByDevice[device.id] = reconcile.state
                                stateStore.put(device.id, reconcile.state)
                                reconcile.state.sessions.forEach { session ->
                                    session.title.takeIf { it.isNotBlank() }?.let {
                                        titles["${device.id}|${session.id}"] = it
                                    }
                                }
                                SyncPrefs.markSync()
                            }
                        }
                        // 后台实时同步：活跃会话也挂一条 /api/sessions/:id/stream，
                        // 收到回复帧就记事件标记，回前台可据此做小窗口合并刷新。
                        val sessionIds = lastStateByDevice[device.id]?.runtimes.orEmpty()
                            .filter { it.status == "running" || it.status == "busy" }
                            .map { it.sessionId }.distinct() +
                            pendingByDevice[device.id].orEmpty().map { it.sessionId }.distinct()
                        var streamFailure = false
                        for (sessionId in sessionIds.take(3)) {
                            var streamed = false
                            attempt {
                                withTimeout(20_000) {
                                    api.sessionStream(device, token, sessionId).collect { frame ->
                                        streamed = true
                                        streamConnected = true
                                        SyncPrefs.markEvent(missed = !RunWatcher.appVisible)
                                        SyncPrefs.markSync()
                                    }
                                }
                            }
                            if (!streamed) streamFailure = true
                        }
                        if (streamFailure) pollFailed = true
                        SyncPrefs.activeSessionId.value = sessionIds.firstOrNull()
                        // 实时模式的运行态统一走 /api/state 快照：找出这轮从 running 变 idle 的会话发通知。
                        if (!RunWatcher.appVisible && Prefs.notifyDone) {
                            val currentRunning = lastStateByDevice[device.id]?.runtimes.orEmpty()
                                .filter { it.status == "running" || it.status == "busy" }
                                .map { "${device.id}|${it.sessionId}" }.toSet()
                            for (key in initialRunning.keys) {
                                if (initialRunning[key] == true && key !in currentRunning) {
                                    val sessionId = key.substringAfter("|")
                                    val waitingForAnswer = sessionId in pendingSessions
                                    val turnFailed = lastStateByDevice[device.id]?.sessions
                                        ?.firstOrNull { it.id == sessionId }?.status == "error"
                                    if (!waitingForAnswer) {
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
                                }
                            }
                        }
                        for (runtime in lastStateByDevice[device.id]?.runtimes.orEmpty()) {
                            val key = device.id + "|" + runtime.sessionId
                            wasRunning[key] = runtime.status == "running" || runtime.status == "busy"
                        }
                        val notifyPending = pendingByDevice[device.id].orEmpty()
                        if (!RunWatcher.appVisible && Prefs.notifyDone) {
                            for (ask in notifyPending) {
                                val askKey = "${device.id}|${ask.sessionId}|${ask.requestId}"
                                if (!notifiedAsks.add(askKey)) continue
                                attempt {
                                    Notifications.question(
                                        this,
                                        device.id,
                                        ask.sessionId,
                                        titles["${device.id}|${ask.sessionId}"].orEmpty(),
                                        ask.title,
                                    )
                                }
                            }
                        }
                    } else {
                        val runtimes = attempt {
                            withTimeout(8_000) { api.runtimes(device, token) }
                        }.getOrNull()
                        if (runtimes == null) {
                            pollFailed = true
                            continue
                        }
                        stateStore.putRuntimes(device.id, runtimes)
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
                                    val title = titles[titleKey]
                                        ?: attempt { titleOf(device, token, runtime.sessionId) }.getOrNull()
                                    if (!title.isNullOrBlank()) titles[titleKey] = title
                                    attempt {
                                        Notifications.finished(
                                            this,
                                            device.id,
                                            runtime.sessionId,
                                            title.orEmpty(),
                                            failed = turnFailed,
                                        )
                                    }
                                }
                                wasRunning.remove(key)
                            } else {
                                wasRunning[key] = running
                            }
                        }
                    }
                }

                val liveAskKeys = buildSet {
                    for ((deviceId, asks) in pendingByDevice) {
                        for (ask in asks) add("$deviceId|${ask.sessionId}|${ask.requestId}")
                    }
                }
                notifiedAsks.retainAll(liveAskKeys)

                SyncPrefs.sseConnected.value = mode == SyncMode.LIVE && streamConnected
                val runningCount = lastStateByDevice.values.sumOf { state ->
                    state.runtimes.count { it.status == "running" || it.status == "busy" }
                }
                attempt {
                    getSystemService(android.app.NotificationManager::class.java)
                        ?.notify(Notifications.ACTIVE_ID, Notifications.liveSync(this, descriptor(mode, runningCount)))
                }

                if (!pollFailed) {
                    failures = 0
                    backoff = 1_000L
                    SyncPrefs.reconnecting.value = false
                } else {
                    failures += 1
                    SyncPrefs.reconnecting.value = true
                    backoff = (backoff * 2).coerceAtMost(30_000L)
                    val waitMs = backoff + Random.nextLong(0, 500L)
                    wake = CompletableDeferred()
                    withTimeoutOrNull(waitMs) { wake?.await() }
                    wake = null
                }

                idlePolls = when {
                    pollFailed -> idlePolls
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
                if (e is CancellationException) throw e
                Log.w("PiDeckLiveSync", "同步失败：${e::class.java.simpleName}: ${e.message}")
                failures += 1
                SyncPrefs.reconnecting.value = true
                backoff = (backoff * 2).coerceAtMost(30_000L)
                val waitMs = backoff + Random.nextLong(0, 500L)
                wake = CompletableDeferred()
                withTimeoutOrNull(waitMs) { wake?.await() }
                wake = null
            }
        }
    }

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

    /** 会话标题兜底：拿不到 `/api/state` 时用（正常路径上标题已经随 state 一起拿到了）。 */
    private suspend fun titleOf(device: Device, token: String?, sessionId: String): String? {
        val state = PideckJson.decodeFromString(PideckState.serializer(), api.rawGet(device, token, "/api/state"))
        return state.sessions.firstOrNull { it.id == sessionId }?.title
    }

    private companion object {
        const val POLL_INTERVAL_MS = 12_000L
    }
}
