package com.mirrordiscipline.tracker.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mirrordiscipline.tracker.engine.AppConfig
import com.mirrordiscipline.tracker.engine.Limits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(val packageName: String, val label: String)

private fun loadInstalled(context: Context): List<InstalledApp> {
    val pm = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(launcher, 0)
        .map { InstalledApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .filter { it.packageName != context.packageName }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}

/** Null while loading. */
@Composable
fun rememberInstalled(): List<InstalledApp>? {
    val context = LocalContext.current
    return produceState<List<InstalledApp>?>(null) {
        value = withContext(Dispatchers.IO) { loadInstalled(context) }
    }.value
}

/** The App Manager: every monitored app, with its own switch. Tap one to change its rules. */
@Composable
fun AppsScreen(vm: MirrorViewModel, go: (String) -> Unit, back: () -> Unit) {
    val apps by vm.apps.collectAsState()
    val collections by vm.collections.collectAsState()
    val messages by vm.messages.collectAsState()
    val installed = rememberInstalled()
    val installedIds = installed?.map { it.packageName }?.toSet()

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Apps", back)
        MainButton("+  Add app", Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { go("picker") }
        val list = apps ?: return@Column
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list.isEmpty()) item { Dim("No apps yet. Tap Add app to choose what MIRROR should watch.") }
            items(list, key = { it.packageName }) { app ->
                val collection = collections?.firstOrNull { it.id == app.collectionId }
                val usable = messages?.any { it.collectionId == app.collectionId && it.enabled } ?: true
                Panel(Modifier.clickable { go("app:${app.packageName}") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(app.label, fontSize = 16.sp)
                            Dim(app.timingSummary())
                            Dim("Messages: ${collection?.name ?: "none"}")
                            if (!usable) Dim("This collection has no enabled messages, so nothing will be sent.", color = Warning)
                            if (installedIds != null && app.packageName !in installedIds) {
                                Dim("Not found on this phone.", color = Warning)
                            }
                        }
                        Switch(app.enabled, { on -> vm.change { saveApp(app.copy(enabled = on)) } })
                    }
                }
            }
        }
    }
}

@Composable
fun AppPickerScreen(vm: MirrorViewModel, back: () -> Unit) {
    val watched by vm.apps.collectAsState()
    val collections by vm.collections.collectAsState()
    val installed = rememberInstalled()
    val undo = LocalUndo.current
    var query by rememberSaveable { mutableStateOf("") }
    var manual by rememberSaveable { mutableStateOf(false) }
    var manualName by rememberSaveable { mutableStateOf("") }
    var manualPackage by rememberSaveable { mutableStateOf("") }
    val byPackage = watched.orEmpty().associateBy { it.packageName }
    val firstCollection = collections?.firstOrNull()?.id
    val shown = installed.orEmpty().filter {
        it.label.contains(query.trim(), true) || it.packageName.contains(query.trim(), true)
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Add apps", back) { TextButton(back) { Text("Done") } }
        TextEntry(query, { query = it }, "Search installed apps", Modifier.padding(horizontal = 16.dp), maxLines = 1)
        if (watched != null && watched!!.size >= Limits.MAX_APPS) Dim("You have reached the limit of ${Limits.MAX_APPS} apps.", Modifier.padding(16.dp), Warning)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
            item {
                TextButton({ manual = !manual }) { Text(if (manual) "Hide" else "Not in the list? Add by package name") }
                if (manual) Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                    TextEntry(manualName, { manualName = it }, "Name, for example Reddit", maxLines = 1)
                    TextEntry(manualPackage, { manualPackage = it.trim() }, "Package name, for example com.reddit.frontpage", maxLines = 1)
                    MainButton("Add", Modifier.fillMaxWidth(), enabled = manualPackage.contains('.') && firstCollection != null) {
                        val c = firstCollection ?: return@MainButton
                        vm.change { saveApp(AppConfig(manualPackage, manualName.ifBlank { manualPackage }, c)) }
                        manualName = ""; manualPackage = ""; manual = false
                    }
                }
            }
            if (installed == null) item { Dim("Loading apps…") }
            else if (shown.isEmpty()) item { Dim("No matching apps.") }
            items(shown, key = { it.packageName }) { app ->
                val current = byPackage[app.packageName]
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = watched != null && firstCollection != null) {
                        if (current != null) {
                            vm.change { removeApp(app.packageName) }
                            undo("${app.label} removed") { vm.change { saveApp(current) } }
                        } else {
                            vm.change { saveApp(AppConfig(app.packageName, app.label, firstCollection!!)) }
                        }
                    }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(app.label, fontSize = 15.sp)
                        if (current != null) Dim("Monitored. Tap to remove.")
                    }
                    Checkbox(current != null, null)
                }
                HorizontalDivider()
            }
        }
    }
}
