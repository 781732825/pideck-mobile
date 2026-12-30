package dev.pideck.nativeapp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncHealthTest {
    @Test
    fun `records keep newest first and bounded`() {
        SyncHealth.clear()
        for (i in 0 until 15) {
            SyncHealth.record(SyncHealth.Kind.Started, "会话 $i", now = 1_000L + i)
        }
        val events = SyncHealth.snapshot()
        assertEquals(12, events.size)
        assertEquals("会话 14", events.first().detail)
        assertEquals("会话 3", events.last().detail)
        assertEquals(1_014L, events.first().at)
    }

    @Test
    fun `identical events still truncate exactly to cap`() {
        SyncHealth.clear()
        for (i in 0 until 15) {
            SyncHealth.record(SyncHealth.Kind.Offline, "相同内容", now = 1_000L)
        }
        val events = SyncHealth.snapshot()
        assertEquals(12, events.size)
        assertTrue(events.all { it.detail == "相同内容" && it.at == 1_000L })
    }

    @Test
    fun `battery hint reflects detection state`() {
        SyncHealth.setBatteryOptimized(true)
        assertTrue(SyncHealth.batteryHint().contains("白名单"))
        SyncHealth.setBatteryOptimized(false)
        assertEquals("已关闭", SyncHealth.batteryHint())
    }
}
