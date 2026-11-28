package com.kiro.finddevicetracker.service

import android.content.Context
import androidx.work.*
import com.kiro.finddevicetracker.net.CookieStore
import com.kiro.finddevicetracker.data.TrackerRepository
import java.util.concurrent.TimeUnit

/**
 * 周期定位任务。间隔由用户在设置里配置（默认 15 分钟，最小 5 分钟防限流）。
 * 从原项目完全迁移。
 */
class LocateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = TrackerRepository(applicationContext)
        return try {
            val store = CookieStore(applicationContext)
            if (!store.isCookieUsable()) return Result.success() // 等待用户登录，不报错
            repo.locateAll()
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.success()
        }
    }

    companion object {
        const val UNIQUE_NAME = "periodic_locate"

        fun schedule(context: Context, intervalMinutes: Int) {
            val minutes = intervalMinutes.coerceAtLeast(5).toLong()
            val req = PeriodicWorkRequestBuilder<LocateWorker>(minutes, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, req
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        }
    }
}
