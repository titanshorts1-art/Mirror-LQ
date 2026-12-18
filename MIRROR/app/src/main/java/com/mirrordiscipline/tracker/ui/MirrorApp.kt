package com.mirrordiscipline.tracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mirrordiscipline.tracker.monitor.MonitorService
import kotlinx.coroutines.launch

/** Offers a short "Undo" after a delete, instead of asking for confirmation first. */
val LocalUndo = staticCompositionLocalOf<(String, () -> Unit) -> Unit> { { _, _ -> } }

@Composable
fun MirrorApp() = MirrorTheme {
    val vm: MirrorViewModel = viewModel()
    // A tiny back stack of route names. A route may carry an argument: "app:com.example.app".
    val stackSaver = remember {
        listSaver<SnapshotStateList<String>, String>(
            save = { it.toList() },
            restore = { saved -> mutableStateListOf<String>().apply { addAll(saved) } },
        )
    }
    val stack = rememberSaveable(saver = stackSaver) { mutableStateListOf("home") }
    val go: (String) -> Unit = { if (stack.last() != it) stack.add(it) }
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    BackHandler(stack.size > 1, back)

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val undo: (String, () -> Unit) -> Unit = { label, restore ->
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(label, "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) restore()
        }
    }

    Surface(Modifier.fillMaxSize(), color = Background) {
        CompositionLocalProvider(LocalUndo provides undo) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                val holder = rememberSaveableStateHolder()
                val route = stack.last()
                holder.SaveableStateProvider(route) {
                    val arg = route.substringAfter(':', "")
                    when (route.substringBefore(':')) {
                        "apps" -> AppsScreen(vm, go, back)
                        "app" -> AppSettingsScreen(vm, arg, go, back)
                        "picker" -> AppPickerScreen(vm, back)
                        "messages" -> MessagesScreen(vm, arg.toLongOrNull(), back)
                        "setup" -> SetupScreen(vm, back)
                        "backup" -> BackupScreen(vm, back)
                        else -> HomeScreen(vm, go)
                    }
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Composable
private fun HomeScreen(vm: MirrorViewModel, go: (String) -> Unit) {
    val prefs by vm.prefs.collectAsState()
    val access = rememberAccess()
    val monitor by MonitorService.status.collectAsState()
    val (text, ok) = when {
        !access.usage -> "Monitoring is OFF: usage access is needed. Tap to fix." to false
        !access.notifications -> "Reminders are blocked: notification permission is needed. Tap to fix." to false
        prefs?.masterEnabled == false -> "All reminders are switched off." to false
        monitor.problem != null -> "${monitor.problem}. Tap for details." to false
        monitor.running -> "Monitoring is running." to true
        else -> "Monitoring is not running yet. Tap for details." to false
    }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("MIRROR", Modifier.padding(top = 12.dp), fontSize = 22.sp, letterSpacing = 8.sp, fontWeight = FontWeight.Light)
        Dim(text, Modifier.padding(top = 8.dp).clickable { go("setup") }, color = if (ok) TextDim else Warning)
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Tile("Apps", "What to watch", Icons.Outlined.CheckCircle, Modifier.weight(1f)) { go("apps") }
                Tile("Messages", "What you'll read", Icons.Outlined.Notifications, Modifier.weight(1f)) { go("messages") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Tile("Setup", "Permissions, quiet hours", Icons.Outlined.Settings, Modifier.weight(1f)) { go("setup") }
                Tile("Backup", "Save or restore", Icons.Outlined.Share, Modifier.weight(1f)) { go("backup") }
            }
        }
    }
}

@Composable
private fun Tile(title: String, subtitle: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.aspectRatio(1f).clip(shape).background(SurfaceDark).border(1.dp, Line, shape).clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, null, Modifier.size(30.dp), tint = TextMain)
        Column {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
            Text(subtitle, color = TextDim, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}
