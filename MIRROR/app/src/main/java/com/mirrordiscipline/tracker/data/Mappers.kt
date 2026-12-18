package com.mirrordiscipline.tracker.data

import com.mirrordiscipline.tracker.engine.AppConfig
import com.mirrordiscipline.tracker.engine.CollectionConfig
import com.mirrordiscipline.tracker.engine.MessageConfig
import com.mirrordiscipline.tracker.engine.PickMode
import com.mirrordiscipline.tracker.engine.Visit

fun CollectionRow.toConfig() = CollectionConfig(id, name, PickMode.entries.firstOrNull { it.name == mode } ?: PickMode.RANDOM, sortOrder)
fun CollectionConfig.toRow(lastMessageId: Long? = null) = CollectionRow(id, name, mode.name, sortOrder, lastMessageId)

fun AppRow.toConfig() = AppConfig(packageName, label, collectionId, enabled, thresholdMinutes, repeatEnabled,
    repeatIntervalMinutes, maxPerVisit, cooldownMinutes, resetAfterSeconds)
fun AppConfig.toRow() = AppRow(packageName, label, collectionId, enabled, thresholdMinutes, repeatEnabled,
    repeatIntervalMinutes, maxPerVisit, cooldownMinutes, resetAfterSeconds)

fun MessageRow.toConfig() = MessageConfig(id, collectionId, text, enabled, createdAt)
fun MessageConfig.toRow() = MessageRow(id, collectionId, text, enabled, createdAt)

fun VisitRow.toVisit() = Visit(packageName, startedAt, usedMs, activeSince, leftAt, openHandled, sent, usedAtLastSend, lastNotifiedAt)
fun Visit.toRow() = VisitRow(pkg, startedAt, usedMs, activeSince, leftAt, openHandled, sent, usedAtLastSend, lastNotifiedAt)
