package dev.pideck.nativeapp.ui.chat

import dev.pideck.nativeapp.data.SessionActivity
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 状态灯对读屏（TalkBack）的唯一描述文案。
 * 灯本身是 Canvas 画的，没有可读文本 —— 描述丢了，读屏用户就不知道会话在不在跑。
 */
class StatusDotTest {

    @Test
    fun `every status has a readable label`() {
        assertEquals("运行中", statusLabel(SessionActivity.Status.Running))
        assertEquals("等待回答", statusLabel(SessionActivity.Status.Waiting))
        assertEquals("已完成", statusLabel(SessionActivity.Status.Done))
        assertEquals("失败", statusLabel(SessionActivity.Status.Failed))
        assertEquals("空闲", statusLabel(SessionActivity.Status.Idle))
    }

    @Test
    fun `labels are distinct so readers can tell states apart`() {
        val labels = SessionActivity.Status.entries.map { statusLabel(it) }
        assertEquals(labels.size, labels.toSet().size)
    }
}
