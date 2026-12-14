package com.easyadb.core.device

import com.easyadb.core.log.AppLogger
import com.easyadb.core.util.ExecUtils

/**
 * Copyright (c) 2026, 北京视达科科技有限责任公司 All rights reserved.
 * author：ZekeWang
 * date：2026/10/9
 * description：设备属性查询器——为设备卡片提供 Android 版本号等附加信息与设备类型。
 *              设备上线后异步执行 getprop 查询，结果由宿主缓存（内存 Map +
 *              device 表 device_info/device_type 持久化，离线/重启后回显），查询
 *              失败返回 null（UI 侧降级为只显示 IP）。类型判定走五级判定链
 *              （DeviceType.kt）：characteristics → 型号 → 品牌/厂商 → 分辨率兜底
 *              → 默认手机；仅当属性三级都未命中时才补发一次 wm size 查分辨率。
 */

/** getprop + wm size 查询结果：展示标签（「型号(版本)，API 级别」）+ 设备类型 */
data class DeviceProps(
    val displayInfo: String,
    val type: DeviceType
)

class DevicePropFetcher {

    private val logger = AppLogger.getLogger(DevicePropFetcher::class.java)

    /**
     * 查询设备展示标签与设备类型（SP-1003）。
     *
     * 一次 `getprop`（全量属性）后本地解析，而非多次单键查询或 `&&` 拼接——
     * ExecUtils 在 Windows 走 `cmd.exe /c`，拼接命令的引号/元字符会被 cmd 二次解释，不可靠。
     * 展示标签取 ro.build.version.release / ro.product.model / ro.build.version.sdk；
     * 类型判定取 ro.build.characteristics / ro.product.model / ro.product.brand /
     * ro.product.manufacturer，均未命中时补发一次 `wm size` 查分辨率兜底。
     *
     * @param deviceIp 设备地址（ip:port）
     * @return 展示标签与类型；getprop 查询失败或版本号缺失返回 null
     */
    suspend fun fetchDeviceProps(deviceIp: String): DeviceProps? {
        return try {
            val result = ExecUtils.execCmd("adb -s $deviceIp shell getprop", timeoutMs = 8000)
            if (!result.success) {
                logger.warn { "[DeviceProp] fetchDeviceProps failed for $deviceIp: ${result.output.take(100)}" }
                return null
            }
            val props = parseProps(result.output)
            val release = props["ro.build.version.release"]?.trim().orEmpty()
            if (release.isEmpty()) {
                logger.warn { "[DeviceProp] release prop missing for $deviceIp" }
                return null
            }
            val model = props["ro.product.model"]?.trim().orEmpty()
            val core = if (model.isEmpty()) release else "$model($release)"
            val sdk = props["ro.build.version.sdk"]?.trim().orEmpty()
            val displayInfo = if (sdk.isEmpty()) core else "$core，API $sdk"

            val type = detectDeviceTypeFromProps(
                characteristics = props["ro.build.characteristics"]?.trim().orEmpty(),
                model = model,
                brand = props["ro.product.brand"]?.trim().orEmpty(),
                manufacturer = props["ro.product.manufacturer"]?.trim().orEmpty()
            ) ?: fetchScreenSize(deviceIp).let { (w, h) ->
                detectDeviceTypeFromResolution(w, h)
            } ?: DeviceType.PHONE

            DeviceProps(displayInfo = displayInfo, type = type)
        } catch (e: Exception) {
            logger.error { "[DeviceProp] fetchDeviceProps error for $deviceIp: ${e.message}" }
            null
        }
    }

    /**
     * 查询设备展示标签：「名称(版本)，API 级别」，如 "VIDAA_TV(8.0.0)，API 26"。
     * 内部委托 [fetchDeviceProps]（类型一并算出但丢弃），保持既有调用方与日志口径。
     */
    suspend fun fetchDisplayInfo(deviceIp: String): String? =
        fetchDeviceProps(deviceIp)?.displayInfo

    /** `wm size` 查询屏幕分辨率，失败/解析不出返回 (0, 0)（分辨率兜底跳过）。 */
    private suspend fun fetchScreenSize(deviceIp: String): Pair<Int, Int> {
        return try {
            val result = ExecUtils.execCmd("adb -s $deviceIp shell wm size", timeoutMs = 4000)
            if (!result.success) {
                logger.warn { "[DeviceProp] wm size failed for $deviceIp: ${result.output.take(100)}" }
                return 0 to 0
            }
            parseWmSize(result.output) ?: run {
                logger.warn { "[DeviceProp] wm size unparsable for $deviceIp" }
                0 to 0
            }
        } catch (e: Exception) {
            logger.error { "[DeviceProp] wm size error for $deviceIp: ${e.message}" }
            0 to 0
        }
    }

    /** 解析 getprop 全量输出：每行 `[key]: [value]`（adb 统一格式）。 */
    private fun parseProps(output: String): Map<String, String> {
        val props = mutableMapOf<String, String>()
        val regex = Regex("""^\[(.+?)]:\s*\[(.*)]\s*$""")
        for (line in output.lines()) {
            regex.find(line.trim())?.let { m ->
                props[m.groupValues[1]] = m.groupValues[2]
            }
        }
        return props
    }
}
