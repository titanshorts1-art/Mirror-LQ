package com.mirrordiscipline.tracker.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "collections")
data class CollectionRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** "RANDOM" or "SEQUENTIAL". */
    val mode: String,
    val sortOrder: Int,
    /** Engine bookkeeping: the last message sent from this collection. */
    val lastMessageId: Long? = null,
)

/** The package name is the key, so an app can be monitored only once. */
@Entity(tableName = "apps")
data class AppRow(
    @PrimaryKey val packageName: String,
    val label: String,
    val collectionId: Long,
    val enabled: Boolean,
    val thresholdMinutes: Int,
    val repeatEnabled: Boolean,
    val repeatIntervalMinutes: Int,
    val maxPerVisit: Int,
    val cooldownMinutes: Int,
    val resetAfterSeconds: Int,
)

@Entity(tableName = "messages", indices = [Index("collectionId")])
data class MessageRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val collectionId: Long,
    val text: String,
    val enabled: Boolean,
    val createdAt: Long,
)

@Entity(tableName = "visits")
data class VisitRow(
    @PrimaryKey val packageName: String,
    val startedAt: Long,
    val usedMs: Long,
    val activeSince: Long?,
    val leftAt: Long?,
    val openHandled: Boolean,
    val sent: Int,
    val usedAtLastSend: Long,
    val lastNotifiedAt: Long?,
)
