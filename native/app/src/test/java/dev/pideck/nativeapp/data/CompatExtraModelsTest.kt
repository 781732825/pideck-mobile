package dev.pideck.nativeapp.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CompatExtraModelsTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Test
    fun `launch defaults goal skills acp decode real host shapes`() {
        assertEquals(0, json.decodeFromString<LaunchDefaultsPayload>("""{"defaults":{}}""").defaults.size)
        assertEquals(null, json.decodeFromString<DshGoalPayload>("""{"goal":null}""").goal)
        assertEquals(0, json.decodeFromString<DshSkillsPayload>("""{"skills":[]}""").skills.size)
        assertEquals(0, json.decodeFromString<AcpConfigPayload>("""{"options":[]}""").options.size)
        val opt = json.decodeFromString<AcpConfigPayload>("""{"options":[{"optionId":"mode","label":"模式","type":"select","value":"auto"}]}""").options[0]
        assertEquals("mode", opt.optionId)
        assertEquals("auto", opt.value.toString().trim('"'))
    }

    @Test
    fun `plugins error payload degrades to empty`() {
        val payload = json.decodeFromString<DshPluginsPayload>("""{"code":"webError.internal","error":"The web service encountered an internal error"}""")
        assertEquals(0, payload.dynamic.size)
        assertEquals(0, payload.static.size)
    }

    @Test
    fun `activate runtime result decodes ok and error`() {
        val ok = json.decodeFromString<ActivateRuntimePayload>("""{"result":{"ok":true,"value":{"sessionId":"s","agentId":"a","runtimeGeneration":3}}}""")
        assertEquals(true, ok.result?.ok)
        assertEquals("a", ok.result?.value?.agentId)
        val bad = json.decodeFromString<ActivateRuntimePayload>("""{"result":{"ok":false,"error":{"code":"notFound","message":"x"}}}""")
        assertFalse(bad.result?.ok == true)
        assertEquals("notFound", bad.result?.error?.code)
    }
}
