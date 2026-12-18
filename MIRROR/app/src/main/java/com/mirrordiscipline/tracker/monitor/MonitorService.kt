package com.mirrordiscipline.tracker.monitor

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.mirrordiscipline.tracker.data.ConfigRepository
import com.mirrordiscipline.tracker.engine.MonitorCore
import com.mirrordiscipline.tracker.engine.QuietHours
import com.mirrordiscipline.tracker.engine.Visit
import com.mirrordiscipline.tracker.engine.buildRules
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the running service last saw, shown on the Setup screen to help diagnose problems. */
data class MonitorStatus(
    val running: Boolean = false,
    val lastCheckAt: Long = 0,
    val lastForeground: String? = null,
    val problem: String? = null,
)

class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            wake.trySend(Unit)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        status.value = status.value.copy(running = true, problem = null)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val notification = Notifier.monitorNotification(this)
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(Notifier.MONITOR_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notifier.MONITOR_ID, notification)
            }
        } catch (e: Exception) {
            status.value = MonitorStatus(problem = "Android refused to start monitoring: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        Notifier.clearStoppedAlert(this)
        if (loop?.isActive != true) loop = scope.launch { monitor() }
        return START_STICKY
    }

    private suspend fun monitor() {
        val repo = ConfigRepository.get(this)
        repo.ensureSeeded()
        val prefsStore = repo.prefs
        val power = getSystemService(PowerManager::class.java)
        val source = UsageEventSource(this)
        val state = getSharedPreferences("monitor", MODE_PRIVATE)

        // Any change made in the app wakes the loop at once, so new settings are used within moments.
        scope.launch { combine(repo.apps, repo.prefsFlow) { _, _ -> }.collect { wake.trySend(Unit) } }

        val start = System.currentTimeMillis()
        val lastTick = state.getLong(KEY_LAST_TICK, 0)
        val bootedAt = start - SystemClock.elapsedRealtime()
        var restored: List<Visit> = repo.loadVisits()
        // After a reboot or a long stop, close old visits where we last saw them. Cooldowns are kept.
        val stale = lastTick < bootedAt || start - lastTick > LOOKBACK_MS || lastTick > start
        if (stale) restored = restored.map {
            if (it.activeSince == null) it
            else it.copy(usedMs = it.used(lastTick), activeSince = null, leftAt = lastTick)
        }
        var from = maxOf(start - LOOKBACK_MS, bootedAt)
        val core = MonitorCore(restored, processedUpTo = if (stale) from else lastTick)
        var saved = restored.sortedBy { it.pkg }
        var savedAt = 0L

        while (true) {
            try {
                val now = System.currentTimeMillis()
                // Always the latest saved configuration, read fresh on every check.
                val prefs = prefsStore.current()
                if (!prefs.masterEnabled) break
                if (!Permissions.usageAccess(this)) {
                    status.value = MonitorStatus(true, now, null, "Usage access is off, so no app can be detected")
                    withTimeoutOrNull(10_000) { wake.receive() }
                    continue
                }
                val rules = buildRules(prefs, repo.appConfigs())
                val screenOn = power.isInteractive
                val time = LocalTime.now()
                val quiet = QuietHours.isQuiet(prefs.quietEnabled, prefs.quietStartMinute,
                    prefs.quietEndMinute, time.hour * 60 + time.minute)

                val events = source.events(from, now + 1)
                // Overlap the next query because Android can record events slightly late.
                from = now - QUERY_OVERLAP_MS
                val due = core.step(events, now, screenOn, rules, quiet)
                if (due != null && ReminderSender.send(this, repo, due.pkg) == SendResult.SENT) {
                    core.engine.markSent(due.pkg, now)
                }
                val snapshot = core.engine.snapshot()
                val changed = snapshot != saved
                if (changed) {
                    repo.saveVisits(snapshot)
                    saved = snapshot
                }
                if (changed || now - savedAt >= HEARTBEAT_MS) {
                    state.edit().putLong(KEY_LAST_TICK, now).apply()
                    savedAt = now
                }
                status.value = MonitorStatus(true, now, core.foreground ?: status.value.lastForeground)

                // With the screen off, or nothing switched on, there is nothing to watch.
                // A screen or settings change wakes the loop at once.
                val watching = screenOn && rules.values.any { it.active }
                withTimeoutOrNull(if (watching) POLL_MS else IDLE_MS) { wake.receive() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("MIRROR", "Monitor check failed", e)
                status.value = MonitorStatus(true, System.currentTimeMillis(), null, "Check failed: ${e.message}")
                delay(10_000)
            }
        }
        stopSelf()
    }

    override fun onDestroy() {
        unregisterReceiver(screenReceiver)
        scope.cancel()
        status.value = status.value.copy(running = false)
        super.onDestroy()
    }

    companion object {
        private const val POLL_MS = 2_000L
        private const val IDLE_MS = 60_000L
        private const val HEARTBEAT_MS = 20_000L
        private const val QUERY_OVERLAP_MS = 15_000L
        private const val LOOKBACK_MS = 12 * 60 * 60 * 1000L
        private const val KEY_LAST_TICK = "lastTick"
        private const val WATCHDOG = "mirror-watchdog"

        val status = MutableStateFlow(MonitorStatus())

        /** True when monitoring should be running: master switch on and usage access granted. */
        suspend fun wanted(context: Context): Boolean {
            val app = context.applicationContext
            return ConfigRepository.get(app).prefs.current().masterEnabled && Permissions.usageAccess(app)
        }

        /** Starts or stops the service, and its watchdog, to match the master switch and usage access. */
        suspend fun sync(context: Context) {
            val app = context.applicationContext
            ConfigRepository.get(app).ensureSeeded()
            val work = WorkManager.getInstance(app)
            val intent = Intent(app, MonitorService::class.java)
            if (!wanted(app)) {
                app.stopService(intent)
                work.cancelUniqueWork(WATCHDOG)
                Notifier.clearStoppedAlert(app)
                return
            }
            // Android allows periodic work no more often than every 15 minutes, so this only restarts the
            // service if Android stopped it; it does not do the monitoring.
            work.enqueueUniquePeriodicWork(
                WATCHDOG, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<WatchdogWorker>(15, TimeUnit.MINUTES).build(),
            )
            try {
                ContextCompat.startForegroundService(app, intent)
            } catch (e: Exception) {
                status.value = MonitorStatus(problem = "Open MIRROR to restart monitoring: ${e.message}")
            }
        }
    }
}
