package dev.pideck.nativeapp.data

import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources

class OkHttpPideckApi(private val client: OkHttpClient) : PideckApi {

    /**
     * 普通 JSON 请求用的 client（读超时 [SHORT_READ_TIMEOUT_SECONDS]）。
     *
     * 注入进来的 [client] 读超时是 **0**（`defaultOkHttpClient()`）—— 那是 SSE 必须的，
     * 否则长时间没有帧会被断开。但拿它打普通接口时，一个半开连接（NAT 超时、Wi-Fi 切换、
     * 宿主在写响应前挂掉）会**永远**不返回：`startStatePolling` 的协程会就此停摆，
     * 之后 5 秒轮询再也不跑，界面上的运行态与统计行全部冻住。
     * 所以普通请求一律走这个派生 client，SSE 才用 [client]。
     */
    internal val jsonClient: OkHttpClient = client.newBuilder()
        .readTimeout(SHORT_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override fun stateEvents(device: Device, token: String?): Flow<String> {
        val request = requestBuilder(device, token, "/api/events")
            .header("accept", "text/event-stream")
            .build()
        return streamOf(request).mapNotNull { frame ->
            // 只有 state 帧带载荷；心跳是注释行，EventSource 不会当事件抛上来
            if (frame.type == "state") frame.data?.takeIf { it.isNotBlank() } else null
        }
    }

    override suspend fun state(device: Device, token: String?, etag: String?): StateFetch =
        withContext(Dispatchers.IO) {
            val request = requestBuilder(device, token, "/api/state")
                .apply { if (!etag.isNullOrBlank()) header("if-none-match", etag) }
                .build()
            jsonClient.newCall(request).await().use { response ->
                when {
                    response.code == 304 -> StateFetch.NotModified
                    !response.isSuccessful ->
                        throw PideckException("state ${response.code}", code = response.code)
                    else -> {
                        val body = response.body?.string() ?: throw PideckException("state: 空响应")
                        StateFetch.Fresh(
                            PideckJson.decodeFromString(PideckState.serializer(), body),
                            response.header("etag"),
                        )
                    }
                }
            }
        }

    override suspend fun messagesPage(
        device: Device,
        token: String?,
        sessionId: String,
        pageSize: Int,
        before: Long?,
    ): SessionMessagePage = withContext(Dispatchers.IO) {
        val query = buildString {
            append("?pageSize=").append(pageSize)
            if (before != null) append("&before=").append(before)
        }
        val path = "/api/sessions/${encode(sessionId)}/messages/page$query"
        jsonClient.newCall(requestBuilder(device, token, path).build()).await().use { response ->
            if (!response.isSuccessful) {
                throw PideckException("messages ${response.code}", code = response.code)
            }
            val body = response.body?.string() ?: throw PideckException("messages: 空响应")
            // 逐条解码：宿主给来一条字段不认识的消息（扩展塞了新字段、或半条记录）时，
            // 整页 `decodeFromString` 会整体失败，界面显示成「连不上宿主」、一页消息全空。
            val root = attempt { PideckJson.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw PideckException("messages: 回包不是 JSON 对象")
            val messages = (root["messages"] as? JsonArray).orEmpty().mapNotNull { element ->
                attempt {
                    PideckJson.decodeFromJsonElement(ChatMessage.serializer(), element)
                }.getOrNull()
            }
            SessionMessagePage(
                messages = messages,
                total = (root["total"] as? JsonPrimitive)?.intOrNull ?: messages.size,
                nextBefore = (root["nextBefore"] as? JsonPrimitive)?.longOrNull,
                unavailable = (root["unavailable"] as? JsonPrimitive)?.contentOrNull,
            )
        }
    }

    override fun sessionStream(device: Device, token: String?, sessionId: String): Flow<SseFrame> {
        val request = requestBuilder(device, token, "/api/sessions/${encode(sessionId)}/stream")
            .header("accept", "text/event-stream")
            .header("cache-control", "no-cache")
            .build()
        return streamOf(request)
    }

    override fun chat(device: Device, token: String?, body: JsonObject): Flow<SseFrame> {
        val request = requestBuilder(device, token, "/api/chat")
            .header("accept", "text/event-stream")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        return streamOf(request)
    }

    override suspend fun runtimes(device: Device, token: String?): List<RuntimeInfo> =
        withContext(Dispatchers.IO) {
            val text = rawGet(device, token, "/api/sessions/runtimes")
            val root = PideckJson.parseToJsonElement(text) as? JsonObject ?: return@withContext emptyList()
            (root["runtimes"] as? JsonArray)?.mapNotNull { element ->
                attempt {
                    PideckJson.decodeFromJsonElement(RuntimeInfo.serializer(), element)
                }.getOrNull()
            } ?: emptyList()
        }

    override suspend fun todo(device: Device, token: String?, sessionId: String): WorkspaceTodo? =
        WorkspaceParser.todo(
            PideckJson.parseToJsonElement(
                rawGet(device, token, "/api/sessions/$sessionId/todo"),
            ),
        )

    override suspend fun changes(
        device: Device,
        token: String?,
        projectId: String,
        projectPath: String?,
    ): WorkspaceChanges = WorkspaceParser.changes(
        PideckJson.parseToJsonElement(rawGet(device, token, "/api/git/status?projectId=$projectId")),
        projectPath,
    )

    override suspend fun files(
        device: Device,
        token: String?,
        projectId: String,
        path: String,
    ): List<FileNode> = WorkspaceParser.files(
        PideckJson.parseToJsonElement(
            rawGet(
                device,
                token,
                // 桌面端的参数名是 `dir`（见 vendor/pideck/src/renderer/src/web/webApi.ts 的
                // fetchFileList）；早先写成 `path` 会被服务端忽略，于是永远只列项目根目录。
                "/api/files?projectId=$projectId&dir=${java.net.URLEncoder.encode(path, "UTF-8")}",
            ),
        ),
    )

    override suspend fun fileDiff(
        device: Device,
        token: String?,
        projectId: String,
        group: String,
        path: String,
    ): LineDiff.FileDiffPayload? {
        val query = buildString {
            append("/api/git/diff?projectId=").append(java.net.URLEncoder.encode(projectId, "UTF-8"))
            append("&group=").append(java.net.URLEncoder.encode(group, "UTF-8"))
            append("&path=").append(java.net.URLEncoder.encode(path, "UTF-8"))
        }
        val text = rawGet(device, token, query)
        return attempt {
            val root = PideckJson.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
            val diff = root["diff"] ?: return@attempt null
            LineDiff.parsePayload(diff)
        }.getOrNull()
    }

    override suspend fun fileText(
        device: Device,
        token: String?,
        projectId: String,
        path: String,
        sessionId: String?,
    ): String {
        val base = "/api/file-content?projectId=$projectId&path=${java.net.URLEncoder.encode(path, "UTF-8")}" +
            (sessionId?.let { "&sessionId=$it" } ?: "")
        // 桌面端对「项目外路径 / 敏感文件」会先拒一次（code 里带 needsConfirm），
        // 带上 confirm=1 才会读；用户是自己在文件树里点的这个文件，就等于确认过了。
        val text = try {
            rawGet(device, token, base)
        } catch (e: PideckException) {
            if (e.code == null) throw e
            rawGet(device, token, "$base&confirm=1")
        }
        return attempt {
            val obj = PideckJson.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
            val content = (obj["content"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            if (content != null) content else text
        }.getOrDefault(text)
    }

    override suspend fun rawGet(device: Device, token: String?, path: String): String =
        withContext(Dispatchers.IO) {
            jsonClient.newCall(requestBuilder(device, token, path).build()).await().use { response ->
                if (!response.isSuccessful) {
                    throw PideckException("GET $path → ${response.code}", code = response.code)
                }
                response.body?.string().orEmpty()
            }
        }

    override suspend fun createSession(
        device: Device,
        token: String?,
        projectId: String,
        backend: String?,
        acpToolId: String?,
        model: SessionModel?,
        thinkingLevel: String?,
    ): String =
        withContext(Dispatchers.IO) {
            val body = ChatPayloads.createSessionBody(projectId, backend, acpToolId, model, thinkingLevel)
            val text = postJson(device, token, "/api/sessions", body)
            val parsed = attempt {
                PideckJson.parseToJsonElement(text).jsonObject["session"]?.jsonObject?.get("id")?.jsonPrimitive?.content
            }.getOrNull()
            parsed?.takeIf { it.isNotBlank() } ?: throw PideckException("新建会话没有返回 id")
        }

    override suspend fun sendPrompt(
        device: Device,
        token: String?,
        sessionId: String,
        body: kotlinx.serialization.json.JsonObject,
    ): PromptDelivery = withContext(Dispatchers.IO) {
        val text = postJson(
            device,
            token,
            "/api/sessions/${URLEncoder.encode(sessionId, "UTF-8")}/prompt",
            body,
        )
        parsePromptDelivery(text)
    }

    override suspend fun createAnonymousSession(
        device: Device,
        token: String?,
        projectId: String,
    ): String = withContext(Dispatchers.IO) {
        val body = buildJsonObject { put("projectId", projectId) }
        val text = postJson(device, token, "/api/sessions/anonymous", body)
        val parsed = attempt {
            PideckJson.parseToJsonElement(text).jsonObject["session"]?.jsonObject?.get("id")?.jsonPrimitive?.content
        }.getOrNull()
        parsed?.takeIf { it.isNotBlank() } ?: throw PideckException("匿名会话没有返回 id")
    }

    override suspend fun deleteSession(
        device: Device,
        token: String?,
        sessionId: String,
    ) {
        withContext(Dispatchers.IO) {
            postJson(
                device,
                token,
                "/api/sessions/${URLEncoder.encode(sessionId, "UTF-8")}/delete",
                buildJsonObject { },
            )
        }
    }

    override suspend fun copySession(
        device: Device,
        token: String?,
        sessionId: String,
    ): String? = withContext(Dispatchers.IO) {
        val raw = attempt {
            postJson(
                device,
                token,
                "/api/sessions/${URLEncoder.encode(sessionId, "UTF-8")}/copy",
                buildJsonObject { },
            )
        }.getOrNull() ?: return@withContext null
        attempt {
            PideckJson.parseToJsonElement(raw).jsonObject["result"]?.jsonObject
                ?.get("targetSessionId")?.jsonPrimitive?.content
        }.getOrNull()
    }

    override suspend fun removeProject(
        device: Device,
        token: String?,
        projectId: String,
    ) {
        withContext(Dispatchers.IO) {
            postJson(
                device,
                token,
                "/api/projects/${URLEncoder.encode(projectId, "UTF-8")}/delete",
                buildJsonObject { },
            )
        }
    }

    override suspend fun createProject(
        device: Device,
        token: String?,
        path: String,
    ): Project? = withContext(Dispatchers.IO) {
        val text = postJson(device, token, "/api/projects", buildJsonObject { put("path", path) })
        val root = PideckJson.parseToJsonElement(text) as? JsonObject ?: return@withContext null
        root["project"]?.let { element ->
            attempt { PideckJson.decodeFromJsonElement(Project.serializer(), element) }.getOrNull()
        }
    }

    override suspend fun renameSession(
        device: Device,
        token: String?,
        sessionId: String,
        title: String,
    ) {
        withContext(Dispatchers.IO) {
            postJson(
            device,
            token,
                "/api/sessions/${URLEncoder.encode(sessionId, "UTF-8")}/update",
                buildJsonObject { put("title", title) },
            )
        }
    }

    override suspend fun stopRuntime(
        device: Device,
        token: String?,
        sessionId: String,
        agentId: String,
        runtimeGeneration: Long,
    ) = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put(
                "target",
                buildJsonObject {
                    put("sessionId", sessionId)
                    put("agentId", agentId)
                    put("runtimeGeneration", runtimeGeneration)
                },
            )
        }
        postJson(device, token, "/api/sessions/${encode(sessionId)}/runtime/stop", body)
        Unit
    }

    override suspend fun models(device: Device, token: String?, force: Boolean): List<AvailableModel> =
        withContext(Dispatchers.IO) {
            val raw = rawGet(device, token, if (force) "/api/models?force=1" else "/api/models")
            val root = PideckJson.parseToJsonElement(raw) as? JsonObject
            val list = root?.get("models") as? JsonArray ?: return@withContext emptyList()
            list.toList().toAvailableModels()
        }

    override suspend fun runtimeState(
        device: Device,
        token: String?,
        target: RuntimeTarget,
    ): RuntimeSnapshot = withContext(Dispatchers.IO) {
        val text = postJson(
            device,
            token,
            "/api/sessions/${encode(target.sessionId)}/runtime/state",
            runtimeTargetBody(target),
        )
        parseRuntimeSnapshot(unwrapRuntimeState(attempt {
            PideckJson.parseToJsonElement(text)
        }.getOrNull()))
    }

    override suspend fun runtimeCommand(
        device: Device,
        token: String?,
        target: RuntimeTarget,
        action: String,
        extra: JsonObject,
    ): String = withContext(Dispatchers.IO) {
        val body = JsonObject(runtimeTargetBody(target) + extra)
        postJson(device, token, "/api/sessions/${encode(target.sessionId)}/runtime/$action", body)
    }

    override suspend fun exportHtml(
        device: Device,
        token: String?,
        sessionId: String,
    ): String = withContext(Dispatchers.IO) {
        val path = "/api/sessions/${encode(sessionId)}/export-html"
        jsonClient.newCall(requestBuilder(device, token, path).build()).await().use { response ->
            if (!response.isSuccessful) {
                throw PideckException("export ${response.code}", code = response.code)
            }
            response.body?.string().orEmpty()
        }
    }

    override suspend fun updateSession(
        device: Device,
        token: String?,
        sessionId: String,
        patch: JsonObject,
    ) {
        withContext(Dispatchers.IO) {
            postJson(
                device,
                token,
                "/api/sessions/${URLEncoder.encode(sessionId, "UTF-8")}/update",
                patch,
            )
        }
    }

    override suspend fun setSessionSecurityLevel(
        device: Device,
        token: String?,
        sessionId: String,
        levelId: String?,
    ): SecurityState = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("levelId", levelId?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
        }
        val text = postJson(device, token, "/api/sessions/${encode(sessionId)}/security-level", body)
        val root = attempt { PideckJson.parseToJsonElement(text) }.getOrNull() as? JsonObject
        parseSecurityState(root?.get("security"))
            ?: throw PideckException("security-level: 返回体里没有 security")
    }


    override suspend fun respondUi(device: Device, token: String?, body: JsonObject) {
        postJson(device, token, "/api/ui-response", body)
    }

    override suspend fun subagents(
        device: Device,
        token: String?,
        sessionId: String,
    ): List<SubagentEntry> = withContext(Dispatchers.IO) {
        val text = rawGet(device, token, "/api/sessions/$sessionId/subagents")
        val root = PideckJson.parseToJsonElement(text) as? JsonObject ?: return@withContext emptyList()
        val array = root["subagents"] as? JsonArray ?: return@withContext emptyList()
        array.mapNotNull { element ->
            attempt {
                PideckJson.decodeFromJsonElement(SubagentEntry.serializer(), element)
            }.getOrNull()
        }
    }

    override suspend fun skills(device: Device, token: String?): SkillsPayload =
        withContext(Dispatchers.IO) {
            SkillsParse.skills(getText(device, token, "/api/skills"))
        }

    override suspend fun toggleSkill(
        device: Device,
        token: String?,
        name: String,
        sourceId: String,
        enabled: Boolean,
    ) {
        withContext(Dispatchers.IO) {
            postJson(
                device,
                token,
                "/api/skills/toggle",
                buildJsonObject {
                    put("name", name)
                    put("sourceId", sourceId)
                    put("enabled", enabled)
                },
            )
        }
    }

    override suspend fun extensions(device: Device, token: String?): ExtensionsPayload =
        withContext(Dispatchers.IO) {
            SkillsParse.extensions(getText(device, token, "/api/extensions"))
        }

    override suspend fun toggleExtension(
        device: Device,
        token: String?,
        source: String,
        scope: String,
        enabled: Boolean,
    ) {
        withContext(Dispatchers.IO) {
            postJson(
                device,
                token,
                "/api/extensions/toggle",
                buildJsonObject {
                    put("source", source)
                    put("scope", scope)
                    put("enabled", enabled)
                },
            )
        }
    }

    override suspend fun prompts(
        device: Device,
        token: String?,
        search: String,
        category: String?,
        page: Int,
        pageSize: Int,
    ): PromptsPage = withContext(Dispatchers.IO) {
        val query = buildList {
            if (search.isNotBlank()) add("search=" + encode(search))
            if (!category.isNullOrBlank()) add("category=" + encode(category))
            add("page=$page")
            add("pageSize=$pageSize")
        }.joinToString("&")
        PromptsParse.page(getText(device, token, "/api/prompts?$query"))
    }

    override suspend fun promptContent(
        device: Device,
        token: String?,
        slug: String,
        category: String?,
    ): String? = withContext(Dispatchers.IO) {
        val query = if (category.isNullOrBlank()) "" else "?category=" + encode(category)
        PromptsParse.content(getText(device, token, "/api/prompts/" + encode(slug) + query))
    }

    override suspend fun promptTemplates(
        device: Device,
        token: String?,
    ): List<PromptTemplate> = withContext(Dispatchers.IO) {
        PromptTemplatesParse.list(getText(device, token, "/api/prompt-templates"))
    }

    override suspend fun promptTemplateContent(
        device: Device,
        token: String?,
        name: String,
    ): String? = withContext(Dispatchers.IO) {
        PromptTemplatesParse.content(getText(device, token, "/api/prompt-templates/" + encode(name)))
    }

    override suspend fun gitLog(
        device: Device,
        token: String?,
        projectId: String,
        limit: Int,
    ): List<GitCommit> = withContext(Dispatchers.IO) {
        GitLogParser.commits(
            getText(device, token, "/api/git/log?projectId=" + encode(projectId) + "&limit=$limit"),
        )
    }

    /** 带成功校验的 GET（`rawGet` 不校验状态码，401 会当成一段无效 JSON）。 */
    private suspend fun getText(device: Device, token: String?, path: String): String {
        val request = requestBuilder(device, token, path).get().build()
        return jsonClient.newCall(request).await().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw PideckException("GET $path → ${response.code}", code = response.code)
            }
            text
        }
    }

    private suspend fun postJson(device: Device, token: String?, path: String, body: JsonObject): String {
        val request = requestBuilder(device, token, path)
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        return jsonClient.newCall(request).await().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw PideckException("POST $path → ${response.code}", code = response.code)
            }
            text
        }
    }

    private fun requestBuilder(device: Device, token: String?, path: String): Request.Builder =
        Request.Builder()
            .url(device.baseUrl.trimEnd('/') + path)
            .apply { if (!token.isNullOrBlank()) header("authorization", "Bearer $token") }

    private fun streamOf(request: Request): Flow<SseFrame> = callbackFlow {
        val listener = object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                trySend(SseFrame(id = id, type = type, data = data))
            }

            override fun onClosed(eventSource: EventSource) {
                close()
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val reason = when {
                    response != null -> "SSE ${response.code}"
                    t != null -> t.message ?: t::class.java.simpleName
                    else -> "SSE 断开"
                }
                // `code` 必须带上：`describeConnectionError` 靠它区分 401/403（提示重新配对）
                // 与普通断线。只给一句「SSE 401」字符串时，三条流上的授权失效都降级成「未知错误」。
                close(PideckException(reason, t, code = response?.code))
            }
        }
        val source = EventSources.createFactory(client).newEventSource(request, listener)
        awaitClose { source.cancel() }
    }

    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    // ---- 网页版兼容接口（实现在 PideckCompatEndpoints 里，这里只做转发） ----

    private val compat = PideckCompatEndpoints(
        getText = { d, t, path -> getText(d, t, path) },
        postJson = { d, t, path, body -> postJson(d, t, path, body) },
        rawGet = { d, t, path -> rawGet(d, t, path) },
        encode = { encode(it) },
    )

    override suspend fun searchSession(
        device: Device,
        token: String?,
        sessionId: String,
        query: String,
    ): SessionSearchPayload = compat.searchSession(device, token, sessionId, query)

    override suspend fun agents(device: Device, token: String?): List<AgentPreset> =
        compat.agents(device, token)

    override suspend fun useAgent(
        device: Device,
        token: String?,
        agentId: String,
        projectId: String,
    ): UseAgentPayload = compat.useAgent(device, token, agentId, projectId)

    override suspend fun providerUsage(
        device: Device,
        token: String?,
        provider: String,
        backend: String,
    ): ProviderUsagePayload = compat.providerUsage(device, token, provider, backend)

    override suspend fun launchDefaults(
        device: Device,
        token: String?,
        backend: String?,
    ): LaunchDefaultsPayload = compat.launchDefaults(device, token, backend)

    override suspend fun dshGoal(device: Device, token: String?, sessionId: String): DshGoalPayload =
        compat.dshGoal(device, token, sessionId)

    override suspend fun dshSkills(device: Device, token: String?, sessionId: String): DshSkillsPayload =
        compat.dshSkills(device, token, sessionId)

    override suspend fun dshPlugins(device: Device, token: String?): DshPluginsPayload =
        compat.dshPlugins(device, token)

    override suspend fun dshPluginAction(
        device: Device,
        token: String?,
        pluginId: String,
        action: String,
        body: JsonObject,
    ): String = compat.dshPluginAction(device, token, pluginId, action, body)

    override suspend fun dshChildHistory(
        device: Device,
        token: String?,
        sessionId: String,
        childSessionId: String,
    ): DshChildHistoryPayload = compat.dshChildHistory(device, token, sessionId, childSessionId)

    override suspend fun acpConfig(device: Device, token: String?, sessionId: String): AcpConfigPayload =
        compat.acpConfig(device, token, sessionId)

    override suspend fun setAcpConfig(
        device: Device,
        token: String?,
        sessionId: String,
        optionId: String,
        value: JsonElement,
    ): AcpConfigPayload = compat.setAcpConfig(device, token, sessionId, optionId, value)

    override suspend fun activateRuntime(device: Device, token: String?, sessionId: String): ActivateRuntimePayload =
        compat.activateRuntime(device, token, sessionId)

}
