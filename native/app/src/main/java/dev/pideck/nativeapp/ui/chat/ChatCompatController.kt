package dev.pideck.nativeapp.ui.chat

import dev.pideck.nativeapp.data.AcpConfigPayload
import dev.pideck.nativeapp.data.ActivateRuntimePayload
import dev.pideck.nativeapp.data.AgentPreset
import dev.pideck.nativeapp.data.Device
import dev.pideck.nativeapp.data.DshChildHistoryPayload
import dev.pideck.nativeapp.data.DshGoalPayload
import dev.pideck.nativeapp.data.DshPluginsPayload
import dev.pideck.nativeapp.data.DshSkillsPayload
import dev.pideck.nativeapp.data.LaunchDefaultsPayload
import dev.pideck.nativeapp.data.PideckApi
import dev.pideck.nativeapp.data.ProviderUsagePayload
import dev.pideck.nativeapp.data.SessionSearchPayload
import dev.pideck.nativeapp.data.SessionStateStore
import dev.pideck.nativeapp.data.StateFetch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * 网页版兼容接口（消息搜索 / 主 Agent / 用量 / dsh / ACP 配置）的调用层。
 *
 * 从 [ChatViewModel] 分出来的一块：这些调用都只依赖「设备 / 令牌 / 会话 id / 状态仓库」，
 * 与聊天流、发送、统计没有交集。界面依旧调 `viewModel.searchCurrentSession(...)` 等
 * 转发方法，调用点没动。失败一律降级成 null / 空表，不抛给界面。
 */
internal class ChatCompatController(
    private val api: () -> PideckApi,
    private val device: () -> Device?,
    private val token: () -> String?,
    private val sessionId: String,
    private val deviceReady: CompletableDeferred<Unit>,
    private val stateStore: () -> SessionStateStore,
    private val onNote: (String) -> Unit,
) {
    /** 会话内消息搜索（`GET /api/sessions/:id/search?q=`），只返回命中片段，不拉全量历史。 */
    suspend fun searchCurrentSession(query: String): SessionSearchPayload? {
        deviceReady.await()
        val dev = device() ?: return null
        return runCatching { api().searchSession(dev, token(), sessionId, query) }
            .onFailure { onNote("搜索失败：${it.message ?: "网络错误"}") }
            .getOrNull()
    }

    /** 宿主主 Agent 预设清单（`GET /api/agents`）。 */
    suspend fun loadAgents(): List<AgentPreset> {
        deviceReady.await()
        val dev = device() ?: return emptyList()
        return runCatching { api().agents(dev, token()) }.getOrDefault(emptyList())
    }

    /** 用主 Agent 预设开新会话（`POST /api/agents/:id/use`），成功后回调新会话 id 由导航切过去。 */
    suspend fun useAgent(agentId: String, projectId: String, onOpenSession: (String) -> Unit) {
        deviceReady.await()
        val dev = device() ?: return
        val id = runCatching { api().useAgent(dev, token(), agentId, projectId).session?.id }
            .onFailure { onNote("切换 Agent 失败：${it.message ?: "网络错误"}") }
            .getOrNull()
        if (id != null) {
            runCatching { api().state(dev, token()) }.getOrNull()?.let { fetch ->
                if (fetch is StateFetch.Fresh) stateStore().put(dev.id, fetch.state)
            }
            onOpenSession(id)
        }
    }

    /** 供应商用量（`GET /api/usage/:provider?backend=`）。 */
    suspend fun providerUsage(provider: String, backend: String): ProviderUsagePayload? {
        deviceReady.await()
        val dev = device() ?: return null
        return runCatching { api().providerUsage(dev, token(), provider, backend) }.getOrNull()
    }

    private suspend fun compatContext(): Pair<Device, String?>? {
        deviceReady.await()
        val dev = device() ?: return null
        return dev to token()
    }

    suspend fun launchDefaults(backend: String?): LaunchDefaultsPayload? {
        val (dev, tok) = compatContext() ?: return null
        return runCatching { api().launchDefaults(dev, tok, backend) }.getOrNull()
    }

    suspend fun dshGoal(): DshGoalPayload? {
        val (dev, tok) = compatContext() ?: return null
        return runCatching { api().dshGoal(dev, tok, sessionId) }.getOrNull()
    }

    suspend fun dshSkills(): DshSkillsPayload? {
        val (dev, tok) = compatContext() ?: return null
        return runCatching { api().dshSkills(dev, tok, sessionId) }.getOrNull()
    }

    suspend fun dshPlugins(): DshPluginsPayload? {
        val (dev, tok) = compatContext() ?: return null
        return runCatching { api().dshPlugins(dev, tok) }.getOrNull()
    }

    suspend fun dshPluginAction(pluginId: String, action: String, body: JsonObject): String? {
        val (dev, tok) = compatContext() ?: return null
        return runCatching { api().dshPluginAction(dev, tok, pluginId, action, body) }.getOrNull()
    }

    suspend fun dshChildHistory(childSessionId: String): DshChildHistoryPayload? {
        val (dev, tok) = compatContext() ?: return null
        return runCatching { api().dshChildHistory(dev, tok, sessionId, childSessionId) }.getOrNull()
    }

    suspend fun acpConfig(): AcpConfigPayload? {
        val (dev, tok) = compatContext() ?: return null
        return runCatching { api().acpConfig(dev, tok, sessionId) }.getOrNull()
    }

    suspend fun setAcpConfig(optionId: String, value: JsonElement): AcpConfigPayload? {
        val (dev, tok) = compatContext() ?: return null
        return runCatching { api().setAcpConfig(dev, tok, sessionId, optionId, value) }.getOrNull()
    }

    suspend fun activateRuntime(): ActivateRuntimePayload? {
        val (dev, tok) = compatContext() ?: return null
        return runCatching { api().activateRuntime(dev, tok, sessionId) }.getOrNull()
    }
}
