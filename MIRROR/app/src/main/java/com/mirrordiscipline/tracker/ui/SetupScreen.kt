package com.mirrordiscipline.tracker.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mirrordiscipline.tracker.monitor.MonitorService
import com.mirrordiscipline.tracker.monitor.Permissions
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class Access(val usage: Boolean, val notifications: Boolean, val battery: Boolean)

/** Re-checked every second so it updates when the user comes back from system settings. */
@Composable
fun rememberAccess(): Access {
    val context = LocalContext.current
    fun read() = Access(Permissions.usageAccess(context), Permissions.notifications(context), Permissions.batteryUnrestricted(context))
    var access by remember { mutableStateOf(read()) }
    LaunchedEffect(Unit) { while (true) { access = read(); delay(1_000) } }
    return access
}

@Composable
private fun PermissionPanel(title: String, why: String, granted: Boolean, action: String, onClick: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 15.sp)
            Dim(if (granted) "Allowed ✓" else "Needed", color = if (granted) TextDim else Warning)
        }
        Dim(why, Modifier.padding(top = 4.dp))
        if (!granted) LineButton(action, Modifier.padding(top = 8.dp), onClick = onClick)
    }
}

@Composable
fun SetupScreen(vm: MirrorViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val prefs by vm.prefs.collectAsState()
    val apps by vm.apps.collectAsState()
    val status by MonitorService.status.collectAsState()
    val access = rememberAccess()
    val scope = rememberCoroutineScope()
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Android stops showing the prompt after repeated refusals, so fall back to settings.
        if (!granted) Permissions.openNotificationSettings(context)
    }
    LaunchedEffect(access.usage) { MonitorService.sync(context) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Setup", back)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            prefs?.let { p ->
                Panel {
                    SwitchRow("All reminders", p.masterEnabled, if (p.masterEnabled) "Master switch is on" else "Everything is off") { on ->
                        vm.updatePrefs { it.copy(masterEnabled = on) }
                    }
                }
            }
            PermissionPanel("Notifications", "Needed to show your reminders.", access.notifications, "Allow notifications") {
                if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                else Permissions.openNotificationSettings(context)
            }
            PermissionPanel(
                "Usage access",
                "Lets MIRROR see which app is in front and for how long. It cannot see what you do inside an app. Choose MIRROR in the list and turn access on. If the switch is greyed out, open App info, tap ⋮, choose \"Allow restricted settings\", then try again.",
                access.usage, "Open usage access",
            ) { Permissions.openUsageAccess(context) }
            if (!access.usage) LineButton("Open App info") { Permissions.openAppInfo(context) }
            PermissionPanel(
                "Unrestricted battery (recommended)",
                "Makes Android much less likely to stop monitoring, and lets MIRROR restart itself if it is stopped. On Xiaomi, Oppo, Vivo, Realme, OnePlus or Samsung phones, also allow auto-start or background activity for MIRROR if your phone offers it.",
                access.battery, "Allow",
            ) { Permissions.requestBatteryExemption(context) }

            prefs?.let { s ->
                Panel {
                    SwitchRow("Quiet hours", s.quietEnabled, "No reminders during this time") { on ->
                        vm.updatePrefs { it.copy(quietEnabled = on) }
                    }
                    if (s.quietEnabled) {
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TimeButton("From", s.quietStartMinute, Modifier.weight(1f)) { m -> vm.updatePrefs { it.copy(quietStartMinute = m) } }
                            TimeButton("Until", s.quietEndMinute, Modifier.weight(1f)) { m -> vm.updatePrefs { it.copy(quietEndMinute = m) } }
                        }
                        if (s.quietStartMinute == s.quietEndMinute) Dim("Start and end match, so there is no quiet time.", color = Warning)
                    }
                }
            }

            Panel {
                Text("Monitoring status", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                val working = status.running && access.usage && status.problem == null
                Dim(if (working) "Running" else "Not working", color = if (working) TextMain else Warning)
                if (status.lastCheckAt > 0) Dim("Last check: ${DateFormat.getTimeInstance().format(Date(status.lastCheckAt))}")
                status.lastForeground?.let { pkg ->
                    Dim("Last app detected: ${apps?.firstOrNull { it.packageName == pkg }?.label ?: pkg}")
                }
                status.problem?.let { Dim(it, color = Warning) }
                if (!access.usage) Dim("Usage access is off, so MIRROR cannot detect any app.", color = Warning)
                Dim("Android shows a small permanent notification while monitoring runs. Force-stopping MIRROR stops reminders until you open it again. If Android stops it on its own, MIRROR tries to restart itself about every 15 minutes, and tells you if it cannot.",
                    Modifier.padding(top = 4.dp))
                LineButton("Restart monitoring", Modifier.padding(top = 8.dp)) { scope.launch { MonitorService.sync(context) } }
            }
        }
    }
}
