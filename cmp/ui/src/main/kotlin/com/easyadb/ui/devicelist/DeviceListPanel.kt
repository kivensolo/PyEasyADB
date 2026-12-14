@file:OptIn(androidx.compose.material.ExperimentalMaterialApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.easyadb.ui.devicelist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.material.Icon
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.filled.KeyboardDoubleArrowRight
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Popup
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.easyadb.core.database.DeviceRecord
import com.easyadb.core.device.DeviceInfo
import com.easyadb.core.device.DeviceState
import com.easyadb.core.device.DeviceType
import com.easyadb.ui.designsystem.AppIcons
import com.easyadb.ui.designsystem.EasyAdbTileIcons
import com.easyadb.ui.designsystem.EmptyState
import com.easyadb.ui.designsystem.easyAdbColors
import com.easyadb.ui.designsystem.easyAdbMonospace
import com.easyadb.ui.designsystem.deviceIcon
import com.easyadb.ui.designsystem.easyAdbTokens
import com.easyadb.ui.designsystem.hoverBackground
import kotlin.math.roundToInt

/**
 * 一次完整的「设备列表」面板交互回调集合。
 */
@Immutable
data class DeviceListCallbacks(
    val onDeviceClick: (DeviceRecord) -> Unit = {},
    val onDeviceDoubleClick: (DeviceRecord) -> Unit = {},
    val onDeviceAliasEdit: (DeviceRecord) -> Unit = {},
    val onDeviceDisconnect: (DeviceRecord) -> Unit = {},
    val onDeviceRemove: (DeviceRecord) -> Unit = {},
    /** 头部 [+] 添加按钮（对齐设计图设备列表头的「添加」） */
    val onAddDevice: () -> Unit = {},
    /** 命令单击（占位记录日志等轻量行为） */
    val onCommandClick: (com.easyadb.core.config.CmdItem) -> Unit = {},
    /** 命令双击执行（ActionCmdParams 组装 + adbExecutor，快捷 chips 与更多命令弹窗共用） */
    val onCommandDoubleClick: (com.easyadb.core.config.CmdItem) -> Unit = {}
)

/**
 * 侧栏设备面板（P12 布局大改——设计图卡片化）。
 *
 * 结构：
 * ```
 * Column {
 *   Header("设备列表" + [+]添加 + [«]折叠)
 *   LazyColumn {
 *     DeviceCard ...   // 设备卡片：图标 + 别名 + IP·Android版本 + 状态点
 *   }
 * }
 * ```
 *
 * 列表由 DevicesWatcher 轮询自动更新，无手动刷新入口；
 * 侧栏折叠由宿主持有状态（SP-9008：折叠后收成 36dp 窄工具栏 rail，
 * 由本面板渲染「»»展开 + ＋添加」两个图标，宿主状态经 [collapsed]/[onExpand] 传入）。
 */
@Composable
fun DeviceListPanel(
    dbDevices: List<DeviceRecord>,
    onlineDevices: List<DeviceInfo>,
    selectedDeviceIp: String?,
    callbacks: DeviceListCallbacks,
    onCollapse: () -> Unit,
    /** 侧栏是否处于折叠态（true 时仅渲染 36dp 窄工具栏 rail，SP-9008） */
    collapsed: Boolean = false,
    /** rail 上「»»」展开按钮回调（宿主把 sidebarCollapsed 置 false） */
    onExpand: () -> Unit = {},
    deviceVersions: Map<String, String> = emptyMap(),
    /** 设备类型缓存（ip:port/ip → DeviceType，DevicePropFetcher 异步查询；SP-1003 类型图标） */
    deviceTypes: Map<String, DeviceType> = emptyMap(),
    /** 正在 adb connect 的设备 IP 集合（宿主持有，连接中黄点闪烁，H5 .dev-state.busy） */
    connectingIps: Set<String> = emptySet(),
    /** 分组界值天数 N（SP-1002：距上次使用 < N 天归「最近使用」；由宿主从 AppSettings 注入） */
    groupDays: Int = 10,
    modifier: Modifier = Modifier
) {
    // 折叠态与展开态交叉淡入淡出（宽度过渡由 SplitPane 承担）；两态都保留在组合中，
    // 分组折叠态（rememberSaveable）不因侧栏折叠丢失
    Crossfade(targetState = collapsed, animationSpec = tween(180), label = "sidebarCollapse") { isCollapsed ->
        if (isCollapsed) {
            CollapsedDeviceRail(
                onExpand = onExpand,
                onAdd = callbacks.onAddDevice,
                modifier = modifier
            )
        } else {
            DeviceListContent(
                dbDevices = dbDevices,
                onlineDevices = onlineDevices,
                selectedDeviceIp = selectedDeviceIp,
                callbacks = callbacks,
                onCollapse = onCollapse,
                deviceVersions = deviceVersions,
                deviceTypes = deviceTypes,
                connectingIps = connectingIps,
                groupDays = groupDays,
                modifier = modifier
            )
        }
    }
}

/** 展开态完整设备列表（原 DeviceListPanel 主体，抽出以便折叠态走 Crossfade）。 */
@Composable
private fun DeviceListContent(
    dbDevices: List<DeviceRecord>,
    onlineDevices: List<DeviceInfo>,
    selectedDeviceIp: String?,
    callbacks: DeviceListCallbacks,
    onCollapse: () -> Unit,
    deviceVersions: Map<String, String>,
    deviceTypes: Map<String, DeviceType>,
    connectingIps: Set<String>,
    groupDays: Int,
    modifier: Modifier = Modifier
) {
    // 六 Tab 切换会销毁本面板——折叠态用 rememberSaveable 保会话内（重启默认全展开）
    var recentCollapsed by rememberSaveable { mutableStateOf(false) }
    var otherCollapsed by rememberSaveable { mutableStateOf(false) }
    val groups = remember(dbDevices, onlineDevices, groupDays) {
        buildDeviceGroups(dbDevices, onlineDevices, groupDays)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(easyAdbColors.SurfaceVariant) // 侧栏底色（HTML .sidebar：暗 #0d1422 / 浅 #f2f5fa）
    ) {
        // ── 头部：品牌蓝竖条 + 标题 + 弹性 + [+]添加 + [«]折叠 ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(easyAdbColors.SurfaceVariant)
                .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(12.dp)
                    .clip(easyAdbTokens.shapeSm)
                    .background(easyAdbColors.Primary)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = "设备列表",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = easyAdbColors.TextPrimary
            )
            Spacer(Modifier.weight(1f))
            // 「+ 添加」文字胶囊（对齐 HTML 侧栏 pill-btn：浅底描边 + 加号图标）
            AddDevicePillButton(onClick = callbacks.onAddDevice)
            Spacer(Modifier.width(2.dp))
            HeaderIconButton(desc = "折叠侧栏", onClick = onCollapse) {
                Icon(
                    imageVector = Icons.Filled.KeyboardDoubleArrowLeft,
                    contentDescription = null,
                    tint = easyAdbColors.TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // ── 设备卡片列表 + 滚动条 ──
        val listState = rememberLazyListState()
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize()
            ) {
                if (groups.isEmpty()) {
                    item {
                        EmptyState(
                            icon = AppIcons.Android,
                            title = "暂无设备",
                            subtitle = "点击「添加」按钮添加第一台设备",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    groups.forEach { group ->
                        // 分组键：recent=最近使用 / other=其余设备（决定折叠态读写）
                        val isRecent = group.kind == DeviceGroupKind.RECENT
                        var collapsed = if (isRecent) recentCollapsed else otherCollapsed
                        item(key = "group-head.${group.kind}") {
                            DeviceGroupHeader(
                                title = group.title,
                                count = group.cards.size,
                                collapsed = collapsed,
                                onToggle = {
                                    if (isRecent) recentCollapsed = !recentCollapsed
                                    else otherCollapsed = !otherCollapsed
                                }
                            )
                        }
                        if (!collapsed) {
                            items(group.cards, key = { "${group.kind}.${it.id}" }) { card ->
                                DeviceCard(
                                    card = card,
                                    // 内存缓存未命中（离线/刚重启）时回退 DB 持久值；
                                    // 须含 "API" 字样——滤掉 Python 遗留库的占位值（如 '10086'）
                                    androidVersion = deviceVersions[card.fullAddress]
                                        ?: card.record.deviceInfo.takeIf { it.isNotBlank() && "API" in it },
                                    // 类型解析与版本同口径：内存缓存（ip:port/ip）优先，DB 持久值兜底；
                                    // 空 = 未知 → 显示器回退图标
                                    deviceType = deviceTypes[card.fullAddress]
                                        ?: deviceTypes[card.record.ip]
                                        ?: DeviceType.fromName(card.record.deviceType),
                                    isConnecting = card.record.ip in connectingIps,
                                    isSelected = selectedDeviceIp == card.record.ip,
                                    onClick = { callbacks.onDeviceClick(card.record) },
                                    onDoubleClick = { callbacks.onDeviceDoubleClick(card.record) },
                                    onAliasEdit = { callbacks.onDeviceAliasEdit(card.record) },
                                    onDisconnect = { callbacks.onDeviceDisconnect(card.record) },
                                    onRemove = { callbacks.onDeviceRemove(card.record) }
                                )
                            }
                        }
                    }
                }
            }
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(listState),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(5.dp)
            )
        }
    }
}

/**
 * 「+ 添加」文字胶囊按钮（对齐 HTML 侧栏 pill-btn）：浅底描边 + 加号图标 +
 * 文字，hover 加深底色；「新建设备连接」对话框由宿主 callbacks.onAddDevice 唤起。
 */
@Composable
private fun AddDevicePillButton(onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = easyAdbTokens.shapeMd,
        color = if (isHovered) easyAdbColors.Selected else easyAdbColors.Hover,
        border = BorderStroke(easyAdbTokens.strokeWidth, easyAdbColors.Divider),
        elevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = easyAdbColors.TextPrimary,
                modifier = Modifier.size(12.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "添加",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = easyAdbColors.TextPrimary
            )
        }
    }
}

/** 分组头：[▾] 箭头 + 标题 + 数量徽章，整行点击折叠/展开（对齐 H5 .dev-group-head）。 */
@Composable
private fun DeviceGroupHeader(title: String, count: Int, collapsed: Boolean, onToggle: () -> Unit) {
    val arrowRotation by animateFloatAsState(if (collapsed) -90f else 0f, label = "groupArrow")
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(easyAdbTokens.shapeMd)
            .background(if (isHovered) easyAdbColors.Hover else Color.Transparent)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = easyAdbColors.TextSecondary,
            modifier = Modifier.size(14.dp).rotate(arrowRotation)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = easyAdbColors.TextSecondary
        )
        Spacer(Modifier.width(6.dp))
        // 数量徽章（对齐 H5 .dev-group-count：半透明叠加底 + 圆角）
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(easyAdbColors.TextSecondary.copy(alpha = 0.14f))
                .padding(horizontal = 7.dp, vertical = 1.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(text = count.toString(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = easyAdbColors.TextSecondary)
        }
    }
}

/**
 * 侧栏折叠态的窄工具栏（rail，SP-9008）：36dp 竖列，顶部「»»」展开 +
 * 「＋」添加设备；视觉语言对齐 H5 .side-rail（继承 .con-tools 轨道样式：
 * 28×28 圆角按钮 + 悬浮变色）。右侧 1dp 分隔线承担折叠态侧栏边框。
 */
@Composable
private fun CollapsedDeviceRail(
    onExpand: () -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.fillMaxHeight()) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .weight(1f)
                .background(easyAdbColors.SurfaceVariant)
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            RailIconButton(desc = "展开侧栏", onClick = onExpand) {
                Icon(
                    imageVector = Icons.Filled.KeyboardDoubleArrowRight,
                    contentDescription = null,
                    tint = easyAdbColors.TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
            Spacer(Modifier.height(6.dp))
            RailIconButton(desc = "添加设备", onClick = onAdd) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    tint = easyAdbColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(easyAdbColors.Divider)
        )
    }
}

/** rail 内的 28dp 图标按钮（对齐 H5 .side-rail button：28×28 / 圆角 8 / 悬浮变色）。 */
@Composable
private fun RailIconButton(desc: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(easyAdbTokens.shapeMd)
            .hoverBackground(shape = easyAdbTokens.shapeMd)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** 头部小图标按钮（[««] 折叠）：26dp 圆角 chip + 悬浮淡底。 */
@Composable
private fun HeaderIconButton(desc: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(easyAdbTokens.shapeMd)
            .hoverBackground(shape = easyAdbTokens.shapeMd)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * 单个设备卡片（对齐 HTML .dev-card）：渐变卡体 + IP 主行（.dev-ip，mono 蓝）+
 * 别名/版本副行（.dev-sub）+ 状态行（.dev-state，绿=已连接 黄=离线 红=未连接）+
 * 类型线稿图标（.dev-type，16dp 跟随状态行尾部弱化染色，SP-1003；
 * 未知类型回退显示器）。选中 = 品牌描边 + 渐变底 + 左缘渐变竖条（.sel::before）；
 * 支持双击连接与右键菜单（备注设置/断开连接/删除设备）。
 */
@Composable
private fun DeviceCard(
    card: DeviceCardData,
    androidVersion: String?,
    deviceType: DeviceType?,
    isConnecting: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDoubleClick: () -> Unit,
    onAliasEdit: () -> Unit,
    onDisconnect: () -> Unit,
    onRemove: () -> Unit
) {
    val hoverSource = remember { MutableInteractionSource() }
    val isHovered by hoverSource.collectIsHoveredAsState()
    val density = LocalDensity.current

    // 右键菜单（对齐 Python MainWindow.on_ip_menu_show：
    // 在线 → 断开可用、删除禁用；离线 → 删除可用、断开禁用）。
    // null = 不显示；非空 = 触发点（卡片局部像素坐标），裸 Popup 按 TopStart+offset 定位——
    // 不用 material DropdownMenu：其 offset 是相对锚点的追加偏移且内部有项高钳制，
    // 传点击坐标会定位漂移（与文件树 ContextActionsMenu 同款 Popup 方案）
    var contextMenuPos by remember { mutableStateOf<Offset?>(null) }

    // 双击检测：clickable 零延迟单击 + 300ms 内二次点击触发双击连接
    var lastClickTimeMs by remember(card.id) { mutableStateOf(0L) }

    // 右键菜单（对齐 H5 .ctx-menu：线稿图标 + 文案，随主题染色）
    val contextMenuItems = listOf(
        ContextMenuItem(
            id = "alias_edit",
            name = "备注设置",
            enabled = true,
            iconVector = EasyAdbTileIcons.AliasEdit,
            onClick = onAliasEdit
        ),
        ContextMenuItem(
            id = "disconnect",
            name = "断开连接",
            enabled = card.isOnline,
            iconVector = EasyAdbTileIcons.Disconnect,
            onClick = onDisconnect
        ),
        ContextMenuItem(
            id = "remove_device",
            name = "删除设备",
            enabled = !card.isOnline,
            iconVector = EasyAdbTileIcons.RemoveDevice,
            danger = true,
            onClick = onRemove
        )
    )

    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp)) {
        // 选中竖条渐变色（组合期取出，绘制层使用）
        val selBarGradient = listOf(easyAdbColors.PrimaryLight, easyAdbColors.Primary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.verticalGradient(
                        if (isSelected) listOf(easyAdbColors.DevCardSelTop, easyAdbColors.DevCardSelBottom)
                        else listOf(easyAdbColors.DevCardTop, easyAdbColors.DevCardBottom)
                    )
                )
                .border(
                    easyAdbTokens.strokeWidth,
                    when {
                        isSelected -> easyAdbColors.Primary   // HTML .sel border #2f6bff
                        isHovered -> easyAdbColors.Border     // .dev-card:hover border 提亮
                        else -> easyAdbColors.Divider
                    },
                    RoundedCornerShape(14.dp)
                )
                // 选中左缘渐变竖条（HTML .sel::before：宽 3px、上下内缩 14px）。
                // 用绘制层实现而非子项 Box：LazyColumn item 高度约束无界，
                // 子项 fillMaxHeight 不生效会导致竖条高度为 0 不可见；
                // 渐变色在组合期取出（drawBehind lambda 非组合上下文）
                .drawBehind {
                    if (isSelected) {
                        val barWidth = 3.dp.toPx()
                        val verticalInset = 14.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = selBarGradient,
                                startY = verticalInset,
                                endY = size.height - verticalInset
                            ),
                            topLeft = Offset(0f, verticalInset),
                            size = Size(barWidth, size.height - verticalInset * 2),
                            cornerRadius = CornerRadius(barWidth / 2f)
                        )
                    }
                }
                .clickable(
                    interactionSource = hoverSource,
                    indication = null
                ) {
                    val now = System.currentTimeMillis()
                    onClick()
                    if (now - lastClickTimeMs < 300L) onDoubleClick()
                    lastClickTimeMs = now
                }
                .onPointerEvent(PointerEventType.Press) { event ->
                    if (event.buttons.isSecondaryPressed) {
                        contextMenuPos = event.changes.first().position
                    }
                }
                .padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            // 地址主行 + 别名/版本副行 + 状态行（HTML .dev-info；SP-1003 起无左侧图标容器）
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = card.fullAddress,
                    fontFamily = easyAdbMonospace,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = easyAdbColors.DevIpText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subLine = buildString {
                    if (card.record.alias.isNotBlank()) append(card.record.alias)
                    if (!androidVersion.isNullOrBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(androidVersion)  // 「名称(版本)，API 级别」标签自带语义，不加 Android 前缀
                    }
                }
                if (subLine.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = subLine,
                        fontFamily = easyAdbMonospace,
                        fontSize = 12.sp,
                        color = easyAdbColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(8.dp))
                // 状态点 + 文案（7dp 色点；绿=在线 黄=离线 红=未连接/未授权；
                // 连接中 = 黄点闪烁，对齐 H5 .dev-state.busy blink 1s）
                if (isConnecting) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ConnectingDot()
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "连接中",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = easyAdbColors.StatusOffline
                        )
                        DeviceTypeBadge(deviceType)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(card.stateColor(easyAdbColors))
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = card.stateLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = card.stateColor(easyAdbColors)
                        )
                        DeviceTypeBadge(deviceType)
                    }
                }
            }
        }

        // 右键菜单（对齐 H5 .ctx-menu：Surface 描边+投影浮层、5dp 内衬、
        // 30dp 行高 7dp 圆角、hover 蓝底字色翻转、danger 红系、禁用置灰；
        // 与文件树 ContextActionsMenu 同一浮层语言）
        contextMenuPos?.let { pos ->
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(pos.x.roundToInt(), pos.y.roundToInt()),
                onDismissRequest = { contextMenuPos = null },
                focusable = true
            ) {
                Surface(
                    shape = easyAdbTokens.shapeXl,
                    color = easyAdbColors.Surface,
                    border = BorderStroke(easyAdbTokens.strokeWidth, easyAdbColors.Border),
                    elevation = easyAdbTokens.elevationHigh,
                    // 钳到内容固有宽度：Popup 内容最大约束为整窗宽度，
                    // 行 fillMaxWidth 会把 Surface 撑满全窗（与文件树 ContextActionsMenu 同款钳制）
                    modifier = Modifier.width(IntrinsicSize.Min)
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(min = 176.dp)   // H5 .ctx-menu min-width:176px
                            .padding(5.dp)
                    ) {
                        contextMenuItems.forEach { item ->
                            DeviceContextMenuRow(item) {
                                contextMenuPos = null
                                item.onClick()
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 右键菜单行圆角（H5 .ctx-item border-radius:7px，与文件树 MenuRowShape 同规格） */
private val MenuRowShape = RoundedCornerShape(7.dp)

/**
 * 设备右键菜单单行（H5 .ctx-item）：30dp 行高、hover 蓝底 + 字色/图标翻转、
 * danger 项红系（hover 红底）、禁用项置灰不可点。
 */
@Composable
private fun DeviceContextMenuRow(
    item: ContextMenuItem,
    onClick: () -> Unit
) {
    var hovered by remember { mutableStateOf(false) }
    val active = hovered && item.enabled
    val c = easyAdbColors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .clip(MenuRowShape)
            .background(
                when {
                    active && item.danger -> c.AccentRed.copy(alpha = 0.16f)
                    active -> c.MenuHoverBg
                    else -> Color.Transparent
                }
            )
            .then(
                if (item.enabled) {
                    Modifier.clickable(
                        interactionSource = null,
                        indication = null,
                        onClick = onClick
                    )
                } else Modifier
            )
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item.iconVector != null) {
                Icon(
                    imageVector = item.iconVector,
                    contentDescription = null,
                    tint = when {
                        !item.enabled -> c.TextDisabled.copy(alpha = 0.6f)
                        active -> c.MenuHoverText
                        item.danger -> c.AccentRed
                        else -> c.TextSecondary
                    },
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(9.dp))
            }
            Text(
                text = item.name,
                fontSize = 12.5.sp,
                color = when {
                    !item.enabled -> c.TextDisabled.copy(alpha = 0.7f)
                    active -> c.MenuHoverText
                    item.danger -> c.AccentRed
                    else -> c.TextPrimary
                }
            )
        }
    }
}

/**
 * 连接中状态点（对齐 H5 .dev-state.busy i：黄色圆点 blink 1s 无限闪烁，
 * @keyframes blink{50%{opacity:.25}}；H5 该态无 ping 光环故不复刻）。
 */
/**
 * 设备类型线稿徽标（HTML .dev-type）：16dp 图标跟在状态文字后 9dp，
 * 弱化染色（--tx-3）；null = 未知类型不渲染（DB 空值仅离线旧库出现，避免闪烁）。
 */
@Composable
private fun DeviceTypeBadge(deviceType: DeviceType?) {
    if (deviceType == null) return
    Spacer(Modifier.width(9.dp))
    Icon(
        imageVector = deviceType.deviceIcon(),
        contentDescription = when (deviceType) {
            DeviceType.TV -> "TV 设备"
            DeviceType.PHONE -> "手机设备"
            DeviceType.PAD -> "平板设备"
        },
        tint = easyAdbColors.TextDisabled,
        modifier = Modifier.size(16.dp)
    )
}

@Composable
private fun ConnectingDot() {
    val transition = rememberInfiniteTransition(label = "connectingDot")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "connectingDotAlpha"
    )
    Box(
        modifier = Modifier
            .size(7.dp)
            .clip(CircleShape)
            .alpha(alpha)
            .background(easyAdbColors.StatusOffline)
    )
}

/**
 * 设备卡片数据：数据库记录 + 实时状态合并结果。
 */
internal data class DeviceCardData(
    val record: DeviceRecord,
    val online: Boolean,
    val state: DeviceState?
) {
    val id: String get() = "device.${record.ip}:${record.port}"

    /** 完整 adb 地址（ip 或 ip:port；port=0 表示无端口）——版本缓存查找与卡片主行共用 */
    val fullAddress: String
        get() = if (record.port == "0") record.ip else "${record.ip}:${record.port}"

    /** 设备是否已在线（在线 = state 为 device/offline，可执行 ADB 命令）。 */
    val isOnline: Boolean get() = online && (state == DeviceState.DEVICE || state == DeviceState.OFFLINE)

    val stateLabel: String
        get() = when (state) {
            DeviceState.DEVICE -> "在线"
            DeviceState.OFFLINE -> "离线"
            DeviceState.UNAUTHORIZED -> "未授权"
            else -> "未连接"
        }

    /** 状态色（绿=已连接 黄=离线 红=未连接/未授权；返回映射函数而非 @Composable getter） */
    fun stateColor(colors: com.easyadb.ui.designsystem.EasyAdbColors): Color = when (state) {
        DeviceState.DEVICE -> colors.StatusOnline
        DeviceState.OFFLINE -> colors.StatusOffline
        DeviceState.UNAUTHORIZED -> colors.StatusUnauthorized
        else -> colors.StatusUnauthorized
    }
}

/** 设备列表分组种类（SP-1002）：最近使用 / 其余设备。 */
internal enum class DeviceGroupKind { RECENT, OTHER }

/** 一个分组：种类 + 显式排序后的卡片（空组不产生）。 */
internal data class DeviceGroup(
    val kind: DeviceGroupKind,
    val title: String,
    val cards: List<DeviceCardData>
)

/**
 * 距上次连接成功的天数（SP-1002 分组口径）。
 * [timestamp] ≤ 0（从未连接 / 旧库迁移前记录）返回 [Int.MAX_VALUE]——必须视为
 * 「很久以前」归入「其余设备」，**不能当 0 天**（否则旧设备全挤进最近组首位）。
 */
internal fun lastUsedDays(timestamp: Long, now: Long = System.currentTimeMillis()): Int =
    if (timestamp <= 0L) Int.MAX_VALUE else ((now - timestamp) / 86_400_000L).toInt()

/** adb 地址口径：port=0 时退化为纯 IP（设备状态匹配先用 fullAddress，再兜底 ip）。 */
private fun addressOf(record: DeviceRecord) = if (record.port == "0") record.ip else "${record.ip}:${record.port}"

/**
 * 从 [records]（数据库）与 [onlineDevices]（DeviceWatcher）合并并分组（SP-1002）。
 * 数据库中保存的设备始终展示（含离线），Watcher 推送的 state 驱动状态显示。
 *
 * 分组规则：
 * - 「最近使用」：[lastUsedDays] < [groupDays]，组内按天数升序（最近在前）、同天按次数降序；
 * - 「其余设备」：≥ [groupDays]，组内按次数降序、同次数按天数升序；
 * - 空组不产生。
 * 新连接设备 `lastUsedAt` 刷新为当前时间 → 天数 0，必落「最近使用」组最前。
 */
internal fun buildDeviceGroups(
    records: List<DeviceRecord>,
    onlineDevices: List<DeviceInfo>,
    groupDays: Int,
    now: Long = System.currentTimeMillis()
): List<DeviceGroup> {
    if (records.isEmpty()) return emptyList()
    val stateByName = onlineDevices.associateBy { it.name }
    fun days(r: DeviceRecord) = lastUsedDays(r.lastUsedAt, now)
    fun card(r: DeviceRecord): DeviceCardData {
        val matched = stateByName[addressOf(r)] ?: stateByName[r.ip]
        return DeviceCardData(r, online = matched != null, state = matched?.state)
    }
    val recent = records.filter { days(it) < groupDays }
        .sortedWith(compareBy<DeviceRecord> { days(it) }.thenByDescending { it.connectCount }.thenBy { it.ip })
    val other = records.filter { days(it) >= groupDays }
        .sortedWith(compareByDescending<DeviceRecord> { it.connectCount }.thenBy { days(it) }.thenBy { it.ip })
    return listOfNotNull(
        recent.takeIf { it.isNotEmpty() }?.let { DeviceGroup(DeviceGroupKind.RECENT, "最近使用", it.map(::card)) },
        other.takeIf { it.isNotEmpty() }?.let { DeviceGroup(DeviceGroupKind.OTHER, "其余设备", it.map(::card)) }
    )
}

/**
 * 设备卡右键菜单项。对应 Python QMenu 的一个 QAction。
 *
 * @param iconVector 线稿图标（EasyAdbTileIcons，随主题染色），null 不显示图标。
 * @param danger 危险操作（如删除设备）：红系文案/图标，hover 红底（H5 .ctx-item.danger）。
 */
data class ContextMenuItem(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val iconVector: ImageVector? = null,
    val danger: Boolean = false,
    val onClick: () -> Unit
)
