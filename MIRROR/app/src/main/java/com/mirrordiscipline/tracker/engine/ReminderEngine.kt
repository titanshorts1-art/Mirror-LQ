package com.mirrordiscipline.tracker.engine

/** An "on opening" notification is only sent this soon after the opening, never late. */
const val OPEN_FRESHNESS_MS = 60_000L

class ReminderEngine(initial: Collection<Visit> = emptyList()) {
    private val visits = HashMap<String, Visit>().apply { initial.forEach { put(it.pkg, it) } }
    private var current: String? = initial.firstOrNull { it.activeSince != null }?.pkg

    fun snapshot(): List<Visit> = visits.values.sortedBy { it.pkg }
    fun visit(pkg: String): Visit? = visits[pkg]

    /** Call whenever the foreground app may have changed. [pkg] may be an unmonitored app or null. */
    fun onForeground(pkg: String?, at: Long, rules: Map<String, AppRule>) {
        val rule = pkg?.let { rules[it] }
        if (rule?.pkg == current) return
        leave(at)
        if (rule == null) return
        val previous = visits[rule.pkg]
        val continues = previous != null && previous.leftAt != null && at - previous.leftAt <= rule.resetAfterMs
        val visit = if (continues) previous!! else Visit(rule.pkg, startedAt = at, lastNotifiedAt = previous?.lastNotifiedAt)
        visits[rule.pkg] = visit.copy(activeSince = at, leftAt = null)
        current = rule.pkg
    }

    /** Ends whatever visit is in the foreground. */
    fun leave(at: Long) {
        val pkg = current ?: return
        visits[pkg]?.let { visits[pkg] = it.copy(usedMs = it.used(at), activeSince = null, leftAt = at) }
        current = null
    }

    /** Forgets apps that are no longer monitored, so removing an app really stops everything for it. */
    fun retain(keep: Set<String>) {
        visits.keys.retainAll(keep)
        if (current !in keep) current = null
    }

    /**
     * Decides whether the app now in front is due a notification, using the rules as they are now.
     * Nothing is counted until [markSent] confirms that it was really posted.
     */
    fun evaluate(now: Long, rules: Map<String, AppRule>, quiet: Boolean): Reminder? {
        val pkg = current ?: return null
        val rule = rules[pkg] ?: return null
        var visit = visits[pkg] ?: return null
        val used = visit.used(now)

        var openingDue = false
        if (rule.onOpen && !visit.openHandled) {
            // The opening is consumed now, whether or not it is allowed to notify.
            openingDue = now - visit.startedAt <= OPEN_FRESHNESS_MS
            visit = visit.copy(openHandled = true)
            visits[pkg] = visit
        }

        if (!rule.active || quiet) return null
        val limit = if (rule.repeatEnabled) rule.maxPerVisit.coerceAtLeast(1) else 1
        if (visit.sent >= limit) return null
        val last = visit.lastNotifiedAt
        // If the clock was moved backwards, do not stay stuck in cooldown.
        if (last != null && now >= last && now - last < rule.cooldownMs) return null

        val repeatDue = rule.repeatEnabled && used - visit.usedAtLastSend >= rule.repeatIntervalMs
        val due = if (rule.onOpen) openingDue || repeatDue
        else if (visit.sent == 0) used >= rule.thresholdMs else repeatDue
        return if (due) Reminder(pkg) else null
    }

    fun markSent(pkg: String, now: Long) {
        val v = visits[pkg] ?: return
        visits[pkg] = v.copy(sent = v.sent + 1, usedAtLastSend = v.used(now), lastNotifiedAt = now)
    }
}
