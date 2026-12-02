package com.wlb.balance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wlb.balance.data.AppData
import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import com.wlb.balance.data.Repository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM")
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun InsightsScreen(data: AppData, repo: Repository, modifier: Modifier = Modifier) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val week = BalanceCalculator.weekSummary(today, data.sessions, data.settings, zone)
    val history = data.sessions.sortedByDescending { it.start }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text("Insights", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text("Balance score covers the last 7 days", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            val c = levelColor(week.level)
            Card(colors = CardDefaults.cardColors(containerColor = c.copy(alpha = 0.14f))) {
                Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(week.score / 100f, c, Modifier.size(96.dp)) {
                        Text("${week.score}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(20.dp))
                    Column {
                        Text("Balance score", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(week.level.label, style = MaterialTheme.typography.headlineSmall, color = c, fontWeight = FontWeight.SemiBold)
                        week.averageEnergy?.let {
                            Text("Avg energy %.1f / 5".format(it), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        item {
            val activeMin = ((data.active?.workedMillis(System.currentTimeMillis()) ?: 0L) / 60_000).toInt()
            AppTargetsCard(data, today, zone, activeMin)
        }
        item {
            Card {
                Column(Modifier.padding(16.dp)) {
                    Text("This week", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Dashed line = ${formatMinutes(data.settings.dailyGoalMinutes)} daily goal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    val ws = BalanceCalculator.weekStart(today, data.settings.weekStart)
                    WeekBars(
                        (0L..6L).map { BalanceCalculator.dayStats(ws.plusDays(it), data.sessions, data.settings, zone) },
                        data.settings.dailyGoalMinutes,
                    )
                }
            }
        }
        item {
            DailyScoresCard(
                (0..6).map { BalanceCalculator.dayScore(today.minusDays(it.toLong()), data.sessions, data.settings, zone, data.absences) },
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    "of ${formatMinutes(data.settings.weeklyLimitMinutes)} limit", formatMinutes(week.totalMinutes),
                    Modifier.weight(1f), valueColor = if (week.overtimeMinutes > 0) BadColor else GoodColor,
                )
                StatCard("Per active day", formatMinutes(avgPerActiveDay(week.days.map { it.workedMinutes })), Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Late work", formatMinutes(week.lateMinutes), Modifier.weight(1f))
                StatCard("Days off worked", "${week.offDaysWorked}", Modifier.weight(1f))
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    week.insights.forEach { tip ->
                        Row {
                            Icon(Icons.Outlined.Lightbulb, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text(tip, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
        }
        if (history.isNotEmpty()) {
            item { Text("History", style = MaterialTheme.typography.titleMedium) }
            items(history, key = { it.id }) { s ->
                val start = Instant.ofEpochMilli(s.start).atZone(zone)
                val end = Instant.ofEpochMilli(s.end).atZone(zone)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${start.format(dayFmt)} · ${start.format(timeFmt)}–${end.format(timeFmt)}")
                        Text(
                            listOfNotNull(
                                if (s.manual) manualLabel(s)
                                else "${formatMinutes((s.breakMillis / 60_000).toInt())} break",
                                s.energy?.let { "energy: ${EnergyLabels[it - 1]}" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(formatMinutes((s.workedMillis / 60_000).toInt()), fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = { repo.deleteSession(s.id) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Delete session")
                    }
                }
            }
        }
    }
}

private fun avgPerActiveDay(minutes: List<Int>): Int {
    val active = minutes.filter { it > 0 }
    return if (active.isEmpty()) 0 else active.sum() / active.size
}
