package com.mirrordiscipline.tracker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mirrordiscipline.tracker.data.ConfigRepository
import com.mirrordiscipline.tracker.engine.AppConfig
import com.mirrordiscipline.tracker.engine.CollectionConfig
import com.mirrordiscipline.tracker.engine.MessageConfig
import com.mirrordiscipline.tracker.engine.PrefsConfig
import com.mirrordiscipline.tracker.monitor.MonitorService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Null means "still loading", so screens never flash an empty state before the data arrives. */
class MirrorViewModel(application: Application) : AndroidViewModel(application) {
    val repo: ConfigRepository = ConfigRepository.get(application)

    private fun <T> Flow<T>.state(): StateFlow<T?> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val collections: StateFlow<List<CollectionConfig>?> = repo.collections.state()
    val apps: StateFlow<List<AppConfig>?> = repo.apps.state()
    val messages: StateFlow<List<MessageConfig>?> = repo.messages.state()
    val prefs: StateFlow<PrefsConfig?> = repo.prefsFlow.state()

    init {
        viewModelScope.launch { repo.ensureSeeded() }
    }

    /** Runs a change on the repository. The engine picks it up on its next check, within moments. */
    fun change(block: suspend ConfigRepository.() -> Unit) {
        viewModelScope.launch { repo.block() }
    }

    fun updatePrefs(change: (PrefsConfig) -> PrefsConfig) {
        viewModelScope.launch {
            repo.prefs.update(change)
            MonitorService.sync(getApplication())
        }
    }
}
