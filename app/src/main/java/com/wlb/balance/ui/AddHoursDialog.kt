package com.wlb.balance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Lets the user log hours they worked without the timer: pick a day, a start and an end time,
 * and whether they took their break. Breaks are paid, so with a break the whole span counts;
 * a skipped break is added on top (09:00–18:00 = 9h, or 10h with a skipped 1h break). An end time earlier than the start means the shift ran past midnight.
 * [onAdd] receives start and end (epoch millis) and the break length (millis).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddHoursDialog(
    defaultBreakMinutes: Int,
    onDismiss: () -> Unit,
    onAdd: (start: Long, end: Long, breakMillis: Long, tookBreak: Boolean) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    var date by remember { mutableStateOf(today) }
    var startTime by remember { mutableStateOf(LocalTime.of(9, 0)) }
    var endTime by remember { mutableStateOf(LocalTime.of(17, 0)) }
    var tookBreak by remember { mutableStateOf(true) }
    var breakMin by remember { mutableIntStateOf(defaultBreakMinutes.coerceAtLeast(15)) }
    var pickDate by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TimeField?>(null) }

    val start = date.atTime(startTime).atZone(zone)
    val overnight = !endTime.isAfter(startTime)
    val end = (if (overnight) date.plusDays(1) else date).atTime(endTime).atZone(zone)
    val spanMin = java.time.Duration.between(start, end).toMinutes().toInt()
    // Breaks are paid: a taken break still counts as work, a skipped one is added on top.
    val workedMin = spanMin + if (tookBreak) 0 else breakMin
    val error = if (end.toInstant().toEpochMilli() > System.currentTimeMillis()) "The end time is in the future." else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add hours") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LabeledButton("Day", date.format(dateFmt)) { pickDate = true }
                LabeledButton("Start", startTime.format(timeFmt)) { editing = TimeField.START }
                LabeledButton("End", endTime.format(timeFmt) + if (overnight) " (+1 day)" else "") {
                    editing = TimeField.END
                }
                Row(
                    Modifier.fillMaxWidth().toggleable(
                        value = tookBreak, role = Role.Switch, onValueChange = { tookBreak = it },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Took my break")
                        Text(
                            if (tookBreak) "Paid break, counts as work" else "Skipped, +${formatMinutes(breakMin)} added to work",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = tookBreak, onCheckedChange = null)
                }
                Stepper(
                    "Break length", formatMinutes(breakMin),
                    onMinus = { breakMin = (breakMin - 15).coerceAtLeast(15) },
                    onPlus = { breakMin = (breakMin + 15).coerceAtMost(4 * 60) },
                )
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text("Worked", color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            if (error == null) formatMinutes(workedMin) else "—",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            error ?: (formatMinutes(spanMin) + " shift" +
                                if (tookBreak) " incl. ${formatMinutes(breakMin)} paid break"
                                else " + ${formatMinutes(breakMin)} skipped break"),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (error != null) BadColor else MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = error == null,
                onClick = {
                    onAdd(start.toInstant().toEpochMilli(), end.toInstant().toEpochMilli(), breakMin * 60_000L, tookBreak)
                },
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (pickDate) {
        // DatePicker works in UTC midnight millis.
        val todayUtc = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtc
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }

    editing?.let { field ->
        val initial = if (field == TimeField.START) startTime else endTime
        val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (field == TimeField.START) "Start" else "End") },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    val t = LocalTime.of(state.hour, state.minute)
                    if (field == TimeField.START) startTime = t else endTime = t
                    editing = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}

private enum class TimeField { START, END }

@Composable
private fun LabeledButton(label: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = onClick) { Text(value) }
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        FilledTonalIconButton(onClick = onMinus) { Icon(Icons.Filled.Remove, contentDescription = "Less $label") }
        Text(
            value,
            modifier = Modifier.width(64.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        FilledTonalIconButton(onClick = onPlus) { Icon(Icons.Filled.Add, contentDescription = "More $label") }
    }
}
