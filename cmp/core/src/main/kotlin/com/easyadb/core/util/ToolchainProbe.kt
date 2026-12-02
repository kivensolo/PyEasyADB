package com.easyadb.core.util

import com.easyadb.core.config.AppPathsConfig
import java.io.File

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/11/18
 * description：基础依赖环境探测（platform-tools / build-tools / scrcpy）。
 *              为设置弹窗「运行环境」分组提供检测结果，并负责把用户配置的目录
 *              写回 [ToolBinaries]——配置失效时自动回落默认位置与 PATH，绝不因
 *              配置错误让功能整体不可用。
 *              查找优先级统一为：用户配置目录 → 应用数据目录默认安装位 → 系统 PATH。
 *              build-tools 额外支持用户选到 build-tools 根目录（含 35.0.0/ 等多版本
 *              子目录）的场景，自动取版本号最大的一个。
 */
object ToolchainProbe {

    /** 探测来源，UI 用于展示「自动检测/默认位置/PATH」口径 */
    enum class Source { CONFIGURED, DEFAULT_DIR, PATH, NONE }

    /** 单个可执行工具的探测结果（path 为 null 表示未找到） */
    data class ToolStatus(
        val label: String,
        val path: String?,
        val source: Source
    ) {
        val found: Boolean get() = path != null
    }

    /** 一次完整探测的结果（adb / build-tools 两项 / scrcpy） */
    data class Report(
        val adb: ToolStatus,
        val aapt: ToolStatus,
        val apksigner: ToolStatus,
        val scrcpy: ToolStatus
    )

    private val ADB_NAMES = listOf("adb.exe", "adb")
    private val AAPT_NAMES = listOf("aapt.exe", "aapt")
    private val APKSIGNER_NAMES = listOf("apksigner.bat", "apksigner")

    /**
     * 探测三项依赖并返回结果。纯文件系统查找 + PATH 目录扫描，
     * 不启动子进程（避免探测时闪控制台窗口 / 阻塞 EDT）。调用方应放在 IO 线程。
     */
    fun probe(platformToolsDir: String, buildToolsDir: String, scrcpyDir: String): Report {
        val adbFile = resolvePlatformTools(platformToolsDir)
        val aaptFile = resolveBuildTools(buildToolsDir, AAPT_NAMES)
        val signerFile = resolveBuildTools(buildToolsDir, APKSIGNER_NAMES)
        val scrcpyFile = resolveScrcpy(scrcpyDir)
        return Report(
            adb = status("adb", adbFile, platformToolsDir, AppPathsConfig.platformToolsPath),
            aapt = status("aapt", aaptFile, buildToolsDir, ""),
            apksigner = status("apksigner", signerFile, buildToolsDir, ""),
            scrcpy = status("scrcpy", scrcpyFile, scrcpyDir, AppPathsConfig.scrcpyPath)
        )
    }

    /**
     * 把用户配置的目录写入 [ToolBinaries]（后续所有命令改走绝对路径）。
     * 配置无效 / 未配置时回落裸工具名，保持「走系统 PATH」的原有行为。
     */
    fun applyConfiguration(platformToolsDir: String, buildToolsDir: String, scrcpyDir: String) {
        val report = probe(platformToolsDir, buildToolsDir, scrcpyDir)
        ToolBinaries.adb = report.adb.path ?: "adb"
        ToolBinaries.aapt = report.aapt.path ?: "aapt"
        ToolBinaries.apksigner = report.apksigner.path ?: "apksigner"
        ToolBinaries.scrcpyExe = report.scrcpy.path?.let { File(it) }
    }

    /** 配置目录 → ToolStatus（来源标记：配置命中 / 默认位命中 / PATH 命中 / 未找到） */
    private fun status(
        label: String,
        file: File?,
        configuredDir: String,
        defaultDir: String
    ): ToolStatus {
        val path = file?.absolutePath
        val source = when {
            path == null -> Source.NONE
            configuredDir.isNotBlank() && path.startsWith(File(configuredDir).absolutePath) ->
                Source.CONFIGURED
            defaultDir.isNotBlank() && path.startsWith(File(defaultDir).absolutePath) ->
                Source.DEFAULT_DIR
            else -> Source.PATH
        }
        return ToolStatus(label, path, source)
    }

    /** platform-tools：配置目录 → 目录下一层 platform-tools → 数据目录默认位 → PATH */
    private fun resolvePlatformTools(configuredDir: String): File? {
        if (configuredDir.isNotBlank()) {
            val dir = File(configuredDir)
            pick(dir, ADB_NAMES)?.let { return it }
            File(dir, "platform-tools").let { nested -> pick(nested, ADB_NAMES)?.let { return it } }
        }
        pick(File(AppPathsConfig.platformToolsPath), ADB_NAMES)?.let { return it }
        return findOnPath(ADB_NAMES)
    }

    /**
     * build-tools：配置目录自身 → 其 `build-tools` 子目录下的版本目录 → 自身下的版本目录 → PATH。
     * 后两级都取版本号最大的一个，覆盖用户选「SDK 根目录」与「build-tools 根目录」两种习惯。
     */
    private fun resolveBuildTools(configuredDir: String, names: List<String>): File? {
        if (configuredDir.isNotBlank()) {
            val dir = File(configuredDir)
            pick(dir, names)?.let { return it }
            pickLatestVersionDir(File(dir, "build-tools"), names)?.let { return it }
            pickLatestVersionDir(dir, names)?.let { return it }
        }
        return findOnPath(names)
    }

    /**
     * scrcpy：配置目录（或其下一层 scrcpy-win64）→ 默认候选位。
     * 回退只查 [ToolBinaries.defaultScrcpySearchPaths]（不含配置项），
     * 否则上一次配置留下的 [ToolBinaries.scrcpyExe] 会自反馈，让「已清除」
     * 的配置看起来仍然命中。
     */
    private fun resolveScrcpy(configuredDir: String): File? {
        if (configuredDir.isNotBlank()) {
            val dir = File(configuredDir)
            // 允许直接选中 scrcpy.exe 所在目录之外的场景：配置值本身即 exe 路径
            dir.takeIf { it.isFile && it.name.equals("scrcpy.exe", ignoreCase = true) }
                ?.let { return it }
            pick(dir, listOf("scrcpy.exe"))?.let { return it }
            File(dir, "scrcpy-win64").let { nested ->
                pick(nested, listOf("scrcpy.exe"))?.let { return it }
            }
        }
        return ToolBinaries.defaultScrcpySearchPaths().firstOrNull { it.isFile }
    }

    private fun pick(dir: File, names: List<String>): File? =
        names.asSequence().map { File(dir, it) }.firstOrNull { it.isFile }

    /** 版本子目录取最大版本号（目录名按点分段补零后作可排序键） */
    private fun pickLatestVersionDir(base: File, names: List<String>): File? =
        base.listFiles { f -> f.isDirectory && names.any { File(f, it).isFile } }
            ?.maxByOrNull { versionSortKey(it.name) }

    private fun versionSortKey(name: String): String =
        name.split('.').joinToString(".") { it.padStart(4, '0') }

    /** PATH 环境变量逐目录查找（大小写按 Windows 习惯不敏感，交给 File 处理） */
    private fun findOnPath(names: List<String>): File? {
        val rawPath = System.getenv("PATH") ?: return null
        for (entry in rawPath.split(File.pathSeparatorChar)) {
            val dirName = entry.trim().trim('"')
            if (dirName.isBlank()) continue
            val dir = File(dirName)
            if (!dir.isDirectory) continue
            names.forEach { name -> File(dir, name).takeIf { it.isFile }?.let { return it } }
        }
        return null
    }
}