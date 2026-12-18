package com.mirrordiscipline.tracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.mirrordiscipline.tracker.monitor.MonitorService
import com.mirrordiscipline.tracker.monitor.Notifier
import com.mirrordiscipline.tracker.ui.MirrorApp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifier.createChannels(this)
        setContent { MirrorApp() }
    }

    override fun onResume() {
        super.onResume()
        // Restarts monitoring if Android stopped it, or if access was just granted.
        lifecycleScope.launch { MonitorService.sync(this@MainActivity) }
    }
}
