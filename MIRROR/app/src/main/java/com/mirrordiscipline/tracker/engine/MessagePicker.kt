package com.mirrordiscipline.tracker.engine

import kotlin.random.Random

enum class PickMode { RANDOM, SEQUENTIAL }

object MessagePicker {
    /** Random choice that skips the one sent last, unless it is the only one available. */
    fun <T> pick(enabled: List<T>, lastId: Long?, random: Random = Random.Default, id: (T) -> Long): T? {
        if (enabled.isEmpty()) return null
        val others = enabled.filter { id(it) != lastId }
        return (others.ifEmpty { enabled }).random(random)
    }

    /**
     * Sequential goes through the enabled messages in creation order and starts over at the end.
     * It works from the id of the last message sent, so deleting or disabling that message does not
     * lose the place in the list.
     */
    fun <T> next(enabled: List<T>, lastId: Long?, mode: PickMode, random: Random = Random.Default, id: (T) -> Long): T? {
        if (mode == PickMode.RANDOM) return pick(enabled, lastId, random, id)
        if (enabled.isEmpty()) return null
        val ordered = enabled.sortedBy(id)
        return ordered.firstOrNull { lastId == null || id(it) > lastId } ?: ordered.first()
    }
}
