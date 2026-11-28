package com.kiro.finddevicetracker.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.kiro.finddevicetracker.net.CookieStore

/**
 * 前台服务：显示常驻通知，说明轨迹记录在后台运行。
 * 真正的周期定位由 WorkManager(LocateWorker) 执行；此服务主要用于提升进程优先级、
 * 降低被国产 ROM 杀后台的概率。从原项目完全迁移。
 */
class TrackForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIF_ID, buildNotification())
        LocateWorker.schedule(this, CookieStore(this).intervalMinutes)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID, "轨迹记录", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "后台定时定位" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, com.kiro.finddevicetracker.MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("查找设备轨迹记录中")
            .setContentText("后台按设定间隔定位并保存轨迹")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "fdt_track"
        private const val NOTIF_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, TrackForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                context.startForegroundService(intent)
            else
                context.startService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TrackForegroundService::class.java))
            LocateWorker.cancel(context)
        }
    }
}
