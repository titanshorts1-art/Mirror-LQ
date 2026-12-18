package com.mirrordiscipline.tracker.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mirrordiscipline.tracker.engine.PrefsConfig
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.mirrorStore: DataStore<Preferences> by preferencesDataStore(name = "mirror_prefs")

/** Simple preferences: the master switch and quiet hours. Everything else is in Room. */
class PrefsStore(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.mirrorStore)

    private object Keys {
        val master = booleanPreferencesKey("master_enabled")
        val quiet = booleanPreferencesKey("quiet_enabled")
        val quietStart = intPreferencesKey("quiet_start_minute")
        val quietEnd = intPreferencesKey("quiet_end_minute")
        val seeded = booleanPreferencesKey("seeded")
    }

    private val data: Flow<Preferences> = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    private fun Preferences.toConfig(): PrefsConfig {
        val d = PrefsConfig()
        return PrefsConfig(
            masterEnabled = this[Keys.master] ?: d.masterEnabled,
            quietEnabled = this[Keys.quiet] ?: d.quietEnabled,
            quietStartMinute = this[Keys.quietStart] ?: d.quietStartMinute,
            quietEndMinute = this[Keys.quietEnd] ?: d.quietEndMinute,
        )
    }

    val flow: Flow<PrefsConfig> = data.map { it.toConfig() }

    suspend fun current(): PrefsConfig = flow.first()

    suspend fun update(change: (PrefsConfig) -> PrefsConfig) {
        store.edit { p ->
            val n = change(p.toConfig())
            p[Keys.master] = n.masterEnabled
            p[Keys.quiet] = n.quietEnabled
            p[Keys.quietStart] = n.quietStartMinute.coerceIn(0, 1439)
            p[Keys.quietEnd] = n.quietEndMinute.coerceIn(0, 1439)
        }
    }

    suspend fun isSeeded(): Boolean = data.first()[Keys.seeded] ?: false
    suspend fun markSeeded() { store.edit { it[Keys.seeded] = true } }
}
