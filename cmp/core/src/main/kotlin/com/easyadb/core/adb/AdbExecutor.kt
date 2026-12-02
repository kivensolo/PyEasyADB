package com.easyadb.core.adb

import com.easyadb.core.log.AppLogger
import com.easyadb.core.util.ExecResult
import com.easyadb.core.util.ExecUtils
import com.easyadb.core.util.ToolBinaries
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File

/**
 * 核心 ADB 操作封装。
 * 对应 Python 中的 ADBTools（位于 utils/ADBTools.py）
 */
class AdbExecutor {

    private val logger = AppLogger.getLogger(AdbExecutor::class.java)
    private val executor = CmdExecutor()
    var currentCmd: String = ""

    /**
     * 执行 ADB 命令并返回结果。
     */
    suspend fun execAdbCmd(
        cmd: String,
        useShell: Boolean = false,
        useReturnCode: Boolean = false
    ): ExecResult {
        logger.infoWithStamp(cmd)
        currentCmd = cmd
        return ExecUtils.execCmd(cmd, timeoutMs = 20000, shell = useShell)
    }

    /**
     * 拉取设备文件到本机（参数直启 adb + 盘符根规避，集中封装供录屏拉取等复用）。
     * 解决通过 execAdbCmd执行"adb -s $deviceIp pull $tmpPath \"$savePath\" 这种命令时，储存路径是盘符根目录的问题。
     *
     * 方案详见 cmp/doc/技术经验/技术经验-adb-pull到Windows本地的路径陷阱.md，
     * SP-5001 文件传输已踩过并归档：因此与 TransferCenter.submitPull 盘根分支同方案。
     *
     * @param deviceIp 目标设备ip
     * @param deviceFilePath 在设备上的文件路径
     * @param savePath 为本机绝对目标路径（目录或含文件名皆可）。
     */
    suspend fun pullFile(deviceIp: String, deviceFilePath: String, savePath: String): ExecResult {
        val dir = File(savePath).parent ?: return ExecResult(
            false, "CMD [pull] invalid save path: $savePath", -1
        )
        val name = File(savePath).name
        val dirTrimmed = dir.trimEnd('\\', '/')
        // 回显统一用规范形式（用户看到的是最终落点）
        val echo = "adb -s $deviceIp pull $deviceFilePath $dirTrimmed\\$name"
        logger.infoWithStamp(echo)
        currentCmd = echo
        return if (dirTrimmed.length == 2 && dirTrimmed[1] == ':') {
            // 若为盘符根：则 CWD 锚定盘根 + 纯文件名
            ExecUtils.execArgs(
                listOf("adb", "-s", deviceIp, "pull", deviceFilePath, name),
                timeoutMs = 20000,
                workingDir = File("$dirTrimmed\\")
            )
        } else {
            ExecUtils.execArgs(
                listOf("adb", "-s", deviceIp, "pull", deviceFilePath, savePath),
                timeoutMs = 20000
            )
        }
    }

    /**
     * 通过 Flow 异步执行 ADB 命令。
     */
    fun asyncExecAdbCmd(cmds: List<String>): Flow<String> = executor.executeFlow(cmds.joinToString(" && "))

    /**
     * 以无超时 Flow 执行单条长时间运行的命令（如 screenrecord）。
     *
     * screenrecord 最长 180s，远超 [execAdbCmd] 的 20s 超时，故录制必须走此入口。
     * 协程取消时，[CmdExecutor.executeFlow] 内部会 destroyForcibly 子进程，
     * 借此实现录制的“终止”语义（对齐 Python 原版中断 adb 进程的行为）。
     */
    fun screenRecordFlow(deviceIp: String, recordCmd: String): Flow<String> {
        val cmd = "adb -s $deviceIp exec-out $recordCmd"
        currentCmd = cmd
        logger.infoWithStamp(cmd)
        return executor.executeFlow(cmd)
    }

    /**
     * 连接到设备。
     */
    suspend fun connectDevice(deviceIp: String): ExecResult {
        val cmd = "adb connect $deviceIp"
        return execAdbCmd(cmd)
    }

    /**
     * 断开设备连接。
     */
    suspend fun disconnectDevice(deviceIp: String): ExecResult {
        val cmd = "adb disconnect $deviceIp"
        return execAdbCmd(cmd)
    }

    /**
     * 获取设备属性。
     */
    suspend fun getDeviceInfo(ip: String): ExecResult {
        val cmd = "adb -s $ip shell getprop"
        return execAdbCmd(cmd)
    }

    /**
     * 截取屏幕截图，返回 PNG 原始字节。
     *
     * 不经 shell 重定向（`> file` 拿不到字节），也不走 [ExecUtils.execCmd]
     * （UTF-8 文本解码会损坏二进制流）：直接 ProcessBuilder 启动 adb
     * `exec-out screencap -p`，在 IO 线程读满 stdout 字节后返回。
     *
     * @return PNG 字节；失败/超时/设备离线返回 null（stderr 摘要进日志）
     */
    suspend fun captureScreenBytes(deviceIp: String): ByteArray? = withContext(Dispatchers.IO) {
        val cmd = "adb -s $deviceIp exec-out screencap -p"
        currentCmd = cmd
        logger.infoWithStamp(cmd)
        try {
            val process = ProcessBuilder(
                ToolBinaries.rewriteArgs(listOf("adb", "-s", deviceIp, "exec-out", "screencap", "-p"))
            ).apply { ToolBinaries.applyEnv(this) }.start()
            val stderrDeferred = async(Dispatchers.IO) {
                process.errorStream.bufferedReader().use { it.readText() }
            }
            try {
                withTimeout(20_000) {
                    val bytes = process.inputStream.use { it.readBytes() }
                    process.waitFor()
                    val stderrText = stderrDeferred.await()
                    if (process.exitValue() == 0 && bytes.isNotEmpty()) {
                        bytes
                    } else {
                        logger.error { "captureScreenBytes failed (exit=${process.exitValue()}): ${stderrText.take(200)}" }
                        null
                    }
                }
            } catch (e: TimeoutCancellationException) {
                process.destroyForcibly()
                logger.error { "captureScreenBytes timeout (20s): $deviceIp" }
                null
            }
        } catch (e: Exception) {
            logger.error { "captureScreenBytes error: ${e.message}" }
            null
        }
    }

    /**
     * 通过类路径启动应用页面。
     */
    suspend fun startAppPage(ip: String, classPath: String): ExecResult {
        val cmd = "adb -s $ip shell am start $classPath"
        logger.info { "Start app: $classPath" }
        return execAdbCmd(cmd)
    }

    /**
     * 获取设备上正在运行的进程列表。
     */
    suspend fun getRunningProcesses(deviceName: String): List<ProcessInfo> {
        val cmd = "adb -s $deviceName shell ps"
        val result = ExecUtils.execCmd(cmd, timeoutMs = 15000)
        if (!result.success) {
            logger.error { "Failed to get processes: ${result.output}" }
            return emptyList()
        }
        return ProcessUtils.getFilteredProcesses(result.output)
    }

    companion object {
        fun onScreenShotFinished(code: String) {
            val logger = AppLogger.getLogger(AdbExecutor::class.java)
            if (code == "0") {
                logger.info { "截图已成功捕获！" }
            } else {
                logger.error { "截图捕获失败。" }
            }
        }
    }
}
