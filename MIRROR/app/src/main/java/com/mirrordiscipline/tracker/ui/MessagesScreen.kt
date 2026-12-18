package com.mirrordiscipline.tracker.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.mirrordiscipline.tracker.engine.Limits
import com.mirrordiscipline.tracker.engine.MessageConfig
import com.mirrordiscipline.tracker.engine.PickMode
import kotlinx.coroutines.delay

/** Add or edit a message. The keyboard opens at once; an outside tap does not discard what you typed. */
@Composable
fun MessageDialog(vm: MirrorViewModel, existing: MessageConfig?, initialCollection: Long, onClose: () -> Unit) {
    val collections by vm.collections.collectAsState()
    var text by rememberSaveable { mutableStateOf(existing?.text ?: "") }
    var collection by rememberSaveable { mutableStateOf(existing?.collectionId ?: initialCollection) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { focus.requestFocus() } }

    AlertDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(if (existing == null) "New message" else "Edit message") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextEntry(text, { text = it.take(Limits.MAX_MESSAGE_LENGTH) }, "Say it the way you need to hear it",
                    Modifier.focusRequester(focus), maxLines = 6)
                Dim("Collection")
                collections.orEmpty().forEach { c -> Chip(c.name, c.id == collection, Modifier.fillMaxWidth()) { collection = c.id } }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank() && collections.orEmpty().any { it.id == collection },
                onClick = {
                    val row = existing?.copy(text = text.trim(), collectionId = collection)
                        ?: MessageConfig(0, collection, text.trim(), true, System.currentTimeMillis())
                    vm.change { saveMessage(row) }
                    onClose()
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

@Composable
private fun NameDialog(title: String, initial: String, onSave: (String) -> Unit, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { TextEntry(name, { name = it.take(Limits.MAX_NAME_LENGTH) }, "Name", maxLines = 1) },
        confirmButton = { TextButton({ onSave(name); onClose() }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

/** The Notification Manager: collections of messages, and the messages inside each. */
@Composable
fun MessagesScreen(vm: MirrorViewModel, openCollection: Long?, back: () -> Unit) {
    val collections by vm.collections.collectAsState()
    val messages by vm.messages.collectAsState()
    val apps by vm.apps.collectAsState()
    val undo = LocalUndo.current
    var chosen by rememberSaveable { mutableStateOf(openCollection ?: -1L) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var newCollection by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Messages", back)
        val cols = collections ?: return@Column
        val all = messages.orEmpty()
        val selected = cols.firstOrNull { it.id == chosen } ?: cols.firstOrNull()
        if (selected == null) {
            Dim("No collections.", Modifier.padding(16.dp))
            return@Column
        }
        val list = all.filter { it.collectionId == selected.id }
        val users = apps.orEmpty().filter { it.collectionId == selected.id }

        MainButton("+  Add Message", Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { adding = true }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cols.forEach { c -> Chip(c.name, c.id == selected.id) { chosen = c.id } }
            Chip("+ New collection", false) { newCollection = true }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Panel {
                    Text(selected.name, fontSize = 16.sp)
                    Dim("${list.size} saved · ${list.count { it.enabled }} enabled")
                    Dim("Used by: " + (users.joinToString { it.label }.ifEmpty { "no app yet" }))
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Random", selected.mode == PickMode.RANDOM, Modifier.weight(1f)) { vm.change { setCollectionMode(selected.id, PickMode.RANDOM) } }
                        Chip("In order", selected.mode == PickMode.SEQUENTIAL, Modifier.weight(1f)) { vm.change { setCollectionMode(selected.id, PickMode.SEQUENTIAL) } }
                    }
                    Dim(if (selected.mode == PickMode.RANDOM) "A random enabled message, never the same one twice in a row when there is a choice."
                    else "Enabled messages one after another, then back to the start.", Modifier.padding(top = 4.dp))
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LineButton("Rename", Modifier.weight(1f)) { renaming = true }
                        LineButton("Delete collection", Modifier.weight(1f), enabled = cols.size > 1) {
                            vm.change {
                                val deleted = deleteCollection(selected.id)
                                if (deleted != null) undo("Collection deleted") { vm.change { restoreCollection(deleted) } }
                            }
                        }
                    }
                    if (cols.size == 1) Dim("The last collection cannot be deleted.", Modifier.padding(top = 4.dp))
                    if (list.none { it.enabled } && users.isNotEmpty()) Dim("No enabled messages, so ${users.joinToString { it.label }} will send nothing.", Modifier.padding(top = 4.dp), Warning)
                }
            }
            if (list.isEmpty()) item { Dim("No messages in this collection yet.") }
            items(list, key = { it.id }) { m ->
                Panel {
                    Text(m.text, color = if (m.enabled) TextMain else TextDim, fontSize = 15.sp, lineHeight = 21.sp)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Switch(m.enabled, { on -> vm.change { saveMessage(m.copy(enabled = on)) } })
                        Dim(if (m.enabled) "  Enabled" else "  Disabled", Modifier.weight(1f))
                        IconButton({ editingId = m.id }) { Icon(Icons.Outlined.Edit, "Edit message", tint = TextDim) }
                        IconButton({
                            vm.change { deleteMessage(m.id) }
                            undo("Message deleted") { vm.change { saveMessage(m) } }
                        }) { Icon(Icons.Outlined.Delete, "Delete message", tint = TextDim) }
                    }
                }
            }
        }

        if (adding) MessageDialog(vm, null, selected.id) { adding = false }
        all.firstOrNull { it.id == editingId }?.let { m -> MessageDialog(vm, m, m.collectionId) { editingId = null } }
        if (newCollection) NameDialog("New collection", "", { name ->
            vm.change { addCollection(name)?.let { chosen = it } }
        }) { newCollection = false }
        if (renaming) NameDialog("Rename collection", selected.name, { name ->
            vm.change { renameCollection(selected.id, name) }
        }) { renaming = false }
    }
}
