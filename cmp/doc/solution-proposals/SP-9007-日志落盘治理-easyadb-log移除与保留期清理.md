# SP-9007 日志落盘治理：easyadb.log 移除与保留期清理

> 状态：已实施 | 日期：2026-12-12 | 领域：90 其他/通用

## 1. 背景与问题

「设置 → 关于 → 日志文件」入口接回后走查发现日志目录历史文件堆积（2026-06 起的日志全部留存）。排查确认 CMP 端文件日志两条链路的治理现状：

1. **`log_yyyy-MM-dd.log`（AppLogger / RollingFileHandler，业务日志主链路）**：按天命名 + 单文件 4MB 滚动 + 备份 128 份上限，**但备份链只管理当天文件**——跨天后旧日期文件游离在管理范围之外，永久累积（Python 版 `RotatingFileHandler` 文件名启动时定死，同样无跨天清理；CMP 是有意对齐）。
2. **`easyadb.log`（slf4j simpleLogger 文件重定向，`Main.kt` Step 1 设置）**：完全无清理机制、无限追加。且 AppLogger 内部 `KotlinLogging.logger` 底层即 slf4j——**每条业务日志实际双写两份文件**（easyadb.log + log_日期.log），前者是纯冗余副本（仅行格式带 slf4j 前缀差异）。

另有历史遗留：`logsPath` 锚定 `user.dir/logs`，不同启动方式把日志散落在仓库根 / `cmp/logs` / `cmp/desktop-app/logs` / `dist` 等多处（Python 版 `BASE_PATH = os.getcwd()` 同源行为，SP 暂不处理，留待后续收敛）。

## 2. 方案

### 2.1 移除 easyadb.log（双写去冗余）

- `Main.kt` 删除 `org.slf4j.simpleLogger.logFile` 重定向设置，slf4j（kotlin-logging 的控制台端）回归默认 **stdout**：`gradlew run` 时进 Gradle 控制台（开发期可见性不变），打包 exe 无 console 时丢弃——文件版已由 AppLogger 完整落盘，无信息损失。
- 保留 `org.slf4j.simpleLogger.defaultLogLevel=info` 与 `easyadb.log.dir`（`LogDirs` 目录解析用）。
- 历史残留的 easyadb.log（含 P0 时期 `%LOCALAPPDATA%/EasyADB/logs/` 那份）不自动删除，由人工清理。
- 设置弹窗「日志文件」项 desc 同步更新为「按天滚动的运行日志（log_日期.log）」。

### 2.2 RollingFileHandler 保留期清理（跨天盲区补齐）

- 构造参数与 `LogConfig` 新增 `retentionDays`（默认 **30**；`<=0` 关闭清理）。
- 清理时机：`append` 检测到**日期切换**（含首次写入）时执行一次 `cleanupExpired(today)`——每天至多扫一次目录，不为高频 append 增加开销。
- 清理口径：匹配 `log_yyyy-MM-dd.log` 与 `.N` 备份（正则 `matchEntire`），按**文件名日期**（非 mtime，避免 Windows 复制/恢复场景失真）计算 `ChronoUnit.DAYS`，`> retentionDays` 即 `File.delete()`；删除失败（Windows 占用）只记 stderr 不影响落盘；非日志命名文件一律不动。
- 与既有滚动备份链正交：备份链管「当天 4MB×128 份」，保留期管「跨天历史」，二者独立生效。

## 3. 验证

- `RollingFileHandlerTest`（kotlin.test）：第 30 天保留 / 第 31 天删除、备份同删、非日志命名不动、`retentionDays=0` 关闭。
- `:core:compileKotlin` / `:core:test` 全绿（见提交记录）。
- 人工走查：启动后日志目录无新 easyadb.log 生成、超期历史文件被清理。

## 4. 变更记录

| 日期 | 变更 |
|------|------|
| 2026-12-12 | 初稿：随「查看日志」入口迁入设置弹窗后的日志目录走查立项 |
