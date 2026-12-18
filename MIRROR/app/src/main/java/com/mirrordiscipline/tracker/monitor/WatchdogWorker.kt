package com.mirrordiscipline.tracker.monitor

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Runs about every 15 minutes. If monitoring should be on but the service is not running, it tries to
 * restart it. On Android 12 and later, starting a foreground service from the background is only allowed
 * for apps that are exempt from battery optimization. If Android refuses, the user is told instead of
 * being left thinking monitoring still works.
 */
class WatchdogWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        if (!MonitorService.wanted(app) || MonitorService.status.value.running) return Result.success()
        try {
            ContextCompat.startForegroundService(app, Intent(app, MonitorService::class.java))
        } catch (e: Exception) {
            Notifier.postStoppedAlert(app)
        }
        return Result.success()
    }
}
