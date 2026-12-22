package com.wlb.balance.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.wlb.balance.data.isHebrew
import com.wlb.balance.data.ltr
import com.wlb.balance.data.tr
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wlb.balance.data.AppData
import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import com.wlb.balance.data.Repository
import com.wlb.balance.data.WorkSession
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFmt get() = DateTimeFormatter.ofPattern("HH:mm")
private val dayFmt get() = DateTimeFormatter.ofPattern("EEE d")
private val rangeFmt get() = DateTimeFormatter.ofPattern("d MMM")

val EnergyLabels get() = if (isHebrew) listOf("מותש", "נמוכה", "בסדר", "טובה", "מצוינת")
else listOf("Drained", "Low", "Okay", "Good", "Great")

/** The sheet's running session is shown as a row with this id. */
private const val RUNNING = -1L

/** A tapped "In" or "Out" cell. [session] is null on an empty day. */
private data class Cell(val date: LocalDate, val session: WorkSession?, val isEnd: Boolean)

/** The first screen: the week as a spreadsheet of start and end times. */
@Composable
fun TodayScreen(data: AppData, repo: Repository, onChanged: () -> Unit, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    var weekOffset by rememberSaveable { mutableIntStateOf(0) }
    var cell by remember { mutableStateOf<Cell?>(null) }
    var details by remember { mutableStateOf<WorkSession?>(null) }

    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val settings = data.settings
    val active = data.active
    val activeMillis = active?.workedMillis(now) ?: 0L
    val rows = data.sessions + listOfNotNull(
        active?.let { WorkSession(id = RUNNING, start = it.start, manual = it.manual) },
    )
    fun dateOf(s: WorkSession) = BalanceCalculator.startDate(s.start, zone)
    fun millisOf(s: WorkSession) = if (s.id == RUNNING) activeMillis else s.workedMillis
    fun minutesOn(days: List<LocalDate>) = (rows.filter { dateOf(it) in days }.sumOf { millisOf(it) } / 60_000).toInt()

    val firstDay = BalanceCalculator.weekStart(today, settings.weekStart).plusWeeks(weekOffset.toLong())
    val week = (0L..6L).map { firstDay.plusDays(it) }

    Box(modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth()) {
                Total(tr("Today", "היום"), minutesOn(listOf(today)), settings.dailyGoalMinutes, Modifier.weight(1f))
                Total(
                    if (weekOffset == 0) tr("This week", "השבוע") else tr("That week", "אותו שבוע"),
                    minutesOn(week), settings.weeklyTargetMinutes, Modifier.weight(1f),
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { weekOffset-- }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = tr("Previous week", "שבוע קודם"))
                }
                Text(
                    "${week.first().format(rangeFmt)} – ${week.last().format(rangeFmt)}",
                    modifier = Modifier.weight(1f).clickable { weekOffset = 0 },
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                )
                IconButton(onClick = { weekOffset++ }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = tr("Next week", "שבוע הבא"))
                }
            }

            Column {
                val header = MaterialTheme.colorScheme.surfaceVariant
                Row {
                    listOf(tr("Day", "יום"), tr("In", "כניסה"), tr("Out", "יציאה"), tr("Hours", "שעות")).forEach { SheetCell(it, background = header, bold = true) }
                }
                week.forEach { date ->
                    val workDay = date.dayOfWeek in settings.workDays
                    val background = when {
                        date == today -> MaterialTheme.colorScheme.primaryContainer
                        !workDay -> header.copy(alpha = 0.4f)
                        else -> Color.Transparent
                    }
                    val absence = data.absences.firstOrNull { it.date == date }
                    val shifts = rows.filter { dateOf(it) == date }.sortedBy { it.start }.ifEmpty { listOf(null) }
                    shifts.forEachIndexed { i, s ->
                        Row {
                            // Tapping the day adds a second shift on that day.
                            SheetCell(
                                if (i == 0) date.format(dayFmt) else "+",
                                background = background,
                                bold = date == today,
                                onClick = if (s == null) null else {
                                    { cell = Cell(date, null, isEnd = false) }
                                },
                            )
                            SheetCell(
                                s?.let { clock(it.start, zone) } ?: "",
                                background = background,
                                onClick = { cell = Cell(date, s, isEnd = false) },
                            )
                            SheetCell(
                                when {
                                    s == null -> ""
                                    s.id == RUNNING -> tr("now…", "עכשיו…")
                                    s.end == null -> "?"
                                    else -> ltr(
                                        clock(s.end, zone) +
                                            if (BalanceCalculator.startDate(s.end, zone) != date) " +1" else "",
                                    )
                                },
                                background = background,
                                color = if (s != null && s.end == null) WatchColor else Color.Unspecified,
                                onClick = { cell = Cell(date, s, isEnd = s != null) },
                            )
                            SheetCell(
                                when {
                                    s == null -> absence?.type?.label ?: ""
                                    s.id != RUNNING && s.end == null -> ""
                                    else -> formatMinutes((millisOf(s) / 60_000).toInt())
                                },
                                background = background,
                                bold = true,
                                onClick = if (s == null || s.id == RUNNING) null else {
                                    { details = s }
                                },
                            )
                        }
                    }
                }
            }

            Text(
                tr("Tap a time to change it. Tap Hours for breaks or delete.", "לחצו על שעה כדי לשנות. לחצו על ״שעות״ להפסקות או מחיקה."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (active == null) {
                    Text(tr("Started earlier:", "התחלתי לפני:"))
                    listOf(15 to tr("15m ago", "רבע שעה"), 30 to tr("30m ago", "חצי שעה"), 60 to tr("1h ago", "שעה")).forEach { (min, label) ->
                        AssistChip(
                            onClick = {
                                repo.startWork(System.currentTimeMillis() - min * 60_000L)
                                weekOffset = 0
                                onChanged()
                            },
                            label = { Text(label) },
                        )
                    }
                } else if (active.onBreak) {
                    AssistChip(onClick = { repo.endBreak(); onChanged() }, label = { Text(tr("End break", "סיום הפסקה")) })
                    Text(tr("On break", "בהפסקה") + " " + formatClock(now - active.breakStart!!))
                } else {
                    AssistChip(onClick = { repo.startBreak(); onChanged() }, label = { Text(tr("Take a break", "יציאה להפסקה")) })
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = {
                if (active == null) repo.startWork() else repo.stopWork()
                weekOffset = 0
                onChanged()
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = if (active == null) MaterialTheme.colorScheme.primary else BadColor,
            contentColor = if (active == null) MaterialTheme.colorScheme.onPrimary else Color.White,
            icon = { Icon(if (active == null) Icons.Filled.PlayArrow else Icons.Filled.Stop, contentDescription = null) },
            text = { Text(if (active == null) tr("Start", "התחלה") else tr("Stop", "סיום") + " " + formatClock(activeMillis)) },
        )
    }

    cell?.let { c ->
        val s = c.session
        val running = s?.id == RUNNING
        val current = if (c.isEnd) s?.end else s?.start
        TimeDialog(
            title = (if (c.isEnd) tr("Out · ", "יציאה · ") else tr("In · ", "כניסה · ")) + c.date.format(dayFmt),
            initial = current?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() } ?: LocalTime.now(zone),
            clearLabel = when {
                s == null -> null
                !c.isEnd -> tr("Delete row", "מחיקת שורה")
                s.end != null -> tr("Leave blank", "להשאיר ריק")
                else -> null
            },
            onClear = {
                when {
                    s == null -> Unit
                    running -> repo.cancelActiveSession()
                    c.isEnd -> repo.setTimes(s.id, s.start, null)
                    else -> repo.deleteSession(s.id)
                }
                onChanged()
                cell = null
            },
            onDismiss = { cell = null },
            onPick = { time ->
                fun at(date: LocalDate) = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
                // An "out" earlier than the "in" means the shift ran past midnight.
                fun endAfter(start: Long) = at(c.date).let { if (it < start) at(c.date.plusDays(1)) else it }
                when {
                    s == null -> {
                        val start = at(c.date)
                        // An open shift for today starts the timer, so the hours count up live.
                        val live = c.date == today && start <= System.currentTimeMillis()
                        repo.addManualSession(start, null, 0, tookBreak = false, runAsActive = live)
                    }
                    running && c.isEnd -> repo.stopWork(endAfter(s.start))
                    running -> repo.setActiveStart(at(c.date))
                    c.isEnd -> repo.setTimes(s.id, s.start, endAfter(s.start))
                    else -> {
                        val start = at(c.date)
                        val end = s.end?.let {
                            val out = Instant.ofEpochMilli(it).atZone(zone).toLocalTime()
                            val sameDay = c.date.atTime(out).atZone(zone).toInstant().toEpochMilli()
                            if (sameDay < start) c.date.plusDays(1).atTime(out).atZone(zone).toInstant().toEpochMilli()
                            else sameDay
                        }
                        repo.setTimes(s.id, start, end)
                    }
                }
                onChanged()
                cell = null
            },
        )
    }

    details?.let { s ->
        EditSessionDialog(
            session = s,
            defaultBreakMinutes = settings.manualBreakMinutes,
            hasActiveSession = active != null,
            onDismiss = { details = null },
            onDelete = {
                repo.deleteSession(s.id)
                onChanged()
                details = null
            },
            onSave = { res ->
                repo.updateSession(s.id, res.start, res.end, res.breakMillis, res.manual, res.tookBreak, res.runTimer)
                onChanged()
                details = null
            },
        )
    }
}

@Composable
private fun Total(label: String, minutes: Int, goal: Int, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatMinutes(minutes), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
        if (goal > 0) {
            Text(
                tr("of ${formatMinutes(goal)}", "מתוך ${formatMinutes(goal)}"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RowScope.SheetCell(
    text: String,
    background: Color,
    color: Color = Color.Unspecified,
    bold: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Box(
        Modifier.weight(1f).height(48.dp)
            .background(background)
            .border(BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = color,
            fontWeight = if (bold) FontWeight.SemiBold else null,
            textAlign = TextAlign.Center,
            maxLines = 2,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(
    title: String,
    initial: LocalTime,
    clearLabel: String?,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    onPick: (LocalTime) -> Unit,
) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        // The clock face always reads left to right, also in Hebrew.
        text = { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { TimePicker(state) } },
        confirmButton = { TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) { Text(tr("OK", "אישור")) } },
        dismissButton = {
            Row {
                if (clearLabel != null) TextButton(onClick = onClear) { Text(clearLabel) }
                TextButton(onClick = onDismiss) { Text(tr("Cancel", "ביטול")) }
            }
        },
    )
}

/** "Added manually · 1h paid break" or "Added manually · skipped break +1h". */
fun manualLabel(s: WorkSession): String = tr("Added manually · ", "נוסף ידנית · ") + when {
    s.creditMillis > 0 -> tr("skipped break +", "ויתור על הפסקה ") + formatMinutes((s.creditMillis / 60_000).toInt())
    s.paidBreakMillis > 0 -> formatMinutes((s.paidBreakMillis / 60_000).toInt()) + tr(" paid break", " הפסקה בתשלום")
    s.breakMillis > 0 -> formatMinutes((s.breakMillis / 60_000).toInt()) + tr(" break", " הפסקה")
    else -> tr("no break", "ללא הפסקה")
}

private fun clock(millis: Long, zone: ZoneId) = Instant.ofEpochMilli(millis).atZone(zone).format(timeFmt)
