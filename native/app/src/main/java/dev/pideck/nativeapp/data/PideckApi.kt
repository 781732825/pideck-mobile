package dev.pideck.nativeapp.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Response

/**
 * 桌面端 WebService 的 Kotlin 客户端。
 *
 * 只做「拿到数据」这一层，不缓存、不合并：状态合并与缓存由上层 ViewModel 决定，
 * 这样 Ktor mock 与真机可以用同一份实现跑同一批断言。
 */
interface PideckApi {
    /**
     * 宿主的 `/api/events`：SSE，`event: state` 的 `data` 就是整份 `/api/state` 载荷。
     *
     * 宿主自己做了 400ms 去抖 + 5s 兜底 tick，内容没变不推帧；15s 一个 `: ping` 心跳，
     * 所以这条流能长期挂着（走 SSE 的 `client`，读不超时）。
     */
    fun stateEvents(device: Device, token: String?): Flow<String>

    suspend fun state(device: Device, token: String?, etag: String? = null): StateFetch

    suspend fun messagesPage(
        device: Device,
        token: String?,
        sessionId: String,
        pageSize: Int = 30,
        before: Long? = null,
    ): SessionMessagePage

    /** 按会话订阅「别处发起」的回复流：UIMessageStream 帧。 */
    fun sessionStream(device: Device, token: String?, sessionId: String): Flow<SseFrame>

    /** `/api/chat`：发一条用户消息，响应本身也是一条 SSE 流。 */
    fun chat(device: Device, token: String?, body: JsonObject): Flow<SseFrame>

    /**
     * `POST /api/sessions`：按项目新建草稿会话，返回新会话 id。
     *
     * [backend] / [acpToolId] 原样放进 body —— 宿主的路由只校验 `projectId`，其余字段整个透传给
     * `createSessionDraft`（它只认 `dsh` / `acp`，写别的会退回 pi）。见 [AgentBackend]。
     */
    suspend fun createSession(
        device: Device,
        token: String?,
        projectId: String,
        backend: String? = null,
        acpToolId: String? = null,
        model: SessionModel? = null,
        thinkingLevel: String? = null,
    ): String

    /**
     * `POST /api/sessions/:id/prompt`：投递一条 prompt，返回回执（不是回复流）。
     *
     * 唯一能吃 `streamingBehavior` 的通道 —— 「排队到下一轮」靠它；回复本身从
     * 会话流（[sessionStream]）里来，和「别处发起的回合」是同一条路。
     */
    suspend fun sendPrompt(
        device: Device,
        token: String?,
        sessionId: String,
        body: kotlinx.serialization.json.JsonObject,
    ): PromptDelivery

    /**
     * `POST /api/sessions/anonymous`：开一个匿名会话（`noSession: true`，不落盘、
     * 不进项目列表），并行问询用。会话里模型 / 思考档位由宿主按启动默认值填，
     * 客户端不用管。
     */
    suspend fun createAnonymousSession(device: Device, token: String?, projectId: String): String

    /** `POST /api/sessions/:id/runtime/stop`：停掉正在跑的 runtime。 */
    suspend fun stopRuntime(device: Device, token: String?, sessionId: String, agentId: String, runtimeGeneration: Long)

    /** 改会话标题（侧栏长按 → 重命名）。运行中的会话也允许改，桌面端显示的是同一份记录。 */
    suspend fun renameSession(device: Device, token: String?, sessionId: String, title: String)

    /**
     * 在本机新增一个工作区（`POST /api/projects {path}`，路径必须是桌面端能读到的目录）。
     *
     * 手机没有目录选择器，只能手输；宿主只校验「非空」，路径不存在会在列表里显示成空项目，
     * 所以调用方要把失败原因说清楚。
     */
    suspend fun createProject(device: Device, token: String?, path: String): Project?

    /** 删会话记录（连文件一起，桌面端也一样，不可撤销）。 */
    suspend fun deleteSession(device: Device, token: String?, sessionId: String)

    /**
     * 复制会话（浅拷贝出新记录）。只有 `pi` 后端的会话能复制 ——
     * dsh / acp 在服务端会 500，所以返回 null 表示「这个后端不支持」。
     */
    suspend fun copySession(device: Device, token: String?, sessionId: String): String?

    /** 从项目列表移除工作区（桌面端语义：删的是记录，磁盘目录不动）。 */
    suspend fun removeProject(device: Device, token: String?, projectId: String)

    suspend fun rawGet(device: Device, token: String?, path: String): String

    /** `/api/sessions/runtimes`：所有会话的 runtime 概要（约 3KB，后台看护轮询用）。 */
    suspend fun runtimes(device: Device, token: String?): List<RuntimeInfo>

    /** 工作区「待办」：会话的 todo 计划，没计划时返回 null。 */
    suspend fun todo(device: Device, token: String?, sessionId: String): WorkspaceTodo?

    /** 工作区「改动」：git status（含分支名与未跟踪文件）。 */
    suspend fun changes(device: Device, token: String?, projectId: String, projectPath: String?): WorkspaceChanges

    /** 工作区「文件」：某一层的目录列表，[path] 为空表示项目根。 */
    suspend fun files(device: Device, token: String?, projectId: String, path: String): List<FileNode>
    /** 点开文件时读正文（桌面端会按大小截断，这里再兜一次底）。 */
    suspend fun fileText(
        device: Device,
        token: String?,
        projectId: String,
        path: String,
        sessionId: String? = null,
    ): String

    /**
     * 单个文件的 git diff 文本。
     *
     * [group] 必须是 `merge` / `index` / `workingTree` / `untracked` 之一（桌面端按这四组分类，
     * 传别的值直接 400），[path] 是**仓库内相对路径**。
     */
    suspend fun fileDiff(
        device: Device,
        token: String?,
        projectId: String,
        group: String,
        path: String,
    ): LineDiff.FileDiffPayload?

    /** 可选模型清单（`GET /api/models`，带缓存，force 才重新扫）。 */
    suspend fun models(device: Device, token: String?, force: Boolean = false): List<AvailableModel>

    /**
     * 改会话偏好（模型 / 思考档位 / 标题）。
     *
     * 运行中的会话由主机在下次激活时 applyPreferences；草稿会话直接写记录。
     * 两条路径都是这一个端点，所以调用方改完只需重读 `/api/state` 对账。
     */
    suspend fun updateSession(device: Device, token: String?, sessionId: String, patch: JsonObject)

    /**
     * 切 pi 会话的安全等级（`POST /api/sessions/:id/security-level`，`levelId = null` = 清除会话覆盖、跟随全局默认）。
     *
     * 与 DSH 权限预设是两套机制：服务端校验会话/后端/等级后写策略快照，返回最新投影；
     * 不是 pi 会话会被拒（所以调用前先看 [privilegeControlFor]）。
     */
    suspend fun setSessionSecurityLevel(
        device: Device,
        token: String?,
        sessionId: String,
        levelId: String?,
    ): SecurityState

    /** 回答 AI 的提问卡（`POST /api/ui-response`，body 由 [AskUi.body] 组装）。 */
    suspend fun respondUi(device: Device, token: String?, body: JsonObject)

    /** 会话的子代理（`/api/sessions/:id/subagents`）。 */
    suspend fun subagents(device: Device, token: String?, sessionId: String): List<SubagentEntry>

    /**
     * 运行时状态投影（`POST /api/sessions/:id/runtime/state`）：上下文用量与权限预设都从这里取。
     *
     * 桌面端头部那个圆环就是它；运行时没起来时服务端返回空对象，这里也就给 [ContextUsage] 默认值。
     * 同一份回包里还带着当前真正生效的模型与思考档位（[RuntimeSnapshot.model] / [RuntimeSnapshot.thinkingLevel]）。
     */
    suspend fun runtimeState(device: Device, token: String?, target: RuntimeTarget): RuntimeSnapshot

    /** 通用运行时动作（`runtime/permission`、`runtime/compact` …），body 里自动带上 target。 */
    suspend fun runtimeCommand(
        device: Device,
        token: String?,
        target: RuntimeTarget,
        action: String,
        extra: JsonObject = JsonObject(emptyMap()),
    ): String

    /** 导出会话 HTML（`GET /api/sessions/:id/export-html`，响应体就是整份 HTML）。 */
    suspend fun exportHtml(device: Device, token: String?, sessionId: String): String

    /** 宿主上的技能清单（`GET /api/skills`：locations + skills，已启用的带 `enabled`）。 */
    suspend fun skills(device: Device, token: String?): SkillsPayload

    /** 开关某个技能（`POST /api/skills/toggle {name, sourceId, enabled}`）。 */
    suspend fun toggleSkill(device: Device, token: String?, name: String, sourceId: String, enabled: Boolean)

    /** 宿主上的扩展清单（`GET /api/extensions`：extensions + conflicts）。 */
    suspend fun extensions(device: Device, token: String?): ExtensionsPayload

    /** 开关某个扩展（`POST /api/extensions/toggle {source, enabled, scope}`）。 */
    suspend fun toggleExtension(device: Device, token: String?, source: String, scope: String, enabled: Boolean)

    /** 提示词库一页（`GET /api/prompts?search=&category=&page=&pageSize=`）。 */
    suspend fun prompts(
        device: Device,
        token: String?,
        search: String = "",
        category: String? = null,
        page: Int = 1,
        pageSize: Int = 20,
    ): PromptsPage

    /** 取一条提示词的正文（`GET /api/prompts/:slug?category=`），预览与插入都用它。 */
    suspend fun promptContent(
        device: Device,
        token: String?,
        slug: String,
        category: String? = null,
    ): String?

    /**
     * 桌面端提示词模板（`GET /api/prompt-templates`，桌面端 0.13.0 起）。
     *
     * 读的是 pi 的模板目录（`~/.pi/agent/prompts` 与项目内 `.pi/prompts`），
     * 不是 `/api/prompts` 那个云端提示词库。老宿主的这条路由不存在（404），
     * 调用方要按「宿主太旧」处理，别当成空清单。
     */
    suspend fun promptTemplates(device: Device, token: String?): List<PromptTemplate>

    /** 一条模板的正文（`GET /api/prompt-templates/:name` → `detail.content`）。 */
    suspend fun promptTemplateContent(device: Device, token: String?, name: String): String?

    /** 最近提交（`GET /api/git/log?projectId=&limit=`），只读。 */
    suspend fun gitLog(device: Device, token: String?, projectId: String, limit: Int = 15): List<GitCommit>

    /** 会话内消息全文搜索（`GET /api/sessions/:id/search?q=`），返回命中片段而非完整消息。 */
    suspend fun searchSession(device: Device, token: String?, sessionId: String, query: String): SessionSearchPayload

    /** 主 Agent 预设清单（`GET /api/agents`）。 */
    suspend fun agents(device: Device, token: String?): List<AgentPreset>

    /** 用某个主 Agent 预设开会话（`POST /api/agents/:id/use {projectId}`），返回新会话 id。 */
    suspend fun useAgent(device: Device, token: String?, agentId: String, projectId: String): UseAgentPayload

    /** 供应商用量（`GET /api/usage/:provider?backend=`）；宿主未开启时 `result.disabled = true`。 */
    suspend fun providerUsage(device: Device, token: String?, provider: String, backend: String = "pi"): ProviderUsagePayload

    /** 以下为宿主 0.16.0 网页版已有的附加接口，读多写少，失败时界面降级为空。 */
    suspend fun launchDefaults(device: Device, token: String?, backend: String? = null): LaunchDefaultsPayload

    suspend fun dshGoal(device: Device, token: String?, sessionId: String): DshGoalPayload

    suspend fun dshSkills(device: Device, token: String?, sessionId: String): DshSkillsPayload

    suspend fun dshPlugins(device: Device, token: String?): DshPluginsPayload

    suspend fun dshPluginAction(device: Device, token: String?, pluginId: String, action: String, body: JsonObject): String

    suspend fun dshChildHistory(
        device: Device,
        token: String?,
        sessionId: String,
        childSessionId: String,
    ): DshChildHistoryPayload

    suspend fun acpConfig(device: Device, token: String?, sessionId: String): AcpConfigPayload

    suspend fun setAcpConfig(
        device: Device,
        token: String?,
        sessionId: String,
        optionId: String,
        value: JsonElement,
    ): AcpConfigPayload

    suspend fun activateRuntime(device: Device, token: String?, sessionId: String): ActivateRuntimePayload
}

/** OkHttp 的 Call 包成挂起函数（不引入 kotlinx-coroutines-okhttp 之外的依赖）。 */
internal suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            cont.resume(response)
        }
    })
    cont.invokeOnCancellation { attempt { cancel() } }
}

/** 普通 JSON 请求的读超时。SSE / 带心跳的长请求不走它（见 `OkHttpPideckApi.jsonClient`）。 */
internal const val SHORT_READ_TIMEOUT_SECONDS = 45L

/** 默认 client：SSE 需要「读不超时」，否则长时间无帧会被断开。 */
fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(0, TimeUnit.MILLISECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .pingInterval(0, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .build()

/** 回执解析：`{"result":{"accepted":true,...}}`；拒绝时只有 `accepted:false` + `error`。 */
internal fun parsePromptDelivery(text: String): PromptDelivery {
    val root = attempt { PideckJson.parseToJsonElement(text).jsonObject }.getOrNull()
    val result = root?.get("result") as? JsonObject
        ?: root?.get("state") as? JsonObject
        ?: root
    val accepted = (result?.get("accepted") as? JsonPrimitive)?.booleanOrNull ?: false
    fun str(key: String): String? =
        (result?.get(key) as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
    val generation = (result?.get("runtimeGeneration") as? JsonPrimitive)?.let { p ->
        p.doubleOrNull?.toLong() ?: p.content.toLongOrNull()
    }
    return PromptDelivery(
        accepted = accepted,
        error = str("error"),
        agentId = str("agentId"),
        runtimeGeneration = generation,
        delivery = str("delivery"),
    )
}
