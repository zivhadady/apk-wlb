package com.wlb.balance.ui

import com.wlb.balance.data.ltr
import com.wlb.balance.data.tr
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wlb.balance.data.AppData
import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import com.wlb.balance.data.Repository
import com.wlb.balance.data.WorkSession
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dayFmt get() = DateTimeFormatter.ofPattern("EEE d MMM")
private val timeFmt get() = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun InsightsScreen(
    data: AppData,
    repo: Repository,
    onChanged: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val week = BalanceCalculator.weekSummary(today, data.sessions, data.settings, zone)
    val history = data.sessions.sortedByDescending { it.start }
    var editingSession by remember { mutableStateOf<WorkSession?>(null) }
    var editingActive by remember { mutableStateOf(false) }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(tr("Insights", "תובנות"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(tr("Balance score covers the last 7 days", "ציון האיזון מתייחס ל-7 הימים האחרונים"), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        Text(tr("Balance score", "ציון איזון"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(week.level.label, style = MaterialTheme.typography.headlineSmall, color = c, fontWeight = FontWeight.SemiBold)
                        week.averageEnergy?.let {
                            Text(tr("Avg energy", "אנרגיה ממוצעת") + " " + ltr("%.1f / 5".format(it)), style = MaterialTheme.typography.bodySmall)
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
                    Text(tr("This week", "השבוע"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        tr("Dashed line = ${formatMinutes(data.settings.dailyGoalMinutes)} daily goal", "הקו המקווקו = יעד יומי של ${formatMinutes(data.settings.dailyGoalMinutes)}"),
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
                    tr("of ${formatMinutes(data.settings.weeklyLimitMinutes)} limit", "מגבלה: ${formatMinutes(data.settings.weeklyLimitMinutes)}"), formatMinutes(week.totalMinutes),
                    Modifier.weight(1f), valueColor = if (week.overtimeMinutes > 0) BadColor else GoodColor,
                )
                StatCard(tr("Per active day", "ממוצע ליום עבודה"), formatMinutes(avgPerActiveDay(week.days.map { it.workedMinutes })), Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(tr("Late work", "עבודה מאוחרת"), formatMinutes(week.lateMinutes), Modifier.weight(1f))
                StatCard(tr("Days off worked", "עבודה בימי מנוחה"), "${week.offDaysWorked}", Modifier.weight(1f))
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
        item { DayScoreCard(BalanceCalculator.dayScore(today, data.sessions, data.settings, zone, data.absences)) }
        if (history.isNotEmpty() || data.active != null) {
            item { Text(tr("History", "היסטוריה"), style = MaterialTheme.typography.titleMedium) }
            data.active?.let { active ->
                item(key = "active-session") {
                    val start = Instant.ofEpochMilli(active.start).atZone(zone)
                    val now = System.currentTimeMillis()
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { editingActive = true },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(start.format(dayFmt) + " · " + ltr(start.format(timeFmt) + "–") + tr("now", "עכשיו"))
                            Text(
                                tr("Running · tap to edit", "פעיל · לחצו לעריכה"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(formatMinutes((active.workedMillis(now) / 60_000).toInt()), fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { editingActive = true }) {
                            Icon(Icons.Outlined.Edit, contentDescription = tr("Edit running session", "עריכת משמרת פעילה"))
                        }
                    }
                }
            }
            items(history, key = { it.id }) { s ->
                val start = Instant.ofEpochMilli(s.start).atZone(zone)
                val endLabel = s.end?.let { Instant.ofEpochMilli(it).atZone(zone).format(timeFmt) } ?: "—"
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { editingSession = s },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(start.format(dayFmt) + " · " + ltr("${start.format(timeFmt)}–$endLabel"))
                        Text(
                            if (s.end == null) {
                                tr("End time empty · tap to edit", "חסרה שעת יציאה · לחצו לעריכה")
                            } else {
                                listOfNotNull(
                                    if (s.manual) manualLabel(s)
                                    else formatMinutes((s.breakMillis / 60_000).toInt()) + tr(" break", " הפסקה"),
                                    s.energy?.let { tr("energy: ", "אנרגיה: ") + EnergyLabels[it - 1] },
                                ).joinToString(" · ")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (s.end == null) WatchColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        if (s.end != null) formatMinutes((s.workedMillis / 60_000).toInt()) else tr("Open", "פתוח"),
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = { editingSession = s }) {
                        Icon(Icons.Outlined.Edit, contentDescription = tr("Edit session", "עריכת משמרת"))
                    }
                    IconButton(onClick = { repo.deleteSession(s.id); onChanged() }) {
                        Icon(Icons.Outlined.Delete, contentDescription = tr("Delete session", "מחיקת משמרת"))
                    }
                }
            }
        }
    }

    editingSession?.let { s ->
        EditSessionDialog(
            session = s,
            defaultBreakMinutes = data.settings.manualBreakMinutes,
            hasActiveSession = data.active != null,
            onDismiss = { editingSession = null },
            onDelete = {
                repo.deleteSession(s.id)
                onChanged()
                editingSession = null
            },
            onSave = { res ->
                repo.updateSession(s.id, res.start, res.end, res.breakMillis, res.manual, res.tookBreak, res.runTimer)
                onChanged()
                editingSession = null
            },
        )
    }

    val active = data.active
    if (editingActive && active != null) {
        EditActiveSessionDialog(
            active = active,
            defaultBreakMinutes = data.settings.manualBreakMinutes,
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

private fun avgPerActiveDay(minutes: List<Int>): Int {
    val active = minutes.filter { it > 0 }
    return if (active.isEmpty()) 0 else active.sum() / active.size
}
