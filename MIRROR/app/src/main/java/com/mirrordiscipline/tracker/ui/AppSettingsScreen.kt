package com.mirrordiscipline.tracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mirrordiscipline.tracker.engine.Limits
import com.mirrordiscipline.tracker.monitor.ReminderSender
import com.mirrordiscipline.tracker.monitor.SendResult
import kotlinx.coroutines.launch

/** Every setting here belongs to this one app and is saved the moment it changes. */
@Composable
fun AppSettingsScreen(vm: MirrorViewModel, pkg: String, go: (String) -> Unit, back: () -> Unit) {
    val apps by vm.apps.collectAsState()
    val collections by vm.collections.collectAsState()
    val messages by vm.messages.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val undo = LocalUndo.current
    var test by remember { mutableStateOf<SendResult?>(null) }
    val app = apps?.firstOrNull { it.packageName == pkg }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(app?.label ?: "App", back)
        if (apps != null && app == null) {
            Dim("This app is no longer in your list.", Modifier.padding(16.dp))
            return@Column
        }
        if (app == null) return@Column
        fun save(new: com.mirrordiscipline.tracker.engine.AppConfig) = vm.change { saveApp(new) }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Panel {
                SwitchRow("Monitor this app", app.enabled, if (app.enabled) "Reminders are active" else "Nothing is sent for this app") {
                    save(app.copy(enabled = it))
                }
            }
            Panel {
                Text("Timing", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Stepper("First notification", app.thresholdMinutes, Limits.THRESHOLD_MINUTES, "min",
                    format = { if (it == 0) "On opening" else "after $it min" }) { save(app.copy(thresholdMinutes = it)) }
                Dim(if (app.thresholdMinutes == 0) "Sent when you open the app. Never sent late, and not again while you stay in it."
                else "Sent when you have used the app for this long in one visit.")
                SwitchRow("Repeat reminders", app.repeatEnabled, "Only while you are still using the app") {
                    save(app.copy(repeatEnabled = it))
                }
                if (app.repeatEnabled) {
                    Stepper("Repeat every", app.repeatIntervalMinutes, Limits.REPEAT_INTERVAL_MINUTES, "min") { save(app.copy(repeatIntervalMinutes = it)) }
                    Stepper("Maximum per visit", app.maxPerVisit, Limits.MAX_PER_VISIT, "total") { save(app.copy(maxPerVisit = it)) }
                    Dim("The total includes the first notification and starts again on your next visit.")
                }
                Stepper("Cooldown", app.cooldownMinutes, Limits.COOLDOWN_MINUTES, "min") { save(app.copy(cooldownMinutes = it)) }
                Dim("Least time between two notifications for this app, including after you reopen it.")
                if (app.repeatEnabled && app.cooldownMinutes > app.repeatIntervalMinutes) {
                    Dim("The cooldown is longer than the repeat interval, so repeats arrive every ${app.cooldownMinutes} min.", color = Warning)
                }
                Stepper("New visit after away", app.resetAfterSeconds, Limits.RESET_AFTER_SECONDS, "sec") { save(app.copy(resetAfterSeconds = it)) }
                Dim("Leaving for less than this, for example to pay or reply, continues the same visit. Time away is not counted as use.")
            }
            Panel {
                Text("Messages", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Dim("Pick the collection this app draws its notifications from.", Modifier.padding(bottom = 6.dp))
                collections.orEmpty().forEach { c ->
                    val enabled = messages.orEmpty().count { it.collectionId == c.id && it.enabled }
                    Chip("${c.name} · $enabled enabled", c.id == app.collectionId, Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        save(app.copy(collectionId = c.id))
                    }
                }
                if (messages.orEmpty().none { it.collectionId == app.collectionId && it.enabled }) {
                    Dim("This collection has no enabled messages, so nothing will be sent.", color = Warning)
                }
                LineButton("Manage messages", Modifier.padding(top = 8.dp)) { go("messages:${app.collectionId}") }
            }
            LineButton("Send a test notification", Modifier.fillMaxWidth()) {
                scope.launch { test = ReminderSender.send(context.applicationContext, vm.repo, app.packageName, test = true) }
            }
            when (test) {
                SendResult.SENT -> Dim("Sent. If no banner appeared, check Do Not Disturb and the Reminders channel in notification settings.")
                SendResult.NO_MESSAGES -> Dim("Not sent: the collection has no enabled messages.", color = Warning)
                SendResult.BLOCKED -> Dim("Not sent: notifications are blocked. Open Setup to allow them.", color = Warning)
                SendResult.UNKNOWN_APP -> Dim("Not sent: this app was just removed.", color = Warning)
                null -> {}
            }
            LineButton("Remove this app", Modifier.fillMaxWidth()) {
                vm.change { removeApp(app.packageName) }
                undo("${app.label} removed") { save(app) }
                back()
            }
        }
    }
}
