package com.kiro.finddevicetracker.net

/** 登录结果：可用的门户 Cookie 头 + 用户信息。 */
data class LoginResult(
    val cookieHeader: String,
    val userId: String?,
    val csrfToken: String?,
    val loginId: String?,
    val siteId: String?
)

/** 会话失效（需重新登录）。 */
class AuthExpiredException(message: String) : Exception(message)
class LoginException(message: String, val code: String? = null) : Exception(message)

/** 业务接口通用响应。服务端用 code=0 表示成功，990 表示登录态失效。 */
data class ApiResponse(
    val code: Int = -1,
    val info: String? = null,
    val raw: String = ""
) {
    val isOk: Boolean get() = code == 0 || code == 1
    val isAuthExpired: Boolean get() = code == 990
}

/**
 * 设备（自有 + 联系人共享）。
 *
 * 关键点：一个账号里可能有多台自有设备，且多个联系人各自共享设备。
 * 共享设备的 deviceId 可能重复（不同联系人的同一型号），所以：
 *   - [id]  = 云端原始 deviceId（发给 locate/query 接口用）
 *   - [key] = 全局唯一键：自有=deviceId；共享="senderUserId:senderDeviceId"
 * 轨迹、围栏、去重、UI 列表一律用 [key]，避免串号。
 */
data class Device(
    val id: String,                 // 原始 deviceId
    val name: String,
    val key: String = id,           // 全局唯一键
    val model: String? = null,
    val category: String? = null,
    val deviceType: Int = 9,
    val perDeviceType: String = "0",
    val isShared: Boolean = false,
    val senderUserId: String = "",  // 共享设备的联系人 ID
    val ownerName: String? = null,  // 共享设备所属联系人显示名
    var trackEnabled: Boolean = true,   // 是否记录轨迹（用户可改）
    var notifyEnabled: Boolean = false, // 是否通知（用户可改）
    var lastLocation: LocateFix? = null, // 最近定位点
    var lastUpdateTime: Long = 0    // 最后更新时间
)

/** 定位结果（已转 GCJ02）。 */
data class LocateFix(
    val gcjLat: Double,
    val gcjLng: Double,
    val wgsLat: Double? = null,
    val wgsLng: Double? = null,
    val accuracy: Double? = null,
    val battery: Int? = null,
    val charging: Boolean? = null,
    val screenLocked: Boolean? = null,
    val time: Long = System.currentTimeMillis(),
    val exResult: String? = null
)

/** 联系人分组（用于 UI 分组展示） */
data class ContactGroup(
    val contactId: String,
    val contactName: String,
    val devices: List<Device>
)

/** 定位请求结果 */
data class LocateResult(
    val deviceKey: String,
    val success: Boolean,
    val fix: LocateFix? = null,
    val error: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

/** 设备状态摘要（用于首页卡片） */
data class DeviceStatus(
    val status: DeviceStatusType,
    val description: String,
    val timeAgo: String,
    val batteryIcon: BatteryIcon,
    val batteryLevel: Int? = null
)

enum class DeviceStatusType {
    ONLINE,     // 在线/刚更新
    OFFLINE,    // 离线/过期
    LOW_BATTERY // 低电量
}

enum class BatteryIcon {
    FULL, HIGH, MEDIUM, LOW, CRITICAL, CHARGING, UNKNOWN
}