package dev.pideck.nativeapp.ui.chat

import dev.pideck.nativeapp.data.TimelineItem

/**
 * 聊天历史窗口的合并/跳过策略（对齐网页版 reconcileHistoryWindow / decideHistorySnapshotApplication）。
 *
 * 宿主 0.14.5 的 messages/page 按「用户轮次」截断，pageSize=1 也可能返回上千条原始消息；
 * 整页替换既慢又会冲掉用户已经翻出来的更早历史，流式期间还会把刚发的气泡闪没。
 * 这里只保留一个有上限的窗口，按消息 key 去重合并，并在响应明显倒退时跳过替换。
 */
internal object HistoryWindow {

    /** 用最新一页更新当前窗口：保留已加载的更早前缀，按 key 去重，按软上限裁掉最早部分。 */
    fun mergeLatest(
        existing: List<TimelineItem>,
        incoming: List<TimelineItem>,
        cap: Int,
    ): List<TimelineItem> {
        if (incoming.isEmpty()) return capList(existing, cap)
        val incomingKeys = incoming.mapTo(HashSet()) { it.key }
        // 已翻出的更早历史（落在本次响应之前的那一段）要保住，不被最新一页抹掉。
        val olderPrefix = existing.takeWhile { it.key !in incomingKeys }
        val prefixKeys = olderPrefix.mapTo(HashSet()) { it.key }
        // 本地气泡（local-...）等不在服务端页里的条目留在末尾。
        val tail = existing.filter { it.key !in incomingKeys && it.key !in prefixKeys }
        return capList(olderPrefix + incoming + tail, cap)
    }

    /** 向上翻页：把更早一页接在窗口前面，超出上限时只保留紧邻当前窗口的那部分更早消息。 */
    fun prependOlder(
        existing: List<TimelineItem>,
        older: List<TimelineItem>,
        cap: Int,
    ): List<TimelineItem> {
        if (older.isEmpty()) return capList(existing, cap)
        val existingKeys = existing.mapTo(HashSet()) { it.key }
        val fresh = older.filter { it.key !in existingKeys }
        val room = (cap - existing.size).coerceAtLeast(0)
        return capList(fresh.takeLast(room) + existing, cap)
    }

    /**
     * 该不该忽略这次刷新（网页版同款保守判断）：
     * - 屏幕上确实有未完成的实时气泡时，历史落盘可能滞后，别用旧快照盖掉实时内容；
     *   （注意：不能拿 calling 方的 `sending` 当流式判据 —— `send()` 的收尾补拉发生在
     *   `sending = false` 之前，拿它判断会把最关键的落盘消息整页拦掉。）
     * - 已翻出更早历史、但这次响应和当前窗口没有交集，说明不是同一段窗口，别硬拼；
     * - 响应比上次最新页更短且 total 没有前进，说明是旧快照。
     *   （不能拿整个 300 条窗口比长度：首屏 pageSize=1 的最新页几乎永远比窗口短，会误拦。）
     */
    fun shouldSkip(
        existing: List<TimelineItem>,
        incoming: List<TimelineItem>,
        total: Int,
        previousTotal: Int,
        streaming: Boolean,
        hasOlder: Boolean,
        previousPageSize: Int = 0,
        force: Boolean = false,
    ): Boolean {
        if (force) return false
        if (existing.isEmpty() || incoming.isEmpty()) return false
        if (streaming) return true
        val existingKeys = existing.mapTo(HashSet()) { it.key }
        val overlap = incoming.count { it.key in existingKeys }
        if (hasOlder && overlap == 0) return true
        val serverKeys = incoming.filter { !it.key.startsWith("local-") }
        val baseline = if (previousPageSize > 0) previousPageSize
        else existing.count { !it.key.startsWith("local-") }
        if (serverKeys.size < baseline && total <= previousTotal) return true
        return false
    }

    private fun capList(items: List<TimelineItem>, cap: Int): List<TimelineItem> =
        if (cap > 0 && items.size > cap) items.takeLast(cap) else items
}
