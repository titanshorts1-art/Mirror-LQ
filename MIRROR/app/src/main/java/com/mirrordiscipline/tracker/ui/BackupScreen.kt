package com.mirrordiscipline.tracker.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mirrordiscipline.tracker.monitor.MonitorService
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_BACKUP_BYTES = 2_000_000

@Composable
fun BackupScreen(vm: MirrorViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val undo = LocalUndo.current
    var message by remember { mutableStateOf<String?>(null) }
    var pasted by rememberSaveable { mutableStateOf("") }

    suspend fun restore(text: String) {
        val before = vm.repo.exportBackup()
        val result = vm.repo.restoreBackup(text)
        if (result.isSuccess) {
            MonitorService.sync(context)
            message = "Backup restored."
            undo("Backup restored") { scope.launch { vm.repo.restoreBackup(before); MonitorService.sync(context) } }
        } else {
            message = "Not restored: ${result.exceptionOrNull()?.message}. Nothing was changed."
        }
    }

    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val text = vm.repo.exportBackup()
            message = try {
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
                    out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
                "Backup saved."
            } catch (e: Exception) {
                "Could not save the file: ${e.message}"
            }
        }
    }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { s ->
                        val buf = ByteArray(MAX_BACKUP_BYTES + 1)
                        var n = 0
                        while (n < buf.size) {
                            val r = s.read(buf, n, buf.size - n)
                            if (r < 0) break
                            n += r
                        }
                        if (n > MAX_BACKUP_BYTES) null else String(buf, 0, n, Charsets.UTF_8)
                    }
                }
            } catch (e: Exception) {
                null
            }
            if (text == null) message = "Could not read that file, or it is too large to be a MIRROR backup." else restore(text)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Backup & restore", back)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Panel {
                Text("Your data stays on this phone", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Dim("A backup holds your apps, their rules, your messages and collections, and your settings. Nothing is uploaded anywhere. Android's own cloud backup is off, so uninstalling MIRROR or clearing its storage permanently deletes everything. Save a backup first. Updating MIRROR keeps your data.",
                    Modifier.padding(top = 4.dp))
            }
            MainButton("Save backup to a file", Modifier.fillMaxWidth()) { saveFile.launch("mirror-backup.json") }
            LineButton("Restore from a file", Modifier.fillMaxWidth()) { openFile.launch(arrayOf("*/*")) }
            Panel {
                Text("Or use text", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                LineButton("Copy backup text", Modifier.padding(top = 8.dp).fillMaxWidth()) {
                    scope.launch { copyText(context, "MIRROR backup", vm.repo.exportBackup()) }
                }
                TextEntry(pasted, { pasted = it }, "Paste backup text here", Modifier.padding(top = 8.dp), maxLines = 5)
                LineButton("Restore from pasted text", Modifier.padding(top = 8.dp).fillMaxWidth(), enabled = pasted.isNotBlank()) {
                    scope.launch { restore(pasted); if (message?.startsWith("Backup restored") == true) pasted = "" }
                }
            }
            Dim("Restoring replaces everything now in the app. You get an Undo for a few seconds afterwards. A file that is not a complete, valid MIRROR backup is refused without changing anything.")
            message?.let { Dim(it, color = if (it.startsWith("Backup")) TextMain else Warning) }
        }
    }
}
