package com.mirrordiscipline.tracker.ui

import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mirrordiscipline.tracker.engine.LogText
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay

val Background = Color(0xFF0B0B0C)
val SurfaceDark = Color(0xFF131315)
val Line = Color(0xFF2C2C30)
val TextMain = Color(0xFFF2F2F2)
val TextDim = Color(0xFF93939A)
val Warning = Color(0xFFE0B25C)

@Composable
fun MirrorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = TextMain, onPrimary = Background,
            secondaryContainer = SurfaceDark, onSecondaryContainer = TextMain,
            background = Background, onBackground = TextMain,
            surface = Background, onSurface = TextMain,
            surfaceVariant = SurfaceDark, onSurfaceVariant = TextDim,
            surfaceContainer = SurfaceDark, surfaceContainerHigh = SurfaceDark,
            surfaceContainerHighest = SurfaceDark,
            outline = Line, outlineVariant = Line,
        ),
        content = content,
    )
}

val Corner = RoundedCornerShape(14.dp)

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit, action: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
        action()
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(Corner).background(SurfaceDark).border(1.dp, Line, Corner).padding(14.dp), content = content)
}

@Composable
fun Chip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.clip(shape).background(if (selected) TextMain else Color.Transparent)
            .border(1.dp, if (selected) TextMain else Line, shape)
            .clickable(onClick = onClick).heightIn(min = 42.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) Background else TextMain, fontSize = 13.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun MainButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = Corner) {
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun LineButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.heightIn(min = 44.dp), enabled = enabled, shape = Corner,
        border = BorderStroke(1.dp, Line), contentPadding = PaddingValues(horizontal = 12.dp)) { Text(label) }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = TextDim, fontSize = 12.sp)
        }
        Switch(checked, onChange)
    }
}

@Composable
fun Dim(text: String, modifier: Modifier = Modifier, color: Color = TextDim) {
    Text(text, modifier, color = color, fontSize = 13.sp, lineHeight = 18.sp)
}

/** − value +, and tap the value to type an exact number. */
@Composable
fun Stepper(label: String, value: Int, range: IntRange, unit: String = "", format: ((Int) -> String)? = null, onChange: (Int) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 8.dp), fontSize = 15.sp)
        LineButton("−", Modifier.width(48.dp), value > range.first) { onChange((value - 1).coerceIn(range)) }
        TextButton({ editing = true }, Modifier.widthIn(min = 88.dp)) { Text(format?.invoke(value) ?: "$value $unit".trim()) }
        LineButton("+", Modifier.width(48.dp), value < range.last) { onChange((value + 1).coerceIn(range)) }
    }
    if (editing) {
        var typed by remember { mutableStateOf(value.toString()) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(label) },
            text = {
                OutlinedTextField(typed, { typed = it.filter(Char::isDigit).take(4) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text("${range.first} to ${range.last} $unit") })
            },
            confirmButton = {
                TextButton({ typed.toIntOrNull()?.let { onChange(it.coerceIn(range)) }; editing = false }) { Text("Save") }
            },
            dismissButton = { TextButton({ editing = false }) { Text("Cancel") } },
        )
    }
}

fun pickTime(context: Context, minuteOfDay: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(context, { _, h, m -> onPicked(h * 60 + m) }, minuteOfDay / 60, minuteOfDay % 60, true).show()
}

@Composable
fun TimeButton(label: String, minuteOfDay: Int, modifier: Modifier = Modifier, onPicked: (Int) -> Unit) {
    val context = LocalContext.current
    LineButton("$label ${LogText.time(minuteOfDay)}".trim(), modifier) { pickTime(context, minuteOfDay, onPicked) }
}

@Composable
fun TextEntry(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, maxLines: Int = 4) {
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(), placeholder = { Text(placeholder, color = TextDim) },
        maxLines = maxLines, shape = Corner,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
}

data class Now(val day: Long, val minuteOfDay: Int)

private fun readNow(): Now = LocalTime.now().let { Now(LocalDate.now().toEpochDay(), it.hour * 60 + it.minute) }

/** Today and the current time, kept up to date across midnight. */
@Composable
fun rememberNow(): Now {
    var now by remember { mutableStateOf(readNow()) }
    LaunchedEffect(Unit) { while (true) { now = readNow(); delay(5_000) } }
    return now
}

fun copyText(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13 and later show their own "copied" confirmation.
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}
