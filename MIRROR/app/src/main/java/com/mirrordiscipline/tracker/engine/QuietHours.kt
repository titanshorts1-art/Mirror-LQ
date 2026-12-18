package com.mirrordiscipline.tracker.engine

object QuietHours {
    /** Times are minutes after midnight. The end is exclusive. Equal start and end means no quiet time. */
    fun isQuiet(enabled: Boolean, start: Int, end: Int, minuteOfDay: Int): Boolean = when {
        !enabled || start == end -> false
        start < end -> minuteOfDay in start until end
        else -> minuteOfDay >= start || minuteOfDay < end
    }
}
