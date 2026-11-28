package com.kiro.finddevicetracker

import android.app.Application
import com.kiro.finddevicetracker.data.TrackerRepository

/**
 * 全局 Application：持有单例 Repository，避免各屏幕/Worker 各自重复创建数据库连接和网络客户端。
 */
class FindDeviceApplication : Application() {
    val repository: TrackerRepository by lazy { TrackerRepository(this) }
}
