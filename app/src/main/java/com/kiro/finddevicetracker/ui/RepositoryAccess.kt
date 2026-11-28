package com.kiro.finddevicetracker.ui

import android.app.Application
import com.kiro.finddevicetracker.data.TrackerRepository

/** 从任意 Composable 的 Context 拿到全局唯一的 Repository。 */
fun repositoryOf(context: android.content.Context): TrackerRepository {
    val app = context.applicationContext as com.kiro.finddevicetracker.FindDeviceApplication
    return app.repository
}
