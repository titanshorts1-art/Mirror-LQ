package com.mirrordiscipline.tracker.engine

/**
 * Feeds raw usage events through the tracker and the reminder engine.
 * [processedUpTo] is the time of the last check made before a restart: older events only rebuild
 * "which app is in front"; newer ones are also counted toward visits.
 */
class MonitorCore(restored: Collection<Visit>, private val processedUpTo: Long) {
    private val tracker = ForegroundTracker()
    val engine = ReminderEngine(restored)
    private val seen = HashMap<AppEvent, Long>()

    val foreground: String? get() = tracker.current

    /** [events] may overlap earlier calls; duplicates are ignored. */
    fun step(
        events: List<AppEvent>,
        now: Long,
        screenOn: Boolean,
        rules: Map<String, AppRule>,
        quiet: Boolean,
    ): Reminder? {
        for (event in events.sortedBy { it.time }) {
            if (seen.put(event, event.time) != null) continue
            tracker.apply(event)
            if (event.time > processedUpTo) engine.onForeground(tracker.current, event.time, rules)
        }
        seen.values.removeAll { it < now - SEEN_KEEP_MS }
        if (!screenOn) tracker.clear()
        engine.onForeground(tracker.current, now, rules)
        engine.retain(rules.keys)
        return if (screenOn) engine.evaluate(now, rules, quiet) else null
    }

    companion object { const val SEEN_KEEP_MS = 120_000L }
}
