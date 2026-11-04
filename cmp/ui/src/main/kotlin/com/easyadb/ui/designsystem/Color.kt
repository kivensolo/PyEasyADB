package com.easyadb.ui.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 应用扩展调色板（Material 主题槽位之外的颜色）。
 * 以不可变实例承载，通过 [LocalEasyAdbColors] 随主题分发，明暗各一套；
 * 运行时切换主题只需在 [EasyAdbTheme] 上层传入新的 darkTheme 状态即可整组生效。
 *
 * 取值对齐 HTML 参照稿（easyadb-ui/index.html）明暗双主题 CSS 变量：
 * - 暗色取 `:root`（深空蓝黑系）、浅色取 `html[data-theme="light"]`；
 * - 各字段注释标注对应 HTML 变量名/选择器，散落在类选择器中的硬编码色
 *   （.dev-card.sel / .wc:hover / .pfield input 等）一并归位；
 * - HTML 未提供浅色稿的色（a-icon 语义色、Find 高亮）按暗色值在白底上的
 *   可读性降饱和推导，注释中标注「推导」。
 *
 * 属性名沿用 PascalCase（历史调用点迁移时仅需改接收者，不做属性重命名）。
 */
@Immutable
data class EasyAdbColors(
    // ── 主色 ──
    val Primary: Color,
    val PrimaryDark: Color,
    val PrimaryLight: Color,

    // ── 表面与背景 ──
    val Surface: Color,
    val Background: Color,

    // ── 状态颜色 ──
    val StatusOnline: Color,
    val StatusOffline: Color,
    val StatusUnauthorized: Color,

    // ── 设备卡（HTML .dev-card 系：渐变卡体/图标容器/IP 主行） ──
    /** 卡体渐变顶色（暗 #131e31 / 浅 #ffffff） */
    val DevCardTop: Color,
    /** 卡体渐变底色（暗 #101a2b / 浅 #f7fafe） */
    val DevCardBottom: Color,
    /** 选中卡渐变顶色（暗 #17253e / 浅 #eff5ff） */
    val DevCardSelTop: Color,
    /** 选中卡渐变底色（暗 #132036 / 浅 #e9f1fe） */
    val DevCardSelBottom: Color,
    /** 卡内图标容器底（HTML .dev-ico：暗 #1a2842 / 浅 #edf2fa） */
    val DevIcoBg: Color,
    /** 图标容器描边（暗 #26375a / 浅 #d9e3f2） */
    val DevIcoBorder: Color,
    /** 图标颜色（暗 #9db4dd / 浅 #5a7699） */
    val DevIcoIcon: Color,
    /** 设备 IP 主行文字（HTML .dev-ip：暗 #7db4fa / 浅 #1d4ed8） */
    val DevIpText: Color,

    // ── 交互状态底色（菜单项 / 列表行，全局统一） ──
    /** 鼠标悬浮底色，弱于选中态，形成 hover < selected 的视觉层次 */
    val Hover: Color,
    /** 选中底色 */
    val Selected: Color,
    /** 文件树行选中底色（走查反馈 Selected 太淡——较 Selected 加深一档，仅双树行使用） */
    val TreeRowSelected: Color,

    // ── 右键菜单浮层（H5 .ctx-item 系列） ──
    /** 菜单项 hover 底（H5 .ctx-item:hover：暗 rgba(59,130,246,.14) / 浅 rgba(37,99,235,.08)） */
    val MenuHoverBg: Color,
    /** 菜单项 hover 字色（H5 .ctx-item:hover：暗 #FFFFFF / 浅 #1D4ED8，图标随字色） */
    val MenuHoverText: Color,

    // ── seg 分组按钮（常用命令工具条 .seg，H5 明暗各有字面覆盖色） ──
    /** 分组容器底（H5 .seg：暗 = --field #0d1524 / 浅 = #eaeff8 覆盖） */
    val SegTrack: Color,
    /** 选中分组项底色（H5 .seg button.active：暗 #22335a / 浅 #ffffff） */
    val SegActiveBg: Color,
    /** 选中分组项文字（H5 .seg button.active：暗 #fff / 浅 #1d4ed8） */
    val SegActiveText: Color,

    // ── 次级按钮（H5 .mini-btn / .btn-ghost 共用实底，明暗各有字面覆盖色） ──
    /** 次级按钮底色（H5 .mini-btn：暗 #16223a / 浅 #eef2f9） */
    val MiniBtnBg: Color,
    /** 次级按钮悬停底色（H5 .mini-btn:hover：暗 #1a2b49 / 浅 #dbe7fb） */
    val MiniBtnBgHover: Color,

    // ── 文字 ──
    val TextPrimary: Color,
    val TextSecondary: Color,
    val TextOnPrimary: Color,
    /** 元数据小字（弱于 TextSecondary、强于 TextHint：文件树权限/时间/大小列等 10sp 等宽信息） */
    val TextMeta: Color,
    /** 提示/占位文字（弱于 TextSecondary，如输入框 placeholder、状态栏计数） */
    val TextHint: Color,
    /** 禁用文字/图标（如禁用按钮标签、占位工具按钮） */
    val TextDisabled: Color,

    // ── 面板底色（桌面低对比度场景） ──
    val SurfaceVariant: Color,
    /** 输入框底色（--field：暗 #0d1524 / 浅 #ffffff） */
    val Field: Color,
    val PanelHeader: Color,

    // ── 顶栏与 Tab 栏（HTML .titlebar / .tabs 专色） ──
    /** 顶栏渐变顶色（暗 #0e1626 / 浅 #ffffff） */
    val TitleBarTop: Color,
    /** 顶栏渐变底色（暗 #0c1320 / 浅 #f1f5fb） */
    val TitleBarBottom: Color,
    /** 内容区 Tab 栏背景（HTML .tabs：暗 #0d1524 / 浅 #f6f8fc） */
    val TabsBar: Color,

    // ── 描边与分割 ──
    /** 输入框/控件描边 */
    val Border: Color,
    /** 分割线、卡片描边 */
    val Divider: Color,

    // ── 功能卡图标语义色（HTML .a-icon.{green|red|blue|orange|gray|sky|rose}）──
    val AccentGreen: Color,
    val AccentRed: Color,
    val AccentBlue: Color,
    val AccentOrange: Color,
    val AccentGrey: Color,
    val AccentSky: Color,
    val AccentRose: Color,
    val AccentViolet: Color,

    // ── 实时预览画面区（始终深色 = 设备屏幕本体，明暗同值；HTML .scr-* 系列）──
    val PreviewBg: Color,
    val PreviewTileBg: Color,
    val PreviewTileBorder: Color,
    val PreviewIcon: Color,
    val PreviewTitle: Color,
    val PreviewBody: Color,

    // ── 实时预览工具栏（HTML .mirror-* 系列；状态点三态复用 TextDisabled/StatusOffline/StatusOnline）──
    /** .mirror-name 标题色（暗 #b9c8de；浅主题 H5 未覆盖，取 tx-2 同语义值） */
    val MirrorName: Color,
    /** .mstat 徽标字色（#9ec3fb，明暗同值——徽标底为半透明蓝，两主题下均可读） */
    val MirrorStatText: Color,

    // ── 反色浮层（Tooltip：亮主题深气泡、暗主题浅气泡） ──
    val TooltipBackground: Color,
    val TooltipText: Color,

    // ── 实时日志 Find 工具条命中高亮 ──
    /** 普通命中底色（浅色主题配深字、暗色主题配浅字，两套取值不同） */
    val FindHighlight: Color,
    /** 当前命中底色（更强一级） */
    val FindCurrent: Color,

    // ── 日志级别色（对齐 HTML 控制台 .lv-* 行级配色） ──
    val LogDebug: Color,
    val LogInfo: Color,
    val LogWarn: Color,
    val LogError: Color,
    val LogStamp: Color,

    // ── 截图预览窗（H5 .ss-view / .ss-reload）──
    /** 预览视图区底色（H5 .ss-view：暗 #0b1019 / 浅 #e8ecf2） */
    val ScreenshotViewBg: Color,
    /** 刷新遮罩底色（H5 .ss-reload：rgba(11,16,25,.74)，明暗同值恒深色） */
    val ScreenshotReloadOverlay: Color,

    // ── 自绘头部弹窗（H5 .modal / .modal-x，undecorated 窗口用） ──
    /** 弹窗卡片渐变顶（H5 .modal：暗 #151f34 / 浅 #ffffff） */
    val ModalBgTop: Color,
    /** 弹窗卡片渐变底（H5 .modal：暗 #111a2c / 浅 #f8fafd） */
    val ModalBgBottom: Color,
    /** 弹窗关闭钮 hover 底（H5 .modal-x:hover：暗 #22304d / 浅 #e6edf7） */
    val ModalXHoverBg: Color,
    /** 弹窗遮罩底（H5 .modal-backdrop：rgba(4,7,13,.62)，明暗同值恒深色） */
    val ModalScrim: Color,

    // ── 卸载弹窗包名 chips（H5 .pick-chips button；暗色为 H5 硬编码值，浅色推导）──
    /** chip 静止底色（暗 #15213a / 浅 #eef2f9） */
    val ChipBg: Color,
    /** chip 静止描边（暗 #26375a / 浅 #d9e3f2） */
    val ChipBorder: Color,
    /** chip 静止字色（暗 #9fb4d4 / 浅 #5a6b82） */
    val ChipText: Color,
    /** chip hover 底色（暗 #1a2b49 / 浅 #dbe7fb） */
    val ChipHoverBg: Color,
    /** chip hover 字色（暗 #dbeafe / 浅 #1d4ed8） */
    val ChipHoverText: Color,

    // ── 全局 Toast 轻提示（H5 .toast；SP-9003。不复用 Tooltip——浅主题 toast 是白卡，
    //    tooltip 是深气泡，语义相反） ──
    /** toast 卡片底色（H5 .toast：暗 rgba(20,30,50,.92) / 浅 rgba(255,255,255,.96)） */
    val ToastBackground: Color,
    /** toast 文字色（暗 #dbe6f5 / 浅 #1b2534） */
    val ToastText: Color,
    /** toast 卡片描边（H5 .toast border：暗 rgba(148,163,184,.16) 系 / 浅 rgba(15,23,42,.12)） */
    val ToastBorder: Color,

    // ── 命令预览行（H5 .cmd-preview .cmd；SP-2003 日志抓取）──
    /** 命令文字色（暗 #bcd7fb / 浅 #1d4ed8） */
    val CmdPreviewText: Color
)

/**
 * 浅色调色板：对齐 HTML 参照稿 `html[data-theme="light"]`。
 * 基准：win-bg #F6F8FC 窗底、panel/card #FFFFFF 面板、tx #1B2534 主文字、
 * 蓝系强调 #2563EB（btn 渐变深端）；状态色取浅色变量 --green/--red/--amber/--cyan。
 */
val LightEasyAdbColors = EasyAdbColors(
    Primary = Color(0xFF2563EB),          // btn 渐变深端 / 浅色强调蓝
    PrimaryDark = Color(0xFF1D4ED8),      // 浅色文字级强调蓝（combo/cmd-line hover）
    PrimaryLight = Color(0xFF3B82F6),     // --blue（a-icon.blue 浅色推导）
    Surface = Color(0xFFFFFFFF),          // --panel / --card-hi
    Background = Color(0xFFF6F8FC),       // --win-bg
    StatusOnline = Color(0xFF16A34A),     // --green（绿 = 已连接）
    StatusOffline = Color(0xFFB45309),    // --amber（黄 = 离线）
    StatusUnauthorized = Color(0xFFDC2626), // --red（红 = 未连接/未授权）
    DevCardTop = Color(0xFFFFFFFF),       // .dev-card 渐变顶（浅）
    DevCardBottom = Color(0xFFF7FAFE),    // .dev-card 渐变底（浅）
    DevCardSelTop = Color(0xFFEFF5FF),    // .dev-card.sel 渐变顶
    DevCardSelBottom = Color(0xFFE9F1FE), // .dev-card.sel 渐变底
    DevIcoBg = Color(0xFFEDF2FA),         // .dev-ico（浅）
    DevIcoBorder = Color(0xFFD9E3F2),     // .dev-ico 描边（浅）
    DevIcoIcon = Color(0xFF5A7699),       // .dev-ico 图标色（浅）
    DevIpText = Color(0xFF1D4ED8),        // .dev-ip（浅）
    Hover = Color(0xFFE6EDF7),            // .wc:hover
    Selected = Color(0xFFE9F1FE),         // .dev-card.sel 渐变底（#eff5ff→#e9f1fe）
    TreeRowSelected = Color(0xFFC9DDF9),  // .dx-row.sel（浅：10%→22% 蓝加深，走查反馈太淡）
    MenuHoverBg = Color(0x142563EB),      // .ctx-item:hover（浅 rgba(37,99,235,.08)）
    MenuHoverText = Color(0xFF1D4ED8),    // .ctx-item:hover 字色（浅）
    SegTrack = Color(0xFFEAEFF8),         // .seg 容器底（浅色覆盖）
    SegActiveBg = Color(0xFFFFFFFF),      // .seg button.active 白底
    SegActiveText = Color(0xFF1D4ED8),    // .seg button.active 蓝字
    MiniBtnBg = Color(0xFFEEF2F9),        // .mini-btn 底（浅色覆盖）
    MiniBtnBgHover = Color(0xFFDBE7FB),   // .mini-btn:hover 底（浅色覆盖）
    TextPrimary = Color(0xFF1B2534),      // --tx
    TextSecondary = Color(0xFF5A6B82),    // --tx-2
    TextOnPrimary = Color(0xFFFFFFFF),
    TextMeta = Color(0xFF64748B),         // slate-500（元数据小字，浅色推导）
    TextHint = Color(0xFFA3B1C4),         // input::placeholder
    TextDisabled = Color(0xFF93A1B5),     // --tx-3
    SurfaceVariant = Color(0xFFF2F5FA),   // .sidebar
    Field = Color(0xFFFFFFFF),            // .pfield input 底（浅色纯白）
    PanelHeader = Color(0xFFF3F6FB),      // .con-head
    TitleBarTop = Color(0xFFFFFFFF),      // .titlebar 渐变顶（浅）
    TitleBarBottom = Color(0xFFF1F5FB),   // .titlebar 渐变底（浅）
    TabsBar = Color(0xFFF6F8FC),          // .tabs（浅）
    Border = Color(0xFFC9D6EA),           // .pfield input 描边（浅）
    Divider = Color(0xFFEBEDF1),          // --line 合成（rgba(15,23,42,.08) 于白底）
    AccentGreen = Color(0xFF16A34A),      // --green（a-icon 浅色推导）
    AccentRed = Color(0xFFDC2626),        // --red
    AccentBlue = Color(0xFF2563EB),       // blue-600（a-icon.blue 浅色推导）
    AccentOrange = Color(0xFFEA580C),     // orange-600（a-icon.orange 浅色推导）
    AccentGrey = Color(0xFF64748B),       // slate-500（a-icon.gray 浅色推导）
    AccentSky = Color(0xFF0369A1),        // --cyan
    AccentRose = Color(0xFFE11D48),       // rose-600（a-icon.rose 浅色推导）
    AccentViolet = Color(0xFF7C3AED),     // violet-600（目录符号链接标识色，浅色推导）
    PreviewBg = Color(0xFF05080D),        // .scr-outer 底（设备屏幕本体，恒深）
    PreviewTileBg = Color(0xFF101A2E),    // .scr-empty .big 容器底
    PreviewTileBorder = Color(0xFF22314A),// .scr-empty .big 边
    PreviewIcon = Color(0xFF42536E),      // .scr-empty .big 图标
    PreviewTitle = Color(0xFF8FA0B8),     // .scr-empty .t1 标题
    PreviewBody = Color(0xFF5F7089),      // .scr-empty .t2 正文
    MirrorName = Color(0xFF5A6B82),       // .mirror-name（浅主题 H5 未覆盖，取 tx-2 同语义值）
    MirrorStatText = Color(0xFF9EC3FB),   // .mstat 字色（明暗同值）

    TooltipBackground = Color(0xFFEEF3F9), // 浅色气泡（微蓝灰，比 Surface 深一档保辨识）
    TooltipText = Color(0xFF1B2534),
    FindHighlight = Color(0xFFFFE082),    // Amber 200，浅黄底配深字（HTML 无对应，保留原值）
    FindCurrent = Color(0xFFFFB300),      // Amber 600，当前命中（同上）
    LogDebug = Color(0xFF93A1B5),         // .lv-dim
    LogInfo = Color(0xFF334155),          // .lv-info
    LogWarn = Color(0xFFB45309),          // .lv-warn
    LogError = Color(0xFFDC2626),         // .lv-err
    LogStamp = Color(0xFF1D4ED8),         // 浅色强调蓝（命令回显标记）
    ScreenshotViewBg = Color(0xFFE8ECF2), // .ss-view（浅色覆盖）
    ScreenshotReloadOverlay = Color(0xBD0B1019), // .ss-reload（rgba(11,16,25,.74) 明暗同值）
    ModalBgTop = Color(0xFFFFFFFF),       // .modal 渐变顶（html[data-theme=light]）
    ModalBgBottom = Color(0xFFF8FAFD),    // .modal 渐变底
    ModalXHoverBg = Color(0xFFE6EDF7),    // .modal-x:hover（浅色覆盖）
    ModalScrim = Color(0x9E04070D),       // .modal-backdrop（rgba(4,7,13,.62) 明暗同值）

    // ── 卸载弹窗包名 chips（H5 .pick-chips button；浅色推导）──
    ChipBg = Color(0xFFEEF2F9),           // chip 静止底（浅色推导，同 .mini-btn 底）
    ChipBorder = Color(0xFFD9E3F2),       // chip 静止描边（浅色推导）
    ChipText = Color(0xFF5A6B82),         // chip 静止字（浅色推导，tx-2 同语义）
    ChipHoverBg = Color(0xFFDBE7FB),      // chip hover 底（浅色推导，蓝晕）
    ChipHoverText = Color(0xFF1D4ED8),    // chip hover 字（浅色推导，强调蓝）

    // ── 全局 Toast 轻提示（H5 html[data-theme=light] .toast 覆盖）──
    ToastBackground = Color(0xF5FFFFFF),  // .toast 浅色覆盖 rgba(255,255,255,.96)
    ToastText = Color(0xFF1B2534),        // .toast 文字（浅色覆盖）
    ToastBorder = Color(0x1F0F172A),      // .toast 描边 rgba(15,23,42,.12)

    // ── 命令预览行（H5 html[data-theme=light] .cmd-preview .cmd）──
    CmdPreviewText = Color(0xFF1D4ED8)     // 浅色命令蓝
)

/**
 * 深色调色板：对齐 HTML 参照稿 `:root`（深空蓝黑系）。
 * 基准：win-bg #0C1320 窗底、panel #101A2B 面板、tx #E6ECF6 主文字、
 * --blue #3B82F6 主色；交互底取 .wc:hover / .dev-card.sel 等硬编码层级色。
 */
val DarkEasyAdbColors = EasyAdbColors(
    Primary = Color(0xFF3B82F6),          // --blue
    PrimaryDark = Color(0xFF2563EB),      // --blue-deep
    PrimaryLight = Color(0xFF60A5FA),     // a-icon.blue（.cur-dev svg 同源）
    Surface = Color(0xFF101A2B),          // --panel（card 渐变基线 #111a2b）
    Background = Color(0xFF0C1320),       // --win-bg
    StatusOnline = Color(0xFF4ADE80),     // --green（绿 = 已连接）
    StatusOffline = Color(0xFFFBBF24),    // --amber（黄 = 离线）
    StatusUnauthorized = Color(0xFFF87171), // --red（红 = 未连接/未授权）
    DevCardTop = Color(0xFF131E31),       // .dev-card 渐变顶
    DevCardBottom = Color(0xFF101A2B),    // .dev-card 渐变底
    DevCardSelTop = Color(0xFF17253E),    // .dev-card.sel 渐变顶
    DevCardSelBottom = Color(0xFF132036), // .dev-card.sel 渐变底
    DevIcoBg = Color(0xFF1A2842),         // .dev-ico
    DevIcoBorder = Color(0xFF26375A),     // .dev-ico 描边
    DevIcoIcon = Color(0xFF9DB4DD),       // .dev-ico 图标色
    DevIpText = Color(0xFF7DB4FA),        // .dev-ip
    Hover = Color(0xFF1A2740),            // .wc:hover / .frow:hover 同级
    Selected = Color(0xFF1B2A47),         // .dev-card.sel 渐变底（#17253e→#132036）
    TreeRowSelected = Color(0xFF2A4066),  // .dx-row.sel（暗：14%→30% 蓝加深，走查反馈太淡）
    MenuHoverBg = Color(0x243B82F6),      // .ctx-item:hover（暗 rgba(59,130,246,.14)）
    MenuHoverText = Color(0xFFFFFFFF),    // .ctx-item:hover 字色（暗 #FFFFFF）
    SegTrack = Color(0xFF0D1524),         // .seg 容器底（--field）
    SegActiveBg = Color(0xFF22335A),      // .seg button.active
    SegActiveText = Color(0xFFFFFFFF),    // .seg button.active 白字
    MiniBtnBg = Color(0xFF16223A),        // .mini-btn / .btn-ghost 底
    MiniBtnBgHover = Color(0xFF1A2B49),   // .mini-btn:hover 底
    TextPrimary = Color(0xFFE6ECF6),      // --tx
    TextSecondary = Color(0xFF8FA0B8),    // --tx-2
    TextOnPrimary = Color(0xFFFFFFFF),    // .btn-primary 白字
    TextMeta = Color(0xFF94A6C0),         // 元数据小字（slate-400 推导，暗色）
    TextHint = Color(0xFF4C5C74),         // input::placeholder
    TextDisabled = Color(0xFF5F7089),     // --tx-3
    SurfaceVariant = Color(0xFF0D1422),   // .sidebar
    Field = Color(0xFF0D1524),            // .pfield input 底
    PanelHeader = Color(0xFF0D1524),      // .con-head / --field
    TitleBarTop = Color(0xFF0E1626),      // .titlebar 渐变顶
    TitleBarBottom = Color(0xFF0C1320),   // .titlebar 渐变底
    TabsBar = Color(0xFF0D1524),          // .tabs
    Border = Color(0xFF263450),           // .pfield input 描边
    Divider = Color(0xFF1B2738),          // --line 合成（rgba(148,163,184,.08) 于 panel）
    AccentGreen = Color(0xFF4ADE80),      // .a-icon.green
    AccentRed = Color(0xFFF87171),        // .a-icon.red
    AccentBlue = Color(0xFF60A5FA),       // .a-icon.blue
    AccentOrange = Color(0xFFFB923C),     // .a-icon.orange
    AccentGrey = Color(0xFF9FB0C8),       // .a-icon.gray
    AccentSky = Color(0xFF38BDF8),        // .a-icon.sky（--cyan）
    AccentRose = Color(0xFFFB7185),       // .a-icon.rose
    AccentViolet = Color(0xFFA78BFA),     // .a-icon.violet（目录符号链接标识色）
    PreviewBg = Color(0xFF05080D),
    PreviewTileBg = Color(0xFF101A2E),
    PreviewTileBorder = Color(0xFF22314A),
    PreviewIcon = Color(0xFF42536E),
    PreviewTitle = Color(0xFF8FA0B8),
    PreviewBody = Color(0xFF5F7089),
    MirrorName = Color(0xFFB9C8DE),        // .mirror-name
    MirrorStatText = Color(0xFF9EC3FB),    // .mstat 字色（明暗同值）

    TooltipBackground = Color(0xFF141E32), // .toast 底（rgba(20,30,50,.92)）
    TooltipText = Color(0xFFDBE6F5),      // .toast 文字
    FindHighlight = Color(0xFF1D3358),    // 蓝调暗底推导（seg active 系）
    FindCurrent = Color(0xFF2A4A7F),      // 更强一级命中
    LogDebug = Color(0xFF5C6C84),         // .lv-dim
    LogInfo = Color(0xFFC2CEDE),          // .lv-info
    LogWarn = Color(0xFFFBBF24),          // .lv-warn
    LogError = Color(0xFFF87171),         // .lv-err
    LogStamp = Color(0xFF7DB4FA),         // 蓝系强调字（.q-pct/.f-act 同源）
    ScreenshotViewBg = Color(0xFF0B1019), // .ss-view
    ScreenshotReloadOverlay = Color(0xBD0B1019), // .ss-reload（rgba(11,16,25,.74) 明暗同值）
    ModalBgTop = Color(0xFF151F34),       // .modal 渐变顶
    ModalBgBottom = Color(0xFF111A2C),    // .modal 渐变底
    ModalXHoverBg = Color(0xFF22304D),    // .modal-x:hover
    ModalScrim = Color(0x9E04070D),       // .modal-backdrop（rgba(4,7,13,.62) 明暗同值）

    // ── 卸载弹窗包名 chips（H5 .pick-chips button 硬编码值）──
    ChipBg = Color(0xFF15213A),           // chip 静止底
    ChipBorder = Color(0xFF26375A),       // chip 静止描边
    ChipText = Color(0xFF9FB4D4),         // chip 静止字
    ChipHoverBg = Color(0xFF1A2B49),      // chip hover 底
    ChipHoverText = Color(0xFFDBEAFE),    // chip hover 字

    // ── 全局 Toast 轻提示（H5 .toast 默认值）──
    ToastBackground = Color(0xEB141E32),  // .toast 底 rgba(20,30,50,.92)
    ToastText = Color(0xFFDBE6F5),        // .toast 文字
    ToastBorder = Color(0x2994A3B8),      // .toast 描边 rgba(148,163,184,.16)

    // ── 命令预览行（H5 .cmd-preview .cmd 默认值）──
    CmdPreviewText = Color(0xFFBCD7FB)     // 命令蓝（暗）
)

/** 当前组合中的扩展调色板，由 [EasyAdbTheme] 按明暗提供 */
val LocalEasyAdbColors = staticCompositionLocalOf { LightEasyAdbColors }

/** 便捷访问器：Composable 内直接 easyAdbColors.Hover / easyAdbColors.TextPrimary */
val easyAdbColors: EasyAdbColors
    @Composable get() = LocalEasyAdbColors.current

/**
 * 日志级别 → 主题化颜色（对齐 HTML 控制台 .lv-* 行级配色：dim/info/warn/err，
 * Stamp 对应命令回显的蓝系强调字）。
 *
 * level 约定沿用 Python 版：0/1=DEBUG、2=INFO、3=WARN、4=ERROR、5=STAMP。
 */
@Composable
fun logColor(level: Int): Color {
    val c = easyAdbColors
    return when (level) {
        0, 1 -> c.LogDebug
        2 -> c.LogInfo
        3 -> c.LogWarn
        4 -> c.LogError
        5 -> c.LogStamp
        else -> c.LogInfo
    }
}
