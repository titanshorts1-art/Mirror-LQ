package com.mirrordiscipline.tracker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MirrorDao {
    // ---- Collections ----
    @Query("SELECT * FROM collections ORDER BY sortOrder, id")
    fun collectionsFlow(): Flow<List<CollectionRow>>

    @Query("SELECT * FROM collections ORDER BY sortOrder, id")
    suspend fun collections(): List<CollectionRow>

    @Query("SELECT * FROM collections WHERE id = :id")
    suspend fun collection(id: Long): CollectionRow?

    @Query("SELECT COUNT(*) FROM collections")
    suspend fun countCollections(): Int

    @Query("SELECT MAX(sortOrder) FROM collections")
    suspend fun maxSortOrder(): Int?

    @Insert
    suspend fun insertCollection(row: CollectionRow): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollections(rows: List<CollectionRow>)

    @Query("UPDATE collections SET name = :name WHERE id = :id")
    suspend fun renameCollection(id: Long, name: String)

    @Query("UPDATE collections SET mode = :mode WHERE id = :id")
    suspend fun setCollectionMode(id: Long, mode: String)

    @Query("UPDATE collections SET lastMessageId = :messageId WHERE id = :id")
    suspend fun setLastMessage(id: Long, messageId: Long)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteCollection(id: Long)

    @Query("DELETE FROM collections")
    suspend fun clearCollections()

    // ---- Apps ----
    @Query("SELECT * FROM apps ORDER BY label COLLATE NOCASE")
    fun appsFlow(): Flow<List<AppRow>>

    @Query("SELECT * FROM apps")
    suspend fun apps(): List<AppRow>

    @Query("SELECT * FROM apps WHERE packageName = :pkg")
    suspend fun app(pkg: String): AppRow?

    @Query("SELECT COUNT(*) FROM apps")
    suspend fun countApps(): Int

    @Upsert
    suspend fun upsertApp(row: AppRow)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApps(rows: List<AppRow>)

    @Query("DELETE FROM apps WHERE packageName = :pkg")
    suspend fun deleteApp(pkg: String)

    @Query("UPDATE apps SET collectionId = :to WHERE collectionId = :from")
    suspend fun reassignApps(from: Long, to: Long)

    @Query("UPDATE apps SET collectionId = :collectionId WHERE packageName = :pkg")
    suspend fun setAppCollection(pkg: String, collectionId: Long)

    @Query("DELETE FROM apps")
    suspend fun clearApps()

    // ---- Messages ----
    @Query("SELECT * FROM messages ORDER BY createdAt, id")
    fun messagesFlow(): Flow<List<MessageRow>>

    @Query("SELECT * FROM messages ORDER BY createdAt, id")
    suspend fun messages(): List<MessageRow>

    @Query("SELECT * FROM messages WHERE collectionId = :collectionId")
    suspend fun messagesIn(collectionId: Long): List<MessageRow>

    @Query("SELECT * FROM messages WHERE collectionId = :collectionId AND enabled = 1")
    suspend fun enabledMessages(collectionId: Long): List<MessageRow>

    @Query("SELECT COUNT(*) FROM messages")
    suspend fun countMessages(): Int

    @Upsert
    suspend fun upsertMessage(row: MessageRow): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessages(rows: List<MessageRow>)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessage(id: Long)

    @Query("DELETE FROM messages WHERE collectionId = :collectionId")
    suspend fun deleteMessagesIn(collectionId: Long)

    @Query("DELETE FROM messages")
    suspend fun clearMessages()

    // ---- Engine state ----
    @Query("SELECT * FROM visits")
    suspend fun visits(): List<VisitRow>

    @Query("DELETE FROM visits")
    suspend fun clearVisits()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVisits(rows: List<VisitRow>)

    @Transaction
    suspend fun replaceVisits(rows: List<VisitRow>) {
        clearVisits()
        insertVisits(rows)
    }
}
