package com.easyadb.ui.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/11/19
 * description：剪贴板写入的统一兜底。
 *              项目内复制动作（应用管理复制包名/路径、常用命令复制、实时日志复制等）
 *              原先直接调 ClipboardManager.setText：该方法最终落到 Skiko → AWT
 *              Toolkit.systemClipboard.setContents，Windows 下剪贴板可能被其他进程
 *              临时独占，此时抛 IllegalStateException("cannot open system clipboard")。
 *              异常发生在 UI 点击回调线程（EDT）上——EDT 不退出，但复制静默失败且
 *              用户无任何感知。
 *              本文件把复制收口为 [rememberSafeClipboard] 返回的函数：失败不抛异常，
 *              改走 [LocalCopyErrorReporter] 上报（宿主注入全局 Toast），实现「失败可感知」。
 *              选 CompositionLocal 而非逐层加参数：调用点分散在多面板多层嵌套中，
 *              透传会污染大量函数签名；宿主在 MainWindowScreen 外层 Provide 一次即可。
 */

/**
 * 剪贴板复制失败的上报通道：由宿主（Main.kt）注入全局 Toast；
 * 默认实现为空（弹窗画廊等独立预览场景不接 Toast 时不崩）。
 */
val LocalCopyErrorReporter = compositionLocalOf<(String) -> Unit> { {} }

/** 复制失败的统一提示文案（避免各调用点各写一版） */
private const val COPY_FAIL_MESSAGE = "复制失败：剪贴板被其他程序占用，请稍后重试"

/**
 * 安全复制入口：成功返回 true（无副作用），失败返回 false 并上报一次提示。
 *
 * 返回值供调用方决定后续回显：例如常用命令面板只在复制成功时才写
 * 「命令已复制到剪贴板」控制台日志，避免失败时出现与事实相反的提示。
 *
 * 用法（Composable 作用域内）：
 * ```
 * val copy = rememberSafeClipboard()
 * if (copy("包名")) { ... }   // 也接受 AnnotatedString
 * ```
 */
@Composable
fun rememberSafeClipboard(): (CharSequence) -> Boolean {
    val clipboard = LocalClipboardManager.current
    val reportError = LocalCopyErrorReporter.current
    return remember(clipboard, reportError) {
        { text ->
            try {
                clipboard.setText(
                    if (text is AnnotatedString) text else AnnotatedString(text.toString())
                )
                true
            } catch (_: RuntimeException) {
                // IllegalStateException（"cannot open system clipboard"，Windows 剪贴板被
                // 其他进程临时独占）是其子类；headless/权限等其他实现差异同样按失败处理，
                // 一律不抛回调用线程、不打断用户操作
                reportError(COPY_FAIL_MESSAGE)
                false
            }
        }
    }
}
