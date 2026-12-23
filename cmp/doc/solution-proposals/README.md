# 方案总览（索引）

> 本目录归档 EasyPyADB CMP 端的**功能实现方案文档**。使用方式：**先确定功能，再查下表找到对应编号的方案文档**。
>
> 与其他文档目录的关系：`cmp/doc/` 根下存放专题方案总纲（如 Scrcpy 嵌入模式与焦点控制方案）、`doc/`（仓库根）存放迁移进度与阶段计划；本目录只收**面向实现的落地方案**（做什么、怎么做、怎么验证）。

## 编号规则

方案文档命名：`SP-<功能领域码2位><领域内序号2位>-<中文主题>.md`。

**SP = Solution Proposal（实施方案）**，即「面向实现的落地方案」的文档前缀标识。编号共 4 位数字：

- **前 2 位 = 功能领域码**：标识方案所属的功能领域，由本表统一分配，新领域按需追加；
- **后 2 位 = 领域内序号**：该领域下的第几个方案，从 `01` 起递增，**永不复用**。

示例：`SP-4001` = 镜像预览（40）领域的第 01 号方案。

### 功能领域码表

| 领域码 | 功能领域 | 已有方案 |
|--------|----------|----------|
| 10 | 设备管理（发现、连接、入库、选中） | SP-1001、SP-1002、SP-1003 |
| 20 | ADB 命令执行（功能区、命令集、参数宏） | SP-2001、SP-2002、SP-2003、SP-2004 |
| 40 | 镜像预览（scrcpy 独立窗口 / 嵌入、键盘透传） | SP-4001 |
| 50 | 文件传输（APK 安装、提取、推送拉取） | SP-5001 |
| 60 | 配置与持久化（INI/XML 配置、SQLite） | SP-6001、SP-6002、SP-6003 |
| 70 | 应用管理（设备应用列表、搜索筛选、APK 提取） | SP-7001 |
| 80 | 底部面板（控制台、实时日志 Tab 的面板本体） | SP-8001 |
| 90 | 其他/通用（不属于以上领域的新功能） | SP-9002、SP-9003、SP-9004、SP-9005、SP-9006、SP-9007、SP-9008、SP-9009、SP-9010、SP-9011 |

> 新领域不套用上表时，取最大领域码 +10 追加，并同步登记本表。

### 操作约定

- **新增方案**：确定功能领域 → 取该领域现有最大序号 +1 → 按 `SP-XXXX-<中文主题>.md` 命名创建文档 → 在下方索引表登记一行。
- **方案废弃**：不删除文件，状态改为「已废弃」，文档开头注明废弃原因与替代方案编号；序号不复用。
- **方案重大变更**：直接更新对应文档并在文末追加变更记录（日期 + 变更点）。

## 方案索引

| 编号 | 方案文档 | 功能领域 | 状态 | 日期 | 一句话说明 |
|------|----------|----------|------|------|------------|
| SP-1001 | [SP-1001-连接新设备对话框H5重写.md](SP-1001-连接新设备对话框H5重写.md) | 设备管理 | 已实施 | 2026-10-22 | 新建连接对话框按 H5 #modalDevice 重写为主窗口内浮层（scrim 遮罩 + 居中 440dp 卡片、无原生标题栏），名称/IP/端口三字段（MField 自绘输入框 + 内联校验），名称可选写入 DeviceRecord.alias（留空保留旧别名），TextInputFocusTracker 防预览键盘接管 |
| SP-1002 | [SP-1002-设备列表分组折叠.md](SP-1002-设备列表分组折叠.md) | 设备管理 | 已实施 | 2026-12-14 | 设备列表按使用时间分组折叠：「最近使用」（lastUsedDays < N=10，组内最近在前）/「其余设备」（lastUsedDays ≥ N，按 connect_count 降序），新连接设备落最近组首位；DeviceRecord 新增 lastUsedAt（DB 补列迁移），双击/新建连接成功写时间戳；N 先硬编码，预留 AppSettings.deviceGroupDays 设置项；分组头折叠动画 + 折叠态点击自动展开；选中按 IP 非下标 |
| SP-1003 | [SP-1003-设备卡类型图标与状态行迁移.md](SP-1003-设备卡类型图标与状态行迁移.md) | 设备管理 | 已实施 | 2026-12-14 | 设备卡左侧 44dp 图标容器删除、信息列拿满整卡宽度；恢复 TV/手机/平板类型区分：五级判定链（characteristics → 型号 → 品牌/厂商白名单 → wm size 分辨率兜底[竖屏=手机/横屏≥1.7=TV/其余=平板] → 默认手机），getprop 单次查询 + device 表补列 device_type 持久化；16dp 线稿图标跟随状态行尾部弱化染色，未知回退显示器 |
| SP-2001 | [SP-2001-屏幕截图预览与保存.md](SP-2001-屏幕截图预览与保存.md) | ADB 命令执行 | 已实施 | 2026-10-21 | 快捷操作截屏重构为 Loading→预览→保存：单 DialogWindow 状态机，captureScreenBytes 二进制捕获（ProcessBuilder 直读 stdout，弃 shell 重定向），预览支持刷新遮罩/旋转/剪贴板/缩放（1:1=1/Fit 比例），保存 FileDialog 直写内存 PNG 不再二次 adb |
| SP-2002 | [SP-2002-功能卡缺参抖动与卸载确认弹窗.md](SP-2002-功能卡缺参抖动与卸载确认弹窗.md) | ADB 命令执行 | 已实施 | 2026-10-23 | 功能卡缺参抖动（H5 @keyframes shake 复刻：±5dp 位移+红底闪烁+红边 560ms+自动聚焦，FieldShakeState 通用化）改为 XML requireParam 配置驱动（pkg/action，新增必填字段四处各一行即可扩展）；卸载应用改走 H5 #modalUninstall 确认弹窗（预填包名+第三方应用 chips+危险按钮，空包名弹窗内抖动），广播 isNeedPkgName 归位 false |
| SP-2003 | [SP-2003-日志抓取.md](SP-2003-日志抓取.md) | ADB 命令执行 | 已实施 | 2026-10-30 | 快捷操作新增「日志抓取」：三态 DialogWindow（配置→抓取中→完成），LogcatCapture 裸 adb 进程 Redirect.to 落盘（覆盖写），File.length() 每秒轮询真实大小，双环动画；清缓冲勾选先 logcat -c；抓取中唯一「停止抓取」无丢弃路径（×/Esc 同路由），成败按文件非空判定；[LogCapture] 段持久化目录/前缀 | |
| SP-2004 | [SP-2004-常用命令包名占位与全局包名状态.md](SP-2004-常用命令包名占位与全局包名状态.md) | ADB 命令执行 | 已实施 | 2026-12-02 | 常用命令 {pkg} 占位不再回退硬编码 com.example.app：未选包名显示字面量 <package>、已选显示填充后完整命令，含 {pkg} 的行未选时点执行/复制改冒 Err Toast 拦截（无参命令不受影响）；新增全局 SelectedPackageState 真源（快捷操作参数卡读写、MainWindowScreen 持有），顺带修复切 Tab 销毁面板致包名丢失的既有隐患，与 H5 fillTpl 为有意偏离 |
| SP-4001 | [SP-4001-实时预览嵌入键盘透传与Tab激活期窗口级接管.md](SP-4001-实时预览嵌入键盘透传与Tab激活期窗口级接管.md) | 镜像预览 | 已实施 | 2026-10-16 | 键盘归属跟随内容 Tab：预览运行中+嵌入+实时预览 Tab 可见时窗口级按键转投 scrcpy（SetFocus 归还+PostMessage），TextInputFocusTracker 文本框聚焦守卫（6 处接入清单）本地优先；修复点击嵌入区外控件后键盘失效 |
| SP-5001 | [SP-5001-文件传输双栏设备文件管理.md](SP-5001-文件传输双栏设备文件管理.md) | 文件传输 | 已实施 | 2026-10-17 | 文件传输 Tab 重构为双栏 Device Explorer（PC 本地树 + 设备树懒加载/权限列，SplitPane 分割）；传输收口工具栏投递/另存弹窗/FileDialog 推送/拖放，队列动画+终态（真实百分比留演进）；兑现 SP-7001 §6.1 移除旧三大卡与 PullApkDialog |
| SP-6001 | [SP-6001-XML配置解析统一化.md](SP-6001-XML配置解析统一化.md) | 配置与持久化 | 已实施 | 2026-10-23 | XML 解析收敛单一事实来源：XmlConfigLoader 增 InputStream 主入口（use 关流）+ File 重载，Main.kt 4 个手写解析函数全删（SP-2002 requireParam 静默失效事故根因）；菜单深搜统一（当前默认内置数据下行为零变化）；cmdConfig 死链路保守保留；新增 XmlConfigLoaderTest 8 用例锁全部 XML 字段防漏配再犯 |
| SP-7001 | [SP-7001-应用管理页面.md](SP-7001-应用管理页面.md) | 应用管理 | 已实施 | 2026-10-16 | 内容区第 6 个 Tab「应用管理」：H5 pane-apps 还原（搜索+seg 筛选+行卡列表+rise 入场），数据沿用 AppListLoader（pm list packages -f），仅「提取」操作（FileDialog+adb pull），文件传输 Tab 的 APK提取弹窗暂保留待文件传输立项时移除 |
| SP-9002 | [SP-9002-主窗口圆角与阴影DWM原生方案.md](SP-9002-主窗口圆角与阴影DWM原生方案.md) | 其他/通用 | 已实施 | 2026-10-16 | Win11 DWMWA_WINDOW_CORNER_PREFERENCE=ROUND 原生圆角+系统阴影，窗口即卡片；半径系统固定约 8px 不可自定义（四轮方案演进与否决原因归档于 §2），Win10 静默降级直角 |
| SP-8001 | [SP-8001-控制台实现方案.md](SP-8001-控制台实现方案.md) | 底部面板 | 已实施 | 2026-10-31 | 主窗口控制台：createLogFlow 桥接（StateFlow 全量快照 + 函数类型最小权限写端，业务层零 Compose 依赖；2000→1500 锯齿裁剪，与 logcat 高频流 LogcatStream 的量级分界）；左侧工具栏（自动滚动开关/清空）+ LazyColumn 渲染层 logLimit 上限（SP-6002 设置项注入）；选区代际防 Compose 1.7 虚拟化悬空选区崩溃；logColor 级别着色 + 等宽字体；2026-12-14 文档收尾（§2–§5 补全） |
| SP-9003 | [SP-9003-全局Toast轻提示.md](SP-9003-全局Toast轻提示.md) | 其他/通用 | 已实施 | 2026-11-04 | 全局 Toast 轻提示：用户操作直接失败冒顶部居中 Err Toast（ToastState+ToastHost，H5 .toast 对齐但位置反向同步为顶部居中），Main.kt uiFail 双写 30 处触发点（后台/轮询错误只进控制台），3 token 明暗两套，同屏上限 3 条 2.6s+0.3s 消隐 |
| SP-6002 | [SP-6002-设置弹窗非模态独立窗口.md](SP-6002-设置弹窗非模态独立窗口.md) | 配置与持久化 | 已实施 | 2026-11-17 | 设置弹窗 CMP 端落地：非模态独立窗口（ModelessDialogWindow，允许被主窗口盖住）+ AppSettings/AppSettingsManager 数据层（StateFlow 即时生效 + INI [Settings] 段落盘，theme 冗余写 [General] Theme）；齿轮入口替换溢出菜单；参数类 7 项接入（theme/pollMs/conFont/logCap/lcLevel/lcAuto/interval，watcher 新增 restart）、无底层 6 项灰显「待接入」；恢复默认走面板内二次确认 |
| SP-6003 | [SP-6003-基础依赖环境检测与工具路径配置.md](SP-6003-基础依赖环境检测与工具路径配置.md) | 配置与持久化 | 已实施 | 2026-11-18 | 设置弹窗新增「运行环境」分组：platform-tools / build-tools / scrcpy 三项目录可配 + 实时检测结果（命中路径 + 来源标签）；ToolchainProbe 纯文件系统探测（不起子进程、支持选 SDK 根目录自动取最高 build-tools 版本），ToolBinaries 收口工具路径——shell 命令前置子进程 PATH（避开 cmd 引号陷阱）、参数直启换首 token；配置失效自动回落 PATH，三项全空时行为与改造前逐字等价 |
| SP-9004 | [SP-9004-APK-Helper入口接入.md](SP-9004-APK-Helper入口接入.md) | 其他/通用 | 已实施 | 2026-11-18 | APK Helper 从「仅画廊可达」接回主程序：定位为纯本地文件工具故排除设备侧入口；双入口=快捷操作「查看APK信息」卡（无 isNeedDeviceOnline，宿主在 currentOnlineDevice 守卫前提前返回分流）+ 文件传输 PC 树 .apk 右键「查看 APK 信息」；ApkHelperDialog 增 initialApkPath（LaunchedEffect 以路径为键，开窗即解析）；遗留 aapt/apksigner PATH 依赖未做检测 |
| SP-9005 | [SP-9005-AWT原生菜单中文乱码修复.md](SP-9005-AWT原生菜单中文乱码修复.md) | 其他/通用 | 已实施 | 2026-11-19 | 托盘右键菜单中文乱码：AWT 原生菜单走 JDK 1.1 PlatformFont 链，按 fontconfig 的 componentFonts 逐字选物理字体；JDK 内置配置只为 GBK/GB18030 等定义中文 sequence，UTF-8 缺失导致汉字落到 WingDings 被编成 0x47(字母 G)。实测换字体无效（雅黑同样落 WingDings），改为启动早期生成 fontconfig 补丁（追加 5 条 UTF-8 中文序列）并以 sun.awt.fontconfig 指向，仅 UTF-8 生效、失败静默降级。追加（2026-11-20）：菜单尺寸偏小——win.menu.font 只给 96dpi 基准字号且 AWT owner-draw 菜单不随 DPI 放大（单菜单项仅 22px，系统 SM_CYMENU=39px），改为按其 × screenResolution/96 还原字号，实测 22px → 42px |
| SP-9006 | [SP-9006-剪贴板复制失败兜底.md](SP-9006-剪贴板复制失败兜底.md) | 其他/通用 | 已实施 | 2026-11-19 | 复制失败不再静默：各面板直调 ClipboardManager.setText 时，Windows 剪贴板被其他进程独占会抛 IllegalStateException（EDT 不崩但复制无果、界面还回显「已复制」）。新增 rememberSafeClipboard() 统一入口 + LocalCopyErrorReporter CompositionLocal，宿主在 Main.kt 注入 uiFail → 全局 Err Toast；常用命令面板改为仅在写入成功时回显。截图（AWT 位图）与文件传输（AWT 文本）两处已有 runCatching 兜底保持原状 |
| SP-9007 | [SP-9007-日志落盘治理-easyadb-log移除与保留期清理.md](SP-9007-日志落盘治理-easyadb-log移除与保留期清理.md) | 其他/通用 | 已实施 | 2026-12-12 | 移除 slf4j 文件重定向 easyadb.log（AppLogger 双写冗余副本，slf4j 回归 stdout）；RollingFileHandler 新增 retentionDays=30 保留期清理：日期切换时按文件名日期删除 N 天前的 log_日期.log 及 .N 备份，<=0 关闭 |
| SP-9008 | [SP-9008-侧栏折叠窄工具栏.md](SP-9008-侧栏折叠窄工具栏.md) | 其他/通用 | 已实施 | 2026-12-14 | 侧栏折叠从「0 宽消失 + 顶栏 logo 右侧展开按钮」改为「36dp 窄工具栏 rail」：rail 顶部 »» 展开 + ＋ 添加设备（修复折叠后无法新建连接），视觉对齐 H5 .con-tools 轨道语言；折叠/展开箭头统一双 chevron（KeyboardDoubleArrowLeft/Right，无 automirrored 变体）；SplitPane 折叠分支保留 36dp 左栏，DeviceListPanel 折叠态渲染 rail 且面板不离开组合（分组折叠态不丢）；H5 参照稿同步删除 .side-expand 浮动按钮 |
| SP-9010 | [SP-9010-窗口最大化还原修复.md](SP-9010-窗口最大化还原修复.md) | 其他/通用 | 已实施 | 2026-12-17 | undecorated 窗口最大化/还原修复：根因为 Compose WindowState 与 AWT extendedState 双真相源冲突（还原拿回初始尺寸而非最大化前 bounds、图标恒为最大化方框）；统一改用 Compose 原生 WindowState.placement 作唯一真相源（Floating↔Maximized，Compose 自动记住最大化前 bounds 精确还原）；头栏按钮图标随 isMaximized 在 WinMaximize/WinRestore 间切换（新增双框线稿图标）；实机鼠标点击验证最大化→还原尺寸与位置精确往返 |
| SP-9009 | [SP-9009-安装向导自定义位图.md](SP-9009-安装向导自定义位图.md) | 其他/通用 | 已实施 | 2026-12-16 | MSI 安装向导定制位图：`packageMsi` doLast 后处理（WindowsInstaller COM 原位替换 Binary 表）替换 WiX 默认光盘图——WixUI_Bmp_Dialog（493×312 深蓝渐变面板+EasyADB 品牌+手机线稿）与 WixUI_Bmp_Banner（493×58 白蓝渐变+logo）；Pillow 脚本 4× 超采样生成可复现；实机向导截图确认新图生效 |
| SP-9011 | [SP-9011-MSI现代文件夹选择器CustomAction.md](SP-9011-MSI现代文件夹选择器CustomAction.md) | 其他/通用 | 已实现待实机走查 | 2026-12-16 | MSI 安装向导「更改...」从 WixUI 经典 BrowseDlg 换为 Win 原生 IFileOpenDialog：自写 x64 CustomAction（PickFolder，FOS_PICKFOLDERS，按 Property/PropertyDir/PropertyVolume 三段式回填）编译为 DirPickerCA.dll 入库；packageMsi 钩子第 2 步 COM 注入 Binary/CustomAction/ControlEvent 三表，幂等；保留原 [_BrowseProperty] 回填，取消停留原页；待实机走查 |
