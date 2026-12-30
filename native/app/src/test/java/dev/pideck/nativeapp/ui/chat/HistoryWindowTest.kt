package dev.pideck.nativeapp.ui.chat

import dev.pideck.nativeapp.data.TimelineItem
import dev.pideck.nativeapp.watch.SyncMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 聊天历史窗口合并 / 翻页 / 跳过替换的纯逻辑测试。 */
class HistoryWindowTest {
    private fun user(key: String) = TimelineItem.UserMessage(key = key, text = key, timestamp = 0L)

    @Test
    fun mergeLatest保留已翻出的更早前缀并去重() {
        val existing = listOf(user("m1"), user("m2"), user("m3"), user("m4"))
        val incoming = listOf(user("m3"), user("m4"), user("m5"))
        val merged = HistoryWindow.mergeLatest(existing, incoming, cap = 10)
        assertEquals(listOf("m1", "m2", "m3", "m4", "m5"), merged.map { it.key })
    }

    @Test
    fun mergeLatest超过软上限时丢弃最早部分() {
        val existing = (1..8).map { user("m$it") }
        val incoming = (7..10).map { user("m$it") }
        val merged = HistoryWindow.mergeLatest(existing, incoming, cap = 5)
        assertEquals(listOf("m6", "m7", "m8", "m9", "m10"), merged.map { it.key })
    }

    @Test
    fun prependOlder只保留紧邻窗口的更早条目() {
        val existing = (10..14).map { user("m$it") }
        val older = (1..12).map { user("m$it") }
        val merged = HistoryWindow.prependOlder(existing, older, cap = 8)
        assertEquals(listOf("m7", "m8", "m9", "m10", "m11", "m12", "m13", "m14"), merged.map { it.key })
    }

    @Test
    fun shouldSkip流式期间跳过替换() {
        assertTrue(
            HistoryWindow.shouldSkip(
                existing = listOf(user("m1")),
                incoming = listOf(user("m1")),
                total = 10,
                previousTotal = 10,
                streaming = true,
                hasOlder = false,
            ),
        )
    }

    @Test
    fun shouldSkip强制合并不被流式或长度判据拦截() {
        assertFalse(
            HistoryWindow.shouldSkip(
                existing = listOf(user("m1"), user("m2")),
                incoming = listOf(user("m2"), user("m3")),
                total = 10,
                previousTotal = 10,
                streaming = true,
                hasOlder = false,
                force = true,
            ),
        )
    }

    @Test
    fun shouldSkip已翻出更早页但无交集时跳过() {
        assertFalse(
            HistoryWindow.shouldSkip(
                existing = listOf(user("old1"), user("m9")),
                incoming = listOf(user("m8"), user("m9")),
                total = 10,
                previousTotal = 10,
                streaming = false,
                hasOlder = true,
            ),
        ) // m9 有交集，允许合并
        assertTrue(
            HistoryWindow.shouldSkip(
                existing = listOf(user("old1"), user("m2")),
                incoming = listOf(user("m8"), user("m9")),
                total = 10,
                previousTotal = 10,
                streaming = false,
                hasOlder = true,
            ),
        )
    }

    @Test
    fun shouldSkip响应更短且total未前进时跳过() {
        assertTrue(
            HistoryWindow.shouldSkip(
                existing = listOf(user("m1"), user("m2"), user("m3")),
                incoming = listOf(user("m1"), user("m2")),
                total = 3,
                previousTotal = 3,
                streaming = false,
                hasOlder = false,
                previousPageSize = 3,
            ),
        )
        // 300 条窗口里只有最新一页 2 条响应，不应拿整个窗口长度误判为旧快照
        assertFalse(
            HistoryWindow.shouldSkip(
                existing = listOf(user("m1"), user("m2"), user("m3"), user("m4")),
                incoming = listOf(user("m3"), user("m4")),
                total = 4,
                previousTotal = 4,
                streaming = false,
                hasOlder = false,
                previousPageSize = 2,
            ),
        )
        assertFalse(
            HistoryWindow.shouldSkip(
                existing = listOf(user("m1"), user("m2"), user("m3")),
                incoming = listOf(user("m3"), user("m4")),
                total = 4,
                previousTotal = 3,
                streaming = false,
                hasOlder = false,
            ),
        )
    }

    @Test
    fun syncMode解析默认值与非法值() {
        assertEquals(SyncMode.ECO, SyncMode.parse(null))
        assertEquals(SyncMode.LIVE, SyncMode.parse("live"))
        assertEquals(SyncMode.ECO, SyncMode.parse("unknown"))
    }
}
