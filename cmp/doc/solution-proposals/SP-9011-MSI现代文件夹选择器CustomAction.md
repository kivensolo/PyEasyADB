# SP-9011 MSI 现代文件夹选择器（IFileOpenDialog CustomAction 替代 BrowseDlg）

| 项 | 内容 |
|---|---|
| 领域 | 90 其他/通用（Windows 打包 / MSI 安装向导） |
| 状态 | 已实现待实机走查 |
| 日期 | 2026-12-16（实施）/ 2026-12-23（补登文档） |
| 关联 | `cmp/desktop-app/packaging/dirpicker/`（CA 源码 + 构建/注入脚本）；`cmp/desktop-app/build.gradle.kts`（`packageMsi` 后处理钩子第 2 步）；位图部分见 [SP-9009](SP-9009-安装向导自定义位图.md) |

## 1. 背景与问题

用户在安装向导 `InstallDirDlg` 点「更改(&C)...」时，弹出的文件夹选择 UI 是 **MSI 经典 `BrowseDlg`**——`DirectoryList` + `DirectoryCombo` + `PathEdit` + `NewFolder` 控件、370×270 对话框、屏幕像素字体，观感停留 Win95/2000 时代，与 Win10/Win11 不一致。

SP-9009 当时判定「现代化文件夹选择器成本高、暂不立项，仅记录结论」。后经评估自写 `IFileOpenDialog` CustomAction 可行，遂实施本方案（SP-9009 §5「明确不做」中该项已被本方案兑现）。

## 2. 根因

`dirChooser = true` → jpackage 生成 `WixUI_InstallDir` 标准 UI，`InstallDirDlg` 的 `ChangeFolder` 控件绑定 `ControlEvent: SpawnDialog / BrowseDlg`。

`BrowseDlg` 是 WiX 3 `WixUIExtension` 内置的 MSI 经典对话框，由 Windows Installer 内置的列表式文件夹浏览器绘制，**不调用现代 `IFileOpenDialog`**，因此永远是经典观感。这是 WiX 3 WixUI 的固有行为，不是本项目配置错误；WiX 3 没有现代化文件夹选择器。

## 3. 方案与实现

不改构建链，沿用 SP-9009 已确立的「`packageMsi` 后处理 + WindowsInstaller COM 原位改写 MSI」思路，在第 2 步注入自定义动作：

### 3.1 自定义动作（`dirpicker/DirPickerCA.cpp`）

- 导出函数 `PickFolder(MSIHANDLE)`，DLL 编译为 x64（由安装进程决定宿主位数，`Type=1` 为 32 位函数签名约定）。
- 流程：
  1. `CoInitializeEx(STA)` —— CA 宿主不保证已初始化 COM，须自行初始化（STA 以弹模态对话框）；
  2. 读 `WIXUI_INSTALLDIR`（缺省回落 `INSTALLDIR`）取当前安装目录作为初始路径；
  3. `CoCreateInstance(CLSID_FileOpenDialog)` + `FOS_PICKFOLDERS | FOS_FORCEFILESYSTEM | FOS_PATHMUSTEXIST` → Win7+ 起即现代原生文件夹选择对话框；
  4. 用户选定 → `DispatchPath` 按 `Property` / `PropertyDir` / `PropertyVolume`（兼容 `[_BrowseProperty]` 三段式 `SetTargetPath`）写回；处理 `C:\` 根、末反斜杠、UNC `\\server\share\dir` 等边界；
  5. 用户取消 → 不改属性，返回 `ERROR_SUCCESS`，向导停留 `InstallDirDlg`。

### 3.2 注入脚本（`dirpicker/patch-msi-dirpicker.ps1`）

纯 `WindowsInstaller.Installer` COM，事务模式打开 MSI，幂等（同名 Action / ControlEvent 存在即跳过）：

1. `Binary` 表写入/覆盖 `DirPickerCA` 流（必须最先做，满足 `CustomAction.Source` 外键约束）；
2. `CustomAction` 表新增 `DirPickerCA`（`Type=1`，入口 `PickFolder`）；
3. `ControlEvent`：把 `InstallDirDlg/ChangeFolder` 的 `SpawnDialog/BrowseDlg` 删除，改插 `DoAction/DirPickerCA`（`Ordering=2`，保留原 `[_BrowseProperty]/[WIXUI_INSTALLDIR]` 三段式回填）。

### 3.3 接入构建（`build.gradle.kts`）

在 SP-9009 已有的 `packageMsi` / `packageReleaseMsi` `doLast` 钩子内，位图替换成功后追加调用 `patch-msi-dirpicker.ps1`（传入最新 MSI 与 `DirPickerCA.dll`），失败抛 `GradleException`。

### 3.4 构建 DLL（`dirpicker/build-dirpicker.ps1`）

本机 MinGW-w64（x86_64）`g++ -shared -Os -s -fno-exceptions -fno-rtti -DUNICODE` + `-lole32 -luuid -lmsi -lshell32`。**`DirPickerCA.dll` 已随仓库入库**（`.gitignore` 为其与 `build-dirpicker.ps1` 专门开了例外，对抗 `*.dll` / `*build-*` 通用规则），避免他人/CI 因缺编译器打不出定制向导；有 MinGW 时可重编复现。

## 4. 验收清单

- [x] `./gradlew :desktop-app:packageMsi` 成功生成 MSI（2026-12-23 重跑通过，54s）
- [x] 查询 MSI 表确认注入生效：`Binary` 表含 `DirPickerCA`、`CustomAction` 表 `DirPickerCA`（`Type=1`、`Target=PickFolder`）、`ControlEvent` 为 `DoAction/DirPickerCA`（`order=2`，且原 `[_BrowseProperty]→[WIXUI_INSTALLDIR] order=1` 保留）；注入前快照为 `SpawnDialog→BrowseDlg`，对比确认被替换
- [x] 换机/CI 场景：`DirPickerCA.dll` 已入库，`.gitignore` 例外规则使 8 个打包文件全部可被 git 跟踪（`git add --dry-run` 验证）
- [ ] **待实机走查**：安装向导 `InstallDirDlg` 点「更改...」弹出 Win10/Win11 风格原生文件夹选择器，选定后路径正确回填、取消后停留原页

> 待办：因本批仅完成代码与脚本落地、未做安装向导实机点击验证，状态暂记为「已实现待实机走查」；走查通过后改「已实施」。

## 5. 已知限制 / 明确不做

- 32 位安装包（`x86` MSI）需另编 32 位 DLL，当前仅覆盖 x64 目标。
- 不处理「无 COM / 受限权限」等异常宿主的降级弹窗（失败返回 `ERROR_SUCCESS`，向导停留原页，用户可手输路径）。
- 其他 WixUI 文本、许可页、按钮样式定制不在本方案范围。
