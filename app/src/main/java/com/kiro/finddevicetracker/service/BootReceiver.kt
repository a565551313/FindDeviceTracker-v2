package com.kiro.finddevicetracker.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kiro.finddevicetracker.net.CookieStore

/** 开机或应用更新后若登录态有效，自动恢复周期定位任务。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val store = CookieStore(context)
        if (store.isCookieUsable()) {
            LocateWorker.schedule(context, store.intervalMinutes)
        }
    }
}
