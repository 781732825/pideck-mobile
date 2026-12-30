package dev.pideck.nativeapp.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionActivityTest {

    private fun state(running: List<String>, waiting: List<String> = emptyList()): PideckState = PideckState(
        projects = emptyList(),
        sessions = emptyList(),
        runtimes = running.map {
            RuntimeInfo(sessionId = it, agentId = "a-$it", status = "running", cwd = null)
        },
        pendingUiRequests = waiting.map {
            PendingUiRequest(sessionId = it, agentId = "a", requestId = "r-$it", method = "ask")
        },
    )

    @Test
    fun `running session turns blue, waiting turns orange`() {
        SessionActivity.reset()
        SessionActivity.observe("dev-1", state(listOf("s1"), waiting = listOf("s2")))
        assertEquals(SessionActivity.Status.Running, SessionActivity.statusOf("s1"))
        assertEquals(SessionActivity.Status.Waiting, SessionActivity.statusOf("s2"))
        assertEquals(SessionActivity.Status.Idle, SessionActivity.statusOf("s3"))
    }

    @Test
    fun `a session that stops running becomes done`() {
        SessionActivity.reset()
        SessionActivity.observe("dev-1", state(listOf("s1")))
        SessionActivity.observe("dev-1", state(emptyList()))
        assertEquals(SessionActivity.Status.Done, SessionActivity.statusOf("s1"))
    }

    @Test
    fun `real turn result overrides the optimistic done`() {
        SessionActivity.reset()
        SessionActivity.observe("dev-1", state(listOf("s1")))
        SessionActivity.observe("dev-1", state(emptyList()))
        SessionActivity.markTurnResult("dev-1", "s1", failed = true)
        assertEquals(SessionActivity.Status.Failed, SessionActivity.statusOf("s1"))
        // 再轮询一次也不能把它改回 Done
        SessionActivity.observe("dev-1", state(emptyList()))
        assertEquals(SessionActivity.Status.Failed, SessionActivity.statusOf("s1"))
    }

    @Test
    fun `forget clears the entry`() {
        SessionActivity.reset()
        SessionActivity.markTurnResult("dev-1", "s9", failed = false)
        assertEquals(SessionActivity.Status.Done, SessionActivity.statusOf("s9"))
        SessionActivity.forget("dev-1", "s9")
        assertEquals(SessionActivity.Status.Idle, SessionActivity.statusOf("s9"))
    }

    @Test
    fun `two devices with the same session id do not bleed into each other`() {
        SessionActivity.reset()
        SessionActivity.observe("dev-a", state(listOf("s1")))
        SessionActivity.observe("dev-b", state(emptyList()))
        // 渲染的是 B：A 的运行中不该出现在 B 的列表里
        assertEquals(SessionActivity.Status.Idle, SessionActivity.statusOf("s1"))
        assertEquals(SessionActivity.Status.Running, SessionActivity.statusOf("dev-a", "s1"))
        assertEquals(SessionActivity.Status.Idle, SessionActivity.statusOf("dev-b", "s1"))
    }

    @Test
    fun `summary counts running and waiting per device and bindings stay isolated`() {
        SessionActivity.reset()
        val a = state(
            running = listOf("s1"),
            waiting = listOf("s2"),
        ).copy(sessionAgentBindings = mapOf("s1" to "agent-a"))
        val b = state(running = listOf("s3")).copy(sessionAgentBindings = mapOf("s3" to "agent-b"))
        SessionActivity.observe("dev-a", a)
        SessionActivity.observe("dev-b", b)
        assertEquals(SessionActivity.Summary(running = 1, waiting = 1, done = 0, failed = 0, active = 2),
            SessionActivity.summaryOf("dev-a"))
        assertEquals(SessionActivity.Summary(running = 1, waiting = 0, done = 0, failed = 0, active = 1),
            SessionActivity.summaryOf("dev-b"))
        assertEquals("agent-a", SessionActivity.agentBindingOf("dev-a", "s1"))
        assertEquals("agent-b", SessionActivity.agentBindingOf("dev-b", "s3"))
        assertEquals(null, SessionActivity.agentBindingOf("dev-a", "s3"))
    }

    @Test
    fun `runtime busy statuses match web busy set`() {
        listOf("running", "busy", "starting", "pending", "waiting").forEach { status ->
            val info = RuntimeInfo(sessionId = "s", agentId = "a", status = status, cwd = null)
            assertEquals("$status 应为 busy", true, info.isRunning)
        }
        listOf("idle", "error", "failed").forEach { status ->
            val info = RuntimeInfo(sessionId = "s", agentId = "a", status = status, cwd = null)
            assertEquals("$status 不应为 busy", false, info.isRunning)
        }
        assertEquals(true, RuntimeInfo("s", "a", "error", null).isError)
        assertEquals("执行工具中", RuntimeActivity(phase = "executing_tool").phaseLabel)
    }
}
