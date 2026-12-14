package com.easyadb.core.database

import com.easyadb.core.config.AppPathsConfig
import com.easyadb.core.log.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.sql.DriverManager

/**
 * SQLite 数据库管理器。
 * 对应 Python 中的 DataBase.py（位于 src/）。
 * 表结构保持与 Python 一致（connect_count / last_used_at / device_type 为 CMP 版新增，旧库自动迁移补列）：
 *   device(ip VARCHAR(20) PK, port VARCHAR(10) DEFAULT 0, alias VARCHAR(50), device_info VARCHAR(50), active INTEGER DEFAULT 0, connect_count INTEGER DEFAULT 0, last_used_at INTEGER DEFAULT 0, device_type VARCHAR(10) DEFAULT '')
 *   package(name VARCHAR(50) PK)
 */
object DbManager {

    private val logger = AppLogger.getLogger(DbManager::class.java)
    private var connection: Connection? = null

    private val CREATE_DEVICE_TABLE = """
        CREATE TABLE IF NOT EXISTS device (
            ip VARCHAR(20) PRIMARY KEY,
            port VARCHAR(10) DEFAULT 0,
            alias VARCHAR(50),
            device_info VARCHAR(50),
            active INTEGER DEFAULT 0,
            connect_count INTEGER DEFAULT 0,
            last_used_at INTEGER DEFAULT 0,
            device_type VARCHAR(10) DEFAULT ''
        )
    """.trimIndent()

    private val CREATE_PACKAGE_TABLE = """
        CREATE TABLE IF NOT EXISTS package (
            name VARCHAR(50) PRIMARY KEY
        )
    """.trimIndent()

    suspend fun initialize(dbPath: String = AppPathsConfig.dbFile): DbResult<Unit> = withContext(Dispatchers.IO) {
        try {
            Class.forName("org.sqlite.JDBC")
            val conn = DriverManager.getConnection("jdbc:sqlite:$dbPath")
            connection = conn

            conn.createStatement().apply {
                execute(CREATE_DEVICE_TABLE)
                execute(CREATE_PACKAGE_TABLE)
                close()
            }

            // 旧库迁移：connect_count（使用率排序，CMP v2.0.0 新增）缺列则补
            val existingColumns = mutableListOf<String>()
            getConnection().createStatement().use { stmt ->
                stmt.executeQuery("PRAGMA table_info(device)").use { rs ->
                    while (rs.next()) existingColumns.add(rs.getString("name"))
                }
            }
            if ("connect_count" !in existingColumns) {
                conn.createStatement().use { stmt ->
                    stmt.execute("ALTER TABLE device ADD COLUMN connect_count INTEGER DEFAULT 0")
                }
                logger.info { "device table migrated: connect_count column added" }
            }
            // 旧库迁移：last_used_at（设备列表分组折叠，SP-1002 新增）缺列则补
            if ("last_used_at" !in existingColumns) {
                conn.createStatement().use { stmt ->
                    stmt.execute("ALTER TABLE device ADD COLUMN last_used_at INTEGER DEFAULT 0")
                }
                logger.info { "device table migrated: last_used_at column added" }
            }
            // 旧库迁移：device_type（设备卡类型图标，SP-1003 新增）缺列则补
            if ("device_type" !in existingColumns) {
                conn.createStatement().use { stmt ->
                    stmt.execute("ALTER TABLE device ADD COLUMN device_type VARCHAR(10) DEFAULT ''")
                }
                logger.info { "device table migrated: device_type column added" }
            }

            logger.info { "Database initialized at $dbPath" }
            DbResult(success = true, data = Unit)
        } catch (e: Exception) {
            logger.error { "Database initialization failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    private fun getConnection(): Connection =
        connection ?: throw IllegalStateException("Database not initialized")

    // ── 设备 CRUD ──

    suspend fun insertDevice(device: DeviceRecord): DbResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val sql = "INSERT OR REPLACE INTO device (ip, port, alias, device_info, active, connect_count, last_used_at, device_type) VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
            getConnection().prepareStatement(sql).use { stmt ->
                stmt.setString(1, device.ip)
                stmt.setString(2, device.port)
                stmt.setString(3, device.alias)
                stmt.setString(4, device.deviceInfo)
                stmt.setInt(5, device.active)
                stmt.setInt(6, device.connectCount)
                stmt.setLong(7, device.lastUsedAt)
                stmt.setString(8, device.deviceType)
                stmt.executeUpdate()
            }
            DbResult(success = true)
        } catch (e: Exception) {
            logger.error { "Insert device failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    /**
     * 更新设备属性信息（Android 版本等展示用缓存）。
     * 对应 Python DataBase.update_device_prop（Python 侧定义了但从未接线，CMP 补上）。
     */
    suspend fun updateDeviceInfo(ip: String, info: String): DbResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val sql = "UPDATE device SET device_info = ? WHERE ip = ?"
            getConnection().prepareStatement(sql).use { stmt ->
                stmt.setString(1, info)
                stmt.setString(2, ip)
                stmt.executeUpdate()
            }
            DbResult(success = true)
        } catch (e: Exception) {
            logger.error { "Update device_info failed for $ip: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    /**
     * 更新设备类型（SP-1003，DeviceType.name：TV / PHONE / PAD）。
     * 与 updateDeviceInfo 同口径：宿主持有内存缓存，DB 仅作离线/重启回显持久化。
     */
    suspend fun updateDeviceType(ip: String, type: String): DbResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val sql = "UPDATE device SET device_type = ? WHERE ip = ?"
            getConnection().prepareStatement(sql).use { stmt ->
                stmt.setString(1, type)
                stmt.setString(2, ip)
                stmt.executeUpdate()
            }
            DbResult(success = true)
        } catch (e: Exception) {
            logger.error { "Update device_type failed for $ip: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    suspend fun getAllDevices(): DbResult<List<DeviceRecord>> = withContext(Dispatchers.IO) {
        try {
            val sql = "SELECT ip, port, alias, device_info, active, connect_count, last_used_at, device_type FROM device"
            val stmt = getConnection().createStatement()
            val rs = stmt.executeQuery(sql)
            val devices = mutableListOf<DeviceRecord>()
            while (rs.next()) {
                devices.add(
                    DeviceRecord(
                        ip = rs.getString("ip"),
                        port = rs.getString("port"),
                        alias = rs.getString("alias") ?: "",
                        deviceInfo = rs.getString("device_info") ?: "",
                        active = rs.getInt("active"),
                        connectCount = rs.getInt("connect_count"),
                        lastUsedAt = rs.getLong("last_used_at"),
                        deviceType = rs.getString("device_type") ?: ""
                    )
                )
            }
            rs.close()
            stmt.close()
            DbResult(success = true, data = devices)
        } catch (e: Exception) {
            logger.error { "Get all devices failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    suspend fun getDevice(ip: String): DbResult<DeviceRecord?> = withContext(Dispatchers.IO) {
        try {
            val sql = "SELECT ip, port, alias, device_info, active, connect_count, last_used_at, device_type FROM device WHERE ip = ?"
            getConnection().prepareStatement(sql).use { stmt ->
                stmt.setString(1, ip)
                val rs = stmt.executeQuery()
                val device = if (rs.next()) {
                    DeviceRecord(
                        ip = rs.getString("ip"),
                        port = rs.getString("port"),
                        alias = rs.getString("alias") ?: "",
                        deviceInfo = rs.getString("device_info") ?: "",
                        active = rs.getInt("active"),
                        connectCount = rs.getInt("connect_count"),
                        lastUsedAt = rs.getLong("last_used_at"),
                        deviceType = rs.getString("device_type") ?: ""
                    )
                } else null
                rs.close()
                DbResult(success = true, data = device)
            }
        } catch (e: Exception) {
            logger.error { "Get device failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    /** 连接次数 +1（使用率统计，连接成功时调用；设备列表排序在下次启动生效） */
    suspend fun incrementDeviceConnectCount(ip: String): DbResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val sql = "UPDATE device SET connect_count = connect_count + 1 WHERE ip = ?"
            getConnection().prepareStatement(sql).use { stmt ->
                stmt.setString(1, ip)
                stmt.executeUpdate()
            }
            DbResult(success = true)
        } catch (e: Exception) {
            logger.error { "Increment connect count failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    /**
     * 记录一次连接成功（SP-1002）：连接次数 +1 并刷新上次使用时间。
     * 合并为一次写，替代双击连接分支的 [incrementDeviceConnectCount] 单点调用；
     * 设备列表分组在下次启动读库时生效（与既有「次数下次启动生效」口径一致）。
     */
    suspend fun touchDeviceLastUsed(ip: String, timestamp: Long = System.currentTimeMillis()): DbResult<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val sql = "UPDATE device SET connect_count = connect_count + 1, last_used_at = ? WHERE ip = ?"
                getConnection().prepareStatement(sql).use { stmt ->
                    stmt.setLong(1, timestamp)
                    stmt.setString(2, ip)
                    stmt.executeUpdate()
                }
                DbResult(success = true)
            } catch (e: Exception) {
                logger.error { "Touch last used failed for $ip: ${e.message}" }
                DbResult(success = false, error = e.message)
            }
        }

    suspend fun updateDeviceAlias(ip: String, alias: String): DbResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val sql = "UPDATE device SET alias = ? WHERE ip = ?"
            getConnection().prepareStatement(sql).use { stmt ->
                stmt.setString(1, alias)
                stmt.setString(2, ip)
                stmt.executeUpdate()
            }
            DbResult(success = true)
        } catch (e: Exception) {
            logger.error { "Update device alias failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    suspend fun setDeviceActive(ip: String, active: Int): DbResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val sql = "UPDATE device SET active = ? WHERE ip = ?"
            getConnection().prepareStatement(sql).use { stmt ->
                stmt.setInt(1, active)
                stmt.setString(2, ip)
                stmt.executeUpdate()
            }
            DbResult(success = true)
        } catch (e: Exception) {
            logger.error { "Set device active failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    suspend fun deleteDevice(ip: String): DbResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val sql = "DELETE FROM device WHERE ip = ?"
            getConnection().prepareStatement(sql).use { stmt ->
                stmt.setString(1, ip)
                stmt.executeUpdate()
            }
            DbResult(success = true)
        } catch (e: Exception) {
            logger.error { "Delete device failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    suspend fun clearDevices(): DbResult<Unit> = withContext(Dispatchers.IO) {
        try {
            getConnection().createStatement().use { stmt ->
                stmt.execute("DELETE FROM device")
            }
            DbResult(success = true)
        } catch (e: Exception) {
            logger.error { "Clear devices failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    // ── 包名 CRUD ──

    suspend fun insertPackage(name: String): DbResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val sql = "INSERT OR IGNORE INTO package (name) VALUES (?)"
            getConnection().prepareStatement(sql).use { stmt ->
                stmt.setString(1, name)
                stmt.executeUpdate()
            }
            DbResult(success = true)
        } catch (e: Exception) {
            logger.error { "Insert package failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    suspend fun getAllPackages(): DbResult<List<String>> = withContext(Dispatchers.IO) {
        try {
            val sql = "SELECT name FROM package"
            val stmt = getConnection().createStatement()
            val rs = stmt.executeQuery(sql)
            val packages = mutableListOf<String>()
            while (rs.next()) {
                packages.add(rs.getString("name"))
            }
            rs.close()
            stmt.close()
            DbResult(success = true, data = packages)
        } catch (e: Exception) {
            logger.error { "Get all packages failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    suspend fun deletePackage(name: String): DbResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val sql = "DELETE FROM package WHERE name = ?"
            getConnection().prepareStatement(sql).use { stmt ->
                stmt.setString(1, name)
                stmt.executeUpdate()
            }
            DbResult(success = true)
        } catch (e: Exception) {
            logger.error { "Delete package failed: ${e.message}" }
            DbResult(success = false, error = e.message)
        }
    }

    fun close() {
        connection?.close()
        connection = null
        logger.info { "Database connection closed" }
    }
}
