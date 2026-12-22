package com.wlb.balance.ui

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
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wlb.balance.data.AbsenceType
import com.wlb.balance.data.AppData
import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import com.wlb.balance.data.MonthSummary
import com.wlb.balance.data.Repository
import com.wlb.balance.data.WorkSession
import com.wlb.balance.data.tr
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SummaryScreen(data: AppData, repo: Repository, onChanged: () -> Unit, modifier: Modifier = Modifier) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val s = data.settings
    var addingType by remember { mutableStateOf<AbsenceType?>(null) }

    val now = System.currentTimeMillis()
    val allSessions = data.active?.let { a ->
        data.sessions + WorkSession(
            id = -1,
            start = a.start,
            end = now,
            breakMillis = a.breakMillis(now),
            breakCount = a.breakCount,
            manual = a.manual,
            paidBreakMillis = a.paidBreakMillis,
            creditMillis = a.creditMillis,
        )
    } ?: data.sessions

    val months = BalanceCalculator.monthSummaries(today, allSessions, s, zone, data.absences)
    val current = months.lastOrNull()?.takeIf { it.isCurrent }
        ?: BalanceCalculator.emptyMonthSummary(YearMonth.from(today), s, data.absences)
    val pastMonths = months.filterNot { it.isCurrent }.reversed()

    val left = current.effectiveTarget - current.workedMinutes
    val progress = if (current.effectiveTarget > 0) (current.workedMinutes.toFloat() / current.effectiveTarget).coerceIn(0f, 1f) else 0f
    val statusColor = when {
        left < 0 -> GoodColor
        left == 0 -> GoodColor
        else -> MaterialTheme.colorScheme.primary
    }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text(
                    tr("Summary", "סיכום"),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(today.format(monthFmt), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Compact single card for this month
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        Text(
                            formatMinutes(current.workedMinutes) + " / " + formatMinutes(current.effectiveTarget),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            when {
                                left > 0 -> tr("${formatMinutes(left)} left", "נשארו ${formatMinutes(left)}")
                                left < 0 -> signedMinutes(-left)
                                else -> tr("Done", "הושלם")
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = statusColor,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = statusColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                    HorizontalDivider()
                    SummaryLine(
                        tr("Target (${current.netWorkDays}×${formatMinutes(s.dailyGoalMinutes)})", "יעד (${current.netWorkDays}×${formatMinutes(s.dailyGoalMinutes)})"),
                        formatMinutes(current.target),
                    )
                    if (current.absenceDays > 0) {
                        SummaryLine(
                            tr("Days off (${current.absenceDays})", "ימי היעדרות (${current.absenceDays})"),
                            "\u200E−" + formatMinutes(current.absenceMinutes),
                        )
                    }
                    if (current.carryIn != 0) {
                        SummaryLine(
                            tr("Prev. balance", "מאזן קודם"),
                            signedMinutes(current.carryIn),
                            color = balanceColor(current.carryIn),
                        )
                    }
                    if (current.breakMinutes > 0) {
                        SummaryLine(tr("Break time", "הפסקות"), formatMinutes(current.breakMinutes))
                    }
                }
            }
        }

        // Compact Days off card
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Days off", "ימי היעדרות"), style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AbsenceType.entries.forEach { t ->
                            AssistChip(onClick = { addingType = t }, label = { Text("+ ${t.label}") })
                        }
                    }
                }
            }
        }

        val recent = data.absences.sortedByDescending { it.date }.take(15)
        items(recent, key = { "abs-" + it.date }) { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    a.date.format(dayFmt) + " · " + a.type.label +
                        if (a.date.dayOfWeek !in s.workDays) tr(" (off-day)", " (מנוחה)") else "",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                IconButton(onClick = { repo.removeAbsence(a.date); onChanged() }) {
                    Icon(Icons.Outlined.Delete, contentDescription = tr("Remove", "הסרה"))
                }
            }
        }

        // Compact 1-row-per-month history
        if (pastMonths.isNotEmpty()) {
            item { Text(tr("Past months", "חודשים קודמים"), style = MaterialTheme.typography.titleMedium) }
            items(pastMonths, key = { "m-" + it.month }) { m ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(m.month.format(shortMonthFmt), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(
                            "${formatMinutes(m.workedMinutes)} / ${formatMinutes(m.target)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                        Text(
                            signedMinutes(m.difference),
                            fontWeight = FontWeight.SemiBold,
                            color = balanceColor(m.difference),
                        )
                    }
                }
            }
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
