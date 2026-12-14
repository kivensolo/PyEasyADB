package com.easyadb.core.database

data class DeviceRecord(
    val ip: String,
    val port: String = "0",
    val alias: String = "",
    val deviceInfo: String = "",
    val active: Int = 0,
    /** 连接次数（使用率）：每次连接成功 +1，设备列表按此降序排列 */
    val connectCount: Int = 0,
    /** 上次连接成功的 Unix 毫秒时间戳（0 = 从未连接 / 旧库迁移前的记录；SP-1002） */
    val lastUsedAt: Long = 0L,
    /**
     * 设备类型（SP-1003，DeviceType.name：TV / PHONE / PAD；空串 = 未识别，
     * UI 按「未知」渲染显示器图标——旧库迁移前的记录即此状态）
     */
    val deviceType: String = ""
)
