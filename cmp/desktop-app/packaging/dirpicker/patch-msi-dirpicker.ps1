# 把现代文件夹选择器自定义动作注入 MSI：
#   1) Binary 表写入 DirPickerCA（DLL 流）——必须最先做，满足 CustomAction.Source 的外键约束；
#   2) CustomAction 表新增 DirPickerCA（Type=1，DLL 入口 PickFolder）；
#   3) ControlEvent：InstallDirDlg/ChangeFolder 的 SpawnDialog/BrowseDlg 改为 DoAction/DirPickerCA，
#      保留原有 [_BrowseProperty]/[WIXUI_INSTALLDIR] 三段式回填（Ordering=1 先执行）。
# 幂等：已存在同名 Action / ControlEvent 时跳过写入，可重复执行。
param(
    [Parameter(Mandatory=$true)][string]$MsiPath,
    [Parameter(Mandatory=$true)][string]$DllPath
)
$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $MsiPath)) { throw "MSI not found: $MsiPath" }
if (-not (Test-Path -LiteralPath $DllPath)) { throw "CA DLL not found: $DllPath" }

$installer = New-Object -ComObject WindowsInstaller.Installer
$db = $installer.OpenDatabase($MsiPath, 1)   # 1 = msiOpenDatabaseModeTransact

$changed = $false

# 1) Binary：写入/覆盖 DirPickerCA 流
$v = $db.OpenView("SELECT ``Name`` FROM ``Binary`` WHERE ``Name``='DirPickerCA'")
$v.Execute()
$hasBin = $null -ne $v.Fetch()
$v.Close()
if ($hasBin) {
    $v = $db.OpenView("UPDATE ``Binary`` SET ``Data``=? WHERE ``Name``='DirPickerCA'")
} else {
    $v = $db.OpenView("INSERT INTO ``Binary`` (``Name``,``Data``) VALUES ('DirPickerCA',?)")
}
$rec = $installer.CreateRecord(1)
$rec.SetStream(1, $DllPath)
$v.Execute($rec)
$v.Close()
$changed = $true

# 2) CustomAction：DirPickerCA / Type=1 / Source=DirPickerCA / Target=PickFolder
$v = $db.OpenView("SELECT ``Action`` FROM ``CustomAction`` WHERE ``Action``='DirPickerCA'")
$v.Execute()
$hasCa = $null -ne $v.Fetch()
$v.Close()
if (-not $hasCa) {
    $v = $db.OpenView("INSERT INTO ``CustomAction`` (``Action``,``Type``,``Source``,``Target``) VALUES ('DirPickerCA',1,'DirPickerCA','PickFolder')")
    $v.Execute()
    $v.Close()
    $changed = $true
}

# 3) ControlEvent：把 ChangeFolder 的 SpawnDialog/BrowseDlg 换成 DoAction/DirPickerCA
$v = $db.OpenView("SELECT ``Dialog_`` FROM ``ControlEvent`` WHERE ``Dialog_``='InstallDirDlg' AND ``Control_``='ChangeFolder' AND ``Event``='SpawnDialog' AND ``Argument``='BrowseDlg'")
$v.Execute()
$hasBrowse = $null -ne $v.Fetch()
$v.Close()
if ($hasBrowse) {
    $v = $db.OpenView("DELETE FROM ``ControlEvent`` WHERE ``Dialog_``='InstallDirDlg' AND ``Control_``='ChangeFolder' AND ``Event``='SpawnDialog' AND ``Argument``='BrowseDlg'")
    $v.Execute()
    $v.Close()
    $changed = $true
}
$v = $db.OpenView("SELECT ``Dialog_`` FROM ``ControlEvent`` WHERE ``Dialog_``='InstallDirDlg' AND ``Control_``='ChangeFolder' AND ``Event``='DoAction' AND ``Argument``='DirPickerCA'")
$v.Execute()
$hasDo = $null -ne $v.Fetch()
$v.Close()
if (-not $hasDo) {
    $v = $db.OpenView("INSERT INTO ``ControlEvent`` (``Dialog_``,``Control_``,``Event``,``Argument``,``Condition``,``Ordering``) VALUES ('InstallDirDlg','ChangeFolder','DoAction','DirPickerCA','1',2)")
    $v.Execute()
    $v.Close()
    $changed = $true
}

$db.Commit()
Write-Output ("DirPicker CA patched into {0} (changed={1})" -f $MsiPath, $changed)
