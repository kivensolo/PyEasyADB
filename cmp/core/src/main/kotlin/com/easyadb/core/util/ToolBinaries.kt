package com.easyadb.core.util

import com.easyadb.core.config.AppPathsConfig
import java.io.File

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/11/18
 * description：外部工具（adb / aapt / apksigner / scrcpy）的定位与命令改写收口。
 *              默认全部为裸工具名，交由系统 PATH 查找——与接入本机制前的行为逐字等价；
 *              用户在设置「运行环境」指定目录后，宿主把可执行文件绝对路径写入此处。
 *              生效方式分两种：
 *              1. 走 shell 的命令（`cmd.exe /c`）：不改命令字符串，改为把工具所在目录
 *                 前置到子进程 PATH（同 Python 版 `addEnvVariable` 口径）——避免绝对路径
 *                 含空格时与 cmd 的引号剥离规则打架；
 *              2. 参数数组直启（ProcessBuilder）：把首个工具 token 替换为绝对路径，
 *                 ProcessBuilder 自身按参数边界处理空格，无需转义。
 *              scrcpy 额外承担候选路径枚举（设置项 → 数据目录 → 运行目录相对路径），
 *              作为 ScrcpyLauncher 与设置页环境检测的单一事实来源。
 */
object ToolBinaries {

    /** adb 可执行文件（裸名 "adb" = 走 PATH，或绝对路径） */
    @Volatile
    var adb: String = "adb"
        set(value) {
            field = value.ifBlank { "adb" }
        }

    /** aapt 可执行文件（build-tools，裸名 = 走 PATH） */
    @Volatile
    var aapt: String = "aapt"
        set(value) {
            field = value.ifBlank { "aapt" }
        }

    /** apksigner 可执行文件（build-tools，裸名 = 走 PATH） */
    @Volatile
    var apksigner: String = "apksigner"
        set(value) {
            field = value.ifBlank { "apksigner" }
        }

    /** 设置中指定的 scrcpy.exe；null = 未配置，走默认候选搜索 */
    @Volatile
    var scrcpyExe: File? = null

    /**
     * 默认 scrcpy 候选路径（不含设置项，供探测读取，避免配置变更后的旧值自反馈）：
     * 1. `{AppData}/tool/scrcpy-win64` —— AppPathsConfig.scrcpyPath（手动安装位）；
     * 2. `{AppData}/tools/scrcpy-win64` —— Python `Dependencies.ScrcpyChecker` 自动下载位；
     * 3. 运行目录相对 `tool/scrcpy-win64`，`../`、`../../` 两级覆盖开发期三种工作目录。
     */
    fun defaultScrcpySearchPaths(): List<File> = listOf(
        File(AppPathsConfig.scrcpyPath, "scrcpy.exe"),
        File(AppPathsConfig.toolsPath, "scrcpy-win64/scrcpy.exe"),
        File("tool/scrcpy-win64/scrcpy.exe"),
        File("../tool/scrcpy-win64/scrcpy.exe"),
        File("../../tool/scrcpy-win64/scrcpy.exe")
    )

    /** 实际候选路径：设置指定的 scrcpy.exe 置顶，其后为 [defaultScrcpySearchPaths] */
    fun scrcpySearchPaths(): List<File> = buildList {
        scrcpyExe?.let { add(it) }
        addAll(defaultScrcpySearchPaths())
    }

    /** 首个存在的 scrcpy.exe；全部未命中返回 null */
    fun findScrcpyExe(): File? = scrcpySearchPaths().firstOrNull { it.isFile }

    /**
     * 参数数组形态：首 token 命中工具名且已配置绝对路径时替换。
     * （无 shell 参与，绝对路径含空格由 ProcessBuilder 按参数边界处理）
     */
    fun rewriteArgs(args: List<String>): List<String> {
        val first = args.firstOrNull() ?: return args
        val resolved = resolvedName(first) ?: return args
        return if (resolved == first) args else listOf(resolved) + args.drop(1)
    }

    /**
     * shell 形态：把已配置工具所在目录前置到子进程 PATH，命令字符串一字不改。
     * 未配置任何目录时不动 PATH（与原行为完全一致）。
     */
    fun applyEnv(pb: ProcessBuilder) {
        val dirs = configuredDirs()
        if (dirs.isEmpty()) return
        runCatching {
            val env = pb.environment()
            val key = env.keys.firstOrNull { it.equals("PATH", ignoreCase = true) } ?: "PATH"
            val existing = env[key].orEmpty()
            env[key] = (dirs + listOf(existing)).filter { it.isNotBlank() }.joinToString(";")
        }
    }

    /** 已配置工具的父目录（去重、保持配置顺序），供 PATH 前置 */
    private fun configuredDirs(): List<String> =
        listOf(adb, aapt, apksigner)
            .filter { it != "adb" && it != "aapt" && it != "apksigner" }
            .mapNotNull { File(it).parent }
            .distinct()

    /** 工具名 → 当前生效的可执行名；非工具名返回 null */
    private fun resolvedName(token: String): String? = when (token) {
        "adb" -> adb
        "aapt" -> aapt
        "apksigner" -> apksigner
        else -> null
    }
}