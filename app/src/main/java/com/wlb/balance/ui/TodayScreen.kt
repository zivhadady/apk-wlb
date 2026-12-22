package com.wlb.balance.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wlb.balance.data.AppData
import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import com.wlb.balance.data.Repository
import com.wlb.balance.data.WorkSession
import com.wlb.balance.data.isHebrew
import com.wlb.balance.data.ltr
import com.wlb.balance.data.tr
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFmt get() = DateTimeFormatter.ofPattern("HH:mm")
private val dayFmt get() = DateTimeFormatter.ofPattern("EEE d")
private val monthTitleFmt get() = DateTimeFormatter.ofPattern("MMMM yyyy")
private val shortMonthFmt get() = DateTimeFormatter.ofPattern("MMM yyyy")

val EnergyLabels get() = if (isHebrew) listOf("מותש", "נמוכה", "בסדר", "טובה", "מצוינת")
else listOf("Drained", "Low", "Okay", "Good", "Great")

/** The sheet's running session is shown as a row with this id. */
private const val RUNNING = -1L

/** A tapped "In" or "Out" cell. [session] is null on an empty day. */
private data class Cell(val date: LocalDate, val session: WorkSession?, val isEnd: Boolean)

/** The first screen: the month as a spreadsheet of In, Out, Break, and Hours. */
@Composable
fun TodayScreen(data: AppData, repo: Repository, onChanged: () -> Unit, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    var monthOffset by rememberSaveable { mutableIntStateOf(0) }
    var cell by remember { mutableStateOf<Cell?>(null) }
    var details by remember { mutableStateOf<WorkSession?>(null) }
    var editingActive by remember { mutableStateOf(false) }

    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val settings = data.settings
    val active = data.active
    val activeMillis = active?.workedMillis(now) ?: 0L
    val activeBreakMillis = active?.takenBreakMillis(now) ?: 0L

    val rows = data.sessions + listOfNotNull(
        active?.let { WorkSession(id = RUNNING, start = it.start, manual = it.manual) },
    )
    fun dateOf(s: WorkSession) = BalanceCalculator.startDate(s.start, zone)
    fun millisOf(s: WorkSession) = if (s.id == RUNNING) activeMillis else s.workedMillis
    fun breakMillisOf(s: WorkSession) = if (s.id == RUNNING) activeBreakMillis else s.takenBreakMillis

    val currentMonth = YearMonth.from(today).plusMonths(monthOffset.toLong())
    val monthDays = (1..currentMonth.lengthOfMonth()).map { currentMonth.atDay(it) }
    val monthSet = monthDays.toSet()

    val todayMinutes = (rows.filter { dateOf(it) == today }.sumOf { millisOf(it) } / 60_000).toInt()
    val monthMinutes = (rows.filter { dateOf(it) in monthSet }.sumOf { millisOf(it) } / 60_000).toInt()
    val monthBreakMinutes = (rows.filter { dateOf(it) in monthSet }.sumOf { breakMillisOf(it) } / 60_000).toInt()

    val netWorkDays = BalanceCalculator.monthNetWorkDays(currentMonth, settings, data.absences)
    val monthTarget = netWorkDays * settings.dailyGoalMinutes

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (monthOffset == 0) (today.dayOfMonth - 4).coerceAtLeast(0) else 0,
    )

    val headerBg = MaterialTheme.colorScheme.surfaceVariant
    val offBg = offDayBackground()
    val offFg = offDayContentColor()
    val absBg = absenceRowBackground()

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth()) {
                val todaySub = if (today.dayOfWeek in settings.workDays) {
                    tr("of ${formatMinutes(settings.dailyGoalMinutes)}", "מתוך ${formatMinutes(settings.dailyGoalMinutes)}")
                } else {
                    tr("Non-work day", "יום מנוחה")
                }
                Total(tr("Today", "היום"), todayMinutes, todaySub, Modifier.weight(1f))

                val monthLabel = if (monthOffset == 0) tr("This month", "החודש") else currentMonth.format(shortMonthFmt)
                val monthSub = if (monthTarget > 0) {
                    tr(
                        "of ${formatMinutes(monthTarget)} ($netWorkDays×${formatMinutes(settings.dailyGoalMinutes)})",
                        "מתוך ${formatMinutes(monthTarget)} ($netWorkDays×${formatMinutes(settings.dailyGoalMinutes)})",
                    )
                } else ""
                Total(monthLabel, monthMinutes, monthSub, Modifier.weight(1f))
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { monthOffset-- }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = tr("Previous month", "חודש קודם"))
                }
                Text(
                    currentMonth.format(monthTitleFmt),
                    modifier = Modifier.weight(1f).clickable { monthOffset = 0 },
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = { monthOffset++ }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = tr("Next month", "חודש הבא"))
                }
            }

            // Color legend + quick break toggle when a shift is running
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        Modifier.size(12.dp)
                            .background(offBg, CircleShape)
                            .border(0.5.dp, offFg.copy(alpha = 0.5f), CircleShape),
                    )
                    Text(
                        tr("Non-work day", "יום מנוחה"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (active != null) {
                    if (active.onBreak) {
                        AssistChip(
                            onClick = { repo.endBreak(); onChanged() },
                            label = { Text(tr("End break", "סיום הפסקה") + " · " + formatClock(now - active.breakStart!!)) },
                        )
                    } else {
                        AssistChip(
                            onClick = { repo.startBreak(); onChanged() },
                            label = { Text(tr("Take a break", "יציאה להפסקה")) },
                        )
                    }
                }
            }

            // Pinned column header
            Row(Modifier.fillMaxWidth()) {
                SheetCell(tr("Day", "יום"), weight = 1.15f, background = headerBg, bold = true)
                SheetCell(tr("In", "כניסה"), weight = 1f, background = headerBg, bold = true)
                SheetCell(tr("Out", "יציאה"), weight = 1f, background = headerBg, bold = true)
                SheetCell(tr("Break", "הפסקה"), weight = 0.9f, background = headerBg, bold = true)
                SheetCell(tr("Hours", "שעות"), weight = 1.05f, background = headerBg, bold = true)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 84.dp),
            ) {
                items(monthDays, key = { it.dayOfMonth }) { date ->
                    val workDay = date.dayOfWeek in settings.workDays
                    val isToday = date == today
                    val absence = data.absences.firstOrNull { it.date == date }
                    val background = when {
                        !workDay -> offBg
                        isToday -> MaterialTheme.colorScheme.primaryContainer
                        absence != null -> absBg
                        else -> MaterialTheme.colorScheme.surface
                    }
                    val rowTextColor = if (!workDay) offFg else Color.Unspecified
                    val shifts = rows.filter { dateOf(it) == date }.sortedBy { it.start }.ifEmpty { listOf(null) }

                    Column(
                        modifier = if (isToday) {
                            Modifier.border(BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary))
                        } else Modifier,
                    ) {
                        shifts.forEachIndexed { i, s ->
                            val breakLabel = when {
                                s == null -> ""
                                s.id == RUNNING -> {
                                    val bm = (activeBreakMillis / 60_000).toInt()
                                    when {
                                        active?.onBreak == true -> formatMinutes(bm) + "…"
                                        bm > 0 -> formatMinutes(bm)
                                        active?.creditMillis?.let { it > 0 } == true -> tr("0m", "0 דק׳")
                                        else -> ""
                                    }
                                }
                                else -> {
                                    val bm = (s.takenBreakMillis / 60_000).toInt()
                                    when {
                                        bm > 0 -> formatMinutes(bm)
                                        s.creditMillis > 0 -> tr("0m", "0 דק׳")
                                        else -> ""
                                    }
                                }
                            }

                            val editShift: (() -> Unit)? = when {
                                s == null -> null
                                s.id == RUNNING -> ({ editingActive = true })
                                else -> ({ details = s })
                            }

                            Row(Modifier.fillMaxWidth()) {
                                // Tapping a filled day adds a second shift on that day.
                                SheetCell(
                                    text = if (i == 0) date.format(dayFmt) else "+",
                                    weight = 1.15f,
                                    background = background,
                                    color = rowTextColor,
                                    bold = isToday || !workDay,
                                    onClick = if (s == null) null else {
                                        { cell = Cell(date, null, isEnd = false) }
                                    },
                                )
                                SheetCell(
                                    text = s?.let { clock(it.start, zone) } ?: "",
                                    weight = 1f,
                                    background = background,
                                    color = rowTextColor,
                                    onClick = { cell = Cell(date, s, isEnd = false) },
                                )
                                SheetCell(
                                    text = when {
                                        s == null -> ""
                                        s.id == RUNNING -> tr("now…", "עכשיו…")
                                        s.end == null -> "?"
                                        else -> ltr(
                                            clock(s.end, zone) +
                                                if (BalanceCalculator.startDate(s.end, zone) != date) " +1" else "",
                                        )
                                    },
                                    weight = 1f,
                                    background = background,
                                    color = if (s != null && s.end == null) WatchColor else rowTextColor,
                                    onClick = { cell = Cell(date, s, isEnd = s != null) },
                                )
                                SheetCell(
                                    text = breakLabel,
                                    weight = 0.9f,
                                    background = background,
                                    color = rowTextColor,
                                    onClick = editShift ?: { cell = Cell(date, null, isEnd = false) },
                                )
                                SheetCell(
                                    text = when {
                                        s == null -> absence?.type?.label ?: ""
                                        s.id != RUNNING && s.end == null -> ""
                                        else -> formatMinutes((millisOf(s) / 60_000).toInt())
                                    },
                                    weight = 1.05f,
                                    background = background,
                                    color = rowTextColor,
                                    bold = true,
                                    onClick = editShift,
                                )
                            }
                        }
                    }
                }

                // Month total footer row
                item(key = "month-total") {
                    Row(Modifier.fillMaxWidth()) {
                        SheetCell(tr("Total", "סה״כ"), weight = 1.15f, background = headerBg, bold = true)
                        SheetCell("", weight = 1f, background = headerBg)
                        SheetCell("", weight = 1f, background = headerBg)
                        SheetCell(
                            if (monthBreakMinutes > 0) formatMinutes(monthBreakMinutes) else "—",
                            weight = 0.9f,
                            background = headerBg,
                            bold = true,
                        )
                        SheetCell(
                            formatMinutes(monthMinutes),
                            weight = 1.05f,
                            background = headerBg,
                            bold = true,
                        )
                    }
                    Text(
                        tr(
                            "Tap In/Out to set times, or Break/Hours to edit break or delete.",
                            "לחצו על כניסה/יציאה לשינוי שעה, או על הפסקה/שעות לעריכה ומחיקה.",
                        ),
                        modifier = Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = {
                if (active == null) repo.startWork() else repo.stopWork()
                monthOffset = 0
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

    if (editingActive && active != null) {
        EditActiveSessionDialog(
            active = active,
            defaultBreakMinutes = settings.manualBreakMinutes,
            onDismiss = { editingActive = false },
            onDelete = {
                repo.cancelActiveSession()
                onChanged()
                editingActive = false
            },
            onSave = { res ->
                repo.updateActiveSession(res.start, res.end, res.breakMillis, res.manual, res.tookBreak, res.runTimer)
                onChanged()
                editingActive = false
            },
        )
    }
}

@Composable
private fun Total(label: String, minutes: Int, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatMinutes(minutes), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        if (subtitle.isNotEmpty()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RowScope.SheetCell(
    text: String,
    weight: Float,
    background: Color,
    color: Color = Color.Unspecified,
    bold: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Box(
        Modifier.weight(weight).height(44.dp)
            .background(background)
            .border(BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = color,
            fontWeight = if (bold) FontWeight.SemiBold else null,
            textAlign = TextAlign.Center,
            maxLines = 2,
            style = MaterialTheme.typography.bodySmall,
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
