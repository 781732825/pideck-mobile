package dev.pideck.nativeapp.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompatApiModelsTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Test
    fun `search payload decodes real host shape`() {
        val raw = """{"sessions":[{"filePath":"C:\\a.jsonl","updatedAtMs":1,"hitCount":20,"matches":[{"messageId":"364d05ca","role":"assistant","timestampMs":1797133559669,"snippet":"命中片段"}]}],"totalHitSessions":1,"truncated":false}"""
        val payload = json.decodeFromString<SessionSearchPayload>(raw)
        assertEquals(1, payload.totalHitSessions)
        assertEquals(false, payload.truncated)
        assertEquals(1, payload.sessions.size)
        assertEquals(20, payload.sessions[0].hitCount)
        assertEquals("364d05ca", payload.sessions[0].matches[0].messageId)
        assertEquals(false, payload.sessions[0].matches[0].isUser)
    }

    @Test
    fun `agents payload decodes real host shape`() {
        val raw = """{"agents":[{"id":"builtin-translate","name":"翻译官","description":"翻译","icon":"🌐","category":"translation","builtin":true,"usageCount":0,"updatedAt":1700000000000}]}"""
        val obj = json.parseToJsonElement(raw).jsonObject
        val agents = (obj["agents"] as kotlinx.serialization.json.JsonArray)
            .map { json.decodeFromJsonElement(AgentPreset.serializer(), it) }
        assertEquals(1, agents.size)
        assertEquals("builtin-translate", agents[0].id)
        assertEquals("翻译官", agents[0].name)
        assertTrue(agents[0].builtin)
    }

    @Test
    fun `provider usage disabled flag survives decoding`() {
        val raw = """{"result":{"success":false,"disabled":true,"error":"用量查询未开启。"}}"""
        val payload = json.decodeFromString<ProviderUsagePayload>(raw)
        assertEquals(true, payload.result?.disabled)
        assertEquals("用量查询未开启。", payload.result?.error)
        assertEquals(true, json.decodeFromString<UseAgentPayload>("""{"session":{"id":"s1"},"agent":{"id":"a1","name":"X"}}""").session?.id == "s1")
    }
}
