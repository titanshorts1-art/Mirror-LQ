package com.mirrordiscipline.tracker.data

import android.content.Context
import androidx.room.withTransaction
import com.mirrordiscipline.tracker.engine.AppConfig
import com.mirrordiscipline.tracker.engine.BackupCodec
import com.mirrordiscipline.tracker.engine.BackupData
import com.mirrordiscipline.tracker.engine.CollectionConfig
import com.mirrordiscipline.tracker.engine.Defaults
import com.mirrordiscipline.tracker.engine.Limits
import com.mirrordiscipline.tracker.engine.MessageConfig
import com.mirrordiscipline.tracker.engine.MessagePicker
import com.mirrordiscipline.tracker.engine.PickMode
import com.mirrordiscipline.tracker.engine.PrefsConfig
import com.mirrordiscipline.tracker.engine.Visit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface PickResult {
    data object NoApp : PickResult
    data class NoMessages(val label: String) : PickResult
    data class Ok(val label: String, val text: String, val messageId: Long, val collectionId: Long) : PickResult
}

/** What is needed to undo deleting a collection. */
data class DeletedCollection(val collection: CollectionConfig, val messages: List<MessageConfig>, val appPackages: List<String>)

/**
 * The single place that reads and writes configuration. The UI and the monitoring service both use it,
 * so a change made on screen is what the engine reads on its next check.
 */
class ConfigRepository(private val db: MirrorDb, val prefs: PrefsStore) {
    private val dao = db.dao()
    private val seedLock = Mutex()

    val collections: Flow<List<CollectionConfig>> = dao.collectionsFlow().map { l -> l.map { it.toConfig() } }
    val apps: Flow<List<AppConfig>> = dao.appsFlow().map { l -> l.map { it.toConfig() } }
    val messages: Flow<List<MessageConfig>> = dao.messagesFlow().map { l -> l.map { it.toConfig() } }
    val prefsFlow: Flow<PrefsConfig> = prefs.flow

    suspend fun appConfigs(): List<AppConfig> = dao.apps().map { it.toConfig() }

    /** Fills in the starting apps and messages once, on first use. Safe to call from anywhere. */
    suspend fun ensureSeeded() = seedLock.withLock {
        if (prefs.isSeeded()) return@withLock
        db.withTransaction {
            if (dao.countCollections() == 0) {
                Defaults.seeds.forEachIndexed { i, seed ->
                    val id = dao.insertCollection(CollectionRow(name = seed.name, mode = PickMode.RANDOM.name, sortOrder = i))
                    seed.apps.forEach { (pkg, label) ->
                        dao.upsertApp(AppRow(pkg, label, id, true, seed.thresholdMinutes, false, 5, 3, seed.cooldownMinutes, seed.resetAfterSeconds))
                    }
                    seed.messages.forEachIndexed { j, text ->
                        dao.upsertMessage(MessageRow(collectionId = id, text = text, enabled = true, createdAt = i * 100L + j))
                    }
                }
            }
        }
        prefs.markSeeded()
    }

    // ---- Apps ----

    /** Adds or updates an app. Returns false if the app limit is reached or the collection is gone. */
    suspend fun saveApp(app: AppConfig): Boolean {
        val clean = app.copy(label = app.label.trim().take(Limits.MAX_NAME_LENGTH).ifEmpty { app.packageName }).clamped()
        return db.withTransaction {
            if (dao.collection(clean.collectionId) == null) return@withTransaction false
            if (dao.app(clean.packageName) == null && dao.countApps() >= Limits.MAX_APPS) return@withTransaction false
            dao.upsertApp(clean.toRow())
            true
        }
    }

    suspend fun removeApp(pkg: String) = dao.deleteApp(pkg)

    // ---- Collections ----

    suspend fun addCollection(name: String): Long? {
        val n = name.trim().take(Limits.MAX_NAME_LENGTH)
        if (n.isEmpty()) return null
        return db.withTransaction {
            if (dao.countCollections() >= Limits.MAX_COLLECTIONS) null
            else dao.insertCollection(CollectionRow(name = n, mode = PickMode.RANDOM.name, sortOrder = (dao.maxSortOrder() ?: -1) + 1))
        }
    }

    suspend fun renameCollection(id: Long, name: String) {
        val n = name.trim().take(Limits.MAX_NAME_LENGTH)
        if (n.isNotEmpty()) dao.renameCollection(id, n)
    }

    suspend fun setCollectionMode(id: Long, mode: PickMode) = dao.setCollectionMode(id, mode.name)

    /**
     * Deletes a collection and its messages. Its apps move to the first remaining collection.
     * Returns null if it is the last collection, which cannot be deleted.
     */
    suspend fun deleteCollection(id: Long): DeletedCollection? = db.withTransaction {
        val row = dao.collection(id) ?: return@withTransaction null
        val other = dao.collections().firstOrNull { it.id != id } ?: return@withTransaction null
        val messages = dao.messagesIn(id).map { it.toConfig() }
        val packages = dao.apps().filter { it.collectionId == id }.map { it.packageName }
        dao.reassignApps(id, other.id)
        dao.deleteMessagesIn(id)
        dao.deleteCollection(id)
        DeletedCollection(row.toConfig(), messages, packages)
    }

    suspend fun restoreCollection(d: DeletedCollection) = db.withTransaction {
        dao.insertCollections(listOf(d.collection.toRow()))
        dao.insertMessages(d.messages.map { it.toRow() })
        d.appPackages.forEach { dao.setAppCollection(it, d.collection.id) }
    }

    // ---- Messages ----

    /** Adds (id 0) or updates a message. Returns false if it is empty or the limit is reached. */
    suspend fun saveMessage(m: MessageConfig): Boolean {
        val text = m.text.trim().take(Limits.MAX_MESSAGE_LENGTH)
        if (text.isEmpty()) return false
        return db.withTransaction {
            if (dao.collection(m.collectionId) == null) return@withTransaction false
            if (m.id == 0L && dao.countMessages() >= Limits.MAX_MESSAGES) return@withTransaction false
            dao.upsertMessage(m.copy(text = text).toRow())
            true
        }
    }

    suspend fun deleteMessage(id: Long) = dao.deleteMessage(id)

    /** Chooses the next message for an app from its collection, as saved right now. */
    suspend fun pickMessage(pkg: String): PickResult {
        val app = dao.app(pkg) ?: return PickResult.NoApp
        val collection = dao.collection(app.collectionId) ?: return PickResult.NoMessages(app.label)
        val enabled = dao.enabledMessages(collection.id).map { it.toConfig() }
        val chosen = MessagePicker.next(enabled, collection.lastMessageId, collection.toConfig().mode) { it.id }
            ?: return PickResult.NoMessages(app.label)
        return PickResult.Ok(app.label, chosen.text, chosen.id, collection.id)
    }

    suspend fun markPicked(collectionId: Long, messageId: Long) = dao.setLastMessage(collectionId, messageId)

    // ---- Backup ----

    suspend fun exportBackup(): String = BackupCodec.encode(
        BackupData(
            prefs.current(),
            dao.collections().map { it.toConfig() },
            dao.apps().map { it.toConfig() }.sortedBy { it.label.lowercase() },
            dao.messages().map { it.toConfig() },
        )
    )

    /** Replaces everything with the backup. Nothing changes if the text is not a valid backup. */
    suspend fun restoreBackup(text: String): Result<Unit> {
        val data = BackupCodec.decode(text).getOrElse { return Result.failure(it) }
        db.withTransaction {
            dao.clearVisits(); dao.clearMessages(); dao.clearApps(); dao.clearCollections()
            dao.insertCollections(data.collections.map { it.toRow() })
            dao.insertApps(data.apps.map { it.toRow() })
            dao.insertMessages(data.messages.map { it.toRow() })
        }
        prefs.update { data.prefs }
        prefs.markSeeded()
        return Result.success(Unit)
    }

    // ---- Engine state ----

    suspend fun loadVisits(): List<Visit> = dao.visits().map { it.toVisit() }
    suspend fun saveVisits(visits: List<Visit>) = dao.replaceVisits(visits.map { it.toRow() })

    companion object {
        @Volatile private var instance: ConfigRepository? = null

        fun get(context: Context): ConfigRepository = instance ?: synchronized(this) {
            instance ?: ConfigRepository(MirrorDb.get(context), PrefsStore(context)).also { instance = it }
        }
    }
}
