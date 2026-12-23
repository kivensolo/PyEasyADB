<#
安装向导位图替换脚本：用 WindowsInstaller COM 原位更新 MSI 的 Binary 表。

背景：Compose Gradle 插件把 jpackage 的 --resource-dir 固定指向
build/compose/tmp/resources 并在执行前清空（Windows 下该目录始终为空），
无法通过 freeArgs 注入自定义 WiX 资源；因此 packageMsi 生成 MSI 后，
直接替换 Binary 表中的 WixUI 标准 UI 位图：
  - WixUI_Bmp_Dialog  : 493x312 欢迎/完成/进度等大图页
  - WixUI_Bmp_Banner  : 493x58  各页顶部横幅

用法：
  powershell -NoProfile -ExecutionPolicy Bypass -File patch-msi-binary.ps1 `
      -MsiPath <msi> -DialogBmp <bmp> -BannerBmp <bmp>
#>
param(
    [Parameter(Mandatory=$true)][string]$MsiPath,
    [Parameter(Mandatory=$true)][string]$DialogBmp,
    [Parameter(Mandatory=$true)][string]$BannerBmp
)
$ErrorActionPreference = 'Stop'

if (-not (Test-Path -LiteralPath $MsiPath)) { throw "MSI not found: $MsiPath" }
if (-not (Test-Path -LiteralPath $DialogBmp)) { throw "Dialog bitmap not found: $DialogBmp" }
if (-not (Test-Path -LiteralPath $BannerBmp)) { throw "Banner bitmap not found: $BannerBmp" }

$installer = New-Object -ComObject WindowsInstaller.Installer
# 1 = msiOpenDatabaseModeTransact
$db = $installer.OpenDatabase($MsiPath, 1)

function Set-BinaryStream([string]$name, [string]$path) {
    $sql = "UPDATE ``Binary`` SET ``Data``=? WHERE ``Name``='$name'"
    $view = $db.OpenView($sql)
    $record = $installer.CreateRecord(1)
    $record.SetStream(1, $path)
    $view.Execute($record)
}

Set-BinaryStream 'WixUI_Bmp_Dialog' $DialogBmp
Set-BinaryStream 'WixUI_Bmp_Banner' $BannerBmp
$db.Commit()
Write-Output "Patched wizard bitmaps in $MsiPath"
