# 构建 DirPickerCA.dll（MSI 自定义动作，现代文件夹选择器）。
# 依赖本机 MinGW-w64（x86_64）。默认 g++ 路径可用 -Gpp 覆盖。
param(
    [string]$Gpp = 'D:\MinGW\bin\g++.exe',
    [string]$Src = 'DirPickerCA.cpp',
    [string]$Out = 'DirPickerCA.dll'
)
$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $Gpp)) { throw "找不到编译器: $Gpp" }
$root = $PSScriptRoot
Push-Location $root
try {
    & $Gpp -shared -Os -s -fno-exceptions -fno-rtti `
        -DUNICODE -D_UNICODE `
        -o $Out $Src `
        -static-libgcc -static-libstdc++ -lole32 -luuid -lmsi -lshell32
    if ($LASTEXITCODE -ne 0) { throw "编译失败，退出码 $LASTEXITCODE" }
    Write-Output "已生成 $((Resolve-Path $Out).Path)"
}
finally { Pop-Location }
