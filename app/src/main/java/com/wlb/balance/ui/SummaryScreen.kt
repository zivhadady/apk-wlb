package com.wlb.balance.ui

import com.wlb.balance.data.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wlb.balance.data.AbsenceType
import com.wlb.balance.data.AppData
import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import com.wlb.balance.data.MonthSummary
import com.wlb.balance.data.Repository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val monthFmt get() = DateTimeFormatter.ofPattern("MMMM yyyy")
private val shortMonthFmt get() = DateTimeFormatter.ofPattern("MMM yyyy")
private val dayFmt get() = DateTimeFormatter.ofPattern("EEE d MMM")

/** "+12h" for overtime, "−3h 30m" for under-time, "0m" when even. */
fun signedMinutes(m: Int): String = when {
    m > 0 -> "\u200E+" + formatMinutes(m)
    m < 0 -> "\u200E−" + formatMinutes(-m)
    else -> formatMinutes(0)
}

private fun balanceColor(m: Int): Color = when {
    m > 0 -> GoodColor
    m < 0 -> WatchColor
    else -> Color.Unspecified
}

/**
 * Week and month targets as the user actually has to meet them: days off take the daily goal off
 * both, and last month's over/under-time is carried into this month's target.
 */
@Composable
fun AppTargetsCard(data: AppData, today: LocalDate, zone: ZoneId, activeMinutes: Int) {
    val s = data.settings
    val firstDay = s.weekStart
    val weekStart = BalanceCalculator.weekStart(today, firstDay)
    val weekEnd = weekStart.plusDays(6)
    val monthEnd = today.withDayOfMonth(today.lengthOfMonth())
    val totals = BalanceCalculator.periodTotals(today, data.sessions, zone, firstDay)
    val offDates = data.absences.map { it.date }.toSet()

    val weekOff = BalanceCalculator.absentWorkDays(weekStart, weekEnd, data.absences, s.workDays)
    val weekTarget = if (s.weeklyTargetMinutes <= 0) 0
    else (s.weeklyTargetMinutes - weekOff * s.dailyGoalMinutes).coerceAtLeast(0)

    val current = BalanceCalculator.monthSummaries(today, data.sessions, s, zone, data.absences).lastOrNull()
    val monthOff = BalanceCalculator.absentWorkDays(today.withDayOfMonth(1), monthEnd, data.absences, s.workDays)
    val monthTarget = when {
        s.monthlyTargetMinutes <= 0 -> 0
        current != null -> current.effectiveTarget
        else -> (s.monthlyTargetMinutes - monthOff * s.dailyGoalMinutes).coerceAtLeast(0)
    }
    val note = buildList {
        current?.carryIn?.takeIf { it != 0 }?.let {
            add(if (it > 0) tr("${formatMinutes(it)} overtime carried in", "הועברו ${formatMinutes(it)} שעות נוספות")
            else tr("${formatMinutes(-it)} under-time carried in", "הועבר חוסר של ${formatMinutes(-it)}"))
        }
        (current?.absenceDays ?: monthOff).takeIf { it > 0 }?.let { add(tr("$it day(s) off", "ימי היעדרות: $it")) }
    }.takeIf { it.isNotEmpty() }?.joinToString(" · ", prefix = tr("Target adjusted: ", "היעד עודכן: "))

    TargetsCard(
        weekMinutes = totals.weekMinutes + activeMinutes,
        weekTarget = weekTarget,
        monthMinutes = totals.monthMinutes + activeMinutes,
        monthTarget = monthTarget,
        weekWorkDaysLeft = BalanceCalculator.workDaysBetween(today, weekEnd, s.workDays, offDates),
        monthWorkDaysLeft = BalanceCalculator.workDaysBetween(today, monthEnd, s.workDays, offDates),
        monthNote = note,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SummaryScreen(data: AppData, repo: Repository, onChanged: () -> Unit, modifier: Modifier = Modifier) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val s = data.settings
    val months = BalanceCalculator.monthSummaries(today, data.sessions, s, zone, data.absences)
    val current = months.lastOrNull()
    var addingType by remember { mutableStateOf<AbsenceType?>(null) }

    // Pace: how far ahead/behind the even spread of this month's target across its work days.
    val offDates = data.absences.map { it.date }.toSet()
    val pace: Int? = current?.let { m ->
        val firstTracked = data.sessions.filter { it.end != null }.minOf { BalanceCalculator.startDate(it.start, zone) }
        val from = maxOf(today.withDayOfMonth(1), firstTracked)
        val end = today.withDayOfMonth(today.lengthOfMonth())
        val total = BalanceCalculator.workDaysBetween(from, end, s.workDays, offDates)
        val elapsed = BalanceCalculator.workDaysBetween(from, today, s.workDays, offDates)
        if (total == 0) null else m.workedMinutes - m.effectiveTarget * elapsed / total
    }

    val monthStart = today.withDayOfMonth(1)
    val monthScores = generateSequence(monthStart) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }
        .map { BalanceCalculator.dayScore(it, data.sessions, s, zone, data.absences) }
        .filter { it.score != null }.toList()

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(tr("Summary", "סיכום"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(today.format(monthFmt), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // Time account
        item {
            val carried = current?.carryIn ?: 0
            val c = balanceColor(carried)
            Card(colors = CardDefaults.cardColors(containerColor = (if (c == Color.Unspecified) MaterialTheme.colorScheme.primary else c).copy(alpha = 0.12f))) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Text(tr("Time balance", "מאזן שעות"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        signedMinutes(carried),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = c,
                    )
                    Text(
                        when {
                            s.monthlyTargetMinutes <= 0 -> tr("Set a monthly target in Settings to keep a time balance.", "הגדירו יעד חודשי בהגדרות כדי לעקוב אחר מאזן השעות.")
                            current == null -> tr("Start tracking to build your time balance.", "התחילו לרשום שעות כדי לבנות מאזן.")
                            carried > 0 -> tr("Overtime from earlier months. This month's target is ${formatMinutes(carried)} lower.", "שעות נוספות מחודשים קודמים. היעד החודשי נמוך ב-${formatMinutes(carried)}.")
                            carried < 0 -> tr("Under-time from earlier months. This month's target is ${formatMinutes(-carried)} higher.", "חוסר מחודשים קודמים. היעד החודשי גבוה ב-${formatMinutes(-carried)}.")
                            else -> tr("You're even. Over- and under-time carries into the next month.", "אתם מאוזנים. עודף או חוסר בשעות עוברים לחודש הבא.")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    pace?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            when {
                                it > 0 -> tr("This month: ${formatMinutes(it)} ahead of pace", "החודש: ${formatMinutes(it)} לפני הקצב")
                                it < 0 -> tr("This month: ${formatMinutes(-it)} behind pace", "החודש: ${formatMinutes(-it)} אחרי הקצב")
                                else -> tr("This month: right on pace", "החודש: בדיוק בקצב")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // This month
        if (current != null) item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("This month", "החודש"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    SummaryLine(tr("Monthly target", "יעד חודשי"), formatMinutes(s.monthlyTargetMinutes))
                    if (current.absenceDays > 0) {
                        SummaryLine(tr("Days off", "ימי היעדרות") + " (${current.absenceDays})", "\u200E−" + formatMinutes(current.absenceMinutes))
                    }
                    if (current.target + current.absenceMinutes < s.monthlyTargetMinutes) {
                        SummaryLine(tr("Started tracking mid-month", "המעקב התחיל באמצע החודש"), tr("prorated", "יעד יחסי"))
                    }
                    if (current.carryIn != 0) {
                        SummaryLine(
                            tr("Carried in", "הועבר מחודשים קודמים"),
                            if (current.carryIn > 0) "\u200E−" + formatMinutes(current.carryIn) else "\u200E+" + formatMinutes(-current.carryIn),
                        )
                    }
                    HorizontalDivider()
                    SummaryLine(tr("Needed this month", "נדרש החודש"), formatMinutes(current.effectiveTarget), bold = true)
                    SummaryLine(tr("Worked so far", "עבדתם עד כה"), formatMinutes(current.workedMinutes))
                    val left = current.effectiveTarget - current.workedMinutes
                    SummaryLine(
                        if (left >= 0) tr("Left", "נשאר") else tr("Over", "מעל היעד"),
                        formatMinutes(abs(left)),
                        bold = true,
                        color = if (left >= 0) MaterialTheme.colorScheme.primary else WatchColor,
                    )
                    if (monthScores.isNotEmpty()) {
                        HorizontalDivider()
                        val avg = monthScores.mapNotNull { it.score }.average().toInt()
                        val best = monthScores.maxBy { it.score ?: 0 }
                        SummaryLine(tr("Average day score", "ציון יומי ממוצע"), "$avg")
                        SummaryLine(tr("Best day", "היום הטוב ביותר"), "${best.date.format(dayFmt)} · ${best.score}")
                        SummaryLine(tr("Days worked", "ימי עבודה"), "${monthScores.size}")
                    }
                }
            }
        }

        // Days off
        item {
            val thisYear = data.absences.filter { it.date.year == today.year }
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(tr("Days off", "ימי היעדרות"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        tr("A day off on a work day takes ${formatMinutes(s.dailyGoalMinutes)} off your week and month targets.", "כל יום היעדרות ביום עבודה מוריד ${formatMinutes(s.dailyGoalMinutes)} מהיעד השבועי והחודשי."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AbsenceType.entries.forEach { t ->
                            AssistChip(onClick = { addingType = t }, label = { Text("+ ${t.label}") })
                        }
                    }
                    if (thisYear.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${today.year}: " + AbsenceType.entries.mapNotNull { t ->
                                thisYear.count { it.type == t }.takeIf { it > 0 }?.let { "$it ${t.label.lowercase()}" }
                            }.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
        val recent = data.absences.sortedByDescending { it.date }.take(30)
        items(recent, key = { "abs-" + it.date }) { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.date.format(dayFmt))
                    Text(
                        a.type.label + if (a.date.dayOfWeek !in s.workDays) tr(" · not a work day", " · לא יום עבודה") else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { repo.removeAbsence(a.date); onChanged() }) {
                    Icon(Icons.Outlined.Delete, contentDescription = tr("Remove ${a.type.label} on ${a.date.format(dayFmt)}", "הסרת ${a.type.label} ב-${a.date.format(dayFmt)}"))
                }
            }
        }

        // Month history
        if (months.isNotEmpty()) {
            item { Text(tr("Monthly history", "היסטוריה חודשית"), style = MaterialTheme.typography.titleMedium) }
            items(months.reversed(), key = { "m-" + it.month }) { m -> MonthRow(m, if (m.isCurrent) pace else null) }
        }
    }

    addingType?.let { type ->
        AbsenceRangeDialog(
            type = type,
            onDismiss = { addingType = null },
            onPick = { from, to -> repo.addAbsences(from, to, type); onChanged(); addingType = null },
        )
    }
}

@Composable
private fun MonthRow(m: MonthSummary, pace: Int?) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    m.month.format(shortMonthFmt) + if (m.isCurrent) tr(" (so far)", " (עד כה)") else "",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                if (m.isCurrent) {
                    pace?.let { Text(signedMinutes(it) + tr(" vs pace", " מול הקצב"), fontWeight = FontWeight.SemiBold, color = balanceColor(it)) }
                } else {
                    Text(signedMinutes(m.difference), fontWeight = FontWeight.SemiBold, color = balanceColor(m.difference))
                }
            }
            Text(
                tr(
                    "${formatMinutes(m.workedMinutes)} worked of ${formatMinutes(m.target)} target",
                    "${formatMinutes(m.workedMinutes)} מתוך יעד של ${formatMinutes(m.target)}",
                ) + if (m.absenceDays > 0) tr(" · ${m.absenceDays} day(s) off", " · ימי היעדרות: ${m.absenceDays}") else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (m.isCurrent) tr("Brought in: ${signedMinutes(m.carryIn)} · still running", "הועבר לחודש זה: ${signedMinutes(m.carryIn)} · עדיין פעיל")
                else tr("Carried into next month: ${signedMinutes(m.balance)}", "עובר לחודש הבא: ${signedMinutes(m.balance)}"),
                style = MaterialTheme.typography.bodySmall,
                color = balanceColor(if (m.isCurrent) m.carryIn else m.balance),
            )
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String, bold: Boolean = false, color: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), fontWeight = if (bold) FontWeight.SemiBold else null)
        Text(value, fontWeight = if (bold) FontWeight.SemiBold else null, color = color)
    }
}

/** Pick one day (tap it twice, or tap once and OK) or a range of days. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AbsenceRangeDialog(type: AbsenceType, onDismiss: () -> Unit, onPick: (LocalDate, LocalDate) -> Unit) {
    val state = rememberDateRangePickerState()
    fun toDate(m: Long) = Instant.ofEpochMilli(m).atZone(ZoneOffset.UTC).toLocalDate()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedStartDateMillis != null,
                onClick = {
                    val from = toDate(state.selectedStartDateMillis!!)
                    val to = state.selectedEndDateMillis?.let(::toDate) ?: from
                    onPick(from, to)
                },
            ) { Text(tr("Add", "הוספה")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "ביטול")) } },
    ) {
        DateRangePicker(
            state,
            title = { Text(tr("${type.label}: pick a day or a range", "${type.label}: בחרו יום או טווח"), Modifier.padding(start = 24.dp, top = 16.dp)) },
            modifier = Modifier.weight(1f),
        )
    }
}
