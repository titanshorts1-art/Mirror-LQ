package com.mirrordiscipline.tracker.engine

/** Pure Kotlin: nothing in this package depends on Android, so it is unit tested on a plain JVM. */

enum class EventType { RESUMED, PAUSED, SCREEN_OFF }

data class AppEvent(val time: Long, val type: EventType, val pkg: String = "", val activity: String = "")

/** The effective rule for one monitored app (its own settings plus the master switch). */
data class AppRule(
    val pkg: String,
    /** True only if the master switch and this app's switch are both ON. */
    val active: Boolean,
    /** 0 means "when the app is opened". Otherwise: minutes of use before the first notification. */
    val thresholdMs: Long,
    val repeatEnabled: Boolean,
    val repeatIntervalMs: Long,
    /** Total notifications allowed in one visit, including the first. */
    val maxPerVisit: Int,
    val cooldownMs: Long,
    /** Being away longer than this makes the next return a new visit. */
    val resetAfterMs: Long,
) {
    val onOpen: Boolean get() = thresholdMs == 0L
}

/** One visit to one app. Persisted so a restarted service does not notify twice. */
data class Visit(
    val pkg: String,
    val startedAt: Long,
    val usedMs: Long = 0,
    /** Non-null while the app is in the foreground. */
    val activeSince: Long? = null,
    val leftAt: Long? = null,
    val openHandled: Boolean = false,
    val sent: Int = 0,
    /** Usage time at the last reminder; repeat intervals are measured from here. */
    val usedAtLastSend: Long = 0,
    /** Survives new visits: the cooldown applies across openings. */
    val lastNotifiedAt: Long? = null,
) {
    fun used(now: Long): Long = usedMs + (activeSince?.let { (now - it).coerceAtLeast(0) } ?: 0)
}

data class Reminder(val pkg: String)
