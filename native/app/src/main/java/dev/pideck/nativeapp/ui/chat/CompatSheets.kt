package dev.pideck.nativeapp.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import dev.pideck.nativeapp.data.AgentPreset
import dev.pideck.nativeapp.data.ProviderUsagePayload
import dev.pideck.nativeapp.ui.theme.SelectChip

/** 供应商用量（宿主 `/api/usage/:provider`）—— 未开启时给出明确提示，不显示空表。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UsageSheet(
    onQuery: suspend (String, String) -> ProviderUsagePayload?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var provider by remember { mutableStateOf("openai") }
    var backend by remember { mutableStateOf("pi") }
    var payload by remember { mutableStateOf<ProviderUsagePayload?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(provider, backend) {
        loading = true
        payload = onQuery(provider, backend)
        loading = false
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, dragHandle = null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("供应商用量", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("openai", "anthropic", "gemini").forEach { p ->
                    SelectChip(text = p, accent = provider == p, onClick = { provider = p })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("pi", "dsh").forEach { b ->
                    SelectChip(text = b, accent = backend == b, onClick = { backend = b })
                }
            }
            val current = payload
            when {
                loading -> Text("查询中…", style = MaterialTheme.typography.bodySmall)
                current == null -> Text("查询失败，请检查主机连接", color = MaterialTheme.colorScheme.error)
                current.result?.disabled == true -> Text(
                    current.result.error.ifBlank { "主机未开启用量查询。" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    val lines = current.result?.displayLines().orEmpty()
                    if (lines.isEmpty()) Text("这个供应商暂时没有用量数据", style = MaterialTheme.typography.bodySmall)
                    else lines.forEach { (k, v) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(k, style = MaterialTheme.typography.bodySmall)
                            Text(v, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** 主 Agent 预设（宿主 `/api/agents` + `POST /api/agents/:id/use`）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentPickerSheet(
    currentProjectId: String?,
    onLoad: suspend () -> List<AgentPreset>,
    onUse: suspend (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var agents by remember { mutableStateOf<List<AgentPreset>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        agents = onLoad()
        loading = false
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
                Text("主 Agent 预设", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
            Text(
                "选中会用这个 Agent 在当前工作区开一个新会话；宿主没有配置预设时列表为空。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when {
                loading -> Text("加载中…", style = MaterialTheme.typography.bodySmall)
                currentProjectId.isNullOrBlank() -> Text(
                    "当前会话没有关联工作区，请先选一个工作区再使用预设。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error != null -> Text(error!!, color = MaterialTheme.colorScheme.error)
                agents.isEmpty() -> Text("主机没有可用的 Agent 预设", style = MaterialTheme.typography.bodySmall)
                else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    agents.forEach { agent ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("${agent.icon} ${agent.name}", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    agent.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                enabled = busyId == null,
                                onClick = {
                                    val project = currentProjectId ?: return@TextButton
                                    busyId = agent.id
                                    error = null
                                    scope.launch {
                                        runCatching { onUse(agent.id, project) }
                                            .onFailure { error = "打开失败：${it.message ?: "网络错误"}" }
                                        busyId = null
                                        onDismiss()
                                    }
                                },
                            ) { Text(if (busyId == agent.id) "打开中…" else "使用") }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
