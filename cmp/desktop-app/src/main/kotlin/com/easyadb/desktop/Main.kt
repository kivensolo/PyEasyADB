package com.easyadb.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.window.application
import com.easyadb.core.config.AppConfigManager
import com.easyadb.core.config.AppPathsConfig
import com.easyadb.core.config.AppSettings
import com.easyadb.core.config.AppSettingsManager
import com.easyadb.core.config.FunctionItem
import com.easyadb.core.config.FunctionTemplate
import com.easyadb.core.config.MenuAction
import com.easyadb.core.config.MenuConfig
import com.easyadb.core.config.XmlConfigLoader
import com.easyadb.core.database.DbManager
import com.easyadb.core.device.DevicesWatcher
import com.easyadb.core.log.AppLogger
import com.easyadb.core.log.LogConfig
import com.easyadb.core.log.LogLevel
import com.easyadb.core.util.ToolBinaries
import com.easyadb.core.util.ToolchainProbe
import com.easyadb.core.adb.AdbExecutor
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import com.easyadb.core.adb.LogcatCapture
import com.easyadb.core.adb.LogcatStream
import com.easyadb.core.adb.MirrorStartResult
import com.easyadb.core.adb.MirrorState
import com.easyadb.core.adb.ScrcpyLauncher
import com.easyadb.platform.Win32Interop
import com.easyadb.ui.designsystem.EasyAdbTheme
import com.easyadb.ui.designsystem.LocalCopyErrorReporter
import com.easyadb.ui.designsystem.ThemeMode
import com.easyadb.ui.designsystem.ToastHost
import com.easyadb.ui.designsystem.ToastState
import com.easyadb.ui.designsystem.ToastType
import com.easyadb.ui.functions.AppParamState
import com.easyadb.ui.functions.CustomActionHandler
import com.easyadb.ui.functions.ParamShakeState
import com.easyadb.ui.home.MainWindowScreen
import com.easyadb.ui.home.components.WindowControls
import com.easyadb.core.device.DevicePropFetcher
import com.easyadb.core.device.DeviceType
import com.easyadb.ui.devicelist.DeviceAliasEditDialog
import com.easyadb.ui.devicelist.DeviceListCallbacks
import com.easyadb.ui.console.createLogFlow
import com.easyadb.ui.dialogs.NewConnectDialog
import com.easyadb.ui.dialogs.UninstallConfirmDialog
import com.easyadb.ui.dialogs.TextInputDialog
import com.easyadb.ui.dialogs.ApkHelperDialog
import com.easyadb.core.apk.ApkParseResult
import com.easyadb.core.apk.ApkParser
import com.easyadb.ui.dialogs.InstallApkDialog
import com.easyadb.ui.dialogs.InstallOptions
import com.easyadb.ui.dialogs.ScreenRecordDialog
import com.easyadb.ui.dialogs.ScreenshotDialog
import com.easyadb.ui.dialogs.LogCaptureDialog
import com.easyadb.ui.dialogs.ScreenRecordOptions
import com.easyadb.ui.dialogs.SettingsDialog
import com.easyadb.core.adb.AppListLoader
import com.easyadb.core.file.TransferCenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread
import org.jetbrains.skia.Image
import java.awt.Frame
import java.io.File

/** CMP 侧移除的菜单 action（默认内置 XML 保留给 Python 版；明细见 doc/待重构功能.md）。 */
private val REMOVED_MENU_ACTIONS = setOf(
    "m_connect_new_device",
    "m_close_app",
    "m_show_apk_helper_dialog",
    "m_open_shell",
    "m_root",
    "m_unroot",
    "m_open_log_page",
    "m_open_about_page"
)

fun main() {
    // ── Step 0: AWT 中文字体配置 ──
    // 必须最先执行：FontConfiguration 在首次 AWT 初始化时定稿，之后再设属性无效。
    // 生成目录用手动 mkdirs 的进程临时目录，不依赖后面才初始化的日志路径。
    val awtFontPatchResult = AwtFontConfigPatch.apply(File(AppPathsConfig.tempPath))

    // ── Step 1: Logging ──
    val logsDir = File(AppPathsConfig.logsPath).apply { mkdirs() }
    // slf4j 输出保持默认 stdout（SP-9007）：AppLogger 的文件落盘走 log_日期.log，
    // 旧的重定向文件 easyadb.log 是无清理机制的冗余双写副本，2026-12-12 起移除。
    System.setProperty("org.slf4j.simpleLogger.defaultLogLevel", "info")
    System.setProperty("easyadb.log.dir", logsDir.absolutePath)

    val appLogger = AppLogger(LogConfig(name = "EasyADB", logDir = logsDir.absolutePath))
    appLogger.info { "EasyADB CMP v2.0.0 - P4 Device/Command Tree active" }
    appLogger.info { "AppData dir: ${AppPathsConfig.localAppDataPath}" }
    awtFontPatchResult?.let { appLogger.info { it } }

    // ── Step 2: Config ──
    // 用户配置落可写位置（%LOCALAPPDATA%/EasyADB/data/AppConfig.ini），承载运行时设置
    // （[General] Theme 等）；权限表等静态内容做默认内置数据：开发态取运行目录 res/config/，
    // 打包态取 classpath（desktop-app 资源内 config/AppConfig.ini）。首次 save 起默认内置
    // 内容一并并入用户文件，此后不再依赖默认内置数据。
    val userConfigFile = File(AppPathsConfig.dataPath, "AppConfig.ini")
    val seedFile = File(AppPathsConfig.appConfigIniFile)
    val seedStream = Thread.currentThread().contextClassLoader
        .getResourceAsStream("/config/AppConfig.ini")
    AppConfigManager.initialize(userConfigFile, seedFile.takeIf { it.exists() }, seedStream)
    // SP-6002：设置数据层加载（[Settings] 段 + [General] Theme），此后 AppSettingsManager.settings
    // 即真实持久化值；副作用接线（轮询/主题/控制台参数）在 application 作用域内读取
    AppSettingsManager.load()
    // 运行环境：按设置把 adb / aapt / apksigner / scrcpy 解析成绝对路径写入 ToolBinaries，
    // 此后所有命令统一走该入口；未配置或配置失效时回落裸工具名（系统 PATH），行为不变
    AppSettingsManager.settings.value.let { s ->
        ToolchainProbe.applyConfiguration(s.platformToolsDir, s.buildToolsDir, s.scrcpyDir)
        appLogger.info {
            "Toolchain: adb=${ToolBinaries.adb}, aapt=${ToolBinaries.aapt}, " +
                "apksigner=${ToolBinaries.apksigner}, scrcpy=${ToolBinaries.scrcpyExe?.absolutePath ?: "未找到"}"
        }
    }

    // 主题初始态：读 [General] Theme（system|light|dark），缺省跟随系统
    val initialThemeMode = ThemeMode.fromConfigValue(
        AppConfigManager.getOrDefault(AppConfigManager.GENERAL_SECTION, "Theme", "system")
    )
    appLogger.info { "Theme mode: ${initialThemeMode.configValue}" }

    // ── Step 3: Database ──
    val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    val dbDevicesFlow = MutableStateFlow<List<com.easyadb.core.database.DeviceRecord>>(emptyList())
    val packageFlow = MutableStateFlow<List<String>>(emptyList())
    scope.launch {
        val result = DbManager.initialize(AppPathsConfig.dbFile)
        if (result.success) {
            appLogger.info { "Database initialized at ${AppPathsConfig.dbFile}" }
            reloadDevices(dbDevicesFlow, appLogger)
            // 数据库初始化完成后，再加载包名数据（避免异步竞争导致查不到）
            val pkgResult = DbManager.getAllPackages()
            if (pkgResult.success) {
                packageFlow.value = pkgResult.data ?: emptyList()
                appLogger.info { "Loaded ${packageFlow.value.size} packages from DB" }
            } else {
                appLogger.error { "Failed to load packages: ${pkgResult.error}" }
            }
        } else {
            appLogger.error { "Database init failed: ${result.error}" }
        }
    }

    // ── Step 4: Device Watcher ──
    // 轮询间隔读设置（SP-6002「设备轮询间隔」，pollMs ms → 秒；变更时 application 作用域
    // LaunchedEffect 内 watcher.restart）
    val watcher = DevicesWatcher()
    val initialPollSeconds = AppSettingsManager.settings.value.pollMs / 1000L
    watcher.start(intervalSeconds = initialPollSeconds, scope = scope)
    appLogger.info { "DevicesWatcher started (interval=${initialPollSeconds}s)" }

    // ── Step 5: Load menu & function configs (优先从 classpath 加载) ──
    // CMP 菜单精简（menus_ui.xml 默认内置文件保留供 Python 版使用，加载后剔除）：
    // 连接新设备（设备列表区头部按钮入口保留）/ 退出（窗口关闭钮）/
    // APK Helper、查看日志、关于（已列入 doc/待重构功能.md，后续对接）/
    // 打开 Shell、Root、Unroot（未实现占位）
    val menuConfigs = loadMenuConfigFromClasspath(appLogger)
        .map { config -> config.copy(actions = config.actions.filter { it.action !in REMOVED_MENU_ACTIONS }) }
        .filter { it.actions.isNotEmpty() }
    // SP-5001 旧入口清理：过滤 m_pull_apk（APK 提取弹窗入口，提取统一走应用管理 Tab）
    // 与 tab=files 三大卡（推送/拉取已被双栏面板取代）。
    // 注：CMP classpath 默认内置文件（desktop-app/resources/config/）已与仓库根 res/config/
    // （Python 旧版使用）分叉——CMP 版含 requireParam/tab/size 等新字段与 P12 卡片重排，
    // 两份默认内置文件各自维护，勿按「共用」假设只改一处（SP-6001）
    val functionTemplates = loadFunctionTemplatesFromClasspath(appLogger)
        .map { t ->
            t.copy(items = t.items.filterNot { it.action == "m_pull_apk" || it.tab == "files" })
        }

    // ── Step 6: AdbExecutor ──
    val adbExecutor = AdbExecutor()

    // ── Step 7: 日志桥接 + Logcat ──
    val (consoleLogFlow, logAppender) = createLogFlow()
    val logcatStream = LogcatStream()

    // SP-5001 文件传输：宿主持有的传输任务中心（App 级单例——面板随 Tab 切换销毁，传输不中断）
    val transferCenter = TransferCenter(logAppender)

    // ── Icon ──
    val iconPainter = try {
        val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("logo.png")
        stream?.use { BitmapPainter(Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap()) }
    } catch (_: Exception) { null }
    // 托盘图标（SP-6002「关闭时最小化到托盘」）：ImageIO 同步读（TrayIcon 需 AWT Image，
    // Toolkit.createImage 为异步加载不可直接用）
    val trayImage: java.awt.Image? = try {
        val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("logo.png")
        stream?.use { javax.imageio.ImageIO.read(it) }
    } catch (_: Exception) { null }

    // ── UI ──
    application {
        val onlineDevices by watcher.devices.collectAsState(initial = emptyList())
        val dbDevices by dbDevicesFlow.asStateFlow().collectAsState()
        val dbPackages by packageFlow.asStateFlow().collectAsState(initial = emptyList())
        // SP-6002 设置状态：StateFlow 订阅驱动 UI 即时生效（轮询重启/主题切换副作用见下）
        val appSettings by AppSettingsManager.settings.collectAsState()
        var selectedDeviceIp by remember { mutableStateOf<String?>(null) }
        // 右键"备注设置"要编辑的目标设备；非 null 时弹出 DeviceAliasEditDialog。
        var aliasEditTarget by remember { mutableStateOf<com.easyadb.core.database.DeviceRecord?>(null) }
        // 新建连接对话框；true 时弹出 NewConnectDialog。
        var showNewConnectDialog by remember { mutableStateOf(false) }
        // 全局 Toast 轻提示（SP-9003）：uiFail 双写控制台+Toast，仅用户操作直接失败冒泡
        val toastState = remember { ToastState() }
        val uiFail: (String) -> Unit = { msg ->
            logAppender(msg, 4)
            toastState.show(msg, ToastType.Err)
        }
        // 入口在线校验（选中 ≠ 可操作）：库中历史设备单击即选中、断开后选中残留，
        // 两者都会让仅判 null 的守卫放行（选中离线设备弹输入框/截图可点的根因）。
        // 在线口径 = watcher 列表中该设备处于 device 状态；地址比较沿用去端口口径
        // （P13 坑点「序列号/IP 端口口径」同族，与自动选中逻辑一致）
        val isDeviceOnline: (String) -> Boolean = { ip ->
            onlineDevices.any { dev ->
                dev.state == com.easyadb.core.device.DeviceState.DEVICE &&
                    (dev.name == ip ||
                        ('.' in dev.name && ':' in dev.name && dev.name.substringBeforeLast(':') == ip))
            }
        }
        // 执行入口统一守卫：返回当前可操作设备 IP；未选中 / 已选未连接各自冒 Toast
        //（控制台同步记录），返回 null 由调用方中止。所有功能卡/命令/拖放/对话框
        // 确认链路一律经此取设备，不再直接读 selectedDeviceIp 判 null
        val currentOnlineDevice: () -> String? = {
            val ip = selectedDeviceIp
            when {
                ip == null -> {
                    uiFail("[错误] 未选中设备，请先在左侧设备列表选择设备")
                    null
                }
                !isDeviceOnline(ip) -> {
                    uiFail("[错误] 设备 $ip 未连接，请双击设备重新连接")
                    null
                }
                else -> ip
            }
        }
        // P7 对话框显示状态
        var showTextInputDialog by remember { mutableStateOf(false) }
        var showInstallApkDialog by remember { mutableStateOf(false) }
        var showScreenRecordDialog by remember { mutableStateOf(false) }
        // 屏幕截图预览对话框（m_screenshot 触发；SP-2001 Loading → 预览 → 保存链路）
        var showScreenshotDialog by remember { mutableStateOf(false) }
        // 日志抓取对话框（m_log_capture 触发；SP-2003 配置 → 抓取中 → 完成链路）。
        // LogcatCapture 宿主持有：弹窗开关不中断抓取进程生命周期，状态由 StateFlow 推送
        val logcatCapture = remember { LogcatCapture() }
        var showLogCaptureDialog by remember { mutableStateOf(false) }
        // 设置弹窗（SP-6002，齿轮触发，非模态独立窗口）
        var showSettingsDialog by remember { mutableStateOf(false) }
        // APK Helper 弹窗（SP-9004）：纯本地 APK 解析，两个入口共用同一份状态——
        // 快捷操作「查看APK信息」卡（无初始文件，等用户拖入）与文件传输 PC 树右键
        // （带 initialApkPath，开窗即解析）。解析结果/进行中同为宿主持有
        var showApkHelperDialog by remember { mutableStateOf(false) }
        var apkHelperInitialPath by remember { mutableStateOf<String?>(null) }
        var apkParseResult by remember { mutableStateOf<ApkParseResult?>(null) }
        var isParsingApk by remember { mutableStateOf(false) }
        // 上次日志抓取的目录/前缀（AppConfig.ini [LogCapture] 段持久化，对齐 Theme 写回模式）
        val lastCaptureDir = AppConfigManager.getOrDefault(LOGCAPTURE_SECTION, "Dir", defaultCaptureDir())
        val lastCapturePrefix = AppConfigManager.getOrDefault(LOGCAPTURE_SECTION, "Prefix", "")
        // 快捷操作缺参抖动状态（对齐 H5 pkgShake/#fAction shake）：
        // 功能卡点击缺参校验失败时触发参数区对应输入框红边抖动
        val paramShakeState = remember { ParamShakeState() }
        // 卸载确认弹窗（H5 #modalUninstall）：true 时弹出；预填包名在打开瞬间快照参数区包名
        var showUninstallDialog by remember { mutableStateOf(false) }
        var uninstallPrefill by remember { mutableStateOf("") }
        // 屏幕录制状态
        var isRecording by remember { mutableStateOf(false) }
        var remainingSeconds by remember { mutableStateOf(0) }
        // 当前录制协程：用于"终止"按钮和关闭对话框时取消（cancel 会杀 adb 进程，对齐原版 SIGINT）
        var recordJob by remember { mutableStateOf<Job?>(null) }
        // 应用管理 Tab（SP-7001）：设备应用列表与加载态
        var appList by remember { mutableStateOf<List<AppListLoader.AppInfo>>(emptyList()) }
        var isAppListLoading by remember { mutableStateOf(false) }
        // P8: Scrcpy 独立窗口镜像（状态由 launcher 的 StateFlow 推送，
        // 用户直接关 scrcpy 窗口也会经 onExit 回置 Idle）
        val scrcpyLauncher = remember { ScrcpyLauncher() }
        val mirrorState by scrcpyLauncher.state.collectAsState()
        // 镜像运行中的设备分辨率徽标（H5 .mirror-stats .mstRes）：启动成功后查一次
        // `adb shell wm size`（Override size 优先），镜像停止（任何路径回 Idle）即清空
        var mirrorResolution by remember { mutableStateOf<String?>(null) }
        // 正在 adb connect 的设备 IP 集合（双击设备卡/新建连接登记，无端口口径）：
        // watcher 感知不到 connect 进行中，此集合驱动设备卡「连接中」黄点闪烁（H5 .dev-state.busy）。
        // 成功路径不在此处移除——connect 返回后 watcher 尚未刷新，立即移除会闪现「未连接」；
        // 改由下方 LaunchedEffect 监听 onlineDevices，设备确认在线后自动清理
        var connectingIps by remember { mutableStateOf<Set<String>>(emptySet()) }
        // onlineDevices 变化时清理已确认在线的设备（与 isDeviceOnline 同口径：去端口比对）
        LaunchedEffect(onlineDevices) {
            if (connectingIps.isEmpty()) return@LaunchedEffect
            val onlineIps = onlineDevices
                .filter { it.state == com.easyadb.core.device.DeviceState.DEVICE }
                .mapNotNull { dev ->
                    val name = dev.name
                    if ('.' in name && ':' in name) name.substringBeforeLast(':') else name
                }
                .toSet()
            if (onlineIps.isNotEmpty()) {
                connectingIps = connectingIps - onlineIps
            }
        }
        LaunchedEffect(mirrorState) {
            if (mirrorState is MirrorState.Idle) mirrorResolution = null
        }
        // 镜像事件（异常退出诊断 / 转发清理）转到应用控制台，可见性不依赖文件日志
        LaunchedEffect(Unit) {
            scrcpyLauncher.events.collect { event ->
                logAppender(event.message, if (event.isError) 4 else 2)
            }
        }

        // ── 主题三态（P11）：跟随系统/浅色/深色，菜单「工具」下切换，选择即写回配置 ──
        // SP-6002：主题收敛到 AppSettings.theme 单一数据源——菜单链路与设置弹窗链路
        // 都写 AppSettingsManager.update（其内部冗余写 [General] Theme 保持既有读写兼容），
        // 再由下方 LaunchedEffect 单向同步回 themeMode
        var themeMode by remember { mutableStateOf(initialThemeMode) }
        val applyThemeMode: (ThemeMode) -> Unit = { mode ->
            themeMode = mode
            val s = AppSettingsManager.settings.value
            if (s.theme != mode.configValue) {
                if (!AppSettingsManager.update(s.copy(theme = mode.configValue))) {
                    appLogger.warn { "Theme switched to ${mode.configValue} but config save failed" }
                } else {
                    appLogger.info { "Theme switched: ${mode.configValue}" }
                }
            }
        }
        // 设置弹窗改主题 → 反向同步 themeMode（菜单/弹窗两条链路共用单一路径）
        LaunchedEffect(appSettings.theme) {
            val mode = ThemeMode.fromConfigValue(appSettings.theme)
            if (mode != themeMode) themeMode = mode
        }
        // 设备轮询间隔变更 → watcher 重启（间隔在 while 循环内固定，不可中途改）
        LaunchedEffect(appSettings.pollMs) {
            val seconds = appSettings.pollMs / 1000L
            watcher.restart(intervalSeconds = seconds, scope = scope)
            appLogger.info { "DevicesWatcher restarted (interval=${seconds}s)" }
        }
        // 运行环境目录变更 → 重新解析工具绝对路径（设置弹窗内改目录即时生效，无需重启）。
        // 放在 IO 探测：PATH 逐目录扫描可能较慢；结果写回 ToolBinaries 供全部命令入口读取。
        // 首帧跳过：启动时已在 main() 中按持久化设置解析过一次，此处只需响应后续变更
        val toolchainApplied = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
        LaunchedEffect(
            appSettings.platformToolsDir,
            appSettings.buildToolsDir,
            appSettings.scrcpyDir
        ) {
            // 首次组合跳过：启动时已在 main() 按持久化设置解析过一次，避免重复探测与重复日志；
            // 之后任何变更（含改回留空）都重新解析，保证「清除配置」同样即时生效
            if (!toolchainApplied.getAndSet(true)) return@LaunchedEffect
            withContext(Dispatchers.IO) {
                ToolchainProbe.applyConfiguration(
                    appSettings.platformToolsDir,
                    appSettings.buildToolsDir,
                    appSettings.scrcpyDir
                )
            }
            logAppender(
                "[运行环境] adb=${ToolBinaries.adb} · aapt=${ToolBinaries.aapt} · " +
                    "apksigner=${ToolBinaries.apksigner} · " +
                    "scrcpy=${ToolBinaries.scrcpyExe?.absolutePath ?: "未找到"}",
                2
            )
        }
        val darkTheme = when (themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        // 「工具」菜单追加主题三项，当前态加 ✓ 前缀（随 themeMode 变化重建）；
        // XML 菜单精简后可能已无「工具」组，缺失时补一个空组承载主题三项
        val menuConfigsForDisplay = remember(menuConfigs, themeMode) {
            val themeActions = listOf(
                MenuAction(
                    name = if (themeMode == ThemeMode.SYSTEM) "✓ 跟随系统" else "跟随系统",
                    action = "m_theme_system"
                ),
                MenuAction(
                    name = if (themeMode == ThemeMode.LIGHT) "✓ 浅色" else "浅色",
                    action = "m_theme_light"
                ),
                MenuAction(
                    name = if (themeMode == ThemeMode.DARK) "✓ 深色" else "深色",
                    action = "m_theme_dark"
                )
            )
            val withTheme = menuConfigs.map { config ->
                if (config.name == "工具") config.copy(actions = config.actions + themeActions) else config
            }
            if (withTheme.any { it.name == "工具" }) withTheme
            else withTheme + MenuConfig(name = "工具", actions = themeActions)
        }
        // 菜单快捷键映射：解析 menus_ui.xml 中各 action 的 shortcut（如 "Ctrl+N"、"Alt+H"）。
        // 快捷键此前仅在菜单项右侧作文本展示，未注册按键监听；现配合 Window.onKeyEvent 实现。
        val shortcutActions = remember(menuConfigsForDisplay) {
            menuConfigsForDisplay.flatMap { it.actions }
                .mapNotNull { action -> parseShortcut(action.shortcut)?.let { spec -> spec to action } }
        }
        // 菜单 action 统一处理入口（菜单项点击与全局快捷键共用；
        // 已移除入口的 action 分支一并清理，功能去向见 doc/待重构功能.md）
        val handleAction: (MenuAction) -> Unit = { action ->
            when (action.action) {
                "m_theme_system" -> applyThemeMode(ThemeMode.SYSTEM)
                "m_theme_light" -> applyThemeMode(ThemeMode.LIGHT)
                "m_theme_dark" -> applyThemeMode(ThemeMode.DARK)
                else -> handleMenuAction(action, appLogger, logAppender)
            }
        }

        // 托盘挂钩（SP-6002「关闭时最小化到托盘」）：trayManager 只能在 Window content 作用域
        // 内创建（需 composeWindow 引用），而 closeApp 与 Window 参数都要用到它——经两个
        // holder 后置注入。closeRequestHolder：关闭分流（托盘已装则最小化，否则退出）；
        // trayCleanupHolder：退出前卸载托盘图标
        val closeRequestHolder = remember { mutableStateOf<(() -> Unit)?>(null) }
        val trayCleanupHolder = remember { mutableStateOf<(() -> Unit)?>(null) }

        // undecorated 窗口的统一关闭入口（头栏关闭按钮与系统 onCloseRequest 共用一套清理）。
        // 四个清理步骤各自 runCatching 隔离（2026-10-31 僵尸进程实测定因：scrcpyLauncher.stop()
        // 抛 NoClassDefFoundError 直接把 exitApplication() 顶掉，main 卡 application runBlocking，
        // 关闭钮永久失效）——单步失败只记日志并继续后续清理，不阻断退出链路
        val closeApp: () -> Unit = {
            // 托盘图标卸载放最前：即便后续清理某步失手，也不留通知区残影
            runCatching { trayCleanupHolder.value?.invoke() }
                .onFailure { appLogger.error { "closeApp: tray cleanup failed: ${it.message}" } }
            runCatching { watcher.stop() }
                .onFailure { appLogger.error { "closeApp: watcher.stop failed: ${it.message}" } }
            // 终结 scrcpy 镜像：嵌入模式的进程设计为跨 Tab 存活，但应用退出必须带走，
            // 否则残留（窗口游离桌面或隐藏在屏幕外，下次启动还需 terminateStaleScrcpy 兜底）
            runCatching { scrcpyLauncher.stop() }
                .onFailure { appLogger.error { "closeApp: scrcpy stop failed: ${it.message}" } }
            // 双保险：stop() 只杀 launcher 登记的当前进程，清掉一切同标题游离 scrcpy
            // （历史残留 / 上次强杀遗留），保证退出后无孤儿进程
            runCatching { Win32Interop.terminateStaleScrcpy(ScrcpyLauncher.WINDOW_TITLE) }
                .onFailure { appLogger.error { "closeApp: terminateStaleScrcpy failed: ${it.message}" } }
            runCatching { DbManager.close() }
                .onFailure { appLogger.error { "closeApp: db close failed: ${it.message}" } }
            AppLogger.closeAll()

            /*
             * 为防止 exitApplication 失败，则此处延迟强杀，保证进程必死。
             * 正常退出时 daemon 线程随 JVM 无感消失，不参与任何清理
             */
            thread(isDaemon = true, name = "exit-watchdog") {
                Thread.sleep(3000)
                Runtime.getRuntime().halt(1)
            }
            exitApplication()
        }

        // 应用管理 Tab（SP-7001）：加载当前设备应用列表（pm list packages -f）。
        // 加载前清旧列表——设备切换/刷新时避免闪现上一台设备的数据。
        // 守卫失败只写控制台不冒 Toast：本函数有「进 Tab 自动触发」链路
        //（AppManagerPanel 的 LaunchedEffect(selectedDeviceIp)），自动链路违反
        // SP-9003「仅用户操作直接失败冒 Toast」口径——否则切到应用管理 Tab
        // 会把选中离线设备的守卫错误重新弹一遍（走查实锤）
        val loadApps: () -> Unit = lambda@{
            val ip = selectedDeviceIp
            val deviceIp = when {
                ip == null -> { logAppender("[错误] 未选中设备，请先在左侧设备列表选择设备", 4); return@lambda }
                !isDeviceOnline(ip) -> { logAppender("[错误] 设备 $ip 未连接，请双击设备重新连接", 4); return@lambda }
                else -> ip
            }
            isAppListLoading = true
            scope.launch {
                val apps = AppListLoader.loadAppList(deviceIp)
                appList = apps
                isAppListLoading = false
                logAppender("[应用列表] 加载 ${apps.size} 个应用", 2)
            }
        }

        // 窗口状态提升为唯一真相源：最大化/还原统一走 Compose WindowState.placement。
        // 此前混用 AWT extendedState 与 rememberWindowState(width,height) 构成双真相源——
        // 还原时 Compose 托管层拿回初始尺寸而非「最大化前尺寸」，表现为还原不回去/尺寸错乱；
        // 改用 placement 后 Compose 自动记住最大化前 bounds，切回 Floating 精确还原。
        val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)
        val isMaximized = windowState.placement == WindowPlacement.Maximized

        Window(
            // 关闭分流：托盘已安装则最小化到托盘，否则走完整退出链路（SP-6002）
            onCloseRequest = { closeRequestHolder.value?.invoke() ?: closeApp() },
            // 显式默认尺寸：平台默认 ~800x600 下侧栏过窄；1280x800 时侧栏 0.25 ≈ 320px，
            // 对齐 H5 参照稿 .sidebar 的 318px 设计宽度
            state = windowState,
            // 去掉系统原生标题栏：头栏 AppTopBar 即唯一标题栏（品牌区/齿轮/主题/窗口按钮一体，
            // 对齐 H5 参照稿 .titlebar），拖拽移动与双击最大化由 WindowControls.dragArea 承担
            undecorated = true,
            title = "EasyADB",
            icon = iconPainter,
            onKeyEvent = { event ->
                // 全局菜单快捷键（如 Alt+H 打开 APK Helper）：
                // 在 KeyUp 时匹配一次，避免按住按键时重复触发
                if (event.type != KeyEventType.KeyUp) {
                    false
                } else {
                    val matched = shortcutActions
                        .firstOrNull { (spec, _) -> matchesShortcut(event, spec) }?.second
                    if (matched != null) {
                        appLogger.info { "Shortcut triggered: ${matched.shortcut}" }
                        handleAction(matched)
                        true
                    } else {
                        false
                    }
                }
            }
        ) {
            val composeWindow = window
            // undecorated 窗口控制能力：拖拽区 slot + 最小化/最大化/关闭（头栏 AppTopBar 渲染按钮）。
            // 最大化/还原统一走 Compose WindowState.placement（Floating ↔ Maximized）：Compose 记住
            // 最大化前 bounds 并精确还原，避免与 AWT extendedState 双真相源冲突；isMaximized 供头栏
            // 切换按钮图标（最大化态显示「还原」图标）。
            val windowControls = WindowControls(
                dragArea = { content -> WindowDraggableArea { content() } },
                minimize = { composeWindow.extendedState = composeWindow.extendedState or Frame.ICONIFIED },
                toggleMaximize = {
                    windowState.placement = if (windowState.placement == WindowPlacement.Maximized) {
                        WindowPlacement.Floating
                    } else {
                        WindowPlacement.Maximized
                    }
                },
                isMaximized = isMaximized,
                close = { closeRequestHolder.value?.invoke() ?: closeApp() }
            )
            // ── 系统托盘（SP-6002 minToTray） ──
            // 托盘可用性看 logo 资源是否读到；不可用（无资源/系统不支持/添加失败）时
            // minToTray 开关自动降级为直接退出，不影响关闭行为
            val trayManager = remember { trayImage?.let { TrayManager(it) } }
            LaunchedEffect(trayManager) {
                trayManager?.setCallbacks(
                    onRestore = { TrayManager.restoreFrame(composeWindow) },
                    onExit = closeApp
                )
            }
            LaunchedEffect(appSettings.minToTray, trayManager) {
                val tm = trayManager ?: return@LaunchedEffect
                if (appSettings.minToTray) {
                    if (!tm.install()) {
                        appLogger.warn { "Tray install failed (unsupported or AWTException)" }
                    }
                } else {
                    tm.uninstall()
                }
            }
            // 提示只弹一次（每次进程生命周期）：避免反复最小化时控制台刷屏
            val trayHintShown = remember { mutableStateOf(false) }
            val requestClose: () -> Unit = {
                if (appSettings.minToTray && trayManager?.isInstalled == true) {
                    TrayManager.minimizeFrame(composeWindow)
                    if (!trayHintShown.value) {
                        trayHintShown.value = true
                        logAppender("[提示] EasyADB 已最小化到系统托盘，托盘图标可恢复窗口或退出", 2)
                    }
                } else {
                    closeApp()
                }
            }
            // 后置注入：Window 参数与 closeApp 都早于本作用域执行，经 holder 回填
            closeRequestHolder.value = requestClose
            trayCleanupHolder.value = { trayManager?.uninstall() }
            // Win11 系统原生圆角：DWMWA_WINDOW_CORNER_PREFERENCE=33 → DWMWCP_ROUND=2
            // （系统按 Win11 标准把窗口四角做圆 + 自带系统阴影，不依赖桌面背景）
            LaunchedEffect(Unit) {
                val hwnd = Win32Interop.componentHwnd(composeWindow)
                if (hwnd != null) Win32Interop.setWindowCornerPreference(hwnd, round = true)
            }
            EasyAdbTheme(darkTheme = darkTheme) {
                // ── 侧栏折叠/展开（P12 布局大改） ──
                var sidebarCollapsed by remember { mutableStateOf(false) }

                // ── 设备 Android 版本与类型查询（P12 / SP-1003）：上线设备异步 getprop，内存缓存 + DB 回显 ──
                val versionFetcher = remember { DevicePropFetcher() }
                val deviceVersionsFlow = remember { MutableStateFlow<Map<String, String>>(emptyMap()) }
                val deviceVersions by deviceVersionsFlow.collectAsState()
                val deviceTypesFlow = remember { MutableStateFlow<Map<String, DeviceType>>(emptyMap()) }
                val deviceTypes by deviceTypesFlow.collectAsState()
                LaunchedEffect(onlineDevices) {
                    val missing = onlineDevices
                        .filter { it.state == com.easyadb.core.device.DeviceState.DEVICE }
                        .map { it.name }
                        .filter { it.isNotBlank() && it !in deviceVersionsFlow.value }
                    missing.forEach { ip ->
                        scope.launch {
                            val props = versionFetcher.fetchDeviceProps(ip)
                            if (props != null) {
                                deviceVersionsFlow.value = deviceVersionsFlow.value + (ip to props.displayInfo)
                                deviceTypesFlow.value = deviceTypesFlow.value + (ip to props.type)
                                // 持久化到 device 表（键为 record.ip 口径，无端口），重启后离线设备可回显；
                                // 成功后原位同步 dbDevicesFlow（不整表 reload），卡片 DB 回退即时可见
                                val dbIp = if ('.' in ip && ':' in ip) ip.substringBeforeLast(':') else ip
                                val r = DbManager.updateDeviceInfo(dbIp, props.displayInfo)
                                if (r.success) {
                                    dbDevicesFlow.value = dbDevicesFlow.value.map {
                                        if (it.ip == dbIp) it.copy(deviceInfo = props.displayInfo) else it
                                    }
                                } else {
                                    appLogger.warn { "device_info persist failed for $dbIp: ${r.error}" }
                                }
                                val tr = DbManager.updateDeviceType(dbIp, props.type.name)
                                if (tr.success) {
                                    dbDevicesFlow.value = dbDevicesFlow.value.map {
                                        if (it.ip == dbIp) it.copy(deviceType = props.type.name) else it
                                    }
                                } else {
                                    appLogger.warn { "device_type persist failed for $dbIp: ${tr.error}" }
                                }
                            }
                        }
                    }
                }

                // 启动默认选中：首次收到在线设备列表时，若尚未选中任何设备则自动选中第一台在线设备，
                // 使参数卡/命令/文件等无需用户手动点选即可操作；用户后续点选始终优先（只在 null 时兜底）
                LaunchedEffect(onlineDevices) {
                    if (selectedDeviceIp == null) {
                        // 优先正常 device 状态的设备，兜底取列表第一台。selectedDeviceIp 沿用
                        // record.ip 口径（不含端口）——选中高亮按 `selectedDeviceIp == record.ip`
                        // 比较，watcher 的完整地址 ip:port 若不去端口，带端口设备永远不高亮
                        // （P13 坑点「设备地址端口口径不一致」的同族问题）
                        val first = onlineDevices.firstOrNull {
                            it.state == com.easyadb.core.device.DeviceState.DEVICE && it.name.isNotBlank()
                        } ?: onlineDevices.firstOrNull { it.name.isNotBlank() }
                        first?.let { dev ->
                            val name = dev.name
                            selectedDeviceIp =
                                if ('.' in name && ':' in name) name.substringBeforeLast(':') else name
                            appLogger.info { "Auto-selected first online device: $selectedDeviceIp" }
                        }
                    }
                }

                // 命令行 adb connect 的设备自动入库（对齐 Python on_devices_refreshed 的自动更新）：
                // 设备卡片列表以 DB 为源，watcher 发现的新连接设备若不入库则永不显示。
                // 入库规则同 Python：device/offline 状态都收；"ip:port" 拆分保存、"ip" 默认 5555、
                // 非 IP 序列号（USB/emulator）原样保存 port=0。session 内 autoAddedDeviceNames
                // 去重，防 reload 异步未落地时 INSERT OR REPLACE 重复覆盖（冲掉 alias/connectCount）
                val autoAddedDeviceNames = remember { mutableSetOf<String>() }
                LaunchedEffect(onlineDevices) {
                    val candidates = onlineDevices.filter { it.isConnected() && it.name.isNotBlank() }
                    if (candidates.isEmpty()) return@LaunchedEffect
                    val known = dbDevicesFlow.value.mapTo(mutableSetOf()) {
                        it.ip + if (it.port == "0") "" else ":${it.port}"
                    }
                    var added = false
                    for (dev in candidates) {
                        if (!autoAddedDeviceNames.add(dev.name)) continue
                        if (dev.name in known) continue
                        val name = dev.name
                        val sep = name.lastIndexOf(':')
                        val hasDot = '.' in name
                        val (ip, port) = when {
                            sep > 0 && hasDot -> name.substring(0, sep) to name.substring(sep + 1)
                            hasDot -> name to "5555"
                            else -> name to "0"
                        }
                        // 自动入库即「连接成功」：次数记 1 + 写当前时间戳——缺时间戳时
                        // lastUsedAt 默认 0，分组口径会判为「很久以前」落「其余设备」（SP-1002）
                        val result = DbManager.insertDevice(
                            com.easyadb.core.database.DeviceRecord(
                                ip = ip,
                                port = port,
                                connectCount = 1,
                                lastUsedAt = System.currentTimeMillis()
                            )
                        )
                        if (result.success) {
                            appLogger.info { "Auto-added watched device to DB: $ip:$port" }
                            logAppender("[发现新设备] $name", 2)
                            added = true
                        } else {
                            autoAddedDeviceNames.remove(name) // 失败允许下次轮询重试
                        }
                    }
                    if (added) reloadDevices(dbDevicesFlow, appLogger)
                }

                val deviceListCallbacks = remember(scope, dbDevicesFlow) {
                    DeviceListCallbacks(
                        onDeviceClick = { record -> selectedDeviceIp = record.ip },
                        onDeviceDoubleClick = { record ->
                            appLogger.info { "Device double-click: ${record.ip} (connect)" }
                            logAppender("双击设备: ${record.ip}", 2)
                            selectedDeviceIp = record.ip
                            // 如果设备离线，执行连接
                            val isOnline = onlineDevices.any { it.name == record.ip }
                            if (!isOnline) {
                                scope.launch {
                                    logAppender("> adb connect ${record.ip}", 2)
                                    connectingIps = connectingIps + record.ip
                                    val result = adbExecutor.connectDevice(record.ip)
                                    if (result.success) {
                                        // 成功不移除 connectingIps：等 watcher 确认在线后由
                                        // onlineDevices 监听自动清理，避免闪现「未连接」
                                        appLogger.info { "Connected to ${record.ip}" }
                                        logAppender("[连接成功] ${record.ip}", 2)
                                        // 立即刷新设备列表，不等下个轮询周期（消除 UI 慢半拍）
                                        watcher.requestRefresh()
                                        // 连接次数 +1 + 刷新上次使用时间（设备列表分组折叠，下次启动生效）
                                        DbManager.touchDeviceLastUsed(record.ip)
                                    } else {
                                        connectingIps = connectingIps - record.ip
                                        appLogger.error { "Connect failed: ${result.output}" }
                                        uiFail("[连接失败] ${record.ip}: ${result.output.take(200)}")
                                    }
                                }
                            }
                        },
                        onDeviceAliasEdit = { record ->
                            appLogger.info { "Device alias edit: ${record.ip}" }
                            logAppender("修改备注: ${record.ip}", 2)
                            aliasEditTarget = record
                        },
                        onDeviceDisconnect = { record ->
                            appLogger.info { "Device disconnect: ${record.ip}" }
                            logAppender("> adb disconnect ${record.ip}", 2)
                            scope.launch {
                                val result = adbExecutor.disconnectDevice(record.ip)
                                if (result.success) {
                                    logAppender("[断开成功] ${record.ip}", 2)
                                    // 立即刷新设备列表，不等下个轮询周期（消除 UI 慢半拍）
                                    watcher.requestRefresh()
                                } else {
                                    uiFail("[断开失败] ${record.ip}: ${result.output.take(200)}")
                                }
                            }
                        },
                        onDeviceRemove = { record ->
                            appLogger.info { "Device remove: ${record.ip}" }
                            logAppender("删除设备: ${record.ip}", 2)
                            scope.launch {
                                val r = DbManager.deleteDevice(record.ip)
                                if (r.success) {
                                    logAppender("[删除成功] ${record.ip}", 2)
                                    watcher.onDeviceDeleted()
                                    reloadDevices(dbDevicesFlow, appLogger)
                                } else {
                                    uiFail("[删除失败] ${record.ip}: ${r.error}")
                                }
                            }
                        },
                        onCommandClick = { item ->
                            appLogger.info { "Command click: ${item.name}" }
                        },
                        onAddDevice = {
                            appLogger.info { "DeviceList: 添加设备" }
                            showNewConnectDialog = true
                        },
                        onCommandDoubleClick = { item ->
                            appLogger.info { "Command double-click: ${item.name} cmd=${item.cmd}" }
                            logAppender("执行命令: ${item.name}", 2)
                            val deviceIp = currentOnlineDevice() ?: return@DeviceListCallbacks
                            scope.launch {
                                val params = com.easyadb.core.adb.ActionCmdParams(
                                    isShellMode = item.shell,
                                    needDstPkg = item.needDstPkg,
                                    cmd = item.cmd,
                                    targetDeviceIp = deviceIp
                                )
                                val fullCmd = params.getAdbCmd()
                                logAppender("> $fullCmd", 2)
                                val result = adbExecutor.execAdbCmd(fullCmd)
                                val output = result.output.take(500)
                                if (output.isNotEmpty()) {
                                    logAppender(output, 2)
                                }
                                if (!result.success) {
                                    uiFail("[错误] 命令执行失败 (exitCode=${result.exitCode})")
                                }
                            }
                        }
                    )
                }

                // 满窗 Box：主内容 + 新建连接浮层（浮层须盖在全部内容之上，对齐 H5 #modalDevice）
                Box(modifier = Modifier.fillMaxSize()) {
                // 剪贴板失败提示注入（SP-9006）：各面板复制统一走 rememberSafeClipboard，
                // 失败经此通道落到全局 Toast，不再静默（Windows 剪贴板可能被其他进程独占）
                CompositionLocalProvider(LocalCopyErrorReporter provides { msg -> uiFail(msg) }) {
                MainWindowScreen(
                    modifier = Modifier.fillMaxSize(),
                    menuConfigs = menuConfigsForDisplay,
                    onMenuAction = handleAction,
                    // 顶栏主题切换按钮（H5 themeToggle）：暗色切浅色、浅色切暗色
                    themeIsDark = darkTheme,
                    onToggleTheme = {
                        applyThemeMode(if (darkTheme) ThemeMode.LIGHT else ThemeMode.DARK)
                    },
                    dbDevices = dbDevices,
                    onlineDevices = onlineDevices,
                    deviceVersions = deviceVersions,
                    deviceTypes = deviceTypes,
                    connectingIps = connectingIps,
                    deviceGroupDays = appSettings.deviceGroupDays,
                    selectedDeviceIp = selectedDeviceIp,
                    deviceListCallbacks = deviceListCallbacks,
                    onCollapseDeviceList = { sidebarCollapsed = true },
                    onExpandDeviceList = { sidebarCollapsed = false },
                    sidebarCollapsed = sidebarCollapsed,
                    // P5 功能区参数
                    functionTemplates = functionTemplates,
                    paramShakeState = paramShakeState,
                    dbPackages = dbPackages,
                    onPackageAdd = { pkg ->
                        scope.launch {
                            DbManager.insertPackage(pkg)
                            val r = DbManager.getAllPackages()
                            if (r.success) packageFlow.value = r.data ?: emptyList()
                        }
                    },
                    onPackageDelete = { pkg ->
                        scope.launch {
                            DbManager.deletePackage(pkg)
                            val r = DbManager.getAllPackages()
                            if (r.success) packageFlow.value = r.data ?: emptyList()
                        }
                    },
                    onFunctionItemClick = lambda@{ item: FunctionItem, state: AppParamState ->
                        // APK Helper 提前返回：纯本地 APK 文件解析，全程不触达设备，
                        // 因此必须在设备守卫之前分流——否则未连接设备时点「查看APK信息」卡
                        // 会被 currentOnlineDevice 拦下并冒「未选中设备」Toast
                        if (item.action == "m_show_apk_helper_dialog") {
                            apkHelperInitialPath = null
                            showApkHelperDialog = true
                            return@lambda
                        }
                        // 缺参拦截（requireParam 配置驱动，逗号分隔多字段，对齐 H5 requirePkg）：
                        // 设备在线（H5 guard() 在前）前提下逐项校验，缺失字段对应输入框
                        // 全部抖动 + 控制台拼接提示，不进入执行/弹窗链路
                        val onlineDeviceIp = currentOnlineDevice()
                        val missingParams = if (onlineDeviceIp != null) {
                            item.requireParam.filter { paramShakeState.isMissing(it, state) }
                        } else {
                            emptyList()
                        }
                        // 卸载走确认弹窗（H5 openUninstall：预填参数区包名，弹窗内可改可 chips 选择）
                        val uninstallItem = item.cmd.contains("uninstall")
                        when {
                            // 设备未选或未连接（currentOnlineDevice 已冒 Toast）：所有卡片统一拦截，
                            // 不落进执行链路（否则缺包名卡会报「操作需要包名」误导用户）
                            onlineDeviceIp == null -> Unit
                            missingParams.isNotEmpty() -> {
                                missingParams.forEach { paramShakeState.shake(it) }
                                logAppender(
                                    "[提示] 请先填写${missingParams.joinToString("、") { paramShakeState.paramLabel(it) }}",
                                    3
                                )
                            }
                            uninstallItem -> {
                                uninstallPrefill = state.selectedPackage
                                showUninstallDialog = true
                                // chips 数据源：应用列表为空时顺带拉一次（弹窗内 StateFlow 更新自动补齐）
                                if (appList.isEmpty()) loadApps()
                            }
                            else -> when (item.action) {
                                // P7 对话框类 action 拦截：不走 CustomActionHandler，直接弹对话框
                                "m_input_text" -> showTextInputDialog = true
                                "m_show_install_app_dialog" -> showInstallApkDialog = true
                                "m_screen_record" -> showScreenRecordDialog = true
                                // 截图走 Loading → 预览 → 保存对话框链路（SP-2001）；
                                // 设备已由 when 首分支保证已选
                                "m_screenshot" -> showScreenshotDialog = true
                                // 日志抓取走 配置 → 抓取中 → 完成 对话框链路（SP-2003）
                                "m_log_capture" -> showLogCaptureDialog = true
                                else -> scope.launch {
                                    CustomActionHandler.handle(
                                        item = item,
                                        deviceIp = onlineDeviceIp ?: "",
                                        appParams = state,
                                        executor = adbExecutor,
                                        onUninstallConfirm = { pkg: String ->
                                            appLogger.info { "Uninstall confirmation for: $pkg" }
                                            true
                                        },
                                        onResult = { msg: String ->
                                            appLogger.info { "[P5] $msg" }
                                            logAppender("[P5] $msg", 2)
                                        }
                                    )
                                }
                            }
                        }
                    },
                    // 按键模拟 Tab：自定义 KEYCODE 键值（"+" 拼接逐条发送，间隔读设置 SP-6002）
                    onCustomKey = { keycodes: List<Int> ->
                        val deviceIp = currentOnlineDevice()
                        if (deviceIp != null) {
                            val intervalMs = appSettings.interval
                            scope.launch {
                                if (keycodes.size > 1) {
                                    logAppender("> adb shell input keyevent ${keycodes.joinToString("+")}（逐条发送 · 间隔 ${intervalMs}ms）", 2)
                                }
                                keycodes.forEachIndexed { index, kc ->
                                    if (index > 0) delay(intervalMs.toLong())
                                    val cmd = "adb -s $deviceIp shell input keyevent $kc"
                                    logAppender("> $cmd", 2)
                                    val result = adbExecutor.execAdbCmd(cmd)
                                    if (!result.success) {
                                        uiFail("[错误] KEYCODE $kc 发送失败 (exitCode=${result.exitCode})")
                                    }
                                }
                            }
                        }
                    },
                    // 常用命令 Tab：执行模板命令（shell/tcpip 定向到当前设备，version/help 为本机命令原样执行）
                    onRunCommand = { cmd: String ->
                        val deviceIp = currentOnlineDevice()
                        if (deviceIp != null) {
                            val fullCmd = when {
                                cmd.startsWith("adb shell ") || cmd.startsWith("adb tcpip") ->
                                    "adb -s $deviceIp ${cmd.removePrefix("adb ")}"
                                else -> cmd
                            }
                            scope.launch {
                                logAppender("> $fullCmd", 2)
                                val result = adbExecutor.execAdbCmd(fullCmd)
                                val output = result.output.take(500)
                                if (output.isNotEmpty()) {
                                    logAppender(output, 2)
                                }
                                if (!result.success) {
                                    uiFail("[错误] 命令执行失败 (exitCode=${result.exitCode})")
                                }
                            }
                        }
                    },
                    // 常用命令 Tab：命令已复制，控制台回显
                    onCopyCommand = { cmd: String ->
                        logAppender("命令已复制到剪贴板：$cmd", 2)
                    },
                    // 常用命令 Tab：含 {pkg} 的命令行未选包名时拦截执行/复制
                    onMissingPackage = { uiFail("请先在「快捷操作」Tab 选择包名") },
                    // P12 新增回调：安装卡拖入 APK 直接安装 + 文件传输 + chips 联动
                    onApkDropped = { apkPath ->
                        val deviceIp = currentOnlineDevice()
                        if (deviceIp != null) {
                            val fileName = apkPath.replace('\\', '/').substringAfterLast('/')
                            scope.launch {
                                val cmd = "adb -s $deviceIp install -r \"$apkPath\""
                                logAppender("> $cmd", 2)
                                logAppender("[安装] $fileName 安装中...", 2)
                                val result = adbExecutor.execAdbCmd(cmd)
                                if (result.success) {
                                    logAppender(result.output.take(500), 2)
                                    logAppender("[安装成功] $fileName", 2)
                                } else {
                                    uiFail("[安装失败] ${result.output.take(500)}")
                                }
                            }
                        }
                    },
                    // 应用管理 Tab（SP-7001）：列表状态 + 加载/刷新 + 提取 APK
                    apps = appList,
                    isAppsLoading = isAppListLoading,
                    onLoadApps = loadApps,
                    onExtractApk = { app ->
                        val deviceIp = currentOnlineDevice()
                        if (deviceIp != null) {
                            val saveDialog = java.awt.FileDialog(null as java.awt.Frame?, "保存 APK", java.awt.FileDialog.SAVE)
                            saveDialog.file = "${app.packageName.replace('.', '_')}.apk"
                            saveDialog.isVisible = true
                            if (saveDialog.directory != null && saveDialog.file != null) {
                                val savePath = java.io.File(saveDialog.directory, saveDialog.file).absolutePath
                                scope.launch {
                                    val cmd = "adb -s $deviceIp pull \"${app.apkPath}\" \"$savePath\""
                                    logAppender("> $cmd", 2)
                                    val result = adbExecutor.execAdbCmd(cmd)
                                    if (result.success) {
                                        logAppender("[提取成功] $savePath", 2)
                                    } else {
                                        uiFail("[提取失败] ${result.output.take(200)}")
                                    }
                                }
                            }
                        }
                    },
                    // 文件传输 Tab（SP-5001）：宿主持有的传输任务中心 + 控制台回显
                    transferCenter = transferCenter,
                    onFileTransferLog = logAppender,
                    // PC 本地树右键「查看 APK 信息」：带初始文件打开「APK信息一览」（SP-9004）
                    onCheckApkInfo = { apkPath ->
                        apkParseResult = null
                        isParsingApk = false
                        apkHelperInitialPath = apkPath
                        showApkHelperDialog = true
                    },
                    // P6 控制台 + Logcat 参数
                    consoleLogFlow = consoleLogFlow,
                    logcatStream = logcatStream,
                    // P8 实时预览参数
                    mirrorState = mirrorState,
                    mirrorResolution = mirrorResolution,
                    mirrorBinaryReady = scrcpyLauncher.isBinaryReady(),
                    mirrorBinaryPath = scrcpyLauncher.primaryScrcpyExe.absolutePath,
                    onMirrorStart = {
                        val deviceIp = currentOnlineDevice()
                        if (deviceIp != null) {
                            scope.launch {
                                // 清残留：应用上次被强杀时 scrcpy 子进程遗留（窗口游离桌面或被上轮
                                // 嵌入流程隐藏在屏幕外）。不清会让本轮收编误抓残留窗口——嵌入画面
                                // 与新启动的独立窗口共存（双画面 bug）；同标题窗口必属本项目 scrcpy。
                                // Running 态（进程活着）不清理，防误杀正在运行的镜像
                                var staleKilled = 0
                                if (scrcpyLauncher.state.value !is MirrorState.Running) {
                                    staleKilled = Win32Interop.terminateStaleScrcpy(ScrcpyLauncher.WINDOW_TITLE)
                                }
                                if (staleKilled > 0) {
                                    logAppender("[镜像] 清理 $staleKilled 个残留 scrcpy 进程", 3)
                                }
                                when (val result = scrcpyLauncher.start(deviceIp)) {
                                    is MirrorStartResult.Success -> {
                                        logAppender("[镜像] scrcpy 已启动：$deviceIp（独立窗口「${ScrcpyLauncher.WINDOW_TITLE}」）", 2)
                                        // 分辨率徽标（H5 .mstRes）：wm size 输出形如
                                        // “Physical size: 1920x1080”+可选“Override size: …”，
                                        // Override 优先（用户改过分辨率时的实际生效值）
                                        val sizeResult = adbExecutor.execAdbCmd("adb -s $deviceIp shell wm size")
                                        mirrorResolution = parseWmSize(sizeResult.output)?.let { (w, h) -> "${w}×${h}" }
                                        if (mirrorResolution == null) {
                                            logAppender("[镜像] 查询设备分辨率失败，徽标隐藏", 3)
                                        }
                                    }
                                    is MirrorStartResult.BinaryMissing -> {
                                        uiFail("[镜像] 系统找不到 scrcpy：${result.expectedPath}")
                                        logAppender(
                                            "[镜像] 请从 https://github.com/Genymobile/scrcpy/releases 下载 win64 版本" +
                                                "（如 scrcpy-win64-v3.3.4.zip），解压后将文件夹改名为 scrcpy-win64，放入程序数据目录的 tool/ 下" +
                                                "或运行目录的 tool/ 下；后续升级只需替换 scrcpy-win64 目录内的文件。", 4
                                        )
                                    }
                                    is MirrorStartResult.StartFailed ->
                                        uiFail("[镜像] 启动失败：${result.reason}（请确认设备 adb 连接正常、scrcpy 版本可用）")
                                    MirrorStartResult.AlreadyRunning ->
                                        logAppender("[镜像] 实时预览已在运行中", 3)
                                }
                            }
                        }
                    },
                    onMirrorStop = {
                        scrcpyLauncher.stop()
                        logAppender("[镜像] 已请求关闭实时预览", 2)
                    },
                    windowControls = windowControls,
                    // SP-6002：齿轮打开设置弹窗 + 控制台区设置透传
                    onOpenSettings = { showSettingsDialog = true },
                    lcLevel = LogLevel.fromShortName(appSettings.lcLevel),
                    lcAuto = appSettings.lcAuto,
                    conFont = appSettings.conFont,
                    logCap = appSettings.logCap,
                    sendIntervalMs = appSettings.interval
                )
                }

                // 备注设置弹窗（对齐 Python device_alis_edit_dialog）
                aliasEditTarget?.let { target ->
                    DeviceAliasEditDialog(
                        device = target,
                        onDismiss = { aliasEditTarget = null },
                        onConfirm = { newAlias ->
                            scope.launch {
                                val r = DbManager.updateDeviceAlias(target.ip, newAlias)
                                if (r.success) {
                                    appLogger.info { "Alias updated: ${target.ip} -> $newAlias" }
                                    logAppender("[备注已更新] ${target.ip} -> $newAlias", 2)
                                    reloadDevices(dbDevicesFlow, appLogger)
                                } else {
                                    uiFail("[备注更新失败] ${target.ip}: ${r.error}")
                                }
                            }
                            aliasEditTarget = null
                        }
                    )
                }

                // 新建连接浮层（H5 #modalDevice：scrim 遮罩 + 居中卡片，主窗口内浮层非独立
                // OS 窗口；三字段——名称可选，留空连接时保留库中旧别名）
                if (showNewConnectDialog) {
                    NewConnectDialog(
                        onDismiss = { showNewConnectDialog = false },
                        onConnect = { name, deviceIp ->
                            showNewConnectDialog = false
                            scope.launch {
                                logAppender("> adb connect $deviceIp", 2)
                                // 登记「连接中」：统一登记无端口 IP（与设备卡 record.ip 口径一致，
                                // P13 端口口径坑点同族）；connect 的 ip:port 参数本身不动
                                val connectTargetIp =
                                    if ('.' in deviceIp && ':' in deviceIp) deviceIp.substringBeforeLast(':') else deviceIp
                                connectingIps = connectingIps + connectTargetIp
                                val connectResult = adbExecutor.connectDevice(deviceIp)
                                if (connectResult.success) {
                                    // 成功不移除 connectingIps：等 watcher 确认在线后由
                                    // onlineDevices 监听自动清理，避免闪现「未连接」
                                    appLogger.info { "Connected to $deviceIp" }
                                    logAppender("[连接成功] $deviceIp", 2)
                                    // 立即刷新设备列表，不等下个轮询周期（消除 UI 慢半拍）
                                    watcher.requestRefresh()
                                    // 写入数据库（已存在的设备合并旧记录：信息/使用率保留，连接次数 +1；
                                    // 别名 = 本次填写的名称（非空覆盖），留空沿用旧别名）
                                    val (ip, port) = com.easyadb.core.util.NetworkUtils.parseIpPort(deviceIp)
                                    val existing = DbManager.getDevice(ip).data
                                    val deviceRecord = com.easyadb.core.database.DeviceRecord(
                                        ip = ip,
                                        port = port,
                                        alias = name.ifBlank { existing?.alias.orEmpty() },
                                        deviceInfo = existing?.deviceInfo.orEmpty(),
                                        active = 1,
                                        connectCount = (existing?.connectCount ?: 0) + 1,
                                        lastUsedAt = System.currentTimeMillis(),
                                        // 类型保留旧值（连接瞬间拿不到 getprop；上线后查询链路会回填）
                                        deviceType = existing?.deviceType.orEmpty()
                                    )
                                    val insertResult = DbManager.insertDevice(deviceRecord)
                                    if (insertResult.success) {
                                        appLogger.info { "Device added to DB: $deviceIp" }
                                        reloadDevices(dbDevicesFlow, appLogger)
                                    } else {
                                        uiFail("[设备入库失败] ${insertResult.error}")
                                    }
                                } else {
                                    connectingIps = connectingIps - connectTargetIp
                                    uiFail("[连接失败] $deviceIp: ${connectResult.output}")
                                }
                            }
                        }
                    )
                }
                    // 全局 Toast 宿主（SP-9003）：挂满窗 Box 内最后一位保证盖住全部浮层；
                    // 顶部让出头栏(44dp)+Tab 栏(44dp)+8dp 间距，位置对齐 H5 反向同步后的顶部居中。
                    // 宿主容器随内容收缩，空态零占位不拦截下层点击（见 ToastHost 文档）。
                    ToastHost(
                        state = toastState,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 96.dp)
                    )
                } // 满窗 Box（MainWindowScreen + 新建连接浮层 + Toast 宿主）

                // 文本输入对话框（m_input_text 触发；独立 DialogWindow 原生标题栏窗口，
                // 多行 textarea + 清空/取消/输入，确认后 adb shell input text）
                if (showTextInputDialog) {
                    TextInputDialog(
                        onDismiss = { showTextInputDialog = false },
                        onInput = { text ->
                            showTextInputDialog = false
                            val deviceIp = currentOnlineDevice()
                            if (deviceIp != null) {
                                scope.launch {
                                    // 转义：换行→空格，空格→%s（对齐 Python doTextInput）
                                    val escaped = text.replace("\n", " ").replace(" ", "%s")
                                    val cmd = "adb -s $deviceIp shell input text $escaped"
                                    logAppender("> $cmd", 2)
                                    val result = adbExecutor.execAdbCmd(cmd)
                                    if (!result.success) {
                                        uiFail("[输入失败] ${result.output.take(200)}")
                                    }
                                }
                            }
                        }
                    )
                }

                // 卸载确认对话框（卸载应用卡触发，H5 #modalUninstall：预填参数区包名 +
                // 第三方应用 chips 快速选择，确认后 adb uninstall，命令不经 shell）
                if (showUninstallDialog) {
                    UninstallConfirmDialog(
                        initialPackage = uninstallPrefill,
                        deviceApps = appList,
                        isLoadingApps = isAppListLoading,
                        onDismiss = { showUninstallDialog = false },
                        onConfirm = { pkg ->
                            showUninstallDialog = false
                            val deviceIp = currentOnlineDevice()
                            if (deviceIp != null) {
                                scope.launch {
                                    val cmd = "adb -s $deviceIp uninstall $pkg"
                                    logAppender("> $cmd", 2)
                                    val result = adbExecutor.execAdbCmd(cmd)
                                    val output = result.output.take(500)
                                    if (output.isNotEmpty()) {
                                        logAppender(output, 2)
                                    }
                                    if (result.success) {
                                        logAppender("[卸载成功] $pkg", 2)
                                    } else {
                                        uiFail("[卸载失败] $pkg (exitCode=${result.exitCode})")
                                    }
                                }
                            }
                        }
                    )
                }

                // 安装应用对话框（m_show_install_app_dialog 触发）
                if (showInstallApkDialog) {
                    InstallApkDialog(
                        onDismiss = { showInstallApkDialog = false },
                        onInstall = { apkPath, options ->
                            showInstallApkDialog = false
                            val deviceIp = currentOnlineDevice()
                            if (deviceIp != null) {
                                scope.launch {
                                    val cmd = StringBuilder("adb -s $deviceIp install ")
                                    if (options.replace) cmd.append("-r ")
                                    if (options.testApp) cmd.append("-t ")
                                    if (options.downgrade) cmd.append("-d ")
                                    cmd.append(apkPath)
                                    logAppender("> $cmd", 2)
                                    val result = adbExecutor.execAdbCmd(cmd.toString())
                                    logAppender(result.output.take(500), 2)
                                    if (!result.success) {
                                        uiFail("[安装失败] exitCode=${result.exitCode}")
                                    }
                                }
                            }
                        }
                    )
                }

                // 屏幕录制对话框（m_screen_record 触发）
                if (showScreenRecordDialog) {
                    ScreenRecordDialog(
                        isRecording = isRecording,
                        remainingSeconds = remainingSeconds,
                        onDismiss = {
                            recordJob?.cancel()
                            recordJob = null
                            isRecording = false
                            showScreenRecordDialog = false
                        },
                        onRecordStart = { options ->
                            val deviceIp = currentOnlineDevice()
                            if (deviceIp != null) {
                                isRecording = true
                                remainingSeconds = options.timeLimit
                                recordJob = scope.launch {
                                    val tmpPath = "/sdcard/easy_screenrecord.mp4"
                                    val cmd = buildString {
                                        append("screenrecord --verbose --time-limit ${options.timeLimit}")
                                        if (options.bitRate != null) append(" --bit-rate ${options.bitRate}")
                                        if (options.customResolution.isNotBlank()) append(" --size ${options.customResolution}")
                                        if (options.rotate) append(" --rotate")
                                        append(" $tmpPath")
                                    }
                                    // 并发倒计时：仅 UI 显示，录制靠 --time-limit 自结束
                                    val countdown = launch {
                                        for (i in options.timeLimit downTo 1) {
                                            remainingSeconds = i
                                            kotlinx.coroutines.delay(1000)
                                        }
                                    }
                                    logAppender("[录屏] 开始录制 ${options.timeLimit} 秒（存到设备 $tmpPath）", 2)
                                    try {
                                        // 无超时 flow；协程 cancel 时 executeFlow 自动 destroyForcibly 终止 adb 进程
                                        adbExecutor.screenRecordFlow(deviceIp, cmd).collect { /* 忽略 screenrecord verbose 输出 */ }
                                    } finally {
                                        countdown.cancel()
                                    }
                                    // 录制自然结束：临时文件留设备，不自动拉取；由「拉取」按钮选保存地址并 pull
                                    logAppender("[录屏] 录制完成，点「拉取」保存到本地", 2)
                                    isRecording = false
                                }
                            }
                        },
                        onRecordStop = {
                            recordJob?.cancel()
                            recordJob = null
                            isRecording = false
                            logAppender("[录屏] 已终止，点「拉取」保存到本地", 3)
                        },
                        onPull = {
                            val deviceIp = currentOnlineDevice()
                            if (deviceIp != null) {
                                val saveDialog = java.awt.FileDialog(null as java.awt.Frame?, "保存视频", java.awt.FileDialog.SAVE)
                                saveDialog.file = "screenrecord.mp4"
                                saveDialog.isVisible = true
                                if (saveDialog.directory != null && saveDialog.file != null) {
                                    val savePath = java.io.File(saveDialog.directory, saveDialog.file).absolutePath
                                    scope.launch {
                                        val tmpPath = "/sdcard/easy_screenrecord.mp4"
                                        val result = adbExecutor.pullFile(deviceIp, tmpPath, savePath)
                                        if (result.success) {
                                            logAppender("[拉取成功] $savePath", 2)
                                        } else {
                                            uiFail("[拉取失败] $savePath ${result.output.take(200)}")
                                        }
                                    }
                                }
                            }
                        }
                    )
                }

                // 屏幕截图预览对话框（m_screenshot 触发，SP-2001）：
                // Loading 捕获 → 预览（刷新/旋转/复制/缩放）→ FileDialog 保存原始 PNG
                if (showScreenshotDialog && selectedDeviceIp != null) {
                    ScreenshotDialog(
                        deviceIp = selectedDeviceIp!!,
                        executor = adbExecutor,
                        onDismiss = { showScreenshotDialog = false },
                        onResult = { msg: String, level: Int -> logAppender(msg, level) }
                    )
                }

                // 日志抓取对话框（m_log_capture 触发，SP-2003）：
                // 配置 → 抓取中（File.length 轮询）→ 完成；抓取中关窗一律路由到停止保存。
                // 目录/前缀经 AppConfigManager [LogCapture] 段持久化（开始抓取时写回）
                if (showLogCaptureDialog && selectedDeviceIp != null) {
                    LogCaptureDialog(
                        deviceIp = selectedDeviceIp!!,
                        executor = adbExecutor,
                        capture = logcatCapture,
                        onDismiss = { showLogCaptureDialog = false },
                        onResult = { msg: String, level: Int -> logAppender(msg, level) },
                        lastDir = lastCaptureDir,
                        lastPrefix = lastCapturePrefix,
                        onSettingsPersist = { dir, prefix ->
                            AppConfigManager.set(LOGCAPTURE_SECTION, "Dir", dir)
                            AppConfigManager.set(LOGCAPTURE_SECTION, "Prefix", prefix)
                            AppConfigManager.save()
                        }
                    )
                }

                // APK Helper 弹窗（SP-9004）：纯本地 APK 解析，解析在 IO 线程执行，
// 结果/进行中状态由宿主 state 驱动（弹窗内拖入新文件即重新解析）
                if (showApkHelperDialog) {
                    ApkHelperDialog(
                        parseResult = apkParseResult,
                        isParsing = isParsingApk,
                        onDismiss = {
                            showApkHelperDialog = false
                            apkParseResult = null
                            apkHelperInitialPath = null
                        },
                        onParse = { apkPath ->
                            isParsingApk = true
                            apkParseResult = null
                            scope.launch {
                                val result = ApkParser.parse(apkPath)
                                apkParseResult = result
                                isParsingApk = false
                                val name = (result as? ApkParseResult.Success)
                                    ?.info?.packageName.orEmpty().ifBlank { "未知包名" }
                                logAppender("[APK解析] $name", 2)
                            }
                        },
                        initialApkPath = apkHelperInitialPath
                    )
                }

                // 设置弹窗（SP-6002，齿轮触发）——非模态独立窗口；副作用经宿主统一执行：
                // update 落盘（StateFlow 驱动轮询重启/主题切换/控制台参数即时生效）
                if (showSettingsDialog) {
                    SettingsDialog(
                        settings = appSettings,
                        onSettingsChange = { newSettings ->
                            if (!AppSettingsManager.update(newSettings)) {
                                appLogger.warn { "Settings update: config save failed" }
                            }
                        },
                        onReset = {
                            if (!AppSettingsManager.update(AppSettings.DEFAULTS)) {
                                appLogger.warn { "Settings reset: config save failed" }
                            }
                            logAppender("[设置] 已恢复默认设置", 2)
                        },
                        onClose = { showSettingsDialog = false },
                        appVersion = "v2.0.0",
                        dataDir = AppPathsConfig.localAppDataPath,
                        onOpenDataDir = {
                            try {
                                java.awt.Desktop.getDesktop().open(File(AppPathsConfig.localAppDataPath))
                                logAppender("[设置] 已打开数据目录：${AppPathsConfig.localAppDataPath}", 2)
                            } catch (e: Exception) {
                                uiFail("[设置] 打开数据目录失败：${e.message}")
                            }
                        },
                        onOpenLogsDir = {
                            try {
                                java.awt.Desktop.getDesktop().open(File(AppPathsConfig.logsPath))
                                logAppender("[设置] 已打开日志目录：${AppPathsConfig.logsPath}", 2)
                            } catch (e: Exception) {
                                uiFail("[设置] 打开日志目录失败：${e.message}")
                            }
                        },
                        onCheckUpdate = {
                            logAppender("[设置] 检查更新：当前已是最新版本 v2.0.0（自动更新未接入）", 2)
                        }
                    )
                }
            }
        }
    }
}

/**
 * 从数据库重新加载设备列表并推入 [flow]。
 */
private suspend fun reloadDevices(
    flow: MutableStateFlow<List<com.easyadb.core.database.DeviceRecord>>,
    logger: AppLogger
) {
    val r = DbManager.getAllDevices()
    if (r.success) {
        flow.value = r.data ?: emptyList()
        logger.info { "Loaded ${flow.value.size} devices from DB" }
    } else {
        logger.error { "Failed to load devices: ${r.error}" }
    }
}

/**
 * 从 classpath 加载菜单配置（config/menus_ui.xml）。
 * 若 classpath 加载失败，回退到文件系统路径。
 */
private fun loadMenuConfigFromClasspath(logger: AppLogger): List<MenuConfig> {
    // 1. 尝试 classpath 加载
    val classLoader = Thread.currentThread().contextClassLoader
    val stream = classLoader.getResourceAsStream("config/menus_ui.xml")
    if (stream != null) {
        return try {
            // 解析统一走 XmlConfigLoader（SP-6001）：解析逻辑单一事实来源，禁止自建副本
            val menus = XmlConfigLoader.loadMenuConfig(stream)
            logger.info { "menus_ui.xml loaded from classpath: ${menus.size} menus" }
            menus
        } catch (e: Exception) {
            logger.error { "Failed to parse menus_ui.xml from classpath: ${e.message}" }
            emptyList()
        }
    }

    // 2. 回退到文件系统
    val menuFile = File(AppPathsConfig.menusUiFile)
    if (menuFile.exists()) {
        return XmlConfigLoader.loadMenuConfig(menuFile).also {
            logger.info { "menus_ui.xml loaded from file: ${it.size} menus (path: ${menuFile.absolutePath})" }
        }
    }

    logger.warn { "menus_ui.xml not found (classpath nor " + menuFile.absolutePath + ")" }
    return emptyList()
}

/**
 * 从 classpath 加载功能模板配置（config/function_templates.xml）。
 */
private fun loadFunctionTemplatesFromClasspath(logger: AppLogger): List<FunctionTemplate> {
    val classLoader = Thread.currentThread().contextClassLoader
    val stream = classLoader.getResourceAsStream("config/function_templates.xml")
    if (stream != null) {
        return try {
            // 解析统一走 XmlConfigLoader（SP-6001）：解析逻辑单一事实来源，禁止自建副本
            val templates = XmlConfigLoader.loadFunctionTemplates(stream)
            logger.info { "function_templates.xml loaded from classpath: ${templates.size} templates" }
            templates
        } catch (e: Exception) {
            logger.error { "Failed to parse function_templates.xml from classpath: ${e.message}" }
            emptyList()
        }
    }

    val funcFile = File(AppPathsConfig.functionTemplatesFile)
    if (funcFile.exists()) {
        return XmlConfigLoader.loadFunctionTemplates(funcFile).also {
            logger.info { "function_templates.xml loaded from file: ${it.size} templates (path: ${funcFile.absolutePath})" }
        }
    }

    logger.warn { "function_templates.xml not found (classpath nor " + funcFile.absolutePath + ")" }
    return emptyList()
}

/** 快捷键组合描述（由 menus_ui.xml 的 shortcut 属性解析而来，如 "Ctrl+N"、"Alt+H"） */
private data class ShortcutSpec(
    val ctrl: Boolean,
    val alt: Boolean,
    val shift: Boolean,
    val key: Key
)

/** shortcut 字母键名到 Compose Key 的映射（覆盖 A-Z，新增字母快捷键无需改代码） */
private val SHORTCUT_KEY_MAP: Map<String, Key> = mapOf(
    "A" to Key.A, "B" to Key.B, "C" to Key.C, "D" to Key.D, "E" to Key.E,
    "F" to Key.F, "G" to Key.G, "H" to Key.H, "I" to Key.I, "J" to Key.J,
    "K" to Key.K, "L" to Key.L, "M" to Key.M, "N" to Key.N, "O" to Key.O,
    "P" to Key.P, "Q" to Key.Q, "R" to Key.R, "S" to Key.S, "T" to Key.T,
    "U" to Key.U, "V" to Key.V, "W" to Key.W, "X" to Key.X, "Y" to Key.Y,
    "Z" to Key.Z
)

/**
 * 解析 XML 中的 shortcut 描述为 [ShortcutSpec]。
 * 格式约定为「修饰键+字母」的加号分隔（Ctrl+N / Alt+H / Shift+S），最后一个段为字母键；
 * 空串或无法识别的键名返回 null（该快捷键不参与按键匹配）。
 */
private fun parseShortcut(spec: String): ShortcutSpec? {
    if (spec.isBlank()) return null
    val parts = spec.uppercase().split("+").map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) return null
    val key = SHORTCUT_KEY_MAP[parts.last()] ?: return null
    return ShortcutSpec(
        ctrl = "CTRL" in parts,
        alt = "ALT" in parts,
        shift = "SHIFT" in parts,
        key = key
    )
}

/** 判断按键事件是否命中 [spec] 描述的组合键（调用方负责按 KeyUp 过滤避免重复触发） */
private fun matchesShortcut(event: KeyEvent, spec: ShortcutSpec): Boolean =
    event.isCtrlPressed == spec.ctrl &&
        event.isAltPressed == spec.alt &&
        event.isShiftPressed == spec.shift &&
        event.key == spec.key

/**
 * 处理菜单栏操作。
 * P4 阶段仅记录日志，后续阶段实现具体操作（P5/P7）。
 */
private fun handleMenuAction(action: MenuAction, logger: AppLogger, logAppender: (String, Int) -> Unit) {
    logger.info { "Menu action: ${action.name} (action=${action.action})" }
    logAppender("[未实现] 菜单操作: ${action.name}", 3)
}

/**
 * 解析 `adb shell wm size` 输出（Override 优先）：
 * 输出形如 “Physical size: 1920x1080”，改过分辨率时另有 “Override size: …” 行。
 * 返回 (宽, 高)，解析失败返回 null（镜像分辨率徽标随之隐藏）。
 */
private fun parseWmSize(output: String): Pair<Int, Int>? {
    val match = Regex("Override size:\\s*(\\d+)x(\\d+)").find(output)
        ?: Regex("Physical size:\\s*(\\d+)x(\\d+)").find(output)
        ?: return null
    val w = match.groupValues[1].toIntOrNull() ?: return null
    val h = match.groupValues[2].toIntOrNull() ?: return null
    return w to h
}

/** 日志抓取（SP-2003）配置持久化段名（AppConfig.ini [LogCapture]） */
private const val LOGCAPTURE_SECTION = "LogCapture"

/**
 * 日志抓取默认保存目录：用户文档目录（fallback user.home），目录不存在时仍可手输/浏览改选。
 */
private fun defaultCaptureDir(): String {
    val home = System.getProperty("user.home")
    val documents = java.io.File(home, "Documents")
    return (if (documents.isDirectory) documents else java.io.File(home)).absolutePath
}
