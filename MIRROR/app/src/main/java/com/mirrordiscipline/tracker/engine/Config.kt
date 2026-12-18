package com.mirrordiscipline.tracker.engine

/** The user's configuration as plain data, independent of Room and DataStore. */

object Limits {
    const val MAX_MESSAGE_LENGTH = 1_000
    const val MAX_NAME_LENGTH = 60
    const val MAX_MESSAGES = 1_000
    const val MAX_COLLECTIONS = 50
    const val MAX_APPS = 200
    val THRESHOLD_MINUTES = 0..240
    val REPEAT_INTERVAL_MINUTES = 1..120
    val MAX_PER_VISIT = 2..20
    val COOLDOWN_MINUTES = 0..240
    val RESET_AFTER_SECONDS = 10..1800
}

data class AppConfig(
    val packageName: String,
    val label: String,
    val collectionId: Long,
    val enabled: Boolean = true,
    /** 0 = notify when the app is opened. */
    val thresholdMinutes: Int = 10,
    val repeatEnabled: Boolean = false,
    val repeatIntervalMinutes: Int = 5,
    val maxPerVisit: Int = 3,
    val cooldownMinutes: Int = 5,
    val resetAfterSeconds: Int = 60,
) {
    /** A one-line description of this app's timing, shown in the app list. */
    fun timingSummary(): String {
        val first = if (thresholdMinutes == 0) "On opening" else "After ${LogText.duration(thresholdMinutes)}"
        val repeat = if (repeatEnabled) " · repeats every $repeatIntervalMinutes min, max $maxPerVisit" else " · once per visit"
        return "$first$repeat · cooldown $cooldownMinutes min"
    }

    fun clamped() = copy(
        thresholdMinutes = thresholdMinutes.coerceIn(Limits.THRESHOLD_MINUTES),
        repeatIntervalMinutes = repeatIntervalMinutes.coerceIn(Limits.REPEAT_INTERVAL_MINUTES),
        maxPerVisit = maxPerVisit.coerceIn(Limits.MAX_PER_VISIT),
        cooldownMinutes = cooldownMinutes.coerceIn(Limits.COOLDOWN_MINUTES),
        resetAfterSeconds = resetAfterSeconds.coerceIn(Limits.RESET_AFTER_SECONDS),
    )
}

data class CollectionConfig(val id: Long, val name: String, val mode: PickMode, val sortOrder: Int)

data class MessageConfig(val id: Long, val collectionId: Long, val text: String, val enabled: Boolean, val createdAt: Long)

data class PrefsConfig(
    val masterEnabled: Boolean = true,
    val quietEnabled: Boolean = false,
    val quietStartMinute: Int = 23 * 60,
    val quietEndMinute: Int = 7 * 60,
)

fun buildRules(prefs: PrefsConfig, apps: List<AppConfig>): Map<String, AppRule> =
    apps.associate { a ->
        val c = a.clamped()
        c.packageName to AppRule(
            pkg = c.packageName,
            active = prefs.masterEnabled && c.enabled,
            thresholdMs = c.thresholdMinutes * 60_000L,
            repeatEnabled = c.repeatEnabled,
            repeatIntervalMs = c.repeatIntervalMinutes * 60_000L,
            maxPerVisit = c.maxPerVisit,
            cooldownMs = c.cooldownMinutes * 60_000L,
            resetAfterMs = c.resetAfterSeconds * 1_000L,
        )
    }
