package com.mirrordiscipline.tracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.mirrordiscipline.tracker.data.Goal

private val periods = listOf("YEAR" to "Year", "MONTH" to "Month", "WEEK" to "Week", "DAY" to "Day")

@Composable
fun GoalsScreen(vm: MirrorViewModel, back: () -> Unit) {
    val goals by vm.goals.collectAsState()
    var period by rememberSaveable { mutableStateOf("DAY") }
    // One draft per section, so switching sections never moves half-typed text.
    val drafts = periods.map { (id, _) -> key(id) { rememberSaveable { mutableStateOf("") } } }
    var draft by drafts[periods.indexOfFirst { it.first == period }]
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val undo = LocalUndo.current
    val list = goals.filter { it.period == period }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Goals", back)
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            periods.forEach { (id, label) -> Chip(label, id == period, Modifier.weight(1f)) { period = id } }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list.isEmpty()) item { Dim("No goals here yet.") }
            items(list, key = { it.id }) { goal ->
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(goal.text, Modifier.weight(1f), fontSize = 15.sp, lineHeight = 21.sp)
                        IconButton({ editingId = goal.id }) { Icon(Icons.Outlined.Edit, "Edit goal", tint = TextDim) }
                        IconButton({
                            vm.write { deleteGoal(goal) }
                            undo("Goal deleted") { vm.write { saveGoal(goal) } }
                        }) { Icon(Icons.Outlined.Delete, "Delete goal", tint = TextDim) }
                    }
                }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextEntry(draft, { draft = it }, "New goal", Modifier.weight(1f), maxLines = 3)
            MainButton("Add", enabled = draft.isNotBlank()) {
                val goal = Goal(period = period, text = draft.trim())
                vm.write { saveGoal(goal) }
                draft = ""
            }
        }
    }

    goals.firstOrNull { it.id == editingId }?.let { original: Goal ->
        var text by rememberSaveable(original.id) { mutableStateOf(original.text) }
        AlertDialog(
            onDismissRequest = { editingId = null },
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text("Edit goal") },
            text = { TextEntry(text, { text = it }, "Goal") },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    vm.write { saveGoal(original.copy(text = text.trim())) }
                    editingId = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ editingId = null }) { Text("Cancel") } },
        )
    }
}
