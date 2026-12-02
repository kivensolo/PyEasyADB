@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.easyadb.ui.console

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.easyadb.ui.designsystem.easyAdbColors
import com.easyadb.ui.designsystem.easyAdbMonospace
import com.easyadb.ui.designsystem.easyAdbTokens
import com.easyadb.ui.designsystem.hoverBackground
import com.easyadb.ui.designsystem.logColor
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 控制台日志条目。
 *
 * 通过 [createLogFlow] 创建日志桥接，Main.kt 中调用返回的 appender 函数
 * 即可将日志推送到控制台面板。[timestamp] 为 HH:mm:ss 格式的时间戳，
 * [level] 对应 [LogLevel.value]（0=TRACE, 1=DEBUG, 2=INFO, 3=WARN, 4=ERROR），
 * 用于 [logColor]（主题化日志级别色）着色。
 */
data class LogEntry(
    val timestamp: String,
    val message: String,
    val level: Int = 2
)

/**
 * 控制台面板 —— 显示应用自身日志，支持着色和清空。
 *
 * 对应 Python `BottomWindow.py` 中的控制台输出区域。
 *
 * ## 设计要点
 * - **布局**：左侧垂直工具栏（自动滚动图标 + 清空图标）+ 右侧日志列表，对齐 Python 风格。
 * - **数据源**：通过 [logFlow] 接收 [LogEntry] 列表，由 `collectAsState` 驱动 UI 重组。
 *   通过 [onClear] 回调清空日志。
 * - **渲染**：使用 `LazyColumn` 高效渲染，仅显示最近 1000 条。
 * - **着色**：日志级别颜色使用 [logColor] 映射（随明暗主题切换），字体为 `Monospace`。
 * - **自动滚动**：默认开启（图标高亮），新日志到达时自动滚动到底部；点击切换为手动滚动。
 */
@Composable
fun ConsolePanel(
    logFlow: MutableStateFlow<List<LogEntry>>,
    modifier: Modifier = Modifier,
    /** 日志字号 px（SP-6002 设置弹窗「控制台字号」；H5 conFont 12/13/14） */
    fontSizePx: Int = 10,
    /** 显示的日志上限行数（SP-6002 设置弹窗「控制台日志上限」；超出丢弃最早） */
    logLimit: Int = 1000
) {
    val logs by logFlow.collectAsState()
    val listState = rememberLazyListState()
    var autoScroll by remember { mutableStateOf(true) }

    LaunchedEffect(logs.size) {
        if (autoScroll && logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    // ── 选区代际：防 SelectionContainer 悬空选区崩溃（与 LogcatPanel 同款防护）──
    // Compose 1.7 缺陷：LazyColumn 虚拟化把选中行滚出组合后，选区仍保留其 selectableId，
    // shift 扩展选区时 SelectionManager 的 compareBy 按 id 查 MutableLongIntMap 缺 key
    // 直接抛 NoSuchElementException。对策：视口版本号与上次按下版本不一致 → 下一次
    // 主键按下时换代重建并吞掉该次按下（不在滚动瞬间换代，避免打断进行中的手势）。
    var selectionGeneration by remember { mutableStateOf(0) }
    var viewportVersion by remember { mutableStateOf(0) }
    var pressViewportVersion by remember { mutableStateOf(-1) }
    LaunchedEffect(Unit) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { viewportVersion++ }
    }

    Row(modifier = modifier.fillMaxSize()) {
        // ── 左侧垂直工具栏（P12 翻新：Surface 底 + 圆角 chip 图标按钮，开关类激活淡主题色底框） ──
        Column(
            modifier = Modifier
                .width(36.dp)
                .fillMaxHeight()
                .background(easyAdbColors.Surface),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            Spacer(modifier = Modifier.height(easyAdbTokens.spaceSm))
            // 自动滚动开关（激活态：淡主题色底框 + 主题色图标，对齐 LogcatPanel 工具栏语言）
            ConsoleToolButton(
                onClick = { autoScroll = !autoScroll },
                active = autoScroll,
                desc = if (autoScroll) "自动滚动" else "手动滚动"
            ) {
                Icon(
                    Icons.Default.ArrowDownward,
                    contentDescription = null,
                    tint = if (autoScroll) easyAdbColors.Primary else easyAdbColors.TextSecondary,
                    modifier = Modifier.width(18.dp).height(18.dp)
                )
            }
            Spacer(modifier = Modifier.height(easyAdbTokens.spaceXs))
            // 清空
            ConsoleToolButton(
                onClick = { logFlow.value = emptyList() },
                active = false,
                desc = "清空"
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = null,
                    tint = easyAdbColors.TextSecondary,
                    modifier = Modifier.width(18.dp).height(18.dp)
                )
            }
        }

        // ── 右侧日志列表 ──
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            // 日志计数栏
            Text(
                text = "共 ${logs.size} 条",
                fontSize = 9.sp,
                color = easyAdbColors.TextHint,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
            )

            // SelectionContainer 必须包住整个列表：每行各包一个会产生独立选区，
            // 只能单行选择；共享一个容器才能拖动跨行复制；key 换代见上方"选区代际"说明。
            // 按下处理走 Initial 遍历（先于容器内部的字级手势）
            key(selectionGeneration) {
                SelectionContainer(
                    modifier = Modifier
                        .fillMaxSize()
                        .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { event ->
                            if (event.buttons.isPrimaryPressed) {
                                val mark = pressViewportVersion
                                pressViewportVersion = viewportVersion
                                if (mark >= 0 && mark != viewportVersion) {
                                    selectionGeneration++
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(logs.takeLast(logLimit), key = { index, entry -> "${entry.timestamp}-${entry.message.hashCode()}-$index" }) { _, entry ->
                        Text(
                            text = "[${entry.timestamp}] ${entry.message}",
                            fontSize = fontSizePx.sp,
                            fontFamily = easyAdbMonospace,
                            color = logColor(entry.level),
                            maxLines = if ('\n' in entry.message) 16 else 3,
                            overflow = if ('\n' in entry.message) TextOverflow.Visible else TextOverflow.Ellipsis,
                            // fillMaxWidth 撑满整行 + padding 内置：短行右侧空白与行间距
                            // 都落在 Text 布局边界内，选区可从任意空白处按住启动
                            // （选区手势 pointerInput 挂在 Text 上，只响应边界内的按下）
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 4.dp, top = 1.dp, bottom = 1.dp)
                        )
                    }
                }
                }
            }
        }
    }
}

/**
 * 控制台工具栏按钮（P12）：28dp 圆角 chip，悬浮淡底，开关类按钮激活时淡主题色底框
 * （与 LogcatPanel 工具栏语言一致）。
 */
@Composable
private fun ConsoleToolButton(
    onClick: () -> Unit,
    active: Boolean,
    desc: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(easyAdbTokens.shapeMd)
            .background(if (active) easyAdbColors.Primary.copy(alpha = 0.15f) else Color.Transparent)
            .hoverBackground(shape = easyAdbTokens.shapeMd)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * 创建控制台打印的日志信息桥接的辅助函数，此函数的目的是用 “不可变快照 + StateFlow + 最小权限写端” 换来一个
 * 跨层、跨线程、零 UI 耦合的控制台管道；代价是全量拷贝现有的打印信息，因此它刻意只服务于低频的应用级日志，高频的 logcat 需使用其他方案。
 *
 * @return `Pair(flow, appender)`
 * - `flow`：`MutableStateFlow<List<LogEntry>>`，直接传给 `ConsolePanel.logFlow`，
 *   通过 `collectAsState` 驱动UI重组(LazyColumn)。 ConsolePanel 可直接修改此 flow 实现清空。
 * - `appender`：`(message: String, level: Int) -> Unit`
 *     控制台日志追加函数，任何地方调用此函数即可将日志追加到 flow 中。即可在控制台看到对应日志。
 */
fun createLogFlow(): Pair<MutableStateFlow<List<LogEntry>>, (String, Int) -> Unit> {
    /*
     * 选择StateFlow作为日志打印数据的发送流，是因为需要其“状态”，不能Tab 切回来、窗口重建（即新订阅者出现），导致Tab日志就清空了。
     * SharedFlow 默认不 replay，所以得用StateFlow
     */
    val flow = MutableStateFlow<List<LogEntry>>(emptyList())
    //线程安全的DateTimeFormatter，用于格式化每条日志的时间
    val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    val logAppender: (String, Int) -> Unit = { message, level ->
        val timestamp = LocalTime.now().format(timeFormatter)
        val entry = LogEntry(timestamp = timestamp, message = message, level = level)
        /*
         * 通过flow.value + entry 返回新列表（拷贝旧的全部元素 + 新元素），然后原子地替换原有的值
         * FIXME 是 O(n) 全量拷贝,此处算是一个性能代价,所以不能用来做高频流（如logcat实时日志）
         * FIXME  因此LogcatStream没有复用这个方案，而是用了环形缓冲。
         */
        flow.value = flow.value + entry
        // 内部缓存上限 2000 条，超出后保留最近 1500 条，防止内存溢出。
        if (flow.value.size > 2000) {
            flow.value = flow.value.takeLast(1500)
        }
    }

    return Pair(flow, logAppender)
}