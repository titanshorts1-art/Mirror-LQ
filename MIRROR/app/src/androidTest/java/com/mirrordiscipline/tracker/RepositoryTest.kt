package com.mirrordiscipline.tracker

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mirrordiscipline.tracker.data.ConfigRepository
import com.mirrordiscipline.tracker.data.MirrorDb
import com.mirrordiscipline.tracker.data.PickResult
import com.mirrordiscipline.tracker.data.PrefsStore
import com.mirrordiscipline.tracker.engine.AppConfig
import com.mirrordiscipline.tracker.engine.MessageConfig
import com.mirrordiscipline.tracker.engine.PickMode
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Needs a phone or emulator: ./gradlew connectedDebugAndroidTest
 * Uses its own in-memory database and a temporary preferences file, never the real MIRROR data.
 * Note: Android Studio or Gradle may uninstall the app after instrumented tests, which erases its data,
 * so run these on an emulator or before you have real configuration.
 */
@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private lateinit var prefsFile: File
    private lateinit var db: MirrorDb
    private lateinit var repo: ConfigRepository

    @Before fun setUp() {
        prefsFile = File(context.cacheDir, "test-${System.nanoTime()}.preferences_pb")
        val store = PreferenceDataStoreFactory.create(scope = scope) { prefsFile }
        db = Room.inMemoryDatabaseBuilder(context, MirrorDb::class.java).build()
        repo = ConfigRepository(db, PrefsStore(store))
    }

    @After fun tearDown() { db.close(); scope.cancel(); prefsFile.delete() }

    private fun app(label: String) = runBlocking { repo.appConfigs() }.first { it.label == label }

    @Test fun firstLaunchSeedsTheDefaultsOnlyOnce() = runBlocking {
        repo.ensureSeeded(); repo.ensureSeeded()
        assertEquals(13, repo.appConfigs().size)
        assertEquals(3, db.dao().countCollections())
        assertEquals(10, db.dao().countMessages())
        // A deleted default never comes back.
        repo.removeApp(app("Instagram").packageName)
        repo.ensureSeeded()
        assertEquals(12, repo.appConfigs().size)
    }

    @Test fun addedAppsAreMonitoredAndRemovedAppsAreGone() = runBlocking {
        repo.ensureSeeded()
        val collection = db.dao().collections().first().id
        assertTrue(repo.saveApp(AppConfig("com.reddit.frontpage", "Reddit", collection, thresholdMinutes = 7)))
        assertEquals(7, repo.appConfigs().first { it.label == "Reddit" }.thresholdMinutes)
        repo.removeApp("com.reddit.frontpage")
        assertNull(repo.appConfigs().firstOrNull { it.label == "Reddit" })
    }

    @Test fun changedTimingIsWhatTheEngineReads() = runBlocking {
        repo.ensureSeeded()
        val insta = app("Instagram")
        assertEquals(10, insta.thresholdMinutes)
        repo.saveApp(insta.copy(thresholdMinutes = 20, repeatEnabled = true, maxPerVisit = 4))
        val now = app("Instagram")
        assertEquals(20, now.thresholdMinutes); assertTrue(now.repeatEnabled); assertEquals(4, now.maxPerVisit)
    }

    @Test fun aNewMessageIsUsableAtOnceAndADeletedOneNeverReturns() = runBlocking {
        repo.ensureSeeded()
        val insta = app("Instagram")
        db.dao().messagesIn(insta.collectionId).forEach { repo.deleteMessage(it.id) }
        assertEquals(PickResult.NoMessages("Instagram"), repo.pickMessage(insta.packageName))
        repo.saveMessage(MessageConfig(0, insta.collectionId, "Fresh words", true, 1))
        val picked = repo.pickMessage(insta.packageName) as PickResult.Ok
        assertEquals("Fresh words", picked.text)
        repo.deleteMessage(picked.messageId)
        assertTrue(repo.pickMessage(insta.packageName) is PickResult.NoMessages)
    }

    @Test fun disabledMessagesAreNeverPicked() = runBlocking {
        repo.ensureSeeded()
        val insta = app("Instagram")
        val all = db.dao().messagesIn(insta.collectionId)
        all.drop(1).forEach { repo.saveMessage(MessageConfig(it.id, it.collectionId, it.text, false, it.createdAt)) }
        repeat(30) { assertEquals(all.first().text, (repo.pickMessage(insta.packageName) as PickResult.Ok).text) }
    }

    @Test fun sequentialModeGoesInOrder() = runBlocking {
        repo.ensureSeeded()
        val insta = app("Instagram")
        repo.setCollectionMode(insta.collectionId, PickMode.SEQUENTIAL)
        val expected = db.dao().messagesIn(insta.collectionId).sortedBy { it.id }.map { it.text }
        val got = (1..expected.size * 2).map {
            val p = repo.pickMessage(insta.packageName) as PickResult.Ok
            repo.markPicked(p.collectionId, p.messageId); p.text
        }
        assertEquals(expected + expected, got)
    }

    @Test fun deletingACollectionMovesItsAppsAndCanBeUndone() = runBlocking {
        repo.ensureSeeded()
        val insta = app("Instagram")
        val deleted = repo.deleteCollection(insta.collectionId)!!
        assertNotEquals(insta.collectionId, app("Instagram").collectionId)
        assertEquals(0, db.dao().messagesIn(insta.collectionId).size)
        repo.restoreCollection(deleted)
        assertEquals(insta.collectionId, app("Instagram").collectionId)
        assertEquals(5, db.dao().messagesIn(insta.collectionId).size)
    }

    @Test fun theLastCollectionCannotBeDeleted() = runBlocking {
        repo.ensureSeeded()
        val ids = db.dao().collections().map { it.id }
        repo.deleteCollection(ids[0]); repo.deleteCollection(ids[1])
        assertNull(repo.deleteCollection(ids[2]))
        assertEquals(1, db.dao().countCollections())
    }

    @Test fun backupRestoresEverythingAndBadBackupChangesNothing() = runBlocking {
        repo.ensureSeeded()
        val before = repo.exportBackup()
        repo.removeApp(app("Instagram").packageName)
        db.dao().messages().take(3).forEach { repo.deleteMessage(it.id) }
        repo.prefs.update { it.copy(masterEnabled = false, quietEnabled = true) }
        assertTrue(repo.restoreBackup("not a backup").isFailure)
        assertEquals(12, repo.appConfigs().size)
        assertTrue(repo.restoreBackup(before).isSuccess)
        assertEquals(13, repo.appConfigs().size)
        assertEquals(10, db.dao().countMessages())
        assertEquals(before, repo.exportBackup())
        assertTrue(repo.prefs.current().masterEnabled)
    }

    @Test fun settingsSurviveReopeningTheDatabaseFile() = runBlocking {
        context.deleteDatabase("persist-test.db")
        fun open() = Room.databaseBuilder(context, MirrorDb::class.java, "persist-test.db").build()
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(context.cacheDir, "persist-${System.nanoTime()}.preferences_pb") }
        var d = open(); var r = ConfigRepository(d, PrefsStore(store))
        r.ensureSeeded()
        val i = r.appConfigs().first { it.label == "Instagram" }
        r.saveApp(i.copy(thresholdMinutes = 33, cooldownMinutes = 9))
        r.saveMessage(MessageConfig(0, i.collectionId, "Kept after restart", true, 5))
        d.close()
        d = open(); r = ConfigRepository(d, PrefsStore(store))
        val again = r.appConfigs().first { it.label == "Instagram" }
        assertEquals(33, again.thresholdMinutes); assertEquals(9, again.cooldownMinutes)
        assertTrue(d.dao().messagesIn(again.collectionId).any { it.text == "Kept after restart" })
        d.close(); context.deleteDatabase("persist-test.db")
        Unit
    }
}
