package com.easyadb.core.config

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/11/17
 * description：应用运行时设置（SP-6002，设置弹窗数据源）。
 *              数据类承载 H5 参照稿设置面板的全部设置项（另含 SP-6003 追加的
 *              三项运行环境目录），经 [AppSettingsManager] 读写：内存 StateFlow
 *              驱动 UI 即时生效，落盘走 AppConfigManager INI `[Settings]` 段
 *              （键名与字段同名）。minToTray/autoConn/mirrorTop 三项暂无底层支撑
 *              （CMP 端未实现托盘/自动连接/浮窗置顶），先持久化占位，底层就绪后
 *              直接读取生效；platformToolsDir/buildToolsDir/scrcpyDir 默认空串
 *              表示「自动检测」，由 ToolchainProbe 解析为实际工具路径。
 */
data class AppSettings(
    /** 关闭时最小化到托盘（暂无底层，占位持久化） */
    val minToTray: Boolean = true,
    /** 启动时自动连接上次设备（暂无底层，占位持久化） */
    val autoConn: Boolean = true,
    /** 界面主题 system|light|dark（实际生效经 ThemeMode，冗余存储便于统一读写） */
    val theme: String = "system",
    /** 控制台字号 px（12/13/14） */
    val conFont: Int = 13,
    /** 设备轮询间隔毫秒（1000/2000/3000/5000） */
    val pollMs: Int = 2000,
    /** 设备列表分组界值天数（SP-1002：距上次使用 < N 天归「最近使用」，否则「其余设备」） */
    val deviceGroupDays: Int = 10,
    /** 按键模拟「+」拼接逐条发送间隔毫秒（50–2000） */
    val interval: Int = 200,
    /** 控制台日志上限行数（200/400/1000） */
    val logCap: Int = 1000,
    /** 实时日志默认过滤级别 V/D/I/W/E（对应 LogLevel shortName） */
    val lcLevel: String = "D",
    /** 实时日志自动滚动 */
    val lcAuto: Boolean = true,
    /** 镜像画面最大尺寸 px（1920=原始/1280/1024/800；scrcpy 注入为下轮事项） */
    val mirrorSize: Int = 1920,
    /** 镜像视频码率 Mbps（4/8/12/20；下轮事项） */
    val mirrorBitrate: Int = 8,
    /** 镜像最大帧率 fps（30/60/120；下轮事项） */
    val mirrorFps: Int = 60,
    /** 镜像浮窗保持置顶（暂无底层，占位持久化） */
    val mirrorTop: Boolean = true,
    /** platform-tools 目录（空 = 自动：数据目录默认位 → 系统 PATH） */
    val platformToolsDir: String = "",
    /** Android build-tools 目录（空 = 自动：系统 PATH；选 SDK 根目录亦可，自动取最高版本） */
    val buildToolsDir: String = "",
    /** scrcpy 目录或 scrcpy.exe 路径（空 = 自动：数据目录默认位 → 运行目录 → PATH） */
    val scrcpyDir: String = ""
) {

    /** 恢复默认（reset 项不含 theme——主题复位由弹窗确认后经 applyThemeMode 单独走） */
    fun withDefaults(): AppSettings = AppSettings()

    companion object {
        /** INI 段名（AppConfigManager [Settings] 段） */
        const val SECTION = "Settings"

        /** H5 参照稿 DEFAULT_SETTINGS 同款（theme 在 H5 不属 settings，CMP 统一并入） */
        val DEFAULTS = AppSettings()
    }
}

/**
 * 设置单例管理器：内存 StateFlow（UI 即时生效）+ AppConfigManager 落盘。
 * [load] 在应用启动时调用一次；[update] 供设置弹窗/宿主写值——先改内存
 * （订阅方即时收到），再全量落盘（失败仅记 warn 不回滚，与 Theme 写回口径一致）。
 */
object AppSettingsManager {

    private val _settings = MutableStateFlow(AppSettings.DEFAULTS)

    /** 当前设置（启动时 [load] 后即真实持久化值） */
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    /**
     * 启动时从 AppConfigManager 读入持久化值。任何键缺失/非法均回落
     * [AppSettings.DEFAULTS] 对应默认值（首次运行即默认态）。
     */
    fun load() {
        val g = AppConfigManager
        _settings.value = AppSettings(
            minToTray = g.getOrDefault(AppSettings.SECTION, "minToTray", "true") == "true",
            autoConn = g.getOrDefault(AppSettings.SECTION, "autoConn", "true") == "true",
            theme = g.getOrDefault(AppConfigManager.GENERAL_SECTION, "Theme", "system"),
            conFont = g.getOrDefault(AppSettings.SECTION, "conFont", "13").toIntOrNull() ?: 13,
            pollMs = (g.getOrDefault(AppSettings.SECTION, "pollMs", "2000").toIntOrNull() ?: 2000)
                .coerceIn(1000, 5000),
            deviceGroupDays = (g.getOrDefault(AppSettings.SECTION, "deviceGroupDays", "10").toIntOrNull() ?: 10)
                .coerceIn(1, 365),
            interval = (g.getOrDefault(AppSettings.SECTION, "interval", "200").toIntOrNull() ?: 200)
                .coerceIn(50, 2000),
            logCap = (g.getOrDefault(AppSettings.SECTION, "logCap", "1000").toIntOrNull() ?: 1000)
                .coerceIn(100, 5000),
            lcLevel = normalizeLcLevel(g.getOrDefault(AppSettings.SECTION, "lcLevel", "D")),
            lcAuto = g.getOrDefault(AppSettings.SECTION, "lcAuto", "true") == "true",
            mirrorSize = (g.getOrDefault(AppSettings.SECTION, "mirrorSize", "1920").toIntOrNull() ?: 1920),
            mirrorBitrate = (g.getOrDefault(AppSettings.SECTION, "mirrorBitrate", "8").toIntOrNull() ?: 8),
            mirrorFps = (g.getOrDefault(AppSettings.SECTION, "mirrorFps", "60").toIntOrNull() ?: 60),
            mirrorTop = g.getOrDefault(AppSettings.SECTION, "mirrorTop", "true") == "true",
            platformToolsDir = g.getOrDefault(AppSettings.SECTION, "platformToolsDir", ""),
            buildToolsDir = g.getOrDefault(AppSettings.SECTION, "buildToolsDir", ""),
            scrcpyDir = g.getOrDefault(AppSettings.SECTION, "scrcpyDir", "")
        )
    }

    /**
     * 写入一批设置值：StateFlow 先推送（UI 即时生效），随后全量落盘。
     * 落盘失败仅返回 false（调用方可记日志），内存值不回滚——与 Theme
     * 「set 后 save」口径一致。
     */
    fun update(newSettings: AppSettings): Boolean {
        _settings.value = newSettings
        val s = newSettings
        val m = AppConfigManager
        m.set(AppSettings.SECTION, "minToTray", s.minToTray.toString())
        m.set(AppSettings.SECTION, "autoConn", s.autoConn.toString())
        m.set(AppConfigManager.GENERAL_SECTION, "Theme", s.theme)
        m.set(AppSettings.SECTION, "conFont", s.conFont.toString())
        m.set(AppSettings.SECTION, "pollMs", s.pollMs.toString())
        m.set(AppSettings.SECTION, "deviceGroupDays", s.deviceGroupDays.toString())
        m.set(AppSettings.SECTION, "interval", s.interval.toString())
        m.set(AppSettings.SECTION, "logCap", s.logCap.toString())
        m.set(AppSettings.SECTION, "lcLevel", s.lcLevel)
        m.set(AppSettings.SECTION, "lcAuto", s.lcAuto.toString())
        m.set(AppSettings.SECTION, "mirrorSize", s.mirrorSize.toString())
        m.set(AppSettings.SECTION, "mirrorBitrate", s.mirrorBitrate.toString())
        m.set(AppSettings.SECTION, "mirrorFps", s.mirrorFps.toString())
        m.set(AppSettings.SECTION, "mirrorTop", s.mirrorTop.toString())
        m.set(AppSettings.SECTION, "platformToolsDir", s.platformToolsDir)
        m.set(AppSettings.SECTION, "buildToolsDir", s.buildToolsDir)
        m.set(AppSettings.SECTION, "scrcpyDir", s.scrcpyDir)
        return m.save()
    }

    /** lcLevel 合法性：仅 V/D/I/W/E（LogLevel shortName 口径），非法回落 D */
    private fun normalizeLcLevel(raw: String): String =
        if (raw in setOf("V", "D", "I", "W", "E")) raw else "D"
}
