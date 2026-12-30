package dev.pideck.nativeapp.ui.chat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pideck.nativeapp.data.BusySendMode
import dev.pideck.nativeapp.data.ComposerMode
import dev.pideck.nativeapp.data.ReplySnapshot
import dev.pideck.nativeapp.data.TurnStats
import dev.pideck.nativeapp.data.formatTurnStats
import dev.pideck.nativeapp.data.TimelineItem
import dev.pideck.nativeapp.ui.theme.AppIconButton
import dev.pideck.nativeapp.ui.theme.ControlShape
import dev.pideck.nativeapp.data.FileNode
import dev.pideck.nativeapp.data.HostCommand
import dev.pideck.nativeapp.data.PendingImage
import dev.pideck.nativeapp.ui.theme.SelectChip
import java.util.Locale

@Composable
fun Composer(
    value: String,
    onValueChange: (String) -> Unit,
    sending: Boolean,
    busyMode: BusySendMode = BusySendMode.STEER,
    busyModes: List<BusySendMode> = BusySendMode.entries.toList(),
    onBusyModeChange: (BusySendMode) -> Unit = {},
    images: List<PendingImage>,
    imageError: String?,
    onAttach: () -> Unit,
    onRemoveImage: (String) -> Unit,
    onDismissImageError: () -> Unit,
    onSend: (BusySendMode) -> Unit,
    onStop: () -> Unit,
    mentionFiles: List<FileNode> = emptyList(),
    mentionIndexing: Boolean = false,
    hostCommands: List<HostCommand> = emptyList(),
    onNeedMention: () -> Unit = {},
    onNeedCommands: () -> Unit = {},
    onCommand: (CommandEntry) -> Unit = {},
    onOpenPrompts: () -> Unit = {},
    promptError: String? = null,
    onDismissPromptError: () -> Unit = {},
    mode: ComposerMode = ComposerMode.Normal,
    onModeChange: (ComposerMode) -> Unit = {},
) {
    // 输入区不需要一个「底板」：之前是 Surface + tonalElevation，会在底部铺出一条
    // 顶边笔直的浅色方块，跟圆角输入卡片放一起很割裂。改成向上渐隐的遮罩，
    // 消息滚到底下时被柔和地盖住，但看不出任何边界。
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.45f to MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                    1.0f to MaterialTheme.colorScheme.surface,
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            if (images.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(images, key = { it.id }) { image ->
                        AttachmentThumb(image = image, onRemove = { onRemoveImage(image.id) })
                    }
                }
            }
            if (promptError != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        promptError,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismissPromptError) { Text("知道了") }
                }
            }
            if (imageError != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        imageError,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismissImageError) { Text("知道了") }
                }
            }
            // `@文件` / `/命令` 的候选：只在输入框末尾正打着半截引用时出现
            val trigger = remember(value) { detectTrigger(value) }
            LaunchedEffect(trigger) {
                when (trigger) {
                    is ComposerTrigger.Mention -> onNeedMention()
                    is ComposerTrigger.Slash -> onNeedCommands()
                    null -> Unit
                }
            }
            when (trigger) {
                is ComposerTrigger.Mention -> ComposerSuggest(
                    files = filterMentionFiles(mentionFiles, trigger.query),
                    commands = emptyList(),
                    loading = mentionIndexing,
                    onPickFile = { node ->
                        onValueChange(applyMention(value, trigger, node))
                    },
                    onPickCommand = {},
                    modifier = Modifier.padding(bottom = 6.dp),
                )

                is ComposerTrigger.Slash -> ComposerSuggest(
                    files = emptyList(),
                    commands = commandEntries(hostCommands, trigger.query),
                    onPickFile = {},
                    onPickCommand = { entry -> onCommand(entry) },
                    modifier = Modifier.padding(bottom = 6.dp),
                )

                null -> Unit
            }
            // 计划模式的提示与操作栏在 bottomBar 顶部固定显示，这里不再重复占高。
            // 整条输入区就是一张卡片：正文在上，动作在下。
            // 以前是「圆形按钮 + 输入框 + 圆形按钮」并排，两个浮在框外的圆点看着很别扭。
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                ) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 26.dp, max = 160.dp),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 6,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                        decorationBox = { inner ->
                            Box {
                                if (value.isEmpty()) {
                                    Text(
                                        text = when (mode) {
                                            ComposerMode.Normal -> "发消息给这个会话…"
                                            ComposerMode.Plan -> "输入任务以生成计划"
                                            ComposerMode.Goal -> "输入要达成的目标，发送后会自动连续推进"
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIconButton(
                            icon = Icons.Default.AddPhotoAlternate,
                            contentDescription = "添加图片",
                            onClick = onAttach,
                            size = 32,
                            container = Color.Transparent,
                        )
                        // 提示词库：桌面端的「提示词」按钮，点开是搜索 + 分类 + 插入。
                        // 放在图片按钮右边，跟发送区隔开 —— 它是「往输入框塞东西」，不是发送动作。
                        AppIconButton(
                            icon = Icons.Default.MenuBook,
                            contentDescription = "提示词库",
                            onClick = onOpenPrompts,
                            size = 32,
                            container = Color.Transparent,
                        )
                        ModeChip(mode = mode, onModeChange = onModeChange)
                        Spacer(Modifier.weight(1f))
                        // 正在跑、而且框里有内容：先给一个「怎么发」的选择器，
                        // 停止按钮和发送按钮并存 —— 停止不会清掉输入框。
                        if (sending && value.isNotBlank()) {
                            BusySendPicker(mode = busyMode, modes = busyModes, onChange = onBusyModeChange)
                            Spacer(Modifier.width(8.dp))
                        }
                        if (sending) {
                            // 停止按钮画的是一个方块，没有 Icon → 没有可读文本，必须自己带描述，
                            // 否则读屏用户只知道「有个按钮」而不知道是停止。
                            FilledIconButton(
                                onClick = onStop,
                                shape = ControlShape,
                                modifier = Modifier
                                    .size(36.dp)
                                    .semantics { contentDescription = "停止当前任务" },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .background(
                                            MaterialTheme.colorScheme.onPrimary,
                                            RoundedCornerShape(2.dp),
                                        ),
                                )
                            }
                            if (value.isNotBlank()) Spacer(Modifier.width(8.dp))
                        }
                        if (!sending || value.isNotBlank()) {
                            FilledIconButton(
                                onClick = { onSend(busyMode) },
                                enabled = value.isNotBlank() || images.isNotEmpty(),
                                shape = ControlShape,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(Icons.Default.Send, contentDescription = "发送")
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 「这条消息怎么发」：加入当前回合 / 立即发送 / 排队到下一轮 / 并行发送。
 *
 * 只在会话还在跑、且输入框里有内容时出现 —— 空闲时发送没有歧义，多一个选择器只是噪音。
 * 可选项由后端决定（ACP 没有 steer 通道，那一格换成「立即发送」）。
 */
@Composable
private fun BusySendPicker(
    mode: BusySendMode,
    modes: List<BusySendMode>,
    onChange: (BusySendMode) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(
            shape = ControlShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.clickable { open = true },
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "选择发送方式",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            modes.forEach { entry ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(entry.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = entry.hint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    onClick = {
                        open = false
                        onChange(entry)
                    },
                )
            }
        }
    }
}

/**
 * 进入会话时的分块骨架屏：保留标题与会话上下文，不再用全屏转圈制造「卡住了」的错觉。
 * 与真实消息同宽的气泡块自底向上排布，拉到最新一页后平滑替换。
 */
@Composable
fun HistorySkeleton() {
    val shimmer = rememberInfiniteTransition(label = "historySkeleton").animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "historySkeletonAlpha",
    )
    val tint = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = shimmer.value)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.weight(1f))
        listOf(0.55f, 0.88f, 0.42f, 0.76f).forEach { width ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(width)
                    .height(if (width > 0.7f) 76.dp else 42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tint),
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = "正在加载最近的消息…",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

/**
 * 轻量「运行中」状态条：阶段 + 已用时 + 首字 + 工具数 + 呼吸灯。
 * 占一行、不挡输入；阶段从实时快照推导（思考 / 工具 / 生成正文 / 等待宿主）。
 */
@Composable
fun RunningStatusLine(
    stage: String,
    startedAt: Long,
    ttftMs: Long?,
    toolCount: Int,
    note: String?,
) {
    val pulse = rememberInfiniteTransition(label = "runningPulse").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "runningPulseAlpha",
    )
    val elapsed = if (startedAt > 0L) (System.currentTimeMillis() - startedAt).coerceAtLeast(0L) else 0L
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = scheme.primaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(scheme.primary.copy(alpha = pulse.value)),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = note?.takeIf { it.contains("还在跑") } ?: stage,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val parts = buildList {
                if (elapsed > 0L) add(formatRunningElapsed(elapsed))
                if (ttftMs != null && ttftMs > 0L) add("首字 ${formatRunningElapsed(ttftMs)}")
                if (toolCount > 0) add("工具 $toolCount")
            }
            if (parts.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = parts.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                    maxLines = 1,
                )
            }
        }
    }
}

fun runningStage(live: ReplySnapshot?): String = when {
    live == null -> "等待宿主响应…"
    live.text.isNotBlank() -> "生成正文…"
    live.tools.isNotEmpty() -> "执行工具…"
    live.reasoning.isNotBlank() -> "思考中…"
    else -> "运行中…"
}

fun runningToolCount(live: ReplySnapshot?): Int = live?.tools?.size ?: 0

private fun formatRunningElapsed(ms: Long): String =
    if (ms < 1_000L) "${ms}ms" else String.format(java.util.Locale.ROOT, "%.1fs", ms / 1000.0)

/**
 * 一轮回复的统计行（桌面端 `ComposerStatsLine` 的移动版）：首字等待 · 两档 tok/s · 缓存命中。
 *
 * 数来自宿主（`runtime/state` 的 perf + 命中率，与桌面端同源），本端秒表只在拿不到时兜底。
 * 常驻一行：没有数就显示破折号，别让它忽隐忽现把输入条顶来顶去。
 */
@Composable
fun TurnStatsLine(stats: TurnStats?, streaming: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val strokeWidth = 1.dp
    val cornerRadius = 16.dp
    // 「运行中」= 边框上跑一颗彗星（头亮、尾巴渐隐），代替原先浮在列表底部的「生成中」胶囊
    // 和第一版的「整圈旋转渐变」—— 后者在这么扁的一个圆角矩形上，光带扫过上下两条长边时
    // 一明一暗、四个角还各亮一下，看着像闪烁而不是在跑。
    // 动画值只在绘制阶段读：文字不重组、尺寸不变，长回答的追滚不会被带跑偏。
    val phase = if (streaming) {
        val transition = rememberInfiniteTransition(label = "turnStatsBorder")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "turnStatsBorderPhase",
        )
    } else {
        null
    }
    // 宽度和输入卡片对齐：输入区自己是 `padding(horizontal = 12.dp)` + `RoundedCornerShape(16.dp)`，
    // 这里必须用同一组数，否则一行字悬在中间、左右各差 4dp，看着像没对齐。
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .drawBehind {
                    val stroke = strokeWidth.toPx()
                    val inset = stroke / 2f
                    val topLeft = Offset(inset, inset)
                    val arcSize = Size(
                        width = (size.width - stroke).coerceAtLeast(0f),
                        height = (size.height - stroke).coerceAtLeast(0f),
                    )
                    val radius = CornerRadius(cornerRadius.toPx())
                    drawRoundRect(
                        color = scheme.outlineVariant.copy(alpha = 0.7f),
                        topLeft = topLeft,
                        size = arcSize,
                        cornerRadius = radius,
                        style = Stroke(width = stroke),
                    )
                    val spin = phase
                    if (spin != null && arcSize.width > 1f && arcSize.height > 1f) {
                        // 沿边框路径量长度，再按百分比截一段出来 —— 光带才会均匀地贴着圆角走
                        val outline = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(topLeft, arcSize),
                                    cornerRadius = radius,
                                ),
                            )
                        }
                        val measure = PathMeasure().apply { setPath(outline, false) }
                        // 顺时针跑：路径本身是逆时针方向的，所以让头沿路径**倒退**，
                        // 尾巴则朝路径正方向拖（`tailForwards = true`），视觉上就是顺时针。
                        drawComet(
                            measure = measure,
                            headFraction = 1f - spin.value,
                            tailFraction = 0.24f,
                            color = scheme.primary,
                            width = (strokeWidth * 2f).toPx(),
                            steps = 16,
                            tailForwards = true,
                        )
                    }
                },
        ) {
            Text(
                text = formatTurnStats(stats),
                style = MaterialTheme.typography.labelSmall,
                color = if (streaming) scheme.onSurface else scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 沿一条已测量的路径画一颗「彗星」：`headFraction` 处最亮，往后 `tailFraction` 长逐段淡出。
 *
 * 用 PathMeasure 截路径而不是画渐变，是因为这一行又扁又宽：渐变扫过上下两条长边时会
 * 同时亮两段，短边又几乎不亮，看着像闪烁。截路径的话光带是**匀速**沿周长走的。
 *
 * 注意每段的取法：路径方向是**从尾到头**，即 `start = head - tail*(i+1)/n` 要小于
 * `end = head - tail*i/n`。反着取（start 在 end 前面）会被下面的越界处理当成「绕一圈」，
 * 16 段各自盖住几乎整条边框，画出来就是一整圈实心色 —— 0.5.40 第一版就是这样，跑起来
 * 只看到边框变蓝、没有任何移动。
 */
private fun DrawScope.drawComet(
    measure: PathMeasure,
    headFraction: Float,
    tailFraction: Float,
    color: Color,
    width: Float,
    steps: Int = 14,
    /**
     * 尾巴朝路径**正方向**拖（配合 `headFraction = 1 - phase` 让彗星顺时针跑）。
     * 默认 false = 尾巴朝负方向拖，头沿正方向前进（逆时针）。
     */
    tailForwards: Boolean = false,
) {
    val length = measure.length
    if (length <= 0f) return
    val head = (((headFraction % 1f) + 1f) % 1f) * length
    val tail = (length * tailFraction).coerceAtLeast(1f)
    val segment = Path()
    // 第一遍画光晕（更粗、更淡），第二遍画本体的芯
    val passes = floatArrayOf(3.4f, 1f)
    val alphas = floatArrayOf(0.26f, 1f)
    for (pass in passes.indices) {
        val passWidth = width * passes[pass]
        val passAlpha = alphas[pass]
        for (index in 0 until steps) {
            val from = if (tailForwards) {
                head + tail * index / steps + length
            } else {
                head - tail * (index + 1) / steps + length
            }
            val to = if (tailForwards) {
                head + tail * (index + 1) / steps + length
            } else {
                head - tail * index / steps + length
            }
            // 尾 0f → 头 1f，线性淡出：平方会让后半截直接看不见，整条光带只剩一个点
            val fade = 1f - (index + 0.5f) / steps
            segment.reset()
            appendPathSegment(measure, from, to, segment, length)
            if (!segment.isEmpty) {
                drawPath(
                    path = segment,
                    color = color.copy(alpha = fade * passAlpha),
                    style = Stroke(width = passWidth, cap = StrokeCap.Round),
                )
            }
        }
    }
    // 头部再点一颗实心光点：只有渐隐的尾巴时看不出「在跑」，有个亮头才有方向感
    val headPoint = measure.getPosition(head)
    drawCircle(color = color, radius = width * 1.15f, center = headPoint)
}

/** 取 `[from, to]` 这一段路径；越过起点（0 或整周长）时拆成两段，别把整条路径都取出来。 */
private fun appendPathSegment(
    measure: PathMeasure,
    from: Float,
    to: Float,
    dest: Path,
    length: Float,
) {
    val a = ((from % length) + length) % length
    val b = ((to % length) + length) % length
    if (a <= b) {
        measure.getSegment(a, b, dest, true)
    } else {
        measure.getSegment(a, length, dest, true)
        measure.getSegment(0f, b, dest, false)
    }
}

/** 排队到下一轮的那几条：宿主不回传队列内容，这里只报数 + 头几个字。 */
@Composable
fun QueuedBanner(queued: List<String>) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Schedule,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "已排队 " + queued.size + " 条，本轮结束后自动发送：" +
                    queued.joinToString("；") { it.take(24) },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 并行问询面板：另开的匿名会话在本轮之外作答，答案不打断当前回合。
 *
 * 收尾后可以「插入输入框」，把它当成下一条消息的素材（桌面端也是这么带回主线的）。
 */
@Composable
fun ParallelAskCard(ask: ParallelAsk, onInsert: () -> Unit, onClose: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ask.busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Splitscreen,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "并行问询",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                AppIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = "关闭并行问询",
                    onClick = onClose,
                    size = 28,
                    container = Color.Transparent,
                )
            }
            Text(
                text = ask.question,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (ask.answer.isNotBlank()) {
                Text(
                    text = ask.answer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .heightIn(max = 180.dp)
                        .verticalScroll(rememberScrollState()),
                )
            }
            ask.error?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (ask.answer.isNotBlank()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onInsert) { Text("插入输入框") }
                }
            }
        }
    }
}

@Composable
private fun AttachmentThumb(image: PendingImage, onRemove: () -> Unit) {
    Box(modifier = Modifier.size(64.dp)) {
        val bitmap = image.bitmap
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = image.label,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
        Surface(
            onClick = onRemove,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shadowElevation = 2.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(20.dp),
        ) {
            Icon(
                Icons.Default.Close,
                contentDescription = "移除图片",
                modifier = Modifier.padding(3.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}


/**
 * 长按消息弹出的操作表。
 *
 * 只做「拿走内容」这一类动作（复制全文 / 复制代码块 / 复制思考过程），
 * 不做编辑或删除 —— 消息的权威副本在桌面端，这边改不动也不该假装能改。
 */
/**
 * 「编辑并重发」：改的是**这一条**用户消息，宿主会按 fork 出新的会话分支再把这句发出去。
 *
 * 原话保留一句话提醒「旧的分支还在磁盘上」，因为 pi 的 fork 不是就地改写。
 */
@Composable
fun EditMessageDialog(viewModel: ChatViewModel) {
    AlertDialog(
        onDismissRequest = { viewModel.closeEditMessage() },
        title = { Text("编辑并重发") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = viewModel.editDraft,
                    onValueChange = viewModel::editDraftChanged,
                    label = { Text("这一句改成") },
                    enabled = !viewModel.editBusy,
                    minLines = 2,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
                viewModel.editError?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    "会从这句开始 fork 出一个新分支，原来的分支留在会话文件里（桌面端还能找回）。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = viewModel::confirmEditMessage,
                enabled = viewModel.editDraft.isNotBlank() && !viewModel.editBusy,
            ) {
                Text(if (viewModel.editBusy) "处理中…" else "重发")
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.closeEditMessage() }, enabled = !viewModel.editBusy) {
                Text("取消")
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageActionsSheet(
    item: TimelineItem,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
    onFreeCopy: () -> Unit,
    onEditMessage: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    val text = when (item) {
        is TimelineItem.UserMessage -> item.text
        is TimelineItem.AssistantMessage -> item.text
    }
    val codes = if (item is TimelineItem.AssistantMessage) {
        parseMarkdown(item.text).filterIsInstance<MdBlock.Code>()
    } else {
        emptyList()
    }
    val thinking = (item as? TimelineItem.AssistantMessage)?.thinking

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
            Text(
                "这条消息",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
            SheetAction(
                label = "复制全文",
                detail = "${text.length} 字",
                enabled = text.isNotBlank(),
                onClick = { onCopy(text) },
            )
            SheetAction(
                label = "自由复制",
                detail = "选中一段再复制",
                enabled = text.isNotBlank(),
                onClick = onFreeCopy,
            )
            if (item is TimelineItem.UserMessage) {
                // 只对 pi 后端出现（dsh / acp 宿主没有 fork 动作），判定在 ViewModel 里
                SheetAction(
                    label = "编辑并重发",
                    detail = "从这一句 fork 出新分支",
                    enabled = text.isNotBlank(),
                    onClick = onEditMessage,
                )
            }
            if (codes.isNotEmpty()) {
                SheetAction(
                    label = "复制代码块",
                    detail = "${codes.size} 段 · ${codes.sumOf { it.code.length }} 字",
                    onClick = { onCopy(codes.joinToString("\n\n") { it.code }) },
                )
            }
            if (!thinking.isNullOrBlank()) {
                SheetAction(
                    label = "复制思考过程",
                    detail = "${thinking.length} 字",
                    onClick = { onCopy(thinking) },
                )
            }
        }
    }
}

@Composable
internal fun SheetAction(
    label: String,
    detail: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.ContentCopy,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.width(14.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.outline,
            modifier = Modifier.weight(1f),
        )
        Text(
            detail,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

/**
 * 输入框左下角的模式胶囊（正常 / 计划 / 目标）。
 *
 * 只在**聊天页**出现：模式是靠提示词前缀实现的（宿主 Web 侧没有 agentMessage 通道，
 * 指令会作为用户消息落盘、显示时由 `ComposerModePayloads.displayText` 剥掉），
 * 所以别把它搬到新建会话面板 —— 那里没有「发第一条消息」的时机。
 */
@Composable
private fun ModeChip(mode: ComposerMode, onModeChange: (ComposerMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        SelectChip(
            text = mode.label,
            onClick = { open = true },
            accent = mode != ComposerMode.Normal,
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ComposerMode.entries.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(entry.label) },
                    onClick = {
                        open = false
                        onModeChange(entry)
                    },
                    trailingIcon = if (entry == mode) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}
