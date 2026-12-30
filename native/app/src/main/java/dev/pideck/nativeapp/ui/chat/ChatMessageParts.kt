package dev.pideck.nativeapp.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pideck.nativeapp.data.TimelineItem
import dev.pideck.nativeapp.data.splitGoalBanner
import dev.pideck.nativeapp.data.ToolCategory
import dev.pideck.nativeapp.data.ToolCategoryMap
import dev.pideck.nativeapp.data.ProcessActivity
import dev.pideck.nativeapp.data.visibleMemberCount
import dev.pideck.nativeapp.data.ToolView
import dev.pideck.nativeapp.ui.theme.softPress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun UserBubble(
    item: TimelineItem.UserMessage,
    onLongPress: () -> Unit = {},
    flashTick: Int = 0,
) {
    // 高亮闪烁：从历史面板跳过来时闪三下，告诉人「落在这儿了」。
    // 只动颜色与描边（不碰尺寸），所以不会让列表跳高度、也不会把追滚带跑偏。
    val flash = remember { Animatable(0f) }
    LaunchedEffect(flashTick) {
        if (flashTick == 0) return@LaunchedEffect
        flash.snapTo(0f)
        repeat(3) {
            flash.animateTo(1f, tween(durationMillis = 170))
            flash.animateTo(0f, tween(durationMillis = 230))
        }
    }
    val container = MaterialTheme.colorScheme.primaryContainer
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
                onLongClick = onLongPress,
            ),
        horizontalArrangement = Arrangement.End,
    ) {
        Surface(
            color = androidx.compose.ui.graphics.lerp(container, accent, flash.value * 0.55f),
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 4.dp),
            border = if (flash.value > 0.01f) {
                BorderStroke(1.5.dp, accent.copy(alpha = flash.value))
            } else {
                null
            },
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                // 图片在文字上面：手机发的图通常是「图 + 一句话」的，先看图更顺
                if (item.images.isNotEmpty()) {
                    MessageImages(
                        images = item.images,
                        keyPrefix = item.key,
                        modifier = Modifier.padding(bottom = if (item.text.isBlank()) 0.dp else 8.dp),
                    )
                }
                if (item.text.isNotBlank()) {
                    Text(
                        text = item.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    text = clock(item.timestamp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}


/**
 * 目标模式的小横条（`[GOAL MODE ACTIVE] Round: 1/32` 这类）。
 *
 * 一句话、单行、等宽一点的字宽，左边一个点；不抢正文的版面，也不跟工具卡混淆。
 */
@Composable
private fun GoalModeBanner(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)),
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun AssistantBlock(
    item: TimelineItem.AssistantMessage,
    onLongPress: () -> Unit = {},
    onOpenDetail: (DetailContent) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
                onLongClick = onLongPress,
            ),
    ) {
        item.thinking?.let { thinking ->
            ThinkingCard(
                text = thinking,
                streaming = item.streaming,
                onOpen = {
                    onOpenDetail(
                        DetailContent(
                            title = if (item.streaming) "思考过程（进行中）" else "思考过程",
                            hint = "太长不想滚？长按选中一段就行；也可以直接复制全文，或让宿主翻一遍",
                            text = thinking,
                            translatable = true,
                        ),
                    )
                },
            )
            Spacer(Modifier.size(8.dp))
        }

        item.tools.forEach { tool ->
            ToolCard(tool, onOpen = { onOpenDetail(toolDetailOf(tool)) })
            Spacer(Modifier.size(6.dp))
        }

        // 目标模式那些「继续干、还剩几轮」的记账行收成一条小横条，别当正文段落铺开。
        val (goalBanner, body) = remember(item.text) { splitGoalBanner(item.text) }
        if (goalBanner != null) {
            GoalModeBanner(goalBanner)
            Spacer(Modifier.size(6.dp))
        }

        if (body.isNotBlank()) {
            // 几万字的一条回复一次性铺开会同时建出上百个 Text，滚动直接掉帧；
            // 收尾后先展示前 6000 字，要看全文点一下再展开。
            val long = !item.streaming && body.length > LONG_TEXT_LIMIT
            var expanded by remember(item.key) { mutableStateOf(false) }
            val shown = if (long && !expanded) body.take(LONG_TEXT_LIMIT) else body
            MarkdownText(markdown = shown, streaming = item.streaming)
            if (long && !expanded) {
                TextButton(onClick = { expanded = true }) {
                    Text("展开全文（共 ${body.length} 字）")
                }
            }
        }

        item.errorText?.let { message ->
            Spacer(Modifier.size(6.dp))
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        if (!item.streaming && item.timestamp > 0) {
            Text(
                text = clock(item.timestamp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * 过程组：连续的过程条目（思考 + 工具调用）折成一行摘要，点开才铺开细节。
 *
 * 桌面端就是这么渲染的：跑起来之后屏幕上只有「读取 · 搜索 · 2 次调用」这样一行，
 * 正文与细节要主动展开 —— 长回合里这能把几十屏的过程压成几行。
 */
/** 过程分组里的一段思考（0.5.43 起统一渲染在工具卡下方）。 */
private data class ThinkingPiece(val key: String, val text: String, val streaming: Boolean)

/**
 * 组内一条成员。**按真实时序排**：每条 assistant 消息里先有思考、再有它触发的工具调用
 * （对齐桌面端 `buildTurnDisplay` —— 思考组与工具组都是按 run.items 的顺序入列表的）。
 *
 * 0.5.43 曾把思考统一挪到组体底部，0.5.45 按用户截图改回来：39 段思考全堆在 83 张工具卡下面，
 * 看不出「这一条命令是在想完之后跑的」。
 */
private sealed interface ProcessMember {
    data class Tool(val tool: ToolView) : ProcessMember

    data class Thinking(val piece: ThinkingPiece, val index: Int, val total: Int) : ProcessMember

    /** Web 端的「中间回复」：一轮里说过又被后面正文顶掉的那几段。 */
    data class Interim(val text: String, val index: Int, val total: Int) : ProcessMember
}

/** 中间回复：一行预览，点开看全文（同思考卡的处理方式）。 */
@Composable
private fun InterimLine(text: String, counter: String?, onOpen: () -> Unit) {
    val preview = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 前缀不再写「中间回复 1/2」：统一图标 + 计数（用户要求这类前缀换成图片）
        Icon(
            imageVector = Icons.Default.Forum,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(14.dp),
        )
        if (counter != null) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = counter,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        Spacer(Modifier.size(8.dp))
        Text(
            text = preview,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 组头统计（结束态）：图标 + 次数，口径与桌面端 `ProcessGroupStep` 一致 ——
 * 工具按类别归并（最多三类），思考一次一颗「脑」，中间回复一段一次「对话」。
 *
 * 以前这里是 `ProcessActivity.summary` 拼出来的「执行命令 ×6 · 思考 ×7」文字 + 🔧💭💬 emoji，
 * 图标一套走下来（思考/中间回复/工具）就它还在用 emoji。
 */
@Composable
private fun ProcessHeaderStats(toolNames: List<String>, thinkingCount: Int, interimCount: Int) {
    // 桌面端组头只画「主类别图标 + 工具总数」，不按类别拆开（13 个 bash 是 13，不是 12+1）。
    val top = toolNames
        .groupingBy { ToolCategoryMap.of(it) }
        .eachCount()
        .maxByOrNull { it.value }
        ?.key
    val any = top != null || thinkingCount > 0 || interimCount > 0
    if (!any) {
        Text(
            text = "过程",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    var first = true
    if (top != null) {
        first = false
        Icon(
            imageVector = categoryIcon(top),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.size(3.dp))
        Text(
            text = "${toolNames.size}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (thinkingCount > 0) {
        if (!first) HeaderDot()
        first = false
        Icon(
            imageVector = Icons.Default.Psychology,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.size(3.dp))
        Text(
            text = "$thinkingCount",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (interimCount > 0) {
        if (!first) HeaderDot()
        Icon(
            imageVector = Icons.Default.Forum,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.size(3.dp))
        Text(
            text = "$interimCount",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HeaderDot() {
    Text(
        text = "·",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(horizontal = 5.dp),
    )
}

@Composable
fun ProcessGroupBlock(
    row: ChatRow.Process,
    autoOpen: Boolean,
    onOpenDetail: (DetailContent) -> Unit = {},
) {
    // 手动开关优先：点过就以用户为准（桌面端 `manualGroupIds` 同一语义）。
    // 以前直接用 `LaunchedEffect(autoOpen)` 覆盖 open，跑完收尾那一刻会把用户刚展开的组收回去。
    // （用「点过没有 + 点成了什么」两个布尔，别用可空 Boolean —— rememberSaveable 对 null 不友好）
    var manualSet by rememberSaveable(row.key) { mutableStateOf(false) }
    var manualOpen by rememberSaveable(row.key) { mutableStateOf(autoOpen) }
    val open = if (manualSet) manualOpen else autoOpen

    val tools = row.steps.flatMap { it.tools }
    val thinkingTotal = row.steps.count { it.thinking?.isNotBlank() == true }
    val interimTotal = row.steps.sumOf { it.interim.size }
    val members: List<ProcessMember> = buildList {
        var thinkingIndex = 0
        var interimIndex = 0
        for (step in row.steps) {
            val text = step.thinking?.takeIf { it.isNotBlank() }
            if (text != null) {
                thinkingIndex += 1
                add(
                    ProcessMember.Thinking(
                        piece = ThinkingPiece(step.key, text, step.streaming),
                        index = thinkingIndex,
                        total = thinkingTotal,
                    ),
                )
            }
            step.tools.forEach { add(ProcessMember.Tool(it)) }
            step.interim.forEach { piece ->
                interimIndex += 1
                // 只有思考的条目也占一个计数（对齐桌面端的 💬），但不画空行。
                if (piece.isNotBlank()) add(ProcessMember.Interim(piece, interimIndex, interimTotal))
            }
        }
    }
    // 挂载预算：桌面端组内 >32 条只挂后 32，超出给「显示更早的 N 条步骤」
    var batches by rememberSaveable(row.key) { mutableIntStateOf(0) }
    val shown = visibleMemberCount(members.size, batches)
    val hidden = members.size - shown
    val visibleMembers = members.takeLast(shown)

    Column(modifier = Modifier.fillMaxWidth()) {
        // 运行中给最后一条工具的参数摘要（桌面端 `lastToolDetail` 同款）：
        // 光一句「正在执行命令」在长回合里等于没信息。
        val runningDetail = if (row.streaming) tools.lastOrNull()?.let { ProcessActivity.toolDetail(it) } else null

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    manualSet = true
                    manualOpen = !open
                }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (open) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.outline,
            )
            Spacer(Modifier.size(4.dp))
            if (row.streaming) {
                // 运行中要的是「正在干什么」，文字比图标有用（最后一条工具的类别 + 参数摘要）
                Text(
                    text = row.summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = runningDetail != null),
                )
            } else {
                // 结束态与桌面端一致：当前最主要的那个类别 → 图标；各类次数跟在图标后面
                Row(
                    modifier = Modifier.weight(1f, fill = runningDetail != null),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProcessHeaderStats(
                        toolNames = row.toolNames,
                        thinkingCount = row.thinkingCount,
                        interimCount = row.interimCount,
                    )
                }
            }
            if (runningDetail != null) {
                Text(
                    text = " · ",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                Text(
                    text = runningDetail,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                spanText(row.durationMs)?.let { span ->
                    Text(
                        text = " · $span",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
            if (row.streaming) {
                Spacer(Modifier.size(8.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.5.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        AnimatedVisibility(visible = open, enter = fadeIn(tween(140)), exit = fadeOut(tween(90))) {
            val inner = rememberScrollState()
            val lineColor = MaterialTheme.colorScheme.outlineVariant
            // 组里也是流式追加：不钉住的话新工具卡长在可视区外，看着像「没跟上」
            LaunchedEffect(members.size, row.streaming) {
                if (row.streaming) {
                    withFrameNanos { }
                    inner.scrollTo(inner.maxValue)
                }
            }
            // 跑完再打开要从头看：流式时被钉在底部，收尾后位置会停在最后一条，
            // 展开第一眼看到的是「结尾的思考」，容易误以为顺序不对。
            LaunchedEffect(open, row.streaming) {
                if (open && !row.streaming) {
                    withFrameNanos { }
                    inner.scrollTo(0)
                }
            }
            // 组体样式对齐桌面端：缩进 + 左侧 2dp 竖线，不再是一张圆角卡片
            // （桌面 `.ml-5 border-l-2 border-border-subtle pl-3`）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, top = 2.dp)
                    .drawBehind {
                        drawRect(
                            color = lineColor,
                            topLeft = Offset.Zero,
                            size = Size(2.dp.toPx(), size.height),
                        )
                    }
                    .padding(start = 12.dp)
                    .heightIn(max = 320.dp)
                    .verticalScroll(inner)
                    .padding(vertical = 2.dp),
            ) {
                if (hidden > 0) {
                    TextButton(
                        onClick = { batches += 1 },
                        modifier = Modifier.padding(bottom = 2.dp),
                    ) {
                        Text(
                            text = "显示更早的 ${minOf(hidden, 32)} 条步骤",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                visibleMembers.forEachIndexed { index, member ->
                    when (member) {
                        is ProcessMember.Tool -> ToolCard(
                            tool = member.tool,
                            onOpen = { onOpenDetail(toolDetailOf(member.tool)) },
                        )

                        is ProcessMember.Interim -> InterimLine(
                            text = member.text,
                            counter = if (member.total > 1) "${member.index}/${member.total}" else null,
                            onOpen = {
                                onOpenDetail(
                                    DetailContent(
                                        title = "中间回复",
                                        hint = "这一段是过程里说的，后面又被正文顶掉了",
                                        text = member.text,
                                        translatable = true,
                                    ),
                                )
                            },
                        )

                        is ProcessMember.Thinking -> ThinkingCard(
                            text = member.piece.text,
                            streaming = member.piece.streaming,
                            counter = if (member.total > 1) "${member.index}/${member.total}" else null,
                            onOpen = {
                                onOpenDetail(
                                    DetailContent(
                                        title = if (member.total > 1) {
                                            "思考 ${member.index}/${member.total}"
                                        } else {
                                            "思考过程"
                                        },
                                        hint = "太长不想滚？长按选中一段就行；也可以直接复制全文，或让宿主翻一遍",
                                        text = member.piece.text,
                                        translatable = true,
                                    ),
                                )
                            },
                        )
                    }
                    if (index != visibleMembers.lastIndex) Spacer(Modifier.size(6.dp))
                }
            }
        }
    }
}

/** 「850ms」/「1.2s」/「1m02s」；0 或负数返回 null（不显示）。 */
private fun spanText(ms: Long): String? {
    if (ms <= 0) return null
    if (ms < 1000) return "${ms}ms"
    val totalSeconds = ms / 1000
    if (totalSeconds < 60) {
        val tenth = ((ms % 1000) / 100).toInt()
        return "$totalSeconds.${tenth}s"
    }
    return "${totalSeconds / 60}m${(totalSeconds % 60).toString().padStart(2, '0')}s"
}

/**
 * 思考卡：**只占一行**，点开是「自由复制」同款浮窗。
 *
 * 以前是就地展开（卡片自己撑高），长思考一展开就把整轮回复推走、还很难挑出其中一段复制；
 * 换成浮窗后与原位滚动互不干扰，浮窗里能直接拖选。
 */
@Composable
private fun ThinkingCard(
    text: String,
    streaming: Boolean,
    onOpen: () -> Unit,
    title: String? = null,
    counter: String? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .softPress(RoundedCornerShape(10.dp), onOpen),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 组内不再写「思考 3/7」这类文字前缀：图标 + 计数就够
            Icon(
                imageVector = Icons.Default.Psychology,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            if (counter != null) {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = counter,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            if (title != null) {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (streaming) {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "进行中",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            // 组内默认露出思考内容的第一行（网页版就是这样：一眼能看出在想什么），
            // 组外那张「思考过程」卡不需要预览，标题已经说明了。
            val preview = text.trim().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            if (streaming && text.isNotBlank()) {
                // 流式中直接把正在写的思考铺出来（跟着 token 长，最多 8 行）；
                // 本次思考结束、streaming 落回 false 才收成一行头部预览。
                Spacer(Modifier.size(8.dp))
                Text(
                    text = text.trim(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else if (counter != null && preview.isNotBlank()) {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = preview,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Text(
                text = "${text.length} 字",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
            Icon(
                imageVector = Icons.Default.OpenInFull,
                contentDescription = "展开",
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

/**
 * 工具卡：一行摘要，点开是「自由复制」同款浮窗（入参 / 结果 / 错误都在里面，等宽显示）。
 *
 * 同样是「不再就地展开」：命令输出动辄几百行，塞在气泡里既挤又没法滚动，
 * 浮窗里能滚、能选、能一次复制全文。
 */
/**
 * 工具图标：**逐条照搬桌面端的 `CATEGORY_ICONS`**（lucide → Material 最接近的那颗）。
 *
 * | 桌面端 | lucide | 这里 |
 * |---|---|---|
 * | read | FileText | Description |
 * | readImage | Image | Image |
 * | search | Search | Search |
 * | write | FilePlus | NoteAdd |
 * | edit | SquarePen | Edit |
 * | commands | Terminal | Terminal |
 * | code | SquareCode | Code |
 * | webSearch / webFetch | Globe | Language |
 * | subagents | Network | AccountTree |
 * | plan | ListChecks | Checklist |
 * | questions | MessageCircleQuestionMark | Forum |
 * | tools | Wrench | Build |
 */
private fun toolIcon(name: String): ImageVector = categoryIcon(ToolCategoryMap.of(name))

private fun categoryIcon(category: ToolCategory): ImageVector = when (category) {
    ToolCategory.Read -> Icons.Default.Description
    ToolCategory.ReadImage -> Icons.Default.Image
    ToolCategory.Search -> Icons.Default.Search
    ToolCategory.Write -> Icons.Default.NoteAdd
    ToolCategory.Edit -> Icons.Default.Edit
    ToolCategory.Commands -> Icons.Default.Terminal
    ToolCategory.Code -> Icons.Default.Code
    ToolCategory.WebSearch, ToolCategory.WebFetch -> Icons.Default.Language
    ToolCategory.Subagents -> Icons.Default.AccountTree
    ToolCategory.Plan -> Icons.Default.Checklist
    ToolCategory.Questions -> Icons.Default.Forum
    ToolCategory.Tools -> Icons.Default.Build
}

@Composable
private fun ToolCard(tool: ToolView, onOpen: () -> Unit = {}) {
    val tint = when {
        tool.isError -> MaterialTheme.colorScheme.error
        tool.isSettled -> Color(0xFF4CAF50)
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .softPress(RoundedCornerShape(10.dp), onOpen),
    ) {
        Column {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            run {
                // 以前是一颗 7dp 小圆点，只能看出成功/失败；换成按工具类型选的图标
                Icon(
                    imageVector = toolIcon(tool.name),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = tool.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = toolSummary(tool),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Default.OpenInFull,
                    contentDescription = "展开",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        // 工具结果里的图片（宿主 0.11.0 起）：折叠态就给缩略图，不然用户只看到一句保存路径。
        if (tool.images.isNotEmpty()) {
            MessageImages(
                images = tool.images,
                keyPrefix = "tool-${tool.id}",
                modifier = Modifier.padding(horizontal = 10.dp).padding(bottom = 8.dp),
            )
        }
        }
    }
}

/** 工具卡点开后浮窗里的正文：入参 / 错误 / 结果，等宽显示。 */
private fun toolDetailOf(tool: ToolView): DetailContent {
    val body = buildString {
        tool.input?.let { append("入参\n").append(it).append("\n\n") }
        tool.errorText?.let { append("错误\n").append(it) }
        if (tool.errorText == null) {
            tool.output?.let { append("结果\n").append(it) }
        }
    }.trim()
    val hint = when {
        tool.isError -> "这条调用出错了：说明在「错误」那一段"
        tool.state.contains("running") -> "还在跑，结果会随流式更新"
        else -> tool.name + " · " + toolSummary(tool)
    }
    return DetailContent(
        title = tool.name,
        hint = hint.take(90),
        text = body.ifBlank { "（这条调用没有留下入参和结果）" },
        mono = true,
    )
}

private fun toolSummary(tool: ToolView): String {
    tool.errorText?.let { return it.lineSequence().firstOrNull().orEmpty().take(80) }
    val source = tool.input ?: tool.output ?: return if (tool.isSettled) "完成" else "运行中…"
    return source.lineSequence().firstOrNull().orEmpty().take(80).ifBlank { "…" }
}

private val clockFormat = SimpleDateFormat("HH:mm", Locale.US)

private const val LONG_TEXT_LIMIT = 6000

internal fun clock(millis: Long): String =
    if (millis <= 0) "" else clockFormat.format(Date(millis))
