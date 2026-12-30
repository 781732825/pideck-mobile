package dev.pideck.nativeapp.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * 网页版兼容接口的 OkHttp 实现（`/api/agents`、`/api/usage`、`/api/dsh/plugins` 等）。
 *
 * 从 [OkHttpPideckApi] 拆出来的：这批接口读多写少、宿主没装某些子系统时 404/500 要降级成空，
 * 行为上和核心接口差得多。网络动作全部由 [OkHttpPideckApi] 传进来的四个函数完成，
 * 这里只管路径拼接与降级解码。
 */
internal class PideckCompatEndpoints(
    private val getText: suspend (Device, String?, String) -> String,
    private val postJson: suspend (Device, String?, String, JsonObject) -> String,
    private val rawGet: suspend (Device, String?, String) -> String,
    private val encode: (String) -> String,
) {

    suspend fun searchSession(
        device: Device,
        token: String?,
        sessionId: String,
        query: String,
    ): SessionSearchPayload = withContext(Dispatchers.IO) {
        val text = getText(device, token, "/api/sessions/${encode(sessionId)}/search?q=${encode(query)}")
        val obj = PideckJson.parseToJsonElement(text).jsonObject
        val inner = obj["result"]?.jsonObject ?: obj
        PideckJson.decodeFromJsonElement(SessionSearchPayload.serializer(), inner)
    }

    suspend fun agents(device: Device, token: String?): List<AgentPreset> = withContext(Dispatchers.IO) {
        val obj = PideckJson.parseToJsonElement(getText(device, token, "/api/agents")).jsonObject
        (obj["agents"] as? kotlinx.serialization.json.JsonArray).orEmpty()
            .mapNotNull { runCatching { PideckJson.decodeFromJsonElement(AgentPreset.serializer(), it) }.getOrNull() }
    }

    suspend fun useAgent(
        device: Device,
        token: String?,
        agentId: String,
        projectId: String,
    ): UseAgentPayload = withContext(Dispatchers.IO) {
        val body = buildJsonObject { put("projectId", projectId) }
        PideckJson.decodeFromString(postJson(device, token, "/api/agents/${encode(agentId)}/use", body))
    }

    suspend fun providerUsage(
        device: Device,
        token: String?,
        provider: String,
        backend: String,
    ): ProviderUsagePayload = withContext(Dispatchers.IO) {
        val query = if (backend == "dsh") "?backend=dsh" else ""
        PideckJson.decodeFromString(getText(device, token, "/api/usage/${encode(provider)}$query"))
    }

    /** 非法或非 2xx 时返回降级默认值，不让一个可选面板把整个调用方炸掉。 */
    private inline fun <reified T> safeJson(raw: String, fallback: T): T =
        runCatching { PideckJson.decodeFromString<T>(raw) }.getOrDefault(fallback)

    suspend fun launchDefaults(
        device: Device,
        token: String?,
        backend: String?,
    ): LaunchDefaultsPayload = withContext(Dispatchers.IO) {
        val query = if (backend.isNullOrBlank()) "" else "?backend=${encode(backend)}"
        safeJson(getText(device, token, "/api/launch-defaults$query"), LaunchDefaultsPayload())
    }

    suspend fun dshGoal(device: Device, token: String?, sessionId: String): DshGoalPayload =
        withContext(Dispatchers.IO) {
            safeJson(rawGet(device, token, "/api/sessions/${encode(sessionId)}/dsh/goal"), DshGoalPayload())
        }

    suspend fun dshSkills(device: Device, token: String?, sessionId: String): DshSkillsPayload =
        withContext(Dispatchers.IO) {
            safeJson(rawGet(device, token, "/api/sessions/${encode(sessionId)}/dsh/skills"), DshSkillsPayload())
        }

    suspend fun dshPlugins(device: Device, token: String?): DshPluginsPayload =
        withContext(Dispatchers.IO) {
            // 宿主没装 DSH 插件系统时会 500，这里按网页版同样降级成空清单。
            runCatching {
                val text = rawGet(device, token, "/api/dsh/plugins")
                val obj = PideckJson.parseToJsonElement(text).jsonObject
                if (obj["code"] != null || obj["error"] != null) DshPluginsPayload()
                else safeJson(text, DshPluginsPayload())
            }.getOrDefault(DshPluginsPayload())
        }

    suspend fun dshPluginAction(
        device: Device,
        token: String?,
        pluginId: String,
        action: String,
        body: JsonObject,
    ): String = withContext(Dispatchers.IO) {
        postJson(device, token, "/api/dsh/plugins/${encode(pluginId)}/$action", body)
    }

    suspend fun dshChildHistory(
        device: Device,
        token: String?,
        sessionId: String,
        childSessionId: String,
    ): DshChildHistoryPayload = withContext(Dispatchers.IO) {
        safeJson(
            rawGet(device, token, "/api/sessions/${encode(sessionId)}/dsh/subagents/${encode(childSessionId)}/history"),
            DshChildHistoryPayload(),
        )
    }

    suspend fun acpConfig(device: Device, token: String?, sessionId: String): AcpConfigPayload =
        withContext(Dispatchers.IO) {
            safeJson(rawGet(device, token, "/api/sessions/${encode(sessionId)}/acp-config"), AcpConfigPayload())
        }

    suspend fun setAcpConfig(
        device: Device,
        token: String?,
        sessionId: String,
        optionId: String,
        value: JsonElement,
    ): AcpConfigPayload = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("optionId", optionId)
            put("value", value)
        }
        safeJson(postJson(device, token, "/api/sessions/${encode(sessionId)}/acp-config", body), AcpConfigPayload())
    }

    suspend fun activateRuntime(device: Device, token: String?, sessionId: String): ActivateRuntimePayload =
        withContext(Dispatchers.IO) {
            safeJson(
                postJson(device, token, "/api/sessions/${encode(sessionId)}/runtime/activate", JsonObject(emptyMap())),
                ActivateRuntimePayload(),
            )
        }
}
