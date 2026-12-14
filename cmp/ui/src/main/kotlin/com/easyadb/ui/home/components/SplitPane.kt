package com.easyadb.ui.home.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.easyadb.ui.designsystem.easyAdbColors
import java.awt.Cursor

@Composable
fun SplitPane(
    modifier: Modifier = Modifier,
    initialFraction: Float = 0.25f,
    dividerThickness: Dp = 4.dp,
    minLeftWidthDp: Dp = 120.dp,
    minRightWidthDp: Dp = 120.dp,
    leftCollapsed: Boolean = false,
    /** 左栏折叠后的窄工具栏宽度（SP-9008：与 H5 .side-rail 同 36px） */
    collapsedLeftWidthDp: Dp = 36.dp,
    leftPanel: @Composable (Modifier) -> Unit,
    rightPanel: @Composable (Modifier) -> Unit
) {
    var fraction by remember { mutableStateOf(initialFraction) }
    var isDragging by remember { mutableStateOf(false) }
    val density = LocalDensity.current

    val dividerColor = if (isDragging) easyAdbColors.Primary else easyAdbColors.Divider

    BoxWithConstraints(modifier = modifier) {
        val totalWidthPx = constraints.maxWidth.toFloat()
        if (totalWidthPx <= 0f) return@BoxWithConstraints

        val dividerPx = with(density) { dividerThickness.toPx() }
        val minLeftPx = with(density) { minLeftWidthDp.toPx() }
        val minRightPx = with(density) { minRightWidthDp.toPx() }

        val expandedLeftPx = (totalWidthPx * fraction)
            .coerceIn(minLeftPx, totalWidthPx - dividerPx - minRightPx)
        val collapsedLeftPx = with(density) { collapsedLeftWidthDp.toPx() }

        // 折叠/展开走柔和宽度过渡（SP-9008）；拖动分隔条时 snap 即时跟手，避免发飘
        val leftWidthPx by animateFloatAsState(
            targetValue = if (leftCollapsed) collapsedLeftPx else expandedLeftPx,
            animationSpec = if (isDragging) snap() else tween(220, easing = FastOutSlowInEasing),
            label = "leftPaneWidth"
        )
        // 分隔条随折叠淡出（折叠态左栏是 rail，无拖拽语义）
        val dividerAlpha by animateFloatAsState(
            targetValue = if (leftCollapsed) 0f else 1f,
            animationSpec = tween(160),
            label = "dividerAlpha"
        )

        Row(modifier = Modifier.fillMaxSize()) {
            leftPanel(
                Modifier.width(with(density) { leftWidthPx.toDp() }).fillMaxHeight()
            )
            Box(
                modifier = Modifier.width(dividerThickness).fillMaxHeight()
                    .alpha(dividerAlpha)
                    .background(dividerColor)
                    .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)))
                    .pointerInput(leftCollapsed) {
                        // 折叠态（含过渡期间）不响应拖拽
                        if (leftCollapsed) return@pointerInput
                        detectDragGestures(
                            onDragStart = { isDragging = true },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false }
                        ) { change, dragAmount ->
                            change.consume()
                            if (totalWidthPx > 0f) {
                                fraction = (fraction + dragAmount.x / totalWidthPx).coerceIn(0.15f, 0.6f)
                            }
                        }
                    }
            )
            rightPanel(
                Modifier.weight(1f).fillMaxHeight()
            )
        }
    }
}