package com.mirrordiscipline.tracker.engine

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

object LogText {
    private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)

    fun day(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dayFormat)

    fun time(minuteOfDay: Int): String = String.format(Locale.ENGLISH, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)

    fun duration(minutes: Int): String = when {
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0 -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }

    data class Line(val minuteOfDay: Int, val text: String, val durationMinutes: Int? = null)

    fun dayLog(title: String, epochDay: Long, lines: List<Line>): String = buildString {
        append(title).append(" — ").append(day(epochDay)).append("\n")
        lines.sortedBy { it.minuteOfDay }.forEach {
            append("\n").append(time(it.minuteOfDay))
            it.durationMinutes?.let { d -> append(" (").append(duration(d)).append(")") }
            // Indent extra lines so each entry stays visibly separate.
            append(" — ").append(it.text.trim().replace("\n", "\n    "))
        }
    }
}
