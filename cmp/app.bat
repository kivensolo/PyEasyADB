@echo off
chcp 65001 >nul
REM 启动已打包的 EasyADB.exe（绿色版，不随源码更新）
start "" "%~dp0desktop-app\build\compose\binaries\main\app\EasyADB\EasyADB.exe"
