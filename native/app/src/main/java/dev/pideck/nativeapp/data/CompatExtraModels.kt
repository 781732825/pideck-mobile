package dev.pideck.nativeapp.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** `GET /api/launch-defaults?backend=` 的启动默认值。 */
@Serializable
data class LaunchDefaultsPayload(val defaults: JsonObject = JsonObject(emptyMap()))

/** `GET /api/sessions/:id/dsh/goal` 的目标。 */
@Serializable
data class DshGoalPayload(val goal: JsonElement? = null)

/** `GET /api/sessions/:id/dsh/skills` 的技能列表。 */
@Serializable
data class DshSkillsPayload(val skills: List<JsonElement> = emptyList())

/** `GET /api/dsh/plugins` 的动态/静态插件清单（宿主未配置时可能 500，界面降级为空）。 */
@Serializable
data class DshPluginsPayload(
    val dynamic: List<JsonObject> = emptyList(),
    val static: List<JsonObject> = emptyList(),
)

/** `GET /api/sessions/:id/dsh/subagents/:childSessionId/history` 的子代理历史。 */
@Serializable
data class DshChildHistoryPayload(
    val messages: List<JsonElement> = emptyList(),
    val hasMore: Boolean = false,
)

/** `GET|POST /api/sessions/:id/acp-config` 的配置项。 */
@Serializable
data class AcpConfigOption(
    val optionId: String = "",
    val label: String = "",
    val type: String = "",
    val value: JsonElement? = null,
    val lockedReason: String? = null,
)

@Serializable
data class AcpConfigPayload(val options: List<AcpConfigOption> = emptyList())

/** `POST /api/sessions/:id/runtime/activate` 的回包。 */
@Serializable
data class ActivateRuntimePayload(
    val result: ActivateRuntimeResult? = null,
)

@Serializable
data class ActivateRuntimeResult(
    val ok: Boolean = false,
    val value: ActivateRuntimeValue? = null,
    val error: ActivateRuntimeError? = null,
)

@Serializable
data class ActivateRuntimeValue(
    val sessionId: String = "",
    val agentId: String = "",
    val runtimeGeneration: Long = 0L,
)

@Serializable
data class ActivateRuntimeError(
    val code: String = "",
    val message: String = "",
)
