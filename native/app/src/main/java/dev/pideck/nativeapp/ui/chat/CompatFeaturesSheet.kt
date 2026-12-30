package dev.pideck.nativeapp.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.pideck.nativeapp.data.AcpConfigPayload
import dev.pideck.nativeapp.data.ActivateRuntimePayload
import dev.pideck.nativeapp.data.DshChildHistoryPayload
import dev.pideck.nativeapp.data.DshGoalPayload
import dev.pideck.nativeapp.data.DshPluginsPayload
import dev.pideck.nativeapp.data.DshSkillsPayload
import dev.pideck.nativeapp.data.LaunchDefaultsPayload
import dev.pideck.nativeapp.ui.theme.AppButton
import dev.pideck.nativeapp.ui.theme.AppButtonStyle
import dev.pideck.nativeapp.ui.theme.SelectChip
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private enum class CompatTab(val label: String) {
    Launch("启动默认"), Goal("目标/技能"), Plugins("插件"), Acp("ACP 配置"),
}

/**
 * 网页版高级功能的移动端只读/轻量操作入口（宿主 0.16.0 已有接口）。
 *
 * 「先看再操作」：所有读取都失败降级为空，不阻塞聊天；写操作（插件启停/ACP 选项/激活运行时）
 * 都由用户明确点击触发，并在按钮旁显示返回的错误。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompatFeaturesSheet(
    onDismiss: () -> Unit,
    onLaunchDefaults: suspend (String?) -> LaunchDefaultsPayload?,
    onDshGoal: suspend () -> DshGoalPayload?,
    onDshSkills: suspend () -> DshSkillsPayload?,
    onDshPlugins: suspend () -> DshPluginsPayload?,
    onDshPluginAction: suspend (String, String, JsonObject) -> String?,
    onDshChildHistory: suspend (String) -> DshChildHistoryPayload?,
    onAcpConfig: suspend () -> AcpConfigPayload?,
    onSetAcpConfig: suspend (String, JsonElement) -> AcpConfigPayload?,
    onActivateRuntime: suspend () -> ActivateRuntimePayload?,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(CompatTab.Launch) }
    var backend by remember { mutableStateOf<String?>(null) }
    var launch by remember { mutableStateOf<LaunchDefaultsPayload?>(null) }
    var goal by remember { mutableStateOf<DshGoalPayload?>(null) }
    var skills by remember { mutableStateOf<DshSkillsPayload?>(null) }
    var plugins by remember { mutableStateOf<DshPluginsPayload?>(null) }
    var acp by remember { mutableStateOf<AcpConfigPayload?>(null) }
    var childId by remember { mutableStateOf("") }
    var childHistory by remember { mutableStateOf<DshChildHistoryPayload?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(tab, backend) {
        status = null
        when (tab) {
            CompatTab.Launch -> launch = onLaunchDefaults(backend)
            CompatTab.Goal -> {
                goal = onDshGoal()
                skills = onDshSkills()
            }
            CompatTab.Plugins -> plugins = onDshPlugins()
            CompatTab.Acp -> acp = onAcpConfig()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, dragHandle = null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("主机高级功能", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompatTab.entries.forEach { t ->
                    SelectChip(text = t.label, accent = tab == t, onClick = { tab = t })
                }
            }
            status?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                when (tab) {
                    CompatTab.Launch -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(null, "pi", "dsh").forEach { b ->
                                SelectChip(
                                    text = b ?: "全部",
                                    accent = backend == b,
                                    onClick = { backend = b },
                                )
                            }
                        }
                        val defaults = launch?.defaults.orEmpty()
                        if (defaults.isEmpty()) Text("主机没有配置启动默认值", style = MaterialTheme.typography.bodySmall)
                        else defaults.forEach { (k, v) ->
                            Text("$k = ${v.toString().take(160)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    CompatTab.Goal -> {
                        Text("当前目标：${goal?.goal?.toString()?.take(300) ?: "未设置"}", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(4.dp))
                        val list = skills?.skills.orEmpty()
                        Text("DSH 技能 ${list.size} 项", style = MaterialTheme.typography.labelSmall)
                        list.forEach { Text(it.toString().take(200), style = MaterialTheme.typography.bodySmall) }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = childId,
                            onValueChange = { childId = it },
                            label = { Text("子代理会话 id（查看历史）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AppButton(
                            text = "读取子代理历史",
                            enabled = childId.isNotBlank() && !busy,
                            style = AppButtonStyle.Ghost,
                            onClick = {
                                busy = true
                                scope.launch {
                                    childHistory = onDshChildHistory(childId.trim())
                                    busy = false
                                }
                            },
                        )
                        childHistory?.let { h ->
                            Text("消息 ${h.messages.size} 条${if (h.hasMore) "（还有更早）" else ""}", style = MaterialTheme.typography.labelSmall)
                            h.messages.take(8).forEachIndexed { idx, m ->
                                Text("${idx + 1}. ${m.toString().take(180)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    CompatTab.Plugins -> {
                        val dyn = plugins?.dynamic.orEmpty()
                        val stat = plugins?.static.orEmpty()
                        if (dyn.isEmpty() && stat.isEmpty()) {
                            Text("主机没有可用的 DSH 插件（或该宿主未开启插件系统）", style = MaterialTheme.typography.bodySmall)
                        } else {
                            (dyn + stat).forEach { p ->
                                val id = p["pluginId"]?.toString()?.trim('"').orEmpty()
                                val name = p["name"]?.toString()?.trim('"').orEmpty()
                                val active = p["activeRun"]?.toString()?.trim('"').orEmpty()
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(name.ifBlank { id }, style = MaterialTheme.typography.bodySmall)
                                        if (active.isNotBlank()) Text(active, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (id.isNotBlank()) {
                                        listOf("run", "stop", "uninstall").forEach { action ->
                                            TextButton(enabled = !busy, onClick = {
                                                busy = true
                                                scope.launch {
                                                    runCatching { onDshPluginAction(id, action, JsonObject(emptyMap())) }
                                                        .onSuccess { status = "插件 $action 已发送" }
                                                        .onFailure { status = "插件 $action 失败：${it.message}" }
                                                    busy = false
                                                }
                                            }) { Text(action) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    CompatTab.Acp -> {
                        AppButton(
                            text = "激活当前会话运行时",
                            enabled = !busy,
                            style = AppButtonStyle.Ghost,
                            onClick = {
                                busy = true
                                scope.launch {
                                    val res = onActivateRuntime()
                                    status = if (res?.result?.ok == true) "运行时已激活" else "激活失败：${res?.result?.error?.code ?: "未激活"}"
                                    busy = false
                                }
                            },
                        )
                        Spacer(Modifier.height(6.dp))
                        val options = acp?.options.orEmpty()
                        if (options.isEmpty()) Text("当前会话没有可配置的 ACP 选项", style = MaterialTheme.typography.bodySmall)
                        else options.forEach { opt ->
                            val locked = !opt.lockedReason.isNullOrBlank()
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(opt.label.ifBlank { opt.optionId }, style = MaterialTheme.typography.bodySmall)
                                    Text("当前：${opt.value?.toString() ?: "—"}${if (locked) " · ${opt.lockedReason}" else ""}", style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(
                                    enabled = !locked && !busy,
                                    onClick = {
                                        busy = true
                                        scope.launch {
                                            acp = onSetAcpConfig(opt.optionId, JsonPrimitive("toggle"))
                                            busy = false
                                        }
                                    },
                                ) { Text("切换") }
                            }
                        }
                    }
                }
            }
        }
    }
}
