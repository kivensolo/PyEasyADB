package com.easyadb.core.device

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/12/14
 * description：设备类型判定（SP-1003）单元测试——锁定五级判定链每一级的
 *              优先级与兜底行为：characteristics → 型号关键词 → 品牌/厂商 →
 *              分辨率兜底（原始方向语义）→ 默认手机；纯函数入参注入，不起子进程。
 */
class DeviceTypeTest {

    // ── ① characteristics ──

    @Test
    fun `characteristics 含 tv 判 TV`() {
        assertEquals(DeviceType.TV, detectDeviceType(characteristics = "tv"))
        assertEquals(DeviceType.TV, detectDeviceType(characteristics = "default,tv"))
    }

    @Test
    fun `characteristics 含 tablet 判 PAD`() {
        assertEquals(DeviceType.PAD, detectDeviceType(characteristics = "default,tablet"))
    }

    @Test
    fun `characteristics 优先级高于型号`() {
        // characteristics 明确写 tablet 时，型号即使带 TV 字样也以 characteristics 为准
        assertEquals(DeviceType.PAD, detectDeviceType(characteristics = "tablet", model = "MyTV"))
    }

    // ── ② 型号关键词 ──

    @Test
    fun `型号含 TV 或 BOX 判 TV`() {
        assertEquals(DeviceType.TV, detectDeviceType(model = "VIDAA_TV"))
        assertEquals(DeviceType.TV, detectDeviceType(model = "MiBox_3"))
        assertEquals(DeviceType.TV, detectDeviceType(model = "BRAVIA 4K GB"))
    }

    @Test
    fun `型号含 pad 或 tab 判 PAD`() {
        assertEquals(DeviceType.PAD, detectDeviceType(model = "Pad_6"))
        assertEquals(DeviceType.PAD, detectDeviceType(model = "MiPad 4"))
        assertEquals(DeviceType.PAD, detectDeviceType(model = "Galaxy Tab S7"))
    }

    @Test
    fun `关键词大小写不敏感`() {
        assertEquals(DeviceType.TV, detectDeviceType(model = "videostrong_tv"))
        assertEquals(DeviceType.PAD, detectDeviceType(model = "SM-PAD"))
    }

    // ── ③ 品牌/厂商 ──

    @Test
    fun `TV 厂商白名单判 TV`() {
        assertEquals(DeviceType.TV, detectDeviceType(brand = "Hisense"))
        assertEquals(DeviceType.TV, detectDeviceType(manufacturer = "Skyworth"))
        assertEquals(DeviceType.TV, detectDeviceType(manufacturer = "VIDAA"))
    }

    @Test
    fun `普通手机厂商不判 TV`() {
        // 非 TV 白名单厂商：小米/华为手机走不到品牌级，落默认手机
        assertEquals(DeviceType.PHONE, detectDeviceType(brand = "Xiaomi", manufacturer = "Xiaomi"))
        assertEquals(DeviceType.PHONE, detectDeviceType(brand = "HUAWEI", manufacturer = "HUAWEI"))
    }

    // ── ④ 分辨率兜底 ──

    @Test
    fun `分辨率竖屏判手机`() {
        // 1080x2340 长竖屏手机——必须判 PHONE（不可被宽高比归一化误判为 TV）
        assertEquals(DeviceType.PHONE, detectDeviceTypeFromResolution(1080, 2340))
        assertEquals(DeviceType.PHONE, detectDeviceTypeFromResolution(720, 1280))
    }

    @Test
    fun `分辨率横屏 16比9 判 TV`() {
        assertEquals(DeviceType.TV, detectDeviceTypeFromResolution(1920, 1080))
        assertEquals(DeviceType.TV, detectDeviceTypeFromResolution(3840, 2160))
    }

    @Test
    fun `分辨率横屏非宽屏判 PAD`() {
        assertEquals(DeviceType.PAD, detectDeviceTypeFromResolution(1024, 768))
        assertEquals(DeviceType.PAD, detectDeviceTypeFromResolution(1280, 800))
        // 正方形（折叠屏展开态）不满足宽屏比例，归平板
        assertEquals(DeviceType.PAD, detectDeviceTypeFromResolution(1080, 1080))
    }

    @Test
    fun `分辨率无效返回 null`() {
        assertNull(detectDeviceTypeFromResolution(0, 0))
        assertNull(detectDeviceTypeFromResolution(-1, 1080))
    }

    @Test
    fun `属性级全未命中时走分辨率兜底`() {
        // 无 characteristics、无关键词型号、无白名单厂商 → 分辨率 1920x1080 → TV
        assertEquals(
            DeviceType.TV,
            detectDeviceType(
                model = "Generic_Device",
                brand = "Generic",
                manufacturer = "Generic",
                screenWidth = 1920,
                screenHeight = 1080
            )
        )
    }

    @Test
    fun `属性级命中时分辨率不参与`() {
        // 型号已判平板，即使分辨率是 16:9 也不改判 TV
        assertEquals(
            DeviceType.PAD,
            detectDeviceType(model = "Pad_6", screenWidth = 1920, screenHeight = 1080)
        )
    }

    // ── ⑤ 默认 ──

    @Test
    fun `全空输入默认手机`() {
        assertEquals(DeviceType.PHONE, detectDeviceType())
    }

    @Test
    fun `属性级未命中且无分辨率默认手机`() {
        assertEquals(DeviceType.PHONE, detectDeviceType(model = "Unknown"))
    }

    // ── wm size 解析 ──

    @Test
    fun `wm size 解析 Physical 与 Override 优先`() {
        assertEquals(1920 to 1080, parseWmSize("Physical size: 1920x1080"))
        assertEquals(
            1280 to 720,
            parseWmSize("Physical size: 1920x1080\nOverride size: 1280x720")
        )
    }

    @Test
    fun `wm size 无法解析返回 null`() {
        assertNull(parseWmSize(""))
        assertNull(parseWmSize("garbage output"))
    }

    // ── DB 名称反解析 ──

    @Test
    fun `DeviceType fromName 反解析`() {
        assertEquals(DeviceType.TV, DeviceType.fromName("TV"))
        assertEquals(DeviceType.PHONE, DeviceType.fromName("PHONE"))
        assertEquals(DeviceType.PAD, DeviceType.fromName("PAD"))
        assertNull(DeviceType.fromName(""))
        assertNull(DeviceType.fromName(null))
        assertNull(DeviceType.fromName("UNKNOWN"))
    }
}
