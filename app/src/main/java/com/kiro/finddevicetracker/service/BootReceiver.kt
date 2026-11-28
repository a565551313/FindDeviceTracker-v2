package com.kiro.finddevicetracker.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kiro.finddevicetracker.net.CookieStore

/** 开机后若用户开启了自动记录且登录态有效，恢复周期任务。从原项目完全迁移。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val store = CookieStore(context)
        if (store.isCookieUsable()) {
            LocateWorker.schedule(context, store.intervalMinutes)
        }
    }
}
