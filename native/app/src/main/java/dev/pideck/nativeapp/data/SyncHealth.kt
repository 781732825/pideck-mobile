package dev.pideck.nativeapp.data

/**
 * 后台通知与同步健康诊断（纯进程内，不存消息正文）。
 *
 * 只在服务真正发出通知 / 检测到连接变化时追加，保留最近 12 条，
 * 供设置页「诊断」与「复制诊断」查看，替代翻 logcat。
 */
object SyncHealth {
    enum class Kind(val label: String) {
        Started("开始运行"),
        Ask("等待你回答"),
        Finished("回复完成"),
        Failed("异常停止"),
        Offline("连接异常"),
        Degraded("降级"),
    }

    data class Event(val at: Long, val kind: Kind, val detail: String)

    private const val MAX_EVENTS = 12
    private val events = mutableListOf<Event>()
    private var batteryOptimized: Boolean? = null

    @Synchronized
    fun record(kind: Kind, detail: String = "", now: Long = System.currentTimeMillis()) {
        events.add(0, Event(now, kind, detail))
        if (events.size > MAX_EVENTS) {
            // 只删尾部多余项：不能用 removeAll(drop().toSet())，否则同时间戳同内容的重复事件会被多删。
            events.subList(MAX_EVENTS, events.size).clear()
        }
    }

    @Synchronized
    fun snapshot(): List<Event> = events.toList()

    @Synchronized
    fun clear() {
        events.clear()
    }

    @Synchronized
    fun setBatteryOptimized(optimized: Boolean?) {
        batteryOptimized = optimized
    }

    @Synchronized
    fun batteryOptimized(): Boolean? = batteryOptimized

    /** 电池优化开启会让后台轮询和 FGS 更容易被系统限制，诊断里明确提示。 */
    @Synchronized
    fun batteryHint(): String = when (batteryOptimized) {
        true -> "已开启（建议加入白名单）"
        false -> "已关闭"
        null -> "未检测"
    }
}
