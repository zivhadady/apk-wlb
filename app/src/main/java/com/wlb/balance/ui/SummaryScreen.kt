package com.wlb.balance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.wlb.balance.data.Repository
import com.wlb.balance.data.tr
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val dayFmt get() = DateTimeFormatter.ofPattern("EEE d MMM yyyy")

/** "+5h" for extra hours, "−5h" for missing hours, "0m" when even. */
fun signedMinutes(m: Int): String = when {
    m > 0 -> "\u200E+" + formatMinutes(m)
    m < 0 -> "\u200E−" + formatMinutes(-m)
    else -> formatMinutes(0)
}

private fun balanceColor(m: Int): Color = when {
    m > 0 -> GoodColor
    m < 0 -> BadColor
    else -> Color.Unspecified
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SummaryScreen(data: AppData, repo: Repository, onChanged: () -> Unit, modifier: Modifier = Modifier) {
    val zone = ZoneId.systemDefault()
    val s = data.settings
    var addingType by remember { mutableStateOf<AbsenceType?>(null) }

    val summary = BalanceCalculator.careerSummary(data.sessions, s, zone, data.absences)
    val diff = summary.balanceMinutes
    val accent = balanceColor(diff)
    val tint = (if (accent == Color.Unspecified) MaterialTheme.colorScheme.primary else accent).copy(alpha = 0.12f)

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    tr("Summary", "סיכום"),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    tr("Across only the days you put in", "מחושב רק לפי הימים שהזנתם"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // All-time career balance across logged days only
        item {
            Card(colors = CardDefaults.cardColors(containerColor = tint)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Total balance", "מאזן כולל"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        signedMinutes(diff),
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    )
                    HorizontalDivider()
                    SummaryLine(
                        tr("Time put in", "זמן שהוזן"),
                        formatMinutes(summary.workedMinutes),
                        bold = true,
                    )
                    SummaryLine(
                        tr(
                            "Should have put in (${summary.loggedWorkDays}×${formatMinutes(s.dailyGoalMinutes)})",
                            "זמן נדרש (${summary.loggedWorkDays}×${formatMinutes(s.dailyGoalMinutes)})",
                        ),
                        formatMinutes(summary.expectedMinutes),
                    )
                    if (summary.offDaysLogged > 0) {
                        SummaryLine(
                            tr("Non-work days logged", "ימי מנוחה שהוזנו"),
                            "${summary.offDaysLogged}",
                        )
                    }
                    if (summary.breakMinutes > 0) {
                        SummaryLine(tr("Break time", "הפסקות"), formatMinutes(summary.breakMinutes))
                    }
                    if (data.active != null) {
                        Text(
                            tr("Running shift will be added once stopped.", "המשמרת הפעילה תתווסף בסיומה."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
