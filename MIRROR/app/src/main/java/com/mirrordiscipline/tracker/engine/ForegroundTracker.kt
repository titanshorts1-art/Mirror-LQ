package com.mirrordiscipline.tracker.engine

/**
 * Works out which app is in front from activity events.
 * STOPPED events are deliberately not used: a late STOPPED from an old screen can share a class
 * name with the new one. PAUSED always comes first and is enough.
 */
class ForegroundTracker {
    private val resumed = LinkedHashSet<Pair<String, String>>()

    val current: String? get() = resumed.lastOrNull()?.first

    fun apply(event: AppEvent) {
        val key = event.pkg to event.activity
        when (event.type) {
            EventType.RESUMED -> { resumed.remove(key); resumed.add(key) }
            EventType.PAUSED -> resumed.remove(key)
            EventType.SCREEN_OFF -> resumed.clear()
        }
    }

    fun clear() = resumed.clear()
}
