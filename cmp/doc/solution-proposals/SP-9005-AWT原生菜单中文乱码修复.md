# SP-9005 AWT 原生菜单中文乱码（托盘右键菜单）

| 属性 | 内容 |
|------|------|
| 编号 | SP-9005（领域 90 其他/通用，序号 05） |
| 状态 | 已实施（2026-11-19） |
| 日期 | 2026-11-19 |
| 涉及代码 | `desktop-app/src/main/kotlin/com/easyadb/desktop/AwtFontConfigPatch.kt`（新增）<br>`desktop-app/src/main/kotlin/com/easyadb/desktop/Main.kt`（`main()` Step 0 调用）<br>`desktop-app/src/main/kotlin/com/easyadb/desktop/TrayManager.kt`（后续追加：菜单字体与 DPI 还原，见第 7 节） |
| 关联方案 | SP-6002 设置弹窗（托盘化的来源） |

## 1. 现象与目标

关闭主窗口最小化到托盘后，**右键托盘图标弹出的菜单文字为乱码**（「打开 EasyADB」「退出」）。

排查过程中先排除了两个常见误判方向：

| 假设 | 验证方式 | 结论 |
|---|---|---|
| Kotlin 源文件编码错误 / class 常量池损坏 | `javap -v` 查 `TrayManager.class` 常量池 | ✗ 排除：`打开 EasyADB` 的 UTF-8 字节串完整正确 |
| JVM `file.encoding` 被设成了非 UTF-8 | `jcmd <pid> VM.system_properties` | ✗ 排除：运行进程 `file.encoding=UTF-8`、`user.language=zh` |

## 2. 根因（实测链路）

AWT 原生菜单（`java.awt.MenuItem` / `PopupMenu`）**不走 Java2D 文本渲染**，而是走 JDK 1.1 遗留的 `PlatformFont` 绘制链：

1. `AwtMenuItem::DrawSelf` 取 `WMenuItemPeer.getDefaultFont()`（zh_CN 下为 `SansSerif-plain-11`），
   调 `AwtFont::drawMFString(..., GetCodePage())`；
2. `DrawStringSize_sub` 中若字体是「多字体（composite）」，先由
   `PlatformFont.makeConvertedMultiFontChars()` 按 `componentFonts` **逐字挑选能编码该字符的物理字体**，
   把字符编码成字节缓冲区；
3. 原生侧按 `FontDescriptor.useUnicode` 决定走 `TextOutW`（UTF-16）还是 `TextOutA`（ANSI 多字节）。

实测当前环境（`file.encoding=UTF-8`）下 SansSerif 的 `componentFonts` 只有三项：
`[UTF8, WingDings, Symbol]`，且 `useUnicode=false`。于是汉字无处可去，
落到 dingbats 的 `WingDings` 编码：`打` / `开` → 各 1 字节 `0x47`（字母 `G`），
经 `TextOutA` 绘制即乱码。

对照实验（同一探测程序换 `-Dfile.encoding`）：

| `file.encoding` | 中文编码结果 | 渲染 |
|---|---|---|
| `GBK` | `charset=GBK`，`B4 F2 BF AA`（"打开"） | ✓ 正常 |
| `GB18030` | `charset=GB18030`，`B4 F2 BF AA` | ✓ 正常 |
| `UTF-8` | `charset=WingDings`，`47 47`（"GG"） | ✗ 乱码 |

**根因**：JDK 自带 `lib/fontconfig.properties` 只为 `GBK` / `GB18030` / `x-windows-950` /
`windows-31j` / `x-windows-949` 等编码定义了**含中文字体的 sequence**
（如 `sequence.sansserif.GBK=alphabetic,chinese-ms936,dingbats,symbol,...`）；
而 UTF-8 只有 `.UTF-8.hi`（天城文）与 `.UTF-8.ja`（日文）两条，**没有任何中文条目**。
`FontConfiguration.setEncoding()` 取 `Charset.defaultCharset().name()`，UTF-8 时
`getInitELC()` 找不到 `UTF-8.zh.CN` / `UTF-8.zh` / `UTF-8` 的 ELC，
回落到 `sequence.allfonts=alphabetic/default,dingbats,symbol` 这条不含中文的三字体序列。

> 注意：`-Dfile.encoding=UTF-8` 由 Gradle 从 `cmp/gradle.properties` 的
> `org.gradle.jvmargs` 带入 `run` 任务；打包产物的 `EasyADB.cfg` **不含**该参数，
> 而 Java 17 默认字符集随系统区域（中文 Windows 为 GBK）——即打包版可能不复现，
> 开发态必现。同一套配置对两种情形都安全（GBK 分支不触发补丁）。

## 3. 方案选型

| 方案 | 结果 | 理由 |
|---|---|---|
| 给 `MenuItem` 显式 `setFont(Font("Microsoft YaHei", ...))` | ✗ | 实测「雅黑」「宋体」「Dialog」**全部同样落到 WingDings `47 47`**——问题在 fontconfig 的字符子集序列，与具体字体无关，换字体无效 |
| 启动参数改成 `-Dfile.encoding=GBK` | ✗ 否决 | 全应用改默认字符集，牵动文件 IO/日志/TLS 等所有默认编码点，风险面远大于收益；且 Java 18+ 起 `file.encoding` 语义已变更 |
| `SystemTray` 换成 Swing/AWT 自定义浮动窗口菜单 | ✗ 否决 | 需自绘菜单、焦点与关闭时机、多显示器定位，重造系统菜单行为 |
| **运行时生成 fontconfig 补丁并以 `sun.awt.fontconfig` 指向**（**采用**） | ✓ | 只补 UTF-8 缺失的中文 sequence，GBK 环境不触发；不动全局编码；改动集中在启动早期一处 |

## 4. 实现要点

`AwtFontConfigPatch.apply(targetDir)`：

1. 已存在 `sun.awt.fontconfig`（用户或上游显式指定）→ 跳过，不覆盖；
2. `Charset.defaultCharset()` 非 UTF-8 → 跳过（GBK 等本就正常）；
3. 读 `$JAVA_HOME/lib/fontconfig.properties.src`（JDK 只留文本模板；
   同目录 `fontconfig.bfc` 是二进制编译产物，无法文本追加），
   追加 5 条 UTF-8 中文序列后写入 `%LOCALAPPDATA%/EasyADB/tmp/awt-fontconfig-utf8.properties`，
   再 `System.setProperty("sun.awt.fontconfig", ...)`；
4. 异常一律吞掉并返回说明文字（**补丁失败不得阻断启动**，最坏退回乱码）；
5. 结果字符串由 `main()` 写入启动日志。

在 `main()` 的 **Step 0（任何 AWT 类加载之前）** 调用：`FontConfiguration` 首次初始化即定稿，
晚于 `Toolkit.getDefaultToolkit()` 再设属性无效。

追加内容（不可写 `sequence.allfonts.UTF-8`，实测会因 ELC 复用长度 1 数组而
`ArrayIndexOutOfBoundsException`）：

```properties
sequence.sansserif.UTF-8=alphabetic,chinese-gb18030,dingbats,symbol,chinese-gb18030-extb
sequence.serif.UTF-8=alphabetic,chinese-gb18030,dingbats,symbol,chinese-gb18030-extb
sequence.monospaced.UTF-8=chinese-gb18030,alphabetic,dingbats,symbol,chinese-gb18030-extb
sequence.dialog.UTF-8=alphabetic,chinese-gb18030,dingbats,symbol,chinese-gb18030-extb
sequence.dialoginput.UTF-8=alphabetic,chinese-gb18030,dingbats,symbol,chinese-gb18030-extb
```

选 `chinese-gb18030` 而非 `chinese-ms936`：前者覆盖更广（含扩展 A 区与部分 B 区），
并为生僻字补 `chinese-gb18030-extb`（SimSun-ExtB）。

## 5. 验证

- [x] `jcmd <pid> VM.system_properties`：运行进程 `sun.awt.fontconfig` 指向生成的补丁文件
- [x] 用**应用实际生成的**补丁文件跑独立探测：`file.encoding=UTF-8` 下
      汉字 `charset=GB18030`、字节 `B4 F2 BF AA`（不再落到 WingDings）
- [x] `:desktop-app:compileKotlin` 通过
- [ ] 人工走查：托盘右键菜单中文显示（待用户确认）

## 6. 影响面与边界

- **只影响 AWT 原生字体配置**（菜单/原生控件），Compose/Skia 自绘文本不受影响；
- 补丁文件每次启动重写（内容固定、体积极小 ~12KB），位于可写的 `%LOCALAPPDATA%/EasyADB/tmp/`；
- **兜底**：`fontconfig.properties.src` 缺失、写入失败、属性设置失败均静默降级，不阻断启动；
- 若未来 JDK 版本内置 fontconfig 补上 UTF-8 中文序列，本补丁依然安全（同序列覆盖，行为不变），
  届时可评估移除。

## 7. 追加变更（2026-11-20）：菜单尺寸与系统不一致

### 现象

中文修好后用户反馈：托盘右键菜单**UI 尺寸不正常**，另提到焦点高亮是整行实心蓝、希望与系统一致。
本次只处理尺寸（用户选定「先只修尺寸」），焦点色保留 AWT 行为。

### 诊断

用 `#32768` 菜单窗口 + `GetWindowRect` / `iMenuHeight` 同口径测量（JDK 17）：

| 字体 | 单菜单项高度（物理像素） | 文字宽 `打开 EasyADB` |
|---|---|---|
| `Dialog-12`（AWT 默认） | 22px | 78 |
| `YaHei-12`（`win.menu.font` 原值） | 22px | 78 |
| `YaHei-22` | 38px | ~142 |
| `YaHei-24`（12 × 2） | 42px | 155 |
| **Windows 系统菜单** | **38（`iMenuHeight`）/ 39（`SM_CYMENU`）** | 参考 |

两条事实：

1. `win.menu.font` 只给 **96 dpi 基准**的字号（本机 200% 缩放下为 `Microsoft YaHei UI 12`）。
2. AWT 的 owner-draw 菜单**不参与 DPI 缩放**——`-Dsun.java2d.uiScale=2` 重复 5 次测量，
   菜单尺寸恒为 195×91，与不加该参数完全一致。

因此「只设 `win.menu.font`」等于没改（实测 260×67 → 260×69），必须自行按
`screenResolution / 96` 还原字号（192 dpi → ×2）。

### 实现

`TrayManager.systemMenuFont()`：取 `win.menu.font` 后 `deriveFont(size × screenResolution / 96)`；
`menuItem()` 逐项 `setFont`（AWT 字体不继承，只设 `PopupMenu` 无效）。

### 效果与边界

- 单菜单项 22px → 42px，系统为 38~39px，差值 3~4px 来自 AWT 固定的项内边距（无公开 API 可调）；
  文字渲染宽度与系统菜单物理等大。
- 非 Windows / `win.menu.font` 缺失 / `screenResolution ≤ 96` 时保持 AWT 默认，不做换算。
- 焦点高亮仍为 AWT owner-draw 的整行实心蓝：菜单由 JDK 自绘（中文乱码能被 Java 字体配置修好即是佐证），
  改为 Win11 系统样式需另走原生 `TrackPopupMenu`，本环境实测其恒立即返回、无法验证，未采用。

### 验证

- [x] 探测器量测：22px → 42px（`ProbeFinal`，JDK 17，物理像素）
- [x] `:desktop-app:compileKotlin` 通过
- [ ] 人工走查：托盘右键菜单尺寸观感（待用户确认）
