package com.kiro.finddevicetracker.service

import android.content.Context
import androidx.work.*
import com.kiro.finddevicetracker.net.CookieStore
import com.kiro.finddevicetracker.data.TrackerRepository
import java.util.concurrent.TimeUnit

/**
 * 周期定位任务。
 * 间隔由用户在设置里配置（WorkManager 底层硬性要求最小周期为 15 分钟）。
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
            // Android WorkManager 周期任务最小间隔为 15 分钟（PeriodicWorkRequest.MIN_PERIODIC_INTERVAL_MILLIS）
            val minutes = intervalMinutes.coerceAtLeast(15).toLong()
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
