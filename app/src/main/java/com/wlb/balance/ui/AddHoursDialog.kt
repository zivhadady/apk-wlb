package com.wlb.balance.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.wlb.balance.data.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.wlb.balance.data.ActiveSession
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import com.wlb.balance.data.WorkSession
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val dateFmt get() = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")
private val timeFmt get() = DateTimeFormatter.ofPattern("HH:mm")

data class SessionFormResult(
    val start: Long,
    val end: Long?,
    val breakMillis: Long,
    val manual: Boolean,
    val tookBreak: Boolean,
    val runTimer: Boolean,
)

/** Dialog for editing a saved [WorkSession] (including clearing its end time). */
@Composable
fun EditSessionDialog(
    session: WorkSession,
    defaultBreakMinutes: Int,
    hasActiveSession: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (SessionFormResult) -> Unit,
) {
    val breakMin = if (session.manual) {
        val raw = ((session.paidBreakMillis.takeIf { it > 0 } ?: session.creditMillis) / 60_000).toInt()
        if (raw > 0) raw else if (session.paidBreakMillis == 0L && session.creditMillis == 0L) 0 else defaultBreakMinutes
    } else {
        (session.breakMillis / 60_000).toInt()
    }
    SessionDialog(
        title = tr("Edit time", "עריכת שעות"),
        confirmLabel = tr("Save", "שמירה"),
        initialStart = session.start,
        initialEnd = session.end,
        isManual = session.manual,
        initialBreakMinutes = breakMin,
        initialTookBreak = session.creditMillis == 0L,
        isEditingActive = false,
        hasOtherActive = hasActiveSession,
        onDismiss = onDismiss,
        onDelete = onDelete,
        onSave = onSave,
    )
}

/** Dialog for editing the currently running [ActiveSession] (start time, breaks, or setting an end time). */
@Composable
fun EditActiveSessionDialog(
    active: ActiveSession,
    defaultBreakMinutes: Int,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (SessionFormResult) -> Unit,
) {
    val now = System.currentTimeMillis()
    val breakMin = if (active.manual) {
        val raw = ((active.paidBreakMillis.takeIf { it > 0 } ?: active.creditMillis) / 60_000).toInt()
        if (raw > 0) raw else if (active.paidBreakMillis == 0L && active.creditMillis == 0L) 0 else defaultBreakMinutes
    } else {
        (active.breakMillis(now) / 60_000).toInt()
    }
    SessionDialog(
        title = tr("Edit running session", "עריכת משמרת פעילה"),
        confirmLabel = tr("Save", "שמירה"),
        initialStart = active.start,
        initialEnd = null,
        isManual = active.manual,
        initialBreakMinutes = breakMin,
        initialTookBreak = active.creditMillis == 0L,
        isEditingActive = true,
        hasOtherActive = false,
        onDismiss = onDismiss,
        onDelete = onDelete,
        onSave = onSave,
    )
}

/**
 * Shared form for adding or editing a work session.
 * Pick a day, a start time, and an optional end time (leave empty if still working or unknown).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDialog(
    title: String,
    confirmLabel: String,
    initialStart: Long?,
    initialEnd: Long?,
    isManual: Boolean,
    initialBreakMinutes: Int,
    initialTookBreak: Boolean,
    isEditingActive: Boolean,
    hasOtherActive: Boolean,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (SessionFormResult) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val nowTime = LocalTime.now(zone).withSecond(0).withNano(0)

    val initDate = remember(initialStart) {
        initialStart?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: today
    }
    val initStartTime = remember(initialStart) {
        initialStart?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime().withSecond(0).withNano(0) }
            ?: if (nowTime.isBefore(LocalTime.of(9, 0))) nowTime else LocalTime.of(9, 0)
    }
    val initEndTime = remember(initialStart, initialEnd) {
        when {
            initialStart != null -> initialEnd?.let {
                Instant.ofEpochMilli(it).atZone(zone).toLocalTime().withSecond(0).withNano(0)
            }
            nowTime.isBefore(LocalTime.of(17, 0)) -> null
            else -> LocalTime.of(17, 0)
        }
    }

    var date by remember { mutableStateOf(initDate) }
    var startTime by remember { mutableStateOf(initStartTime) }
    var endTime by remember { mutableStateOf<LocalTime?>(initEndTime) }
    var tookBreak by remember { mutableStateOf(initialTookBreak) }
    var breakMin by remember { mutableIntStateOf(initialBreakMinutes.coerceIn(0, 4 * 60)) }
    var runTimerPref by remember { mutableStateOf(isEditingActive || initDate == today) }
    var pickDate by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TimeField?>(null) }

    val freshNow = System.currentTimeMillis()
    val start = date.atTime(startTime).atZone(zone)
    val startMillis = start.toInstant().toEpochMilli()

    val overnight = endTime != null && !endTime!!.isAfter(startTime)
    val endZdt = endTime?.let { (if (overnight) date.plusDays(1) else date).atTime(it).atZone(zone) }
    val endMillis = endZdt?.toInstant()?.toEpochMilli()

    val canRunTimer = !hasOtherActive && startMillis <= freshNow && (freshNow - startMillis) < 24 * 3_600_000L
    val effectiveRunTimer = endTime == null && canRunTimer && runTimerPref

    val error = when {
        endMillis == null && startMillis > freshNow -> tr("The start time is in the future.", "שעת הכניסה עדיין לא הגיעה.")
        else -> null
    }

    val spanMin = if (endZdt != null) Duration.between(start, endZdt).toMinutes().toInt() else 0
    val workedMin = if (isManual) {
        spanMin + if (tookBreak) 0 else breakMin
    } else {
        (spanMin - breakMin).coerceAtLeast(0)
    }

    val stepSize = if (isManual) 15 else 5

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LabeledButton(tr("Day", "יום"), date.format(dateFmt)) { pickDate = true }
                LabeledButton(tr("Start", "כניסה"), startTime.format(timeFmt)) { editing = TimeField.START }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("End", "יציאה"), modifier = Modifier.weight(1f))
                    if (endTime != null) {
                        OutlinedButton(onClick = { editing = TimeField.END }) {
                            Text(endTime!!.format(timeFmt) + if (overnight) tr(" (+1 day)", " (למחרת)") else "")
                        }
                        IconButton(onClick = { endTime = null }) {
                            Icon(Icons.Filled.Close, contentDescription = tr("Leave end time empty", "להשאיר שעת יציאה ריקה"))
                        }
                    } else {
                        OutlinedButton(onClick = { editing = TimeField.END }) {
                            Text(tr("Empty · set end", "ריק · הוספת יציאה"))
                        }
                    }
                }

                if (endTime == null && canRunTimer) {
                    Row(
                        Modifier.fillMaxWidth().toggleable(
                            value = runTimerPref, role = Role.Switch, onValueChange = { runTimerPref = it },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Keep timer running", "להשאיר את השעון רץ"))
                            Text(
                                if (runTimerPref) tr("Counts live from ${startTime.format(timeFmt)} until you stop", "סופר מ-${startTime.format(timeFmt)} עד לסיום")
                                else tr("Save with end time empty to fill in later", "שמירה ללא יציאה, להשלמה בהמשך"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = runTimerPref, onCheckedChange = null)
                    }
                }

                if (isManual) {
                    Row(
                        Modifier.fillMaxWidth().toggleable(
                            value = tookBreak, role = Role.Switch, onValueChange = { tookBreak = it },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Took my break", "יצאתי להפסקה"))
                            Text(
                                when {
                                    breakMin == 0 -> tr("No break", "ללא הפסקה")
                                    tookBreak -> tr("Paid break, counts as work", "הפסקה בתשלום, נחשבת כעבודה")
                                    else -> tr("Skipped, +${formatMinutes(breakMin)} added to work", "ויתרתי, ${formatMinutes(breakMin)} נוספו לעבודה")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = tookBreak, onCheckedChange = null)
                    }
                }

                Stepper(
                    label = if (isManual) tr("Break length", "אורך הפסקה") else tr("Break time", "זמן הפסקה"),
                    value = formatMinutes(breakMin),
                    onMinus = { breakMin = (breakMin - stepSize).coerceAtLeast(0) },
                    onPlus = { breakMin = (breakMin + stepSize).coerceAtMost(4 * 60) },
                )

                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        if (endTime != null) {
                            Text(tr("Worked", "שעות עבודה"), color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(
                                if (error == null) formatMinutes(workedMin) else "—",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            val detail = when {
                                error != null -> error
                                isManual -> formatMinutes(spanMin) + tr(" shift", " משמרת") + when {
                                    breakMin == 0 -> tr(" · no break", " · ללא הפסקה")
                                    tookBreak -> tr(" incl. ${formatMinutes(breakMin)} paid break", " כולל ${formatMinutes(breakMin)} הפסקה בתשלום")
                                    else -> tr(" + ${formatMinutes(breakMin)} skipped break", " ועוד ${formatMinutes(breakMin)} הפסקה שלא נוצלה")
                                }
                                else -> formatMinutes(spanMin) + tr(" span", " בסך הכול") +
                                    if (breakMin > 0) tr(" − ${formatMinutes(breakMin)} break", " פחות ${formatMinutes(breakMin)} הפסקה")
                                    else tr(" · no break", " · ללא הפסקה")
                            }
                            Text(
                                detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (error != null) BadColor else MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        } else {
                            val soFarMillis = (
                                freshNow - startMillis -
                                    (if (isManual) 0L else breakMin * 60_000L) +
                                    (if (isManual && !tookBreak) breakMin * 60_000L else 0L)
                                ).coerceAtLeast(0L)
                            Text(
                                if (effectiveRunTimer) tr("Running", "פעיל") else tr("End time empty", "חסרה שעת יציאה"),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                when {
                                    error != null -> "—"
                                    effectiveRunTimer -> formatMinutes((soFarMillis / 60_000).toInt()) + tr(" so far", " עד כה")
                                    else -> tr("Open", "פתוח")
                                },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                when {
                                    error != null -> error
                                    effectiveRunTimer -> tr("Started ${startTime.format(timeFmt)} · timer stays active", "כניסה ${startTime.format(timeFmt)} · השעון ממשיך")
                                    else -> tr("Started ${startTime.format(timeFmt)} · edit later to set end time", "כניסה ${startTime.format(timeFmt)} · אפשר להשלים יציאה בהמשך")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (error != null) BadColor else MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }

                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = BadColor),
                    ) {
                        Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isEditingActive) tr("Discard running session", "ביטול המשמרת הפעילה") else tr("Delete session", "מחיקת משמרת"))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = error == null,
                onClick = {
                    onSave(
                        SessionFormResult(
                            start = startMillis,
                            end = endMillis,
                            breakMillis = breakMin * 60_000L,
                            manual = isManual,
                            tookBreak = tookBreak,
                            runTimer = effectiveRunTimer,
                        ),
                    )
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "ביטול")) } },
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
                        val picked = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        date = picked
                        runTimerPref = isEditingActive || picked == today
                    }
                    pickDate = false
                }) { Text(tr("OK", "אישור")) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text(tr("Cancel", "ביטול")) } },
        ) { DatePicker(state) }
    }

    editing?.let { field ->
        val defaultEnd = if (date == today && nowTime.isBefore(LocalTime.of(17, 0))) nowTime else LocalTime.of(17, 0)
        val initial = if (field == TimeField.START) startTime else (endTime ?: defaultEnd)
        val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (field == TimeField.START) tr("Start", "כניסה") else tr("End", "יציאה")) },
            text = { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { TimePicker(state) } },
            confirmButton = {
                TextButton(onClick = {
                    val t = LocalTime.of(state.hour, state.minute)
                    if (field == TimeField.START) startTime = t else endTime = t
                    editing = null
                }) { Text(tr("OK", "אישור")) }
            },
            dismissButton = {
                Row {
                    if (field == TimeField.END && endTime != null) {
                        TextButton(onClick = { endTime = null; editing = null }) { Text(tr("Leave empty", "להשאיר ריק")) }
                    }
                    TextButton(onClick = { editing = null }) { Text(tr("Cancel", "ביטול")) }
                }
            },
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
        FilledTonalIconButton(onClick = onMinus) { Icon(Icons.Filled.Remove, contentDescription = tr("Less $label", "פחות $label")) }
        Text(
            value,
            modifier = Modifier.width(64.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        FilledTonalIconButton(onClick = onPlus) { Icon(Icons.Filled.Add, contentDescription = tr("More $label", "יותר $label")) }
    }
}
