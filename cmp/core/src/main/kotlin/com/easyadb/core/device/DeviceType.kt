package com.easyadb.core.device

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/12/14
 * description：设备类型判定（SP-1003）——TV / 手机 / 平板三类，用于设备卡类型图标。
 *              判定为纯函数五级判定链，输入全部来自 getprop 与 wm size 的原始输出：
 *              ① ro.build.characteristics 标准标记 → ② 型号（model）关键词 →
 *              ③ 品牌（brand）/厂商（manufacturer）关键词与 TV 厂商白名单 →
 *              ④ 分辨率兜底（部分 TV 不按标准写 characteristics，用竖屏/横屏区分：
 *                 竖屏=手机、横屏宽高比 ≥1.7≈16:9=TV、其余横屏=平板）→
 *              ⑤ 默认手机。各级失败安全：留空/解析不出均落下一级。
 */
enum class DeviceType {
    TV,
    PHONE,
    PAD;

    companion object {
        /** DB device_type 列的名称反解析（空串/未知值 → null，UI 按「未知」渲染显示器图标） */
        fun fromName(name: String?): DeviceType? =
            entries.firstOrNull { it.name == name }
    }
}

// ── 关键词表（统一小写匹配；来源：常见 TV 盒子/平板的 ro.product.* 命名习惯） ──

/** characteristics 中的标准标记（ro.build.characteristics，逗号分隔多值） */
private const val CHARACTERISTICS_TV = "tv,television,box,stb,droidlogic"
private const val CHARACTERISTICS_PAD = "tablet,pad"

/** 型号关键词：TV/盒子类（如 VIDAA_TV、MiBox3、BRAVIA、MStar OTT） */
private const val MODEL_TV = "tv,box,stb,ott,bravia,droidlogic,projector,投影,电视,盒子"
/** 型号关键词：平板类（如 Pad_6、MiPad、Galaxy Tab、SM-T5xx） */
private const val MODEL_PAD = "pad,tab,平板"

/** TV 厂商白名单（品牌/厂商几乎只出 TV 的厂商；手机/平板厂商不收录避免误判） */
private const val TV_BRANDS = "hisense,vidaa,skyworth,coocaa,konka,changhong,tcl,sharp,philips,panasonic,toshiba,vizio,roku,bravia,amlogic,rockchip"

private fun String.matchesAny(csv: String): Boolean {
    val lower = lowercase()
    return csv.split(',').any { it.isNotEmpty() && lower.contains(it) }
}

/**
 * 前三级判定（characteristics → 型号 → 品牌/厂商）。全部未命中返回 null，
 * 由调用方决定是否追加分辨率兜底（避免给每台设备多发一次 wm size 调用）。
 */
internal fun detectDeviceTypeFromProps(
    characteristics: String,
    model: String,
    brand: String,
    manufacturer: String
): DeviceType? {
    // ① characteristics 是官方语义标记，优先级最高
    if (characteristics.matchesAny(CHARACTERISTICS_TV)) return DeviceType.TV
    if (characteristics.matchesAny(CHARACTERISTICS_PAD)) return DeviceType.PAD

    // ② 型号关键词（model 命名最能区分 TV 盒子与平板）
    if (model.matchesAny(MODEL_TV)) return DeviceType.TV
    if (model.matchesAny(MODEL_PAD)) return DeviceType.PAD

    // ③ 品牌/厂商关键词 + TV 厂商白名单（部分盒子 brand 为空，靠 manufacturer 兜）
    if (brand.matchesAny(MODEL_TV) || manufacturer.matchesAny(MODEL_TV)) return DeviceType.TV
    if (brand.matchesAny(TV_BRANDS) || manufacturer.matchesAny(TV_BRANDS)) return DeviceType.TV
    return null
}

/**
 * ④ 分辨率兜底判定（wm size 的宽高，**保留原始方向语义**）。wm size 报告的是
 * 设备自然方向分辨率：手机天然竖屏（如 1080x2340）、TV 天然横屏（如 1920x1080），
 * 因此高 > 宽 = 竖屏 = 手机；宽 ≥ 高 = 横屏，再按宽高比细分：
 * ≥1.7（≈16:9 及更宽，TV/盒子面板比例）= TV，其余（4:3 / 16:10 横板）= 平板。
 * 注意不可对宽高取 max/min 归一化——那会丢掉方向信息，把竖屏长手机误判成 TV。
 * 宽高非正值返回 null（无有效分辨率）。
 */
internal fun detectDeviceTypeFromResolution(screenWidth: Int, screenHeight: Int): DeviceType? {
    if (screenWidth <= 0 || screenHeight <= 0) return null
    if (screenHeight > screenWidth) return DeviceType.PHONE
    val aspect = screenWidth.toDouble() / screenHeight
    // 正方形（宽=高，折叠屏展开态）aspect=1.0，落平板分支
    return if (aspect >= 1.7) DeviceType.TV else DeviceType.PAD
}

/**
 * 全量判定（①→⑤）。任一输入留空即跳过该级；最终兜底 [DeviceType.PHONE]
 * （宁可画手机也不画错 TV）。
 */
internal fun detectDeviceType(
    characteristics: String = "",
    model: String = "",
    brand: String = "",
    manufacturer: String = "",
    screenWidth: Int = 0,
    screenHeight: Int = 0
): DeviceType =
    detectDeviceTypeFromProps(characteristics, model, brand, manufacturer)
        ?: detectDeviceTypeFromResolution(screenWidth, screenHeight)
        ?: DeviceType.PHONE

/**
 * 解析 `adb shell wm size` 输出为 (宽, 高)。
 * 输出形如 “Physical size: 1920x1080”，改过分辨率时另有 “Override size: …” 行
 * （与 Main.kt 镜像分辨率徽标 parseWmSize 同口径，此处独立实现避免 core 依赖 desktop）。
 * 解析失败返回 null。
 */
internal fun parseWmSize(output: String): Pair<Int, Int>? {
    val match = Regex("Override size:\\s*(\\d+)x(\\d+)").find(output)
        ?: Regex("Physical size:\\s*(\\d+)x(\\d+)").find(output)
        ?: return null
    val w = match.groupValues[1].toIntOrNull() ?: return null
    val h = match.groupValues[2].toIntOrNull() ?: return null
    return w to h
}
