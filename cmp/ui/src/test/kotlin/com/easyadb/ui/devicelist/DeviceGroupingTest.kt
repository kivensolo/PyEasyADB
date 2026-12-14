package com.easyadb.ui.devicelist

import com.easyadb.core.database.DeviceRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/12/14
 * description：设备列表分组折叠（SP-1002）纯逻辑测试：分组界值、组内排序、
 *              旧库无时间戳口径、新连接置顶、空组不产生。时钟以 [now] 参数注入，无 flaky。
 */
class DeviceGroupingTest {

    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    private fun record(ip: String, count: Int, daysAgo: Long?): DeviceRecord =
        DeviceRecord(ip = ip, connectCount = count, lastUsedAt = daysAgo?.let { now - it * day } ?: 0L)

    private fun groupOf(groups: List<DeviceGroup>, kind: DeviceGroupKind) = groups.firstOrNull { it.kind == kind }
    private fun ips(g: DeviceGroup?) = g?.cards?.map { it.record.ip }

    @Test
    fun `lastUsedDays 无时间戳视为很久以前`() {
        assertEquals(Int.MAX_VALUE, lastUsedDays(0L, now))
        assertEquals(Int.MAX_VALUE, lastUsedDays(-1L, now))
        assertEquals(0, lastUsedDays(now, now))
    }

    @Test
    fun `界值 9 天归最近 10 天归其余`() {
        val groups = buildDeviceGroups(
            listOf(record("nine", 5, 9), record("ten", 5, 10)),
            emptyList(),
            10,
            now
        )
        assertEquals(listOf("nine"), ips(groupOf(groups, DeviceGroupKind.RECENT)))
        assertEquals(listOf("ten"), ips(groupOf(groups, DeviceGroupKind.OTHER)))
    }

    @Test
    fun `新连接设备落最近使用组首位`() {
        val groups = buildDeviceGroups(
            listOf(record("old-hit", 100, 30), record("fresh", 1, 0), record("recent2", 3, 2)),
            emptyList(),
            10,
            now
        )
        assertEquals(listOf("fresh", "recent2"), ips(groupOf(groups, DeviceGroupKind.RECENT)), "新连接(last=0)应排最近组首位")
        assertEquals(listOf("old-hit"), ips(groupOf(groups, DeviceGroupKind.OTHER)))
    }

    @Test
    fun `最近组同天按次数降序`() {
        val groups = buildDeviceGroups(
            listOf(record("same-a", 2, 1), record("same-b", 9, 1)),
            emptyList(),
            10,
            now
        )
        assertEquals(listOf("same-b", "same-a"), ips(groupOf(groups, DeviceGroupKind.RECENT)))
    }

    @Test
    fun `旧库无时间戳全部归其余设备并按次数降序`() {
        val groups = buildDeviceGroups(
            listOf(record("low", 5, null), record("high", 50, null), record("mid", 20, null)),
            emptyList(),
            10,
            now
        )
        assertNull(groupOf(groups, DeviceGroupKind.RECENT), "无时间戳不应进最近组")
        assertEquals(listOf("high", "mid", "low"), ips(groupOf(groups, DeviceGroupKind.OTHER)))
    }

    @Test
    fun `空组不产生`() {
        val groups = buildDeviceGroups(listOf(record("only-recent", 1, 0)), emptyList(), 10, now)
        assertEquals(1, groups.size)
        assertEquals(DeviceGroupKind.RECENT, groups[0].kind)
    }

    @Test
    fun `空设备列表返回空分组`() {
        assertTrue(buildDeviceGroups(emptyList(), emptyList(), 10, now).isEmpty())
    }
}
