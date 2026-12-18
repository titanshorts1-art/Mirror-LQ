package com.mirrordiscipline.tracker.monitor

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import com.mirrordiscipline.tracker.engine.AppEvent
import com.mirrordiscipline.tracker.engine.EventType

class UsageEventSource(context: Context) {
    private val manager = context.getSystemService(UsageStatsManager::class.java)

    fun events(from: Long, to: Long): List<AppEvent> {
        val raw = manager.queryEvents(from, to) ?: return emptyList()
        val result = ArrayList<AppEvent>()
        val event = UsageEvents.Event()
        while (raw.getNextEvent(event)) {
            // Numeric values: several constant names only exist on newer Android versions.
            val type = when (event.eventType) {
                1 -> EventType.RESUMED       // ACTIVITY_RESUMED / MOVE_TO_FOREGROUND
                2 -> EventType.PAUSED        // ACTIVITY_PAUSED / MOVE_TO_BACKGROUND
                16, 17, 26 -> EventType.SCREEN_OFF // screen off, lock screen shown, shutdown
                else -> null
            } ?: continue
            result += if (type == EventType.SCREEN_OFF) AppEvent(event.timeStamp, type)
            else AppEvent(event.timeStamp, type, event.packageName.orEmpty(), event.className.orEmpty())
        }
        return result
    }
}
