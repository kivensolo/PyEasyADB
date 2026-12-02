package com.easyadb.desktop

import java.awt.AWTException
import java.awt.Font
import java.awt.Frame
import java.awt.Image
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/11/17
 * description：系统托盘管理（SP-6002 设置「关闭时最小化到托盘」底层支撑）。
 *              AWT SystemTray + TrayIcon 实现（Windows 通知区域即系统托盘），
 *              职责：安装/卸载托盘图标、左键单击恢复主窗口、右键菜单
 *              （打开 EasyADB / 退出）。托盘化（minimizeToTray）的行为分流在
 *              Main.kt 关闭链路完成——本类不持有窗口引用，只回调 onRestore /
 *              onExit，保持与 Compose Window 解耦。
 *
 *              线程口径：TrayIcon 的事件回调运行在 AWT EDT；窗口 setVisible /
 *              extendedState 等 UI 操作本就在 EDT 安全（Compose Desktop 的
 *              AWT Window 也是 EDT 组件），恢复/退出回调无需额外调度。
 */
class TrayManager(
    /** 托盘图标图像（调用方传 logo 缩放后的 Image） */
    private val iconImage: Image
) {

    private val tray: SystemTray? =
        if (SystemTray.isSupported()) SystemTray.getSystemTray() else null

    private var trayIcon: TrayIcon? = null

    /** 左键单击 / 右键菜单「打开 EasyADB」：恢复主窗口（宿主经 [setCallbacks] 注入） */
    @Volatile
    var onRestore: () -> Unit = {}

    /** 右键菜单「退出」：走应用完整退出链路 closeApp（宿主经 [setCallbacks] 注入） */
    @Volatile
    var onExit: () -> Unit = {}

    /** 注入恢复/退出回调（宿主在 Window content 作用域内、install 之前调用） */
    fun setCallbacks(onRestore: () -> Unit, onExit: () -> Unit) {
        this.onRestore = onRestore
        this.onExit = onExit
    }

    /** 托盘是否已安装 */
    val isInstalled: Boolean get() = trayIcon != null

    /**
     * 安装托盘图标。已安装时幂等返回 false（避免重复 add 抛
     * IllegalArgumentException）；系统不支持托盘 / 添加失败（AWTException）
     * 返回 false，由调用方降级为直接退出。
     */
    fun install(): Boolean {
        if (trayIcon != null) return true
        val sysTray = tray ?: return false
        val systemFont = systemMenuFont()
        val popup = PopupMenu().apply {
            // 字体须逐项设置：PopupMenu 自身的 font 不会被 MenuItem 继承
            add(menuItem("打开 EasyADB", systemFont) { onRestore() })
            addSeparator()
            add(menuItem("退出", systemFont) { onExit() })
        }
        val icon = TrayIcon(iconImage, "EasyADB", popup).apply {
            isImageAutoSize = true
            // 左键单击恢复主窗口（Windows 托盘惯例：单击激活）
            addMouseListener(object : MouseAdapter() {
                override fun mouseClicked(e: MouseEvent) {
                    if (e.button == MouseEvent.BUTTON1) onRestore()
                }
            })
        }
        return try {
            sysTray.add(icon)
            trayIcon = icon
            true
        } catch (e: AWTException) {
            false
        }
    }

    /** 卸载托盘图标（退出链路调用；未安装时幂等） */
    fun uninstall() {
        val icon = trayIcon ?: return
        tray?.remove(icon)
        trayIcon = null
    }

    companion object {
        /**
         * 系统菜单字体（Windows 控制面板「菜单字体」设置），并按 DPI 还原为物理字号。
         *
         * 两件事必须同时做，只做第一件等于没改（实测菜单尺寸 260×67 → 260×69）：
         *
         * 1. 换字体族。AWT 菜单默认字体取自 JDK 语言包写死的 `SansSerif-plain-11`
         *    （见 sun.awt.windows.awtLocalization_zh_CN#menuFont），与系统菜单的
         *    Microsoft YaHei UI 不一致。桌面属性 `win.menu.font` 由 AWT 从
         *    SPI_GETNONCLIENTMETRICS.lfMenuFont 读取，直接沿用即可，无需自行读 Win32 结构。
         *
         * 2. 补 DPI 缩放。`win.menu.font` 只给出 96 dpi 基准的字号（本机 200% 缩放下为
         *    YaHei UI 12），而 AWT 的 owner-draw 菜单**不随 DPI 放大**——实测该字号下单菜单项
         *    物理高仅 22px，`SetForegroundWindow` 无关，Win32 系统菜单项（SM_CYMENU）是 39px，
         *    这就是「尺寸不正常」的来源。按 screenResolution/96 还原（192 dpi → ×2）后
         *    单菜单项约 42px，与系统菜单基本一致（差值一个像素级抖动内）。
         *    注：这两步都做才有效——只换字体族时菜单尺寸几乎不变（实测 260×67 → 260×69）。
         *
         * @return 系统菜单字体；非 Windows 或属性缺失时返回 null（沿用 AWT 默认）
         */
        private fun systemMenuFont(): Font? {
            val toolkit = Toolkit.getDefaultToolkit()
            val base = toolkit.getDesktopProperty("win.menu.font") as? Font ?: return null
            val dpiScale = (toolkit.screenResolution / 96.0).toFloat()
            return if (dpiScale > 1f) base.deriveFont(base.size2D * dpiScale) else base
        }

        /**
         * 生成托盘菜单项：显式套用系统菜单字体（[font] 为 null 时沿用 AWT 默认）。
         *
         * 注意 AWT 的字体不继承：只给 PopupMenu setFont 不会影响其下的 MenuItem，
         * 每一项都必须单独设置，否则文字仍是默认的 SansSerif-11。
         */
        private fun menuItem(label: String, font: Font?, onClick: () -> Unit): MenuItem =
            MenuItem(label).apply {
                if (font != null) this.font = font
                addActionListener { onClick() }
            }

        /**
         * 托盘化主窗口：置为最小化态后隐藏（下次恢复直接还原尺寸而非铺满）。
         * 顺序注意：先 ICONIFIED 再隐藏——AWT 在 visible=false 时改 extendedState
         * 会被忽略，恢复时窗口会以隐藏前的铺满态重现。
         */
        fun minimizeFrame(frame: java.awt.Window) {
            (frame as? Frame)?.let { f ->
                f.extendedState = f.extendedState or Frame.ICONIFIED
            }
            frame.isVisible = false
        }

        /** 恢复主窗口：置可见 + 取消最小化态，并请求前台焦点 */
        fun restoreFrame(frame: java.awt.Window) {
            frame.isVisible = true
            (frame as? Frame)?.let { f ->
                f.extendedState = f.extendedState and Frame.ICONIFIED.inv()
            }
            frame.toFront()
            frame.requestFocus()
        }
    }
}
