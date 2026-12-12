package com.easyadb.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.window.WindowDraggableArea
import com.easyadb.ui.designsystem.AppIcons
import com.easyadb.ui.designsystem.DarkEasyAdbColors
import com.easyadb.ui.designsystem.EasyAdbTileIcons
import com.easyadb.ui.designsystem.LocalEasyAdbColors
import com.easyadb.ui.designsystem.easyAdbColors
import com.easyadb.ui.designsystem.easyAdbMonospace
import com.easyadb.ui.designsystem.easyAdbTokens
import com.easyadb.core.util.ToolchainProbe
import com.easyadb.platform.NativeFilePicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Cursor

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/11/17
 * description：设置弹窗（SP-6002，非模态独立窗口 · WorkBuddy 风格）。
 *              对齐 H5 参照稿设置面板 .sp：800×548 双栏——左侧搜索框 + 分组
 *              文字分割 + 设置项列表（选中蓝底蓝字），右侧仅渲染当前选中一项的
 *              名称/说明/控件（toggle 开关 / seg 分段 / select 下拉 / number
 *              数字输入 / action 按钮 / info 信息）；底部「恢复默认」走面板内
 *              二次确认浮层（防误点）。窗口标题栏拖拽由 ModelessDialogWindow
 *              的原生标题栏承担。
 *              设置值经 [onSettingsChange] 提交宿主统一落盘与接线（副作用：
 *              轮询重启/主题切换等），弹窗本身不直接触碰 AppConfigManager——
 *              UI 单向数据流，宿主侧 AppSettings StateFlow 回流驱动显示。
 *              SP-6003 追加「运行环境」分组：platform-tools / build-tools /
 *              scrcpy 三项目录可选可清，右侧实时展示探测结果（命中路径 + 来源），
 *              探测在 IO 线程跑 ToolchainProbe 纯文件系统扫描。
 *              2026-12-12 追加：原顶栏「帮助 → 查看日志」入口迁入「关于」分组
 *              「日志文件」项（_logs ACTION，打开日志目录）。
 */
@Composable
fun SettingsDialog(
    settings: com.easyadb.core.config.AppSettings,
    onSettingsChange: (com.easyadb.core.config.AppSettings) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    appVersion: String,
    dataDir: String,
    onOpenDataDir: () -> Unit,
    onOpenLogsDir: () -> Unit,
    onCheckUpdate: () -> Unit
) {
    val c = easyAdbColors
    // 面板底渐变（H5 .sp：暗 #151f34→#111a2c / 浅 #ffffff→#f7f9fd）——ModalBgTop 明暗两套
    // 取值即此规格（Color.kt 注释），直接读 current 实例即可区分明暗（见 isDarkPalette）

    var selectedId by remember { mutableStateOf(SETTING_ITEMS.first().id) }
    var searchText by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var confirmResetOpen by remember { mutableStateOf(false) }

    // 运行环境检测：结果由后台探测填充（文件系统扫描，不进 UI 线程）；
    // probeRevision 仅用于「重新检测」时强制重跑，null 表示首次探测尚未完成
    var envReport by remember { mutableStateOf<ToolchainProbe.Report?>(null) }
    var probeRevision by remember { mutableStateOf(0) }
    val dirSignature = Triple(settings.platformToolsDir, settings.buildToolsDir, settings.scrcpyDir)
    LaunchedEffect(dirSignature, probeRevision) {
        envReport = null
        envReport = withContext(Dispatchers.IO) {
            ToolchainProbe.probe(
                settings.platformToolsDir,
                settings.buildToolsDir,
                settings.scrcpyDir
            )
        }
    }

    // 搜索命中项（名称/描述包含关键字，大小写不敏感）；命中高亮由列表渲染时做
    val keyword = searchText.trim()
    val filteredGroups = remember(keyword) {
        if (keyword.isEmpty()) SETTING_GROUPS
        else SETTING_GROUPS.mapNotNull { group ->
            val hit = group.items.filter {
                it.name.contains(keyword, ignoreCase = true) ||
                    it.desc.contains(keyword, ignoreCase = true)
            }
            if (hit.isEmpty()) null else group.copy(items = hit)
        }
    }
    // 搜索时自动选中首个结果（对齐 H5 行为）
    LaunchedEffect(keyword) {
        if (keyword.isNotEmpty()) {
            val first = filteredGroups.firstOrNull()?.items?.firstOrNull()
            if (first != null) selectedId = first.id
        }
    }
    // 当前选中项（含失联兜底：恢复默认后选中项仍在全量列表，无需处理）
    val currentItem = remember(selectedId) { SETTING_ITEMS.firstOrNull { it.id == selectedId } }
    val currentGroup = currentItem?.let { item -> SETTING_GROUPS.firstOrNull { g -> g.items.any { it.id == item.id } } }

    ModelessDialogWindow(
        onCloseRequest = onClose,
        title = "设置",
        icon = null,
        size = DpSize(800.dp, 548.dp),
        // 无边框：系统标题栏（Java 图标 + 关闭钮）与面板内部头部重复（走查反馈），
        // 窗口拖拽由内部头部 WindowDraggableArea 承担
        undecorated = true
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(c.ModalBgTop, c.ModalBgBottom)))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {

                // ── 头部（H5 .sp-head：标题 + 关闭钮；无边框窗口的拖拽区，关闭钮在拖拽区外）──
                WindowDraggableArea {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .padding(start = 18.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "设置",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.2.sp,
                        color = c.TextPrimary
                    )
                    Spacer(Modifier.weight(1f))
                    // 关闭钮（H5 .sp-x 30×30，hover 圆角块）
                    val closeInteraction = remember { MutableInteractionSource() }
                    val closeHovered by closeInteraction.collectIsHoveredAsState()
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .hoverable(closeInteraction)
                            .background(if (closeHovered) c.ModalXHoverBg else Color.Transparent)
                            .clickable(interactionSource = closeInteraction, indication = null, onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "关闭（Esc）",
                            tint = if (closeHovered) c.TextPrimary else c.TextDisabled,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                }
                Divider(color = c.Divider, thickness = 1.dp)

                // ── 主体双栏（H5 .sp-body grid 250px 1fr）──
                Row(modifier = Modifier.weight(1f)) {

                    // 左栏：搜索 + 分组列表（右边框由主体 Row 后的 Divider 分隔线承担）
                    Column(
                        modifier = Modifier
                            .width(250.dp)
                            .fillMaxHeight()
                    ) {
                        // 搜索框（H5 .sp-search：Field 底 + focus 蓝描边外圈）
                        Box(modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 13.dp, bottom = 10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(c.Field)
                                    .border(
                                        1.dp,
                                        if (searchFocused) c.Primary else c.Border,
                                        RoundedCornerShape(9.dp)
                                    )
                                    .onFocusChanged { searchFocused = it.isFocused }
                                    .padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = AppIcons.Search,
                                    contentDescription = null,
                                    tint = c.TextHint,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (searchText.isEmpty()) {
                                        Text(
                                            text = "搜索设置项…",
                                            fontSize = 12.5.sp,
                                            color = c.TextHint
                                        )
                                    }
                                    BasicTextField(
                                        value = searchText,
                                        onValueChange = { searchText = it },
                                        singleLine = true,
                                        textStyle = TextStyle(fontSize = 12.5.sp, color = c.TextPrimary),
                                        cursorBrush = SolidColor(c.Primary),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (searchText.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(c.Border)
                                            .clickable { searchText = "" },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("×", fontSize = 11.sp, color = c.TextPrimary, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        // 分组列表
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(start = 8.dp, end = 8.dp, bottom = 16.dp)
                        ) {
                            if (filteredGroups.isEmpty()) {
                                Text(
                                    text = "未找到设置项\n试试「轮询」「日志」「主题」等关键词",
                                    fontSize = 12.5.sp,
                                    color = c.TextDisabled,
                                    lineHeight = 20.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 26.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            } else {
                                filteredGroups.forEachIndexed { gi, group ->
                                    Text(
                                        text = group.name,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 1.1.sp,
                                        color = c.TextDisabled,
                                        modifier = Modifier.padding(
                                            start = 10.dp,
                                            top = if (gi == 0) 6.dp else 14.dp,
                                            bottom = 7.dp
                                        )
                                    )
                                    group.items.forEach { item ->
                                        SettingRow(
                                            item = item,
                                            selected = item.id == selectedId,
                                            keyword = keyword,
                                            onClick = { selectedId = item.id }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Divider(color = c.Divider, modifier = Modifier.fillMaxHeight().width(1.dp))

                    // 右栏：当前选中项详情
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 30.dp, end = 30.dp, top = 26.dp, bottom = 30.dp)
                    ) {
                        if (currentItem != null) {
                            Text(
                                text = currentGroup?.name ?: "",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.2.sp,
                                color = c.TextDisabled
                            )
                            Text(
                                text = currentItem.name,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = c.TextPrimary,
                                modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
                            )
                            Text(
                                text = currentItem.desc,
                                fontSize = 13.sp,
                                color = c.TextSecondary,
                                lineHeight = 21.sp,
                                modifier = Modifier.padding(bottom = 22.dp)
                            )
                            // 控件区（H5 .sp-ctrl 卡：Border 1px + 圆角 13 + 淡底）
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .border(1.dp, c.Divider, RoundedCornerShape(13.dp))
                                    .background(if (isDarkPalette()) Color(0x0A94A3B8) else Color(0x060F172A))
                                    .padding(20.dp)
                            ) {
                                when (currentItem.type) {
                                    SettingType.TOGGLE -> ToggleControl(currentItem, settings) { v ->
                                        onSettingsChange(applyValue(currentItem, v, settings))
                                    }
                                    SettingType.SEG -> SegControl(currentItem, settings) { v ->
                                        onSettingsChange(applyValue(currentItem, v, settings))
                                    }
                                    SettingType.SELECT -> SelectControl(currentItem, settings) { v ->
                                        onSettingsChange(applyValue(currentItem, v, settings))
                                    }
                                    SettingType.NUMBER -> NumberControl(currentItem, settings) { v ->
                                        onSettingsChange(applyValue(currentItem, v, settings))
                                    }
                                    SettingType.INFO -> InfoControl(appVersion, dataDir)
                                    SettingType.ACTION -> ActionControl(
                                        item = currentItem,
                                        onOpenDataDir = onOpenDataDir,
                                        onOpenLogsDir = onOpenLogsDir,
                                        onCheckUpdate = onCheckUpdate,
                                        onRecheck = { probeRevision++ }
                                    )
                                    SettingType.ENV -> EnvControl(
                                        item = currentItem,
                                        settings = settings,
                                        report = envReport,
                                        onBrowse = {
                                            val initial = currentValue(currentItem, settings)
                                                .ifBlank { null }
                                            // 选目录走系统原生样式；选中即写入并触发重探测
                                            NativeFilePicker.pickFolder("选择${currentItem.name}", initial)
                                                ?.let { picked ->
                                                    onSettingsChange(
                                                        applyValue(currentItem, picked, settings)
                                                    )
                                                }
                                        },
                                        onClear = {
                                            onSettingsChange(applyValue(currentItem, "", settings))
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // ── 底部（H5 .sp-foot：恢复默认 + 提示）──
                Divider(color = c.Divider, thickness = 1.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .padding(start = 18.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val resetInteraction = remember { MutableInteractionSource() }
                    val resetHovered by resetInteraction.collectIsHoveredAsState()
                    Text(
                        text = "恢复默认",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (resetHovered) c.AccentRed else c.TextSecondary,
                        modifier = Modifier
                            .hoverable(resetInteraction)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (resetHovered) Color(0x14F87171) else Color.Transparent)
                            .clickable(
                                interactionSource = resetInteraction,
                                indication = null
                            ) { confirmResetOpen = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "设置即时生效",
                        fontSize = 11.5.sp,
                        fontFamily = easyAdbMonospace,
                        color = c.TextDisabled
                    )
                }
            }

            // ── 恢复默认二次确认浮层（H5 .confirm：覆盖面板内，不跳窗）──
            if (confirmResetOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x8C060A12))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { confirmResetOpen = false },
                    contentAlignment = Alignment.Center
                ) {
                    // 点击事件只留给遮罩与按钮，卡片自身拦截不向外传递
                    Column(
                        modifier = Modifier
                            .width(340.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.verticalGradient(listOf(c.ModalBgTop, c.ModalBgBottom)))
                            .border(1.dp, c.Divider, RoundedCornerShape(14.dp))
                            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x24FBBF24)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = AppIcons.Info,
                                    contentDescription = null,
                                    tint = c.StatusOffline,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "恢复默认设置？",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = c.TextPrimary
                                )
                                Text(
                                    text = "全部设置项将回到初始值，主题回到跟随系统。",
                                    fontSize = 12.5.sp,
                                    color = c.TextSecondary,
                                    lineHeight = 19.sp,
                                    modifier = Modifier.padding(top = 5.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 18.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            // 取消（H5 .confirm-cancel）
                            val cancelInteraction = remember { MutableInteractionSource() }
                            val cancelHovered by cancelInteraction.collectIsHoveredAsState()
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(c.MiniBtnBg)
                                    .border(1.dp, c.Border, RoundedCornerShape(9.dp))
                                    .clickable(
                                        interactionSource = cancelInteraction,
                                        indication = null
                                    ) { confirmResetOpen = false }
                                    .padding(horizontal = 15.dp, vertical = 7.5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "取消",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (cancelHovered) c.Primary else c.TextSecondary
                                )
                            }
                            Spacer(Modifier.width(9.dp))
                            // 确认（H5 .confirm-ok 红渐变）
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(
                                        Brush.verticalGradient(listOf(Color(0xFFF87171), Color(0xFFDC2626)))
                                    )
                                    .clickable {
                                        confirmResetOpen = false
                                        onReset()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 7.5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "恢复默认",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 明暗判断辅助：扩展调色板按引用区分（暗 #151F34 系 / 明 #FFFFFF 系，无中间态） */
@Composable
private fun isDarkPalette(): Boolean = LocalEasyAdbColors.current == DarkEasyAdbColors

// ───────────────────────── 设置项模型 ─────────────────────────

/** 控件类型（ENV = 运行环境路径选择 + 实时检测结果） */
enum class SettingType { TOGGLE, SEG, SELECT, NUMBER, INFO, ACTION, ENV }

/** 选项（value / 显示名） */
data class SettingOption(val value: String, val label: String)

/**
 * 设置项定义：id 与 H5/AppSettings 键一致，[unsupported] 为 true 时整项
 * 灰显（CMP 端暂无底层：托盘/自动连接/浮窗置顶）。
 */
data class SettingItem(
    val id: String,
    val name: String,
    val desc: String,
    val type: SettingType,
    val options: List<SettingOption> = emptyList(),
    val numberMin: Int = 0,
    val numberMax: Int = Int.MAX_VALUE,
    val numberStep: Int = 1,
    val unsupported: Boolean = false,
    val unsupportedTip: String = ""
)

data class SettingGroup(val name: String, val items: List<SettingItem>)

/** 16 项设置（与 H5 参照稿 SP_GROUPS 一一对应） */
private val SETTING_GROUPS = listOf(
    SettingGroup(
        "通用",
        listOf(
            SettingItem(
                "minToTray", "关闭时最小化到托盘",
                "点击关闭按钮时最小化到托盘，托盘菜单可恢复窗口或退出程序。",
                SettingType.TOGGLE
            ),
            SettingItem(
                "autoConn", "启动时自动连接上次设备",
                "打开软件后自动连接上一次使用的设备。",
                SettingType.TOGGLE,
                unsupported = true, unsupportedTip = "待接入：启动自动连接未实现"
            )
        )
    ),
    SettingGroup(
        "外观",
        listOf(
            SettingItem(
                "theme", "界面主题", "切换跟随系统 / 浅色 / 深色显示效果。",
                SettingType.SEG,
                listOf(
                    SettingOption("system", "跟随系统"),
                    SettingOption("light", "浅色"),
                    SettingOption("dark", "深色")
                )
            ),
            SettingItem(
                "conFont", "控制台字号", "日志文字大小（像素）。",
                SettingType.SELECT,
                listOf(
                    SettingOption("12", "12 px"),
                    SettingOption("13", "13 px"),
                    SettingOption("14", "14 px")
                )
            )
        )
    ),
    SettingGroup(
        "设备与控制台",
        listOf(
            SettingItem(
                "pollMs", "设备轮询间隔", "设备列表自动刷新连接状态的间隔。",
                SettingType.SELECT,
                listOf(
                    SettingOption("1000", "1 秒"),
                    SettingOption("2000", "2 秒"),
                    SettingOption("3000", "3 秒"),
                    SettingOption("5000", "5 秒")
                )
            ),
            SettingItem(
                "interval", "逐条发送间隔",
                "按键模拟中拼接键值的发送间隔（毫秒）。",
                SettingType.NUMBER, numberMin = 50, numberMax = 2000, numberStep = 50
            ),
            SettingItem(
                "logCap", "控制台日志上限", "超出上限后自动丢弃最早的日志。",
                SettingType.SELECT,
                listOf(
                    SettingOption("200", "200 行"),
                    SettingOption("400", "400 行"),
                    SettingOption("1000", "1000 行")
                )
            ),
            SettingItem(
                "lcLevel", "实时日志默认级别",
                "打开实时日志时的初始过滤级别（含该级别及以上）。",
                SettingType.SELECT,
                listOf(
                    SettingOption("V", "Verbose"),
                    SettingOption("D", "Debug"),
                    SettingOption("I", "Info"),
                    SettingOption("W", "Warn"),
                    SettingOption("E", "Error")
                )
            ),
            SettingItem(
                "lcAuto", "实时日志自动滚动", "新日志到达时自动滚动到底部。",
                SettingType.TOGGLE
            )
        )
    ),
    SettingGroup(
        "镜像预览",
        listOf(
            SettingItem(
                "mirrorSize", "画面最大尺寸",
                "scrcpy 视频流最长的边（像素），越小越流畅。",
                SettingType.SELECT,
                listOf(
                    SettingOption("1920", "1920（原始）"),
                    SettingOption("1280", "1280"),
                    SettingOption("1024", "1024"),
                    SettingOption("800", "800")
                ),
                unsupported = true, unsupportedTip = "待接入：镜像参数注入下轮实现"
            ),
            SettingItem(
                "mirrorBitrate", "视频码率",
                "越高画质越好，占用的转发带宽越大。",
                SettingType.SELECT,
                listOf(
                    SettingOption("4", "4 Mbps"),
                    SettingOption("8", "8 Mbps"),
                    SettingOption("12", "12 Mbps"),
                    SettingOption("20", "20 Mbps")
                ),
                unsupported = true, unsupportedTip = "待接入：镜像参数注入下轮实现"
            ),
            SettingItem(
                "mirrorFps", "最大帧率", "限制 scrcpy 采集帧率，省电减载。",
                SettingType.SELECT,
                listOf(
                    SettingOption("30", "30 fps"),
                    SettingOption("60", "60 fps"),
                    SettingOption("120", "120 fps")
                ),
                unsupported = true, unsupportedTip = "待接入：镜像参数注入下轮实现"
            ),
            SettingItem(
                "mirrorTop", "浮窗保持置顶",
                "独立窗口模式下，scrcpy 预览窗始终在其他窗口之上。",
                SettingType.TOGGLE,
                unsupported = true, unsupportedTip = "待接入：浮窗置顶未实现"
            )
        )
    ),
    SettingGroup(
        "运行环境",
        listOf(
            SettingItem(
                "platformToolsDir", "platform-tools 目录",
                "adb 所在目录，设备连接、命令执行、文件传输均依赖。留空自动检测："
                    + "优先使用数据目录下的 platform-tools，其次系统 PATH。",
                SettingType.ENV
            ),
            SettingItem(
                "buildToolsDir", "Android build-tools 目录",
                "aapt 与 apksigner 所在目录，APK 信息解析依赖。可直接选 build-tools 根目录"
                    + "（自动取版本号最高的一个）或某个具体版本目录；留空则从系统 PATH 查找。",
                SettingType.ENV
            ),
            SettingItem(
                "scrcpyDir", "scrcpy 目录",
                "实时预览依赖的 scrcpy.exe 所在目录（可选中 scrcpy-win64 或其上一级）。"
                    + "留空自动检测：数据目录 tool/scrcpy-win64、运行目录相对路径。",
                SettingType.ENV
            ),
            SettingItem(
                "_recheck", "重新检测",
                "重新扫描上述三项依赖，检测仅读取文件系统，不启动任何外部进程。",
                SettingType.ACTION, options = listOf(SettingOption("recheck", "立即重新检测"))
            )
        )
    ),
    SettingGroup(
        "关于",
        listOf(
            SettingItem(
                "_version", "EasyADB 版本", "当前运行版本信息。", SettingType.INFO
            ),
            SettingItem(
                "_dataDir", "应用数据目录",
                "platform-tools · scrcpy · 数据库 · 临时文件。",
                SettingType.ACTION, options = listOf(SettingOption("open", "打开目录"))
            ),
            SettingItem(
                "_logs", "日志文件",
                "按天滚动的运行日志（log_日期.log）所在目录，排查问题时可快速打开查看。",
                SettingType.ACTION, options = listOf(SettingOption("open", "打开日志目录"))
            ),
            SettingItem(
                "_update", "检查更新", "检查是否有新版本可用。",
                SettingType.ACTION, options = listOf(SettingOption("update", "检查更新"))
            )
        )
    )
)

private val SETTING_ITEMS: List<SettingItem> = SETTING_GROUPS.flatMap { it.items }

/** 把控件新值套到当前 settings 上（id → 字段映射；关于类项不参与） */
private fun applyValue(
    item: SettingItem,
    raw: String,
    settings: com.easyadb.core.config.AppSettings
): com.easyadb.core.config.AppSettings {
    if (item.unsupported) return settings
    return when (item.id) {
        "minToTray" -> settings.copy(minToTray = raw == "true")
        "autoConn" -> settings.copy(autoConn = raw == "true")
        "theme" -> settings.copy(theme = raw)
        "conFont" -> settings.copy(conFont = raw.toIntOrNull() ?: settings.conFont)
        "pollMs" -> settings.copy(pollMs = raw.toIntOrNull() ?: settings.pollMs)
        "interval" -> settings.copy(interval = (raw.toIntOrNull() ?: settings.interval).coerceIn(50, 2000))
        "logCap" -> settings.copy(logCap = raw.toIntOrNull() ?: settings.logCap)
        "lcLevel" -> settings.copy(lcLevel = raw)
        "lcAuto" -> settings.copy(lcAuto = raw == "true")
        "mirrorSize" -> settings.copy(mirrorSize = raw.toIntOrNull() ?: settings.mirrorSize)
        "mirrorBitrate" -> settings.copy(mirrorBitrate = raw.toIntOrNull() ?: settings.mirrorBitrate)
        "mirrorFps" -> settings.copy(mirrorFps = raw.toIntOrNull() ?: settings.mirrorFps)
        "mirrorTop" -> settings.copy(mirrorTop = raw == "true")
        "platformToolsDir" -> settings.copy(platformToolsDir = raw)
        "buildToolsDir" -> settings.copy(buildToolsDir = raw)
        "scrcpyDir" -> settings.copy(scrcpyDir = raw)
        else -> settings
    }
}

/** 读当前值 → 控件值字符串（toggle 用 "true"/"false"，其余原样） */
private fun currentValue(item: SettingItem, settings: com.easyadb.core.config.AppSettings): String = when (item.id) {
    "minToTray" -> settings.minToTray.toString()
    "autoConn" -> settings.autoConn.toString()
    "theme" -> settings.theme
    "conFont" -> settings.conFont.toString()
    "pollMs" -> settings.pollMs.toString()
    "interval" -> settings.interval.toString()
    "logCap" -> settings.logCap.toString()
    "lcLevel" -> settings.lcLevel
    "lcAuto" -> settings.lcAuto.toString()
    "mirrorSize" -> settings.mirrorSize.toString()
    "mirrorBitrate" -> settings.mirrorBitrate.toString()
    "mirrorFps" -> settings.mirrorFps.toString()
    "mirrorTop" -> settings.mirrorTop.toString()
    "platformToolsDir" -> settings.platformToolsDir
    "buildToolsDir" -> settings.buildToolsDir
    "scrcpyDir" -> settings.scrcpyDir
    else -> ""
}

// ───────────────────────── 左栏行（H5 .sp-item） ─────────────────────────

@Composable
private fun SettingRow(
    item: SettingItem,
    selected: Boolean,
    keyword: String,
    onClick: () -> Unit
) {
    val c = easyAdbColors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val rowBg = when {
        selected -> if (isDarkPalette()) Color(0x243B82F6) else Color(0x1A2563EB)
        hovered -> if (isDarkPalette()) Color(0x1494A3B8) else Color(0x0D94A3B8)
        else -> Color.Transparent
    }
    val rowText = when {
        item.unsupported -> c.TextDisabled
        selected -> c.Primary
        hovered -> c.TextPrimary
        else -> c.TextSecondary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .height(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(rowBg)
            .then(
                if (selected) Modifier.border(1.dp, Color(0x383B82F6), RoundedCornerShape(9.dp))
                else Modifier
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = true,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = item.icon(),
            contentDescription = null,
            tint = rowText,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(10.dp))
        if (keyword.isEmpty()) {
            Text(
                text = item.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = rowText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        } else {
            Text(
                text = highlightName(item.name, keyword),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = rowText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        if (selected) {
            Icon(
                imageVector = AppIcons.ArrowRight,
                contentDescription = null,
                tint = c.Primary,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

/** 关键字高亮：命中片段染青色（H5 mark 语义）。未命中/空关键字返回原文本。 */
@Composable
private fun highlightName(name: String, keyword: String): androidx.compose.ui.text.AnnotatedString {
    val c = easyAdbColors
    return androidx.compose.ui.text.buildAnnotatedString {
        append(name)
        if (keyword.isNotEmpty()) {
            val idx = name.indexOf(keyword, ignoreCase = true)
            if (idx >= 0) {
                addStyle(
                    androidx.compose.ui.text.SpanStyle(color = c.AccentSky, fontWeight = FontWeight.ExtraBold),
                    idx,
                    idx + keyword.length
                )
            }
        }
    }
}

/** 设置项图标（id → 线稿 ImageVector；与 H5 SP_ICO 语义对应） */
private fun SettingItem.icon(): ImageVector = when (id) {
    "minToTray" -> EasyAdbTileIcons.WinMinimize
    "autoConn" -> EasyAdbTileIcons.Power
    "theme" -> EasyAdbTileIcons.Sun
    "conFont" -> EasyAdbTileIcons.TextInput
    "pollMs" -> AppIcons.Refresh
    "interval" -> EasyAdbTileIcons.SendBroadcast
    "logCap" -> EasyAdbTileIcons.FileDoc
    "lcLevel" -> EasyAdbTileIcons.LogCapture
    "lcAuto" -> EasyAdbTileIcons.FilePlus
    "mirrorSize" -> EasyAdbTileIcons.Monitor
    "mirrorBitrate" -> EasyAdbTileIcons.Screenshot
    "mirrorFps" -> EasyAdbTileIcons.ScreenRecord
    "mirrorTop" -> EasyAdbTileIcons.LaunchApp
    "platformToolsDir", "_recheck" -> EasyAdbTileIcons.Terminal
    "buildToolsDir" -> EasyAdbTileIcons.ExtractApk
    "scrcpyDir" -> EasyAdbTileIcons.Monitor
    "_version" -> AppIcons.Info
    "_dataDir" -> EasyAdbTileIcons.Folder
    "_logs" -> EasyAdbTileIcons.LogCapture
    "_update" -> AppIcons.Refresh
    else -> AppIcons.Settings
}

// ───────────────────────── 右栏控件（H5 .sp-ctrl 内） ─────────────────────────

/** 控件行头 label（H5 .sp-ctrl-lbl 12.5sp/700 次级色） */
@Composable
private fun ControlLabel(text: String) {
    Text(text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = easyAdbColors.TextSecondary)
}

/** toggle 开关（H5 .switch 42×24：checked 蓝底白滑块） */
@Composable
private fun SwitchToggle(checked: Boolean, enabled: Boolean = true, onCheckedChange: (Boolean) -> Unit) {
    val c = easyAdbColors
    val track = when {
        !enabled -> c.Divider
        checked -> c.PrimaryDark
        else -> if (isDarkPalette()) Color(0xFF263450) else Color(0xFFC9D6EA)
    }
    Box(
        modifier = Modifier
            .size(width = 42.dp, height = 24.dp)
            .clip(RoundedCornerShape(50))
            .background(track)
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)))
            .clickable(enabled = enabled, interactionSource = null, indication = null) {
                onCheckedChange(!checked)
            }
    ) {
        Box(
            modifier = Modifier
                .padding(2.dp)
                .size(18.dp)
                .offset(x = if (checked) 18.dp else 0.dp)
                .clip(CircleShape)
                .background(if (checked) Color.White else c.TextSecondary)
        )
    }
}

/** toggle 行：label（已开启/已关闭）+ 开关 */
@Composable
private fun ToggleControl(
    item: SettingItem,
    settings: com.easyadb.core.config.AppSettings,
    onChange: (String) -> Unit
) {
    val checked = currentValue(item, settings) == "true"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ControlLabel(if (checked) "已开启" else "已关闭")
        SwitchToggle(
            checked = checked,
            enabled = !item.unsupported,
            onCheckedChange = { onChange(it.toString()) }
        )
    }
    if (item.unsupported) {
        UnsupportedTip(item.unsupportedTip)
    }
}

/** seg 分段（H5 .seg：容器 Field 底 + Border 描边；选中 SegActiveBg/Text） */
@Composable
private fun SegControl(
    item: SettingItem,
    settings: com.easyadb.core.config.AppSettings,
    onChange: (String) -> Unit
) {
    val c = easyAdbColors
    val current = currentValue(item, settings)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(c.SegTrack)
            .border(easyAdbTokens.strokeWidth, c.Border, RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item.options.forEach { opt ->
            val active = opt.value == current
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) c.SegActiveBg else Color.Transparent)
                    .clickable(enabled = !item.unsupported, interactionSource = null, indication = null) {
                        onChange(opt.value)
                    }
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = opt.label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) c.SegActiveText else c.TextSecondary
                )
            }
        }
    }
}

/** select 下拉（Material DropdownMenu，对齐 AppParamPanel 下拉范式） */
@Composable
private fun SelectControl(
    item: SettingItem,
    settings: com.easyadb.core.config.AppSettings,
    onChange: (String) -> Unit
) {
    val c = easyAdbColors
    var expanded by remember { mutableStateOf(false) }
    val current = currentValue(item, settings)
    val currentLabel = item.options.firstOrNull { it.value == current }?.label ?: current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ControlLabel("当前值")
            Box {
                Box(
                    modifier = Modifier
                        .width(168.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(c.Field)
                        .border(1.dp, c.Border, RoundedCornerShape(9.dp))
                        .clickable(
                            enabled = !item.unsupported,
                            interactionSource = null,
                            indication = null
                        ) { expanded = true }
                        .padding(horizontal = 11.dp, vertical = 8.5.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = currentLabel,
                            fontSize = 12.5.sp,
                            fontFamily = easyAdbMonospace,
                            color = if (item.unsupported) c.TextDisabled else c.TextPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        Icon(
                            imageVector = AppIcons.ArrowDown,
                            contentDescription = null,
                            tint = c.TextHint,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                androidx.compose.material.DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    item.options.forEach { opt ->
                        androidx.compose.material.DropdownMenuItem(
                            onClick = {
                                expanded = false
                                onChange(opt.value)
                            }
                        ) {
                            Text(
                                text = opt.label,
                                fontSize = 12.5.sp,
                                fontFamily = easyAdbMonospace,
                                color = if (opt.value == current) c.Primary else c.TextPrimary
                            )
                        }
                    }
                }
            }
        }
        if (item.unsupported) UnsupportedTip(item.unsupportedTip)
    }
}

/** number 数字输入（H5 .sp-num：120 宽等宽输入框；失焦/回车提交，超界回落当前值） */
@Composable
private fun NumberControl(
    item: SettingItem,
    settings: com.easyadb.core.config.AppSettings,
    onChange: (String) -> Unit
) {
    val c = easyAdbColors
    val current = currentValue(item, settings)
    var text by remember(current) { mutableStateOf(current) }
    var focused by remember { mutableStateOf(false) }
    val submit: () -> Unit = {
        val v = text.toIntOrNull()
        if (v != null && v in item.numberMin..item.numberMax) {
            onChange(v.toString())
        } else {
            text = current // 非法输入回落当前值
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ControlLabel("数值（${item.numberMin} – ${item.numberMax}）")
        BasicTextField(
            value = text,
            onValueChange = { v -> if (v.length <= 6 && v.all { it.isDigit() }) text = v },
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 12.5.sp,
                fontFamily = easyAdbMonospace,
                color = c.TextPrimary
            ),
            cursorBrush = SolidColor(c.Primary),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { submit() }),
            modifier = Modifier
                .width(120.dp)
                .onFocusChanged {
                    focused = it.isFocused
                    if (!it.isFocused) submit()
                }
                .clip(RoundedCornerShape(9.dp))
                .background(c.Field)
                .border(1.dp, if (focused) c.Primary else c.Border, RoundedCornerShape(9.dp))
                .padding(horizontal = 11.dp, vertical = 8.5.dp)
        )
    }
}

/** info 信息项（版本 + 数据目录） */
@Composable
private fun InfoControl(appVersion: String, dataDir: String) {
    val c = easyAdbColors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "Easy",
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            color = c.TextPrimary
        )
        Text(
            text = "ADB",
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            color = c.AccentSky
        )
        Text(
            text = " $appVersion",
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            color = c.TextPrimary
        )
    }
    Text(
        text = dataDir,
        fontSize = 12.sp,
        fontFamily = easyAdbMonospace,
        color = c.TextDisabled,
        modifier = Modifier.padding(top = 6.dp)
    )
}

/** action 按钮项（打开目录/检查更新/重新检测） */
@Composable
private fun ActionControl(
    item: SettingItem,
    onOpenDataDir: () -> Unit,
    onOpenLogsDir: () -> Unit,
    onCheckUpdate: () -> Unit,
    onRecheck: () -> Unit
) {
    val label = item.options.firstOrNull()?.label ?: ""
    PlainButton(
        label = label,
        onClick = when (item.id) {
            "_dataDir" -> onOpenDataDir
            "_logs" -> onOpenLogsDir
            "_recheck" -> onRecheck
            else -> onCheckUpdate
        }
    )
}

/** 次级描边按钮（H5 .btn-plain 轻量版；action 与 env 浏览共用） */
@Composable
private fun PlainButton(label: String, onClick: () -> Unit) {
    val c = easyAdbColors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .hoverable(interaction)
            .clip(RoundedCornerShape(9.dp))
            .background(if (hovered) c.MiniBtnBgHover else c.MiniBtnBg)
            .border(1.dp, if (hovered) c.Primary else c.Border, RoundedCornerShape(9.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (hovered) c.Primary else c.TextSecondary
        )
    }
}

/**
 * env 路径选择项（运行环境三类依赖共用）：
 * 当前配置路径 + 「选择目录 / 清除」按钮 + 该工具的实时检测结果行。
 * 检测结果为 null（探测中）时显示「检测中…」；命中时按来源标注
 * 「已配置 / 默认位置 / 系统 PATH」，未命中红字提示。
 */
@Composable
private fun EnvControl(
    item: SettingItem,
    settings: com.easyadb.core.config.AppSettings,
    report: ToolchainProbe.Report?,
    onBrowse: () -> Unit,
    onClear: () -> Unit
) {
    val c = easyAdbColors
    val configured = currentValue(item, settings)
    Column {
        ControlLabel("工具目录")
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(c.Field)
                    .border(1.dp, c.Border, RoundedCornerShape(9.dp))
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = configured.ifBlank { "自动检测" },
                    fontSize = 12.sp,
                    fontFamily = easyAdbMonospace,
                    color = if (configured.isBlank()) c.TextHint else c.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            PlainButton(if (configured.isBlank()) "选择目录" else "更改") { onBrowse() }
            if (configured.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                PlainButton("清除") { onClear() }
            }
        }
        Spacer(Modifier.height(14.dp))
        ControlLabel("检测结果")
        Spacer(Modifier.height(8.dp))
        EnvStatusLines(item = item, report = report)
    }
}

/** 检测结果行：本项对应工具的实际命中路径与来源；aapt/apksigner 分两行展示 */
@Composable
private fun EnvStatusLines(
    item: SettingItem,
    report: ToolchainProbe.Report?
) {
    val c = easyAdbColors
    // build-tools 一项承载 aapt + apksigner 两个可执行，分别成行
    val statuses: List<ToolchainProbe.ToolStatus?> = when {
        report == null -> emptyList()
        item.id == "buildToolsDir" -> listOf(report.aapt, report.apksigner)
        item.id == "platformToolsDir" -> listOf(report.adb)
        else -> listOf(report.scrcpy)
    }
    if (statuses.isEmpty()) {
        Text(
            text = "检测中…",
            fontSize = 12.sp,
            fontFamily = easyAdbMonospace,
            color = c.TextDisabled
        )
        return
    }
    statuses.forEachIndexed { index, status ->
        if (index > 0) Spacer(Modifier.height(8.dp))
        if (status == null) return@forEachIndexed
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (status.found) c.StatusOnline else c.AccentRed)
            )
            Spacer(Modifier.width(9.dp))
            Text(
                text = status.label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (status.found) c.TextPrimary else c.AccentRed,
                fontFamily = easyAdbMonospace
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (status.found) sourceLabel(status.source) else "未找到",
                fontSize = 11.5.sp,
                color = if (status.found) c.TextDisabled else c.AccentRed
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = status.path ?: "请指定目录或安装后重新检测",
                fontSize = 11.5.sp,
                fontFamily = easyAdbMonospace,
                color = if (status.found) c.TextSecondary else c.TextHint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** 探测来源中文标注 */
private fun sourceLabel(source: ToolchainProbe.Source): String = when (source) {
    ToolchainProbe.Source.CONFIGURED -> "已配置"
    ToolchainProbe.Source.DEFAULT_DIR -> "默认位置"
    ToolchainProbe.Source.PATH -> "系统 PATH"
    ToolchainProbe.Source.NONE -> "未找到"
}

/** 无底层项灰显提示（H5 无此元素——CMP 端新增的降级说明行） */
@Composable
private fun UnsupportedTip(tip: String) {
    val c = easyAdbColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = AppIcons.Info,
            contentDescription = null,
            tint = c.StatusOffline,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text = tip, fontSize = 12.sp, color = c.TextDisabled)
    }
}
