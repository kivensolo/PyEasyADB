package com.easyadb.ui.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Ease
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWong
 * date：2026/11/4
 * description：全局 Toast 轻提示（SP-9003，视觉对齐 H5 .toast）：顶部居中浮层，
 *              用于「用户操作直接失败」场景的即时反馈——控制台折叠时错误不再
 *              只沉在日志里（后台/轮询错误不冒 Toast，仅进控制台）。组件分两层：
 *              [ToastState] 纯 Kotlin 状态类（可在任意线程 show，Main.kt 各
 *              scope.launch 内直接调用），[ToastHost] 组合层负责计时与动效。
 *              多条纵向堆叠（gap 10dp，同屏上限 3 条，超出最旧一条先进入出场）；
 *              每条自动消失 = 2.6s 停留 + 0.3s 出场动画。卡片为半透明圆角浮层
 *              （12dp 圆角 + 1dp 描边 + 投影，明暗两套 token），左侧类型色圆点
 *              带同色光晕（近似 H5 box-shadow glow）。关键约束：宿主容器尺寸
 *              随内容收缩，空态零占位——不得 fillMaxSize，否则空 Box 会挡住
 *              Tab 等下层点击（Compose 无 pointer-events:none）。
 */

/** Toast 类型（对齐 H5 .toast.{info|ok|warn|err}），圆点色映射见 [toastDotColor] */
enum class ToastType { Info, Ok, Warn, Err }

/** 单条 Toast 数据：[exiting] 置 true 后宿主开始播出场动画 */
data class ToastData(val id: Long, val message: String, val type: ToastType, val exiting: Boolean = false)

/**
 * Toast 状态容器：纯 Kotlin、线程安全（[show] 允许在 Dispatchers.IO 协程内调用）。
 * 列表上限 [TOAST_MAX_VISIBLE] 条，超出时最旧一条立即置 exiting（先退场腾位）。
 */
class ToastState {
    private val _items = MutableStateFlow<List<ToastData>>(emptyList())
    val items: StateFlow<List<ToastData>> = _items
    private val idGen = AtomicLong(0L)

    /** 追加一条 Toast；同屏超限时最旧一条先进入出场 */
    fun show(message: String, type: ToastType) {
        val current = _items.value
        var next = current + ToastData(idGen.incrementAndGet(), message, type)
        if (next.size > TOAST_MAX_VISIBLE) {
            val oldest = next.first { !it.exiting }
            next = next.map { if (it.id == oldest.id) it.copy(exiting = true) else it }
        }
        _items.value = next
    }

    /** 标记某条进入出场动画（ToastHost 计时到期触发） */
    fun markExiting(id: Long) {
        _items.value = _items.value.map { if (it.id == id) it.copy(exiting = true) else it }
    }

    /** 出场动画结束后从列表移除 */
    fun remove(id: Long) {
        _items.value = _items.value.filter { it.id != id }
    }
}

/** 停留时长（ms）：出场动画前的展示时间 */
private const val TOAST_STAY_MS = 2600L

/** 入场动画时长（ms）：对齐 H5 tIn 的 .32s */
private const val TOAST_ENTER_MS = 320

/** 出场动画时长（ms）：对齐 H5 tOut 的 .3s */
private const val TOAST_EXIT_MS = 300

/** 同屏上限：超出时最旧一条先进入出场 */
private const val TOAST_MAX_VISIBLE = 3

/**
 * 全局 Toast 宿主：纵向堆叠各条 Toast，单条计时（停留 → 标记出场 → 移除）由
 * 此处的 LaunchedEffect 驱动。容器尺寸随内容收缩（空态零占位不拦截点击），
 * 位置由调用方通过 [modifier] 指定（主窗口满窗 Box 内 TopCenter + 顶部让出头栏/Tab 栏）。
 */
@Composable
fun ToastHost(state: ToastState, modifier: Modifier = Modifier) {
    val toasts by state.items.collectAsState()
    Box(modifier = modifier) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            toasts.forEach { toast ->
                key(toast.id) {
                    // 每条独立计时：停留 2.6s → 出场 0.3s → 移除（出场播放期间仍在列表中）
                    LaunchedEffect(toast.id) {
                        delay(TOAST_STAY_MS)
                        state.markExiting(toast.id)
                        delay(TOAST_EXIT_MS.toLong())
                        state.remove(toast.id)
                    }
                    ToastCard(toast = toast)
                }
            }
        }
    }
}

/**
 * 单条 Toast 卡片：MutableTransitionState 首组 false → target true 触发入场
 * （自上方 16dp 滑入 + 淡入），exiting 置 true 触发出场（向上 12dp 浮出 + 淡出），
 * 缓动用 [Ease]（CSS ease 同曲线，与项目 Tab 切换动效一致）。
 */
@Composable
private fun ToastCard(toast: ToastData) {
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = !toast.exiting

    // 出场位移用动画状态叠加（AnimatedVisibility 的 slideOut 目标位移即播即定，
    // 这里改用 alpha + offsetY 双 animate 呈现向上浮出）
    val cardAlpha by animateFloatAsState(
        targetValue = if (toast.exiting) 0f else 1f,
        animationSpec = tween(TOAST_EXIT_MS, easing = Ease),
        label = "toastAlpha"
    )
    val offsetY by animateDpAsState(
        targetValue = if (toast.exiting) (-12).dp else 0.dp,
        animationSpec = tween(TOAST_EXIT_MS, easing = Ease),
        label = "toastOffsetY"
    )

    val colors = easyAdbColors
    val shape = RoundedCornerShape(12.dp)
    AnimatedVisibility(
        visibleState = visibleState,
        enter = fadeIn(tween(TOAST_ENTER_MS, easing = Ease)) +
            slideInVertically(tween(TOAST_ENTER_MS, easing = Ease)) { -it / 2 },
        exit = fadeOut(tween(TOAST_EXIT_MS, easing = Ease))
    ) {
        Row(
            modifier = Modifier
                .graphicsLayer {
                    // 出场浮出用图形层位移而非 padding：负 padding 会抛
                    // IllegalArgumentException（Padding must be non-negative）
                    alpha = cardAlpha
                    translationY = offsetY.toPx()
                }
                .shadow(elevation = 10.dp, shape = shape, clip = false)
                .background(colors.ToastBackground, shape)
                .border(1.dp, colors.ToastBorder, shape)
                .widthIn(min = 270.dp, max = 380.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 类型色圆点 + 同色光晕（近似 H5 box-shadow 0 0 10px，Compose 无真实 blur）
            Box(
                modifier = Modifier.size(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(toastDotColor(toast.type).copy(alpha = 0.18f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .background(toastDotColor(toast.type), CircleShape)
                )
            }
            Text(
                text = toast.message,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Medium,
                color = colors.ToastText
            )
        }
    }
}

/** Toast 类型 → 圆点色（复用现有 token，对齐 H5 --blue/--green/--amber/--red） */
@Composable
private fun toastDotColor(type: ToastType): Color = when (type) {
    ToastType.Info -> easyAdbColors.Primary
    ToastType.Ok -> easyAdbColors.AccentGreen
    ToastType.Warn -> easyAdbColors.LogWarn
    ToastType.Err -> easyAdbColors.AccentRed
}
