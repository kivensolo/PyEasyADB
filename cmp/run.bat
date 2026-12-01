@echo off
chcp 65001 >nul
REM 开发态启动 EasyADB CMP 版（先编译再运行，跟随源码改动）
cd /d "%~dp0"
call gradlew.bat run
