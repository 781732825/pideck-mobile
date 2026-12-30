package dev.pideck.nativeapp.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** `GET /api/sessions/:id/search?q=` 的结果：宿主的摘要片段，不等于完整消息正文。 */
@Serializable
data class SessionSearchPayload(
    val sessions: List<SessionSearchHitGroup> = emptyList(),
    @SerialName("totalHitSessions") val totalHitSessions: Int = 0,
    val truncated: Boolean = false,
)

@Serializable
data class SessionSearchHitGroup(
    val filePath: String = "",
    val updatedAtMs: Long = 0L,
    val matches: List<SessionSearchMatch> = emptyList(),
    val hitCount: Int = 0,
)

@Serializable
data class SessionSearchMatch(
    val messageId: String = "",
    val role: String = "",
    val timestampMs: Long = 0L,
    val snippet: String = "",
) {
    val isUser: Boolean get() = role == "user"
}

/** `GET /api/agents` 的一条主 Agent 预设。 */
@Serializable
data class AgentPreset(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val icon: String = "",
    val category: String = "",
    val builtin: Boolean = false,
    val usageCount: Int = 0,
    val updatedAt: Long = 0L,
)

/** `GET /api/usage/:provider?backend=` 的返回（`result` 包一层）。 */
@Serializable
data class ProviderUsagePayload(
    val result: ProviderUsageResult? = null,
)

@Serializable
data class ProviderUsageResult(
    val success: Boolean = false,
    val provider: String = "",
    val disabled: Boolean = false,
    val error: String = "",
    val data: JsonElement? = null,
    @SerialName("5h") val window5h: JsonElement? = null,
    @SerialName("7d") val window7d: JsonElement? = null,
    @SerialName("1m") val window1m: JsonElement? = null,
) {
    /** 宿主不同而字段名不一（5h / windows / data），统一把可读的摘要摊平给界面。 */
    fun displayLines(): List<Pair<String, String>> {
        val root = data?.jsonObject ?: return emptyList()
        val out = mutableListOf<Pair<String, String>>()
        root.forEach { (k, v) ->
            val text = v.jsonPrimitive.contentOrNull ?: v.jsonObject.toString()
            if (text.isNotBlank() && text != "null") out += k to text
        }
        return out.take(12)
    }
}

/** `POST /api/agents/:id/use {projectId}` 的返回。 */
@Serializable
data class UseAgentPayload(
    val session: UseAgentSession? = null,
    val agent: AgentPreset? = null,
)

@Serializable
data class UseAgentSession(val id: String = "")
