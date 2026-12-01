@echo off
chcp 65001 >nul
REM 打包 MSI 安装包，完成后打开产物所在目录
cd /d "%~dp0"
call gradlew.bat :desktop-app:packageMsi
if errorlevel 1 goto :fail
echo.
echo 打包完成，产物目录：
echo   %~dp0desktop-app\build\compose\binaries\main\msi\
explorer "%~dp0desktop-app\build\compose\binaries\main\msi"
goto :eof
:fail
echo.
echo 打包失败，请查看上方 Gradle 输出。
pause
