package com.easyadb.core.log

import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWong
 * date：2026/12/12
 * description：RollingFileHandler 保留期清理（SP-9007）单测——清理只依据文件名
 *              中的日期，故无需伪造 mtime，直接以 `log_日期.log`（含 .N 备份）
 *              命名建文件即可。验证边界口径：第 N 天保留、第 N+1 天删除、备份
 *              同删、非日志命名文件不动、retentionDays<=0 关闭清理。
 */
class RollingFileHandlerTest {

    private val tmp = File(System.getProperty("java.io.tmpdir"), "rolling-cleanup-test-${System.nanoTime()}")

    private fun touch(name: String): File = File(tmp, name).apply { writeText("x") }

    private fun dayFileName(daysAgo: Int, suffix: String = ""): String {
        val d = LocalDate.now().minusDays(daysAgo.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
        return "log_$d.log$suffix"
    }

    private fun newHandler(retentionDays: Int): RollingFileHandler =
        RollingFileHandler(basePath = tmp.absolutePath, maxBytes = 1024, backupCount = 3, retentionDays = retentionDays)

    @AfterTest
    fun tearDown() {
        tmp.deleteRecursively()
    }

    @Test
    fun `超期日志与备份删除_边界内保留_非日志文件不动`() {
        tmp.mkdirs()
        val keepAt30 = touch(dayFileName(30))
        val keepAt30Backup = touch(dayFileName(30, ".1"))
        val dropAt31 = touch(dayFileName(31))
        val dropAt31Backup = touch(dayFileName(31, ".2"))
        val foreignFile = touch("easyadb.log")
        val handler = newHandler(retentionDays = 30)

        // 首次写入触发日期切换 → 执行一次清理
        handler.append("触发清理的首条日志")
        handler.close()

        assertTrue(keepAt30.exists(), "保留期内（第 30 天）文件应保留")
        assertTrue(keepAt30Backup.exists(), "保留期内的 .N 备份应保留")
        assertFalse(dropAt31.exists(), "超期（第 31 天）文件应删除")
        assertFalse(dropAt31Backup.exists(), "超期的 .N 备份应删除")
        assertTrue(foreignFile.exists(), "非 log_日期.log 命名的文件不应被清理")
    }

    @Test
    fun `retentionDays 小于等于零时关闭清理`() {
        tmp.mkdirs()
        val ancient = touch(dayFileName(3650))
        val handler = newHandler(retentionDays = 0)

        handler.append("关闭清理时仍正常落盘")
        handler.close()

        assertTrue(ancient.exists(), "retentionDays<=0 时超期文件应保留")
    }
}
