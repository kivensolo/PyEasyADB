# SP-9003 全局 Toast 轻提示

> 状态：已实施　日期：2026-11-04　领域：90 其他/通用

## 1. 背景与触发口径

### 1.1 问题

用户未连接设备时点击「文本输入」等功能卡，错误提示 `[错误] 未选中设备，请先在左侧设备列表选择设备` 只写入控制台；控制台处于折叠状态时反馈链路断裂——命令静默失败，用户不知道发生了什么。

### 1.2 决策记录（2026-11-04 讨论定案）

| 决策点 | 结论 |
|--------|------|
| 触发范围 | **仅用户操作直接失败才冒 Toast**（点击/双击/拖放/对话框确认发起的调用链及其协程内的失败分支）；后台事件、轮询链路、诊断日志只进控制台 |
| 位置 | **顶部居中**（Tab 栏下方 96dp）。注意：H5 参照稿原稿为右上角（`right:26px;top:80px`），本项是用户拍板的主动偏离，H5 已反向同步（见 §5） |
| 消隐时长 | 停留 2.6s + 出场 0.3s（对齐 H5 JS `3000ms→.out→320ms` 的观感口径收紧为 2.6s） |
| 堆叠 | 纵向 gap 10dp，同屏上限 3 条，超出最旧一条先进入出场（H5 不设上限，CMP 收敛防溢出） |
| 类型 | 本轮仅 Err（错误红色点）；`ToastType.{Info,Ok,Warn}` 已就位作为后续扩展点（如 [连接成功] 冒绿点） |

## 2. ToastHost 组件设计

### 2.1 文件与分层

新建 `cmp/ui/src/main/kotlin/com/easyadb/ui/designsystem/ToastHost.kt`（归 designsystem：全局浮层反馈原语，同 ShakeEffect/GradientButton 定位；不归 ui.console——Toast 不随控制台 Tab 存亡，且领域包收全局原语会倒置依赖语义）：

- `enum ToastType { Info, Ok, Warn, Err }`
- `data class ToastData(id, message, type, exiting)`
- `class ToastState`：纯 Kotlin 状态类，`MutableStateFlow<List<ToastData>>` + `AtomicLong` id；`show()/markExiting(id)/remove(id)`。**show 允许在 Dispatchers.IO 协程内调用**（StateFlow 写线程安全），计时协程不依赖调用方 scope。
- `@Composable ToastHost(state, modifier)`：每条 toast 的 `LaunchedEffect(id)` 独立计时 delay 2600 → markExiting → delay 300 → remove；纵向 `Column(spacedBy(10.dp), CenterHorizontally)`。

### 2.2 卡片视觉（对齐 H5 .toast）

- `widthIn(min 270dp, max 380dp)` + 12dp 圆角 + `ToastBackground` 半透明底 + 1dp `ToastBorder` + shadow(10dp)（H5 `0 14px 40px` 的 elevation 近似，观感对齐即可）+ padding 16×12dp。
- 9dp 类型色圆点外包 18dp 同色 18% alpha 圆形光晕（近似 H5 `box-shadow:0 0 10px`，Compose 无真实 blur 不复刻）。
- 文字 13sp/`ToastText`。圆点色映射复用现有 token：Info→`Primary`、Ok→`AccentGreen`、Warn→`LogWarn`、Err→`AccentRed`（明暗两套已备齐，值同 H5 --blue/--green/--amber/--red）。

### 2.3 动画

- 入场：`AnimatedVisibility`(MutableTransitionState) `fadeIn(320ms) + slideInVertically { -it/2 }`，缓动 `Ease`（CSS ease 同曲线，与 TabTransitions 一致）。
- 出场：`animateFloatAsState`(alpha 1→0) + `animateDpAsState`(offsetY 0→-12dp) 叠加在卡片上——**不用 AnimatedVisibility 的 exit 播放移除**：列表瞬间移除会跳过出场动画，且移除时机由 ToastHost 的计时协程控制更直接。

### 2.4 关键坑：容器尺寸

ToastHost 容器**必须随内容收缩**（外层 Box 默认 wrap 内容），不得 `fillMaxSize`——Compose 没有 `pointer-events:none`，空态满窗 Box 会挡住 Tab、设备列表等全部下层点击。同时容器 Box 不设 clickable，toast 卡片短暂停留期间（2.6s）点击落在卡片上不穿透（与 H5 `pointer-events:auto` 同语义）。

## 3. 触发通道设计

### 3.1 方案评估

- **(a) 显式双写函数（采纳）**：Main.kt 定义 `uiFail(msg) = { logAppender(msg, 4); toastState.show(msg, Err) }`，逐点替换用户直接失败调用链的 error 级 logAppender。语义显式、可 grep、调用点与原 logAppender 完全同构。
- **(b) 级别/前缀自动冒（否决）**：37 处 error 中约 8 处是后台链路（scrcpy events、DB init、镜像分辨率查询等），按级别自动冒必误伤；按前缀甄别则把消息文本变成隐式协议——前缀是显示约定非语义契约，13+ 种失败前缀白名单难维护（与 SP-6001 requireParam 静默失效同族教训：隐式字符串约定不可靠）。

### 3.2 触发点清单（本轮已替换，全部在 Main.kt，ui 模块零改动）

**uiFail（用户直接失败，共 30 处）**：

| 类别 | 位置 | 文案 |
|------|------|------|
| 未选设备 guard ×12 | 功能卡点击、执行命令、KEYCODE、粘贴发送、拖入 APK、提取、文本输入、卸载、安装、录屏、拉取等入口 | `[错误] 未选中设备…`（3 种变体） |
| 设备操作 | 双击连接 L503 / 断开 L523 / 删除 L537 / 备注更新 L847 / 新建连接连接失败 L890、入库失败 L887 | [连接失败]×2、[断开失败]、[删除失败]、[备注更新失败]、[设备入库失败] |
| 命令执行 | 快捷操作 L571、常用命令 L714、KEYCODE 逐条 L689 | [错误] 命令执行失败 / KEYCODE 发送失败 |
| 文件/应用 | 拖入安装 L739 / 提取 L763 / 文本输入 L914 / 卸载 L947 / 对话框安装 L975 / 录屏拉取 L1060 | [安装失败]×2、[提取失败]、[输入失败]、[卸载失败]、[拉取失败] |
| 镜像 | BinaryMissing L821 / StartFailed L829 | [镜像] 系统找不到 scrcpy、启动失败（BinaryMissing 的下载指引长文案仍走 logAppender 不冒 Toast） |

**保持 logAppender 不动（后台/提示链路）**：scrcpy events collect（L235）、DB 初始化、镜像残留进程清理（L797）/分辨率查询失败（L808，warn 级）、`[未实现]` 菜单提示（L1243，warn 级）、`[提示] 请先填写参数`（缺参走 SP-2002 抖动，warn 级提示照旧）。

**约定**：后续新增调用点遵循「用户直接失败双写 `uiFail`」，注释已写明于 toastState 声明处。

## 4. 主题 token（Color.kt）

`EasyAdbColors` 新增 3 字段，明暗各一套；**不复用 TooltipBackground**——Tooltip 是反色浮层语义（浅主题深气泡），Toast 浅主题是白卡，浅色取值完全不同：

| token | Dark | Light | H5 对应 |
|---|---|---|---|
| ToastBackground | `0xEB141E32` | `0xF5FFFFFF` | rgba(20,30,50,.92) / rgba(255,255,255,.96) |
| ToastText | `0xFFDBE6F5` | `0xFF1B2534` | #dbe6f5 / #1b2534 |
| ToastBorder | `0x2994A3B8` | `0x1F0F172A` | var(--line-2)≈rgba(148,163,184,.16) / rgba(15,23,42,.12) |

## 5. H5 反向同步（cmp/doc/ui-reference/index.html）

位置为用户拍板的主动偏离，H5 现稿同步为顶部居中：

- `.toasts`：`right:26px;top:80px` → `left:50%;top:88px;transform:translateX(-50%);align-items:center`（top 88px 对齐 CMP 头栏 44+Tab 栏 44；CMP 端挂载 offset 96dp = 44+44+8）。
- `tIn`：`translateX(50px)` → `translateY(-20px)`（自上滑入）；`tOut`：`translateX(40px)` → `translateY(-14px)`（向上浮出）。
- 卡片/圆点/时长/浅色覆盖均不动（CMP 对齐 H5）。

## 6. 挂载（Main.kt）

- `val toastState = remember { ToastState() }`（application 内，logAppender 声明之后）。
- 满窗 Box（MainWindowScreen + NewConnectDialog 同层）**内部最后一层**：`ToastHost(toastState, Modifier.align(Alignment.TopCenter).padding(top = 96.dp))`——后置保证盖住全部浮层；96dp = 头栏 44 + Tab 栏 44 + 8 间距，避开 undecorated 顶栏 WindowDraggableArea。

## 7. 验证

- 编译：`:ui:compileKotlin :desktop-app:compileKotlin` 通过。
- H5 预览（8642）：Console 执行 `toast('测试','err')` → 顶部居中、纵向堆叠、自上滑入向上浮出、浅色主题白卡。
- 人工走查清单：
  1. 未选设备点功能卡 / 文本输入 / 常用命令 → 红点 Err Toast + 控制台同步记录；
  2. 双击连接错 IP → [连接失败] Toast；连接成功 → 不冒（本轮成功类不冒）；
  3. 快速连点 4 次失败 → 同屏最多 3 条，最旧先淡出；
  4. 2.6s 自动消失、出场向上浮出；
  5. 明/暗主题切换 → 白卡/深蓝黑卡 + 圆点色正确；
  6. 后台事件（scrcpy 启停、轮询自动入库）→ 不冒 Toast 仅控制台。

## 8. 风险与边界

1. **DialogWindow 类弹窗（截图/文本输入等独立 OS 窗口）内不可见**：Toast 挂主窗口，盖不到子窗；相关失败（如 [输入失败]）回调发生在子窗关闭后，宿主冒 Toast 可见，可接受。
2. **卡片停留期间拦截点击**：顶部居中 + max 380dp 遮挡面小，不实现 hover 暂停。
3. **与 SP-2002 缺参抖动的关系**：缺参场景维持抖动（H5 为 toast），Toast 与抖动各司其职；后续若统一，ToastType 已留扩展位。
4. **Compose shadow 是 elevation 近似**，非精确复刻 CSS `0 14px 40px`。
5. **成功类（Ok）本轮不冒**（[连接成功] 等只进控制台），枚举与 API 已就绪，按需逐点启用。

## 变更记录

- 2026-11-04：初版实施（ToastHost 组件 + Main.kt 30 处 uiFail + 3 token + H5 顶部居中反同步）。
