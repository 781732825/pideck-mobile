package dev.pideck.nativeapp.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pideck.nativeapp.data.SessionSearchMatch
import dev.pideck.nativeapp.data.SessionSearchPayload
import kotlinx.coroutines.delay

/**
 * 会话内全文搜索（宿主 `/api/sessions/:id/search?q=`）。
 *
 * 搜索走服务端索引，不拉历史页；点命中项用已有 jumpKey 滚到对应消息（若在最近 300 条窗口内）。
 * 输入停 350ms 才发请求，避免每敲一个字都打一次宿主。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionSearchSheet(
    windowSize: Int,
    onQuery: suspend (String) -> SessionSearchPayload?,
    onDismiss: () -> Unit,
    onJumpTo: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<SessionSearchPayload?>(null) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val trimmed = query.trim()

    LaunchedEffect(trimmed) {
        if (trimmed.isEmpty()) {
            result = null
            loading = false
            failed = false
            return@LaunchedEffect
        }
        loading = true
        failed = false
        delay(350)
        val payload = onQuery(trimmed)
        loading = false
        if (payload == null) failed = true else result = payload
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("搜索本会话", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("输入关键词…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "仅显示当前手机已加载的最近 $windowSize 条附近；点命中项可跳转，更早的消息需先向上翻页。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(6.dp))
            val found = result
            when {
                loading -> Text("搜索中…", style = MaterialTheme.typography.bodySmall)
                failed -> Text("搜索失败，请检查主机连接后重试", color = MaterialTheme.colorScheme.error)
                trimmed.isEmpty() -> Text("输入关键词搜索历史消息（服务端全文索引）", style = MaterialTheme.typography.bodySmall)
                found == null || found.sessions.isEmpty() -> Text("没有找到匹配消息", style = MaterialTheme.typography.bodySmall)
                else -> {
                    val matches = found.sessions.flatMap { it.matches }
                    Text(
                        "命中 ${matches.size} 条 · ${found.totalHitSessions} 个会话${if (found.truncated) "（结果已截断）" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(matches, key = { idx, m -> "${m.messageId}-$idx" }) { _, match ->
                            SearchMatchRow(match = match, onClick = {
                                onJumpTo(match.messageId)
                                onDismiss()
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchMatchRow(match: SessionSearchMatch, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = MaterialTheme.shapes.small,
        tonalElevation = 1.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp)) {
            Text(
                if (match.isUser) "我" else "回复",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (match.isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                match.snippet,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
