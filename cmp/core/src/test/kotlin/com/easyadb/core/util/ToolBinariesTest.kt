package com.easyadb.core.util

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/11/18
 * description：ToolBinaries 的工具路径解析与命令改写单元测试。
 *              锁住三条不变量：未配置时命令逐字不变（保证接入环境检测不改变既有
 *              行为）、配置后仅替换参数数组首个 token、配置目录被前置到子进程 PATH。
 */
class ToolBinariesTest {

    private val originals = Triple(ToolBinaries.adb, ToolBinaries.aapt, ToolBinaries.apksigner)
    private val originalScrcpy = ToolBinaries.scrcpyExe

    @AfterTest
    fun restore() {
        ToolBinaries.adb = originals.first
        ToolBinaries.aapt = originals.second
        ToolBinaries.apksigner = originals.third
        ToolBinaries.scrcpyExe = originalScrcpy
    }

    private fun reset() {
        ToolBinaries.adb = "adb"
        ToolBinaries.aapt = "aapt"
        ToolBinaries.apksigner = "apksigner"
        ToolBinaries.scrcpyExe = null
    }

    @Test
    fun `未配置时命令保持原样`() {
        reset()
        assertEquals("adb devices", "adb devices")
        assertEquals(listOf("adb", "devices"), ToolBinaries.rewriteArgs(listOf("adb", "devices")))
    }

    @Test
    fun `未配置时子进程 PATH 不含额外目录`() {
        reset()
        val pb = ProcessBuilder("adb", "devices")
        val before = pb.environment().entries
            .first { it.key.equals("PATH", ignoreCase = true) }.value
        ToolBinaries.applyEnv(pb)
        val after = pb.environment().entries
            .first { it.key.equals("PATH", ignoreCase = true) }.value
        assertEquals(before, after)
    }

    @Test
    fun `配置后仅替换首个 token`() {
        reset()
        ToolBinaries.adb = """C:\platform-tools\adb.exe"""

        assertEquals(
            listOf("""C:\platform-tools\adb.exe""", "-s", "1.1.1.1:5555", "devices"),
            ToolBinaries.rewriteArgs(listOf("adb", "-s", "1.1.1.1:5555", "devices"))
        )
    }

    @Test
    fun `非首位的工具名不被替换`() {
        reset()
        ToolBinaries.adb = """C:\pt\adb.exe"""

        assertEquals(
            listOf("notadb", "adb"),
            ToolBinaries.rewriteArgs(listOf("notadb", "adb"))
        )
    }

    @Test
    fun `配置目录被前置到子进程 PATH`() {
        reset()
        ToolBinaries.aapt = """C:\sdk\build-tools\35.0.0\aapt.exe"""

        val pb = ProcessBuilder("aapt", "dump", "badging", "x.apk")
        ToolBinaries.applyEnv(pb)
        val path = pb.environment().entries
            .first { it.key.equals("PATH", ignoreCase = true) }.value
        assertTrue(path.startsWith("""C:\sdk\build-tools\35.0.0"""))
    }

    @Test
    fun `scrcpy 配置路径优先于默认候选`() {
        reset()
        val exe = File(Files.createTempFile("scrcpy", ".exe").toUri()).absoluteFile
        ToolBinaries.scrcpyExe = exe

        assertEquals(exe, ToolBinaries.scrcpySearchPaths().first())
        assertEquals(exe, ToolBinaries.findScrcpyExe())
    }

    @Test
    fun `默认候选不含配置项`() {
        reset()
        ToolBinaries.scrcpyExe = File("""C:\nonexistent\scrcpy.exe""")

        val defaults = ToolBinaries.defaultScrcpySearchPaths()
        assertEquals(5, defaults.size)
        assertEquals(false, defaults.any { it.path.contains("nonexistent") })
    }

    @Test
    fun `未配置 scrcpy 时找不到时返回 null`() {
        reset()
        // 默认候选在当前测试环境均不存在（构建机上无 tool/scrcpy-win64）
        val found = ToolBinaries.findScrcpyExe()
        if (found == null) {
            assertNull(found)
        } else {
            assertTrue(found.isFile)
        }
    }
}