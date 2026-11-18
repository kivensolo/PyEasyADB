# SP-9004 APK Helper 入口接入

| 属性 | 内容 |
|------|------|
| 编号 | SP-9004（领域 90 其他/通用，序号 04） |
| 状态 | 已实施 |
| 日期 | 2026-11-18 |
| 涉及代码 | `desktop-app/.../Main.kt`（弹窗状态 + 两入口接线）<br>`ui/dialogs/ApkHelperDialog.kt`（新增 `initialApkPath`）<br>`ui/filetransfer/FileTransferPanel.kt`（PC 树右键菜单项）<br>`ui/home/MainWindowScreen.kt`（`onCheckApkInfo` 透传）<br>`ui/functions/TileIconMapper.kt`、`ui/designsystem/TileIcons.kt`（`ApkInfo` 线稿图标）<br>`desktop-app/src/main/resources/config/function_templates.xml`（「查看APK信息」卡） |
| 关联 | `cmp/doc/待重构功能.md` 清单第 1 项（本方案将其状态从「入口已移除」转为已对接）<br>Python 原版：`src/widget/Dialogs.py::APKHelperDialog`、`utils/Utils.py::FileUtils.parse_apk` |

## 1. 背景

CMP 版 `ApkHelperDialog` 与 `core/apk/ApkParser` 早已完整移植，但 2026-10-10 顶栏菜单精简时入口被一并移除（列入 `REMOVED_MENU_ACTIONS`），此后**主程序零引用**，只有弹窗画廊 `DialogsPlayground` 可达——实际是一个「只能在调试画廊里打开的孤儿组件」。

Python 原版入口是顶栏「工具 → APK Hepler」（Alt+H）。但 CMP 顶栏已按 H5 参照稿精简为「品牌区 + 齿轮 + 主题 + 窗口控制」，恢复整条菜单体系代价大且与既定 UI 决策冲突（`MenuBarDropdown` 目前无任何调用点）。

## 2. 功能定位决定接入位置

APK Helper 是**纯本地文件工具**：`ApkParser.parse(filePath)` 只读本机文件，依次调用 `aapt dump badging` / `aapt dump xmltree` / `apksigner verify`，全程不触达设备。

据此排除以下位置：

| 位置 | 排除理由 |
|------|----------|
| 应用管理 Tab 行悬浮操作 | 需先 `adb pull` 把设备里的 APK 拉到本机才能解析，为看信息传几十上百 MB，代价与收益严重不匹配 |
| 设备卡右键菜单 | 语义错误——检查本地 APK 与具体设备无关 |
| 恢复顶栏「工具」菜单 | 需重开整套菜单体系（`MenuBarDropdown` 已无调用点），与 H5 顶栏精简决策冲突，成本最高 |
| 文件传输 Tab 设备侧右键 | 同样是设备侧文件，需先 pull |

## 3. 落地方案：双入口

### 3.1 主入口 —— 快捷操作 Tab「查看APK信息」卡

`function_templates.xml` 在 quick 组末尾追加一张小卡：

```xml
<item>
    <attr name="icon">./res/icons/apk_64x64_09a413.png</attr>
    <attr name="text">查看APK信息</attr>
    <attr name="act">m_show_apk_helper_dialog</attr>
    <attr name="tab">quick</attr>
    <attr name="desc">解析本机 APK 的包名/签名/权限</attr>
    <attr name="accent">violet</attr>
</item>
```

**刻意不设 `isNeedDeviceOnline`**——这是本方案最关键的决策点。宿主 `onFunctionItemClick` 的第一段逻辑对所有卡片无条件调用 `currentOnlineDevice()`，未连接设备时会拦下并冒 Toast。若照常落入该链路，「查看APK信息」卡会被设备守卫误伤。因此宿主侧对该 action 做**提前返回分流**：

```kotlin
onFunctionItemClick = lambda@{ item, state ->
    // APK Helper 提前返回：纯本地解析，不触达设备，须在设备守卫之前分流
    if (item.action == "m_show_apk_helper_dialog") {
        apkHelperInitialPath = null
        showApkHelperDialog = true
        return@lambda
    }
    val onlineDeviceIp = currentOnlineDevice()   // ← 其余卡片照旧
    ...
}
```

卡片图标走 `tileIconForItem` 的 SVG 线稿映射（新增 `EasyAdbTileIcons.ApkInfo`：安卓机器人 + 右下放大镜），与同排其他卡视觉一致。注意 `TemplateGrid` 不读 `FunctionItem.icon` 字段（P12 起图标统一由映射函数提供），XML 里的 icon 仅作记录、指向真实存在的 PNG。

### 3.2 场景入口 —— 文件传输 PC 树右键「查看 APK 信息」

用户在本机文件树里点到一个 `.apk`，右键直接查看信息，是该工具最典型的使用场景，且当前 PC 侧右键只有两项，插入成本极低。

`FileTransferPanel` 新增可选回调 `onCheckApkInfo: ((String) -> Unit)?`（传 null 时不显示该项），PC 树右键菜单按条件插入：

```kotlin
if (!entry.isDir && entry.name.endsWith(".apk", ignoreCase = true) && onCheckApkInfo != null) {
    ContextMenuItem("查看 APK 信息") { close(); onCheckApkInfo.invoke(entry.path) }
}
```

菜单项仅在**文件行 + .apk 后缀 + 回调已注入**三条件同时满足时出现，目录行与其他文件类型不受影响。

### 3.3 弹窗新增初始文件参数

原 `ApkHelperDialog` 只能靠拖入，右键链路进去会是空窗，用户还得再拖一次。新增可选参数：

```kotlin
fun ApkHelperDialog(
    parseResult: ApkParseResult?,
    isParsing: Boolean,
    onDismiss: () -> Unit,
    onParse: (apkPath: String) -> Unit,
    initialApkPath: String? = null   // 非空时开窗即解析一次
) {
    LaunchedEffect(initialApkPath) {
        if (!initialApkPath.isNullOrBlank()) onParse(initialApkPath)
    }
```

`LaunchedEffect` 以路径为键：宿主重组不会重复触发；默认参数为 null，画廊与快捷操作卡路径行为完全不变。

### 3.4 宿主接线

`Main.kt` 持有四个状态（两入口共用一份）：

```kotlin
var showApkHelperDialog by remember { mutableStateOf(false) }
var apkHelperInitialPath by remember { mutableStateOf<String?>(null) }
var apkParseResult by remember { mutableStateOf<ApkParseResult?>(null) }
var isParsingApk by remember { mutableStateOf(false) }
```

解析在 `scope`（`Dispatchers.IO`）内执行，`ApkParser.parse` 内部已 `withContext(Dispatchers.IO)`。关闭弹窗时三个业务状态一并复位，避免下次打开闪现上次结果。

快捷操作卡入口显式置 `apkHelperInitialPath = null`（否则从右键链路关窗后再点卡片，会沿用上次残留路径）。

## 4. 遗留风险：aapt / apksigner 环境依赖

> **2026-11-18 更新**：本节风险已由 **SP-6003 基础依赖环境检测与工具路径配置** 闭环——设置弹窗新增「运行环境」分组，可指定 build-tools 目录并实时查看 aapt/apksigner 是否命中，不再需要改系统环境变量。以下为当时的原始记录，保留供追溯。

`ApkParser.execTool` 直接以 `execCmd("aapt dump badging ...")` 走 PATH 查找，CMP 版**没有** build-tools 的检测或下载链路（`Dependencies.py` 里的自动下载只覆盖 platform-tools 与 scrcpy，且 CMP 端尚未迁移）。

工具缺失时 `exitCode == -1`，返回 `ApkParseResult.Failure("解析失败！请检查AAPT环境配置是否正确！")`，弹窗底部红字提示。这是接入后最可能被误报为「功能坏了」的情形——**首次验证前请先确认目标机 PATH 中有 Android SDK build-tools 的 `aapt.exe` 与 `apksigner.bat`**。

后续演进可考虑：设置弹窗增加「Android Build-Tools 路径」项 + 启动自检，与 SP-6002 的设置体系对齐。（已由 SP-6003 落地）

## 5. 验证清单

- [x] `./gradlew :desktop-app:compileKotlin` 通过
- [x] `./gradlew :core:test --tests "*XmlConfigLoaderTest*"` 通过（XML 新卡字段不破坏解析）
- [ ] 未选中/未连接设备时点「查看APK信息」卡 → 弹窗正常打开，**不冒**「未选中设备」Toast
- [ ] 拖入 APK → 解析中 → 信息正确填充（包名/签名/权限/图标）
- [ ] 拖入损坏文件 → 底部红字显示失败原因
- [ ] 文件传输 Tab → PC 树右键 .apk 文件 →「查看 APK 信息」→ 弹窗打开并**自动**解析该文件
- [ ] 右键目录行 / 非 .apk 文件行 → 不出现该菜单项
- [ ] 关闭弹窗后再次从卡片进入 → 不残留上次解析结果

## 6. 变更记录

| 日期 | 变更 |
|------|------|
| 2026-11-18 | 首版：双入口落地（快捷操作卡 + 文件传输 PC 树右键），ApkHelperDialog 增 `initialApkPath`；`待重构功能.md` 对应条目转为已对接 |
| 2026-11-18 | §4 的 aapt/apksigner 环境风险由 SP-6003 闭环（设置「运行环境」可配 build-tools 并检测） |
| 2026-11-18 | 文案调整：弹窗标题「APK Helper」→「APK信息一览」，快捷卡文字「APK信息」→「查看APK信息」；卡片图标由折角文档+放大镜改为安卓机器人+放大镜；H5 参照稿 index.html 同步新增该卡 |