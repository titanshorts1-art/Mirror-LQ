package com.mirrordiscipline.tracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.mirrordiscipline.tracker.data.FoodEntry
import com.mirrordiscipline.tracker.data.SessionEntry
import com.mirrordiscipline.tracker.engine.LogText

/** The shared shape of a food entry and a session. */
private data class Entry(val id: Long, val day: Long, val minuteOfDay: Int, val text: String, val duration: Int?)

@Composable
fun FoodScreen(vm: MirrorViewModel, back: () -> Unit) {
    fun FoodEntry.entry() = Entry(id, day, minuteOfDay, text, null)
    fun Entry.row() = FoodEntry(id, day, minuteOfDay, text)
    DayLog(
        title = "Health & Diet", copyTitle = "Food log", placeholder = "What did you eat?", withDuration = false, back = back,
        load = { day ->
            val rows by remember(day) { vm.dao.foodFlow(day) }.collectAsState(null)
            rows?.takeIf { it.all { r -> r.day == day } }?.map { it.entry() }
        },
        save = { vm.write { saveFood(it.row()) } },
        delete = { vm.write { deleteFood(it.row()) } },
    )
}

@Composable
fun SessionsScreen(vm: MirrorViewModel, back: () -> Unit) {
    fun SessionEntry.entry() = Entry(id, day, minuteOfDay, text, durationMinutes)
    fun Entry.row() = SessionEntry(id, day, minuteOfDay, text, duration)
    DayLog(
        title = "Daily Sessions", copyTitle = "Daily sessions", placeholder = "What did you actually do?", withDuration = true, back = back,
        load = { day ->
            val rows by remember(day) { vm.dao.sessionsFlow(day) }.collectAsState(null)
            rows?.takeIf { it.all { r -> r.day == day } }?.map { it.entry() }
        },
        save = { vm.write { saveSession(it.row()) } },
        delete = { vm.write { deleteSession(it.row()) } },
    )
}

@Composable
private fun DurationField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value, { onChange(it.filter(Char::isDigit).take(4)) }, modifier,
        placeholder = { Text("Mins (optional)", color = TextDim, fontSize = 13.sp) }, singleLine = true, shape = Corner,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun DayLog(
    title: String, copyTitle: String, placeholder: String, withDuration: Boolean, back: () -> Unit,
    load: @Composable (Long) -> List<Entry>?, save: (Entry) -> Unit, delete: (Entry) -> Unit,
) {
    val context = LocalContext.current
    val undo = LocalUndo.current
    val now = rememberNow()
    // Null means "today" and "now", so both stay current while the screen is open.
    var chosenDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var chosenTime by rememberSaveable { mutableStateOf<Int?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val day = chosenDay ?: now.day
    val loaded = load(day)
    val entries = loaded.orEmpty()

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, back) {
            LineButton("Copy day", enabled = entries.isNotEmpty()) {
                copyText(context, copyTitle,
                    LogText.dayLog(copyTitle, day, entries.map { LogText.Line(it.minuteOfDay, it.text, it.duration) }))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ chosenDay = day - 1 }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous day") }
            TextButton({ chosenDay = null }, Modifier.weight(1f)) {
                Text(if (day == now.day) "Today · ${LogText.day(day)}" else "${LogText.day(day)}  (tap for today)",
                    textAlign = TextAlign.Center, fontSize = 13.sp)
            }
            IconButton({ chosenDay = (day + 1).takeIf { it < now.day } }, enabled = day < now.day) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next day")
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (loaded != null && entries.isEmpty()) item { Dim("Nothing recorded for this day.") }
            items(entries, key = { it.id }) { e ->
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Dim(LogText.time(e.minuteOfDay) + (e.duration?.let { " · ${LogText.duration(it)}" } ?: ""))
                            Text(e.text, fontSize = 15.sp, lineHeight = 21.sp)
                        }
                        IconButton({ editingId = e.id }) { Icon(Icons.Outlined.Edit, "Edit entry", tint = TextDim) }
                        IconButton({ delete(e); undo("Entry deleted") { save(e) } }) {
                            Icon(Icons.Outlined.Delete, "Delete entry", tint = TextDim)
                        }
                    }
                }
            }
        }
        // Entry bar stays at the bottom, above the keyboard.
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextEntry(text, { text = it }, placeholder, maxLines = 3)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeButton(if (withDuration) "Start" else "", chosenTime ?: now.minuteOfDay) { chosenTime = it }
                if (withDuration) DurationField(minutes, { minutes = it }, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                MainButton("Add", enabled = text.isNotBlank()) {
                    save(Entry(0, day, chosenTime ?: now.minuteOfDay, text.trim(), minutes.toIntOrNull()?.takeIf { it > 0 }))
                    text = ""; minutes = ""; chosenTime = null
                }
            }
        }
    }

    entries.firstOrNull { it.id == editingId }?.let { original ->
        var draft by rememberSaveable(original.id) { mutableStateOf(original.text) }
        var draftTime by rememberSaveable(original.id) { mutableStateOf(original.minuteOfDay) }
        var draftMinutes by rememberSaveable(original.id) { mutableStateOf(original.duration?.toString() ?: "") }
        AlertDialog(
            onDismissRequest = { editingId = null },
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text("Edit entry") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextEntry(draft, { draft = it }, placeholder)
                    TimeButton("Time", draftTime) { draftTime = it }
                    if (withDuration) DurationField(draftMinutes, { draftMinutes = it }, Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = draft.isNotBlank(), onClick = {
                    save(original.copy(text = draft.trim(), minuteOfDay = draftTime,
                        duration = draftMinutes.toIntOrNull()?.takeIf { it > 0 }))
                    editingId = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ editingId = null }) { Text("Cancel") } },
        )
    }
}
