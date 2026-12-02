package com.wlb.balance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
private val dateFmt = DateTimeFormatter.ofPattern("EEEE, d MMMM")

val EnergyLabels = listOf("Drained", "Low", "Okay", "Good", "Great")

@Composable
fun TodayScreen(data: AppData, repo: Repository, onChanged: () -> Unit, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    var askEnergyFor by remember { mutableStateOf<Long?>(null) }
    var addingHours by remember { mutableStateOf(false) }

    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val settings = data.settings
    val stats = BalanceCalculator.dayStats(today, data.sessions, settings, zone)
    val active = data.active
    val activeWorked = active?.workedMillis(now) ?: 0L
    val workedMillis = stats.workedMinutes * 60_000L + activeWorked
    val goalMillis = settings.dailyGoalMinutes * 60_000L
    val progress = workedMillis.toFloat() / goalMillis
    val over = workedMillis > goalMillis

    // Score today including the session that's still running.
    val withActive = if (active == null) data.sessions else data.sessions + WorkSession(
        id = -1, start = active.start, end = now,
        breakMillis = active.breakMillis(now), breakCount = active.breakCount,
    )
    val todayScore = BalanceCalculator.dayScore(today, withActive, settings, zone, data.absences)

    val greeting = when (LocalTime.now().hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }

    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(greeting, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(today.format(dateFmt), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        data.absences.firstOrNull { it.date == today }?.let { a ->
            Spacer(Modifier.height(12.dp))
            AssistChip(onClick = {}, label = { Text("${a.type.label} today: enjoy your time off") })
        }
        Spacer(Modifier.height(24.dp))

        ProgressRing(
            progress = progress,
            color = if (over) WatchColor else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(240.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    formatClock(workedMillis),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "of ${formatMinutes(settings.dailyGoalMinutes)} goal",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val ou = todayScore.overUnderMinutes
                Text(
                    BalanceCalculator.formatOverUnder(ou) + if (ou >= 0) " over" else " under",
                    color = overUnderColor(ou),
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                val status = when {
                    active == null -> "Off the clock"
                    active.onBreak -> "On break · ${formatClock(now - active.breakStart!!)}"
                    else -> "Working"
                }
                AssistChip(onClick = {}, label = { Text(status) })
            }
        }
        Spacer(Modifier.height(24.dp))

        when {
            active == null -> Button(
                onClick = { repo.startWork(); onChanged() },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text("Start work")
            }
            else -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (active.onBreak) {
                    Button(
                        onClick = { repo.endBreak(); onChanged() },
                        modifier = Modifier.weight(1f).height(56.dp),
                    ) { Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Resume") }
                } else {
                    FilledTonalButton(
                        onClick = { repo.startBreak(); onChanged() },
                        modifier = Modifier.weight(1f).height(56.dp),
                    ) { Icon(Icons.Filled.Coffee, null); Spacer(Modifier.width(6.dp)); Text("Take a break") }
                }
                OutlinedButton(
                    onClick = { askEnergyFor = repo.stopWork(); onChanged() },
                    modifier = Modifier.weight(1f).height(56.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BadColor),
                ) { Icon(Icons.Filled.Stop, null); Spacer(Modifier.width(6.dp)); Text("Stop") }
            }
        }

        if (active != null && !active.onBreak && settings.breakEveryMinutes > 0) {
            val focusMin = ((now - active.focusSince) / 60_000).toInt()
            Spacer(Modifier.height(10.dp))
            Text(
                if (focusMin >= settings.breakEveryMinutes) "Focused for ${formatMinutes(focusMin)} — a short break is due."
                else "Next break suggested in ${formatMinutes(settings.breakEveryMinutes - focusMin)}",
                style = MaterialTheme.typography.bodySmall,
                color = if (focusMin >= settings.breakEveryMinutes) BadColor else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (over) {
            Spacer(Modifier.height(10.dp))
            Text(
                "You're ${formatMinutes(((workedMillis - goalMillis) / 60_000).toInt())} past today's goal. Time to switch off?",
                color = BadColor,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        Spacer(Modifier.height(24.dp))
        val breakMin = stats.breakMinutes + ((active?.breakMillis(now) ?: 0) / 60_000).toInt()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("Break time", formatMinutes(breakMin), Modifier.weight(1f))
            StatCard("Sessions", "${stats.sessions + if (active != null) 1 else 0}", Modifier.weight(1f))
            StatCard(
                "After ${settings.eveningCutoffHour}:00", formatMinutes(stats.lateMinutes), Modifier.weight(1f),
                valueColor = if (stats.lateMinutes > 0) BadColor else androidx.compose.ui.graphics.Color.Unspecified,
            )
        }

        Spacer(Modifier.height(16.dp))
        DayScoreCard(todayScore)

        val activeMin = (activeWorked / 60_000).toInt()
        if (settings.weeklyTargetMinutes > 0 || settings.monthlyTargetMinutes > 0) {
            Spacer(Modifier.height(16.dp))
            AppTargetsCard(data, today, zone, activeMin)
        }

        val todaySessions = data.sessions
            .filter { BalanceCalculator.startDate(it.start, zone) == today }
            .sortedByDescending { it.start }
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Today's log", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { addingHours = true }) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add hours")
            }
        }
        if (todaySessions.isEmpty() && active == null) {
            Text(
                "Nothing logged yet. Start the timer, or add hours you worked earlier.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            if (active != null) {
                LogRow(
                    "${fmt(active.start, zone)} – now",
                    formatMinutes((activeWorked / 60_000).toInt()),
                    "${active.breakCount} break(s)",
                )
            }
            todaySessions.forEach { s ->
                HorizontalDivider()
                LogRow(
                    "${fmt(s.start, zone)} – ${fmt(s.end, zone)}",
                    formatMinutes((s.workedMillis / 60_000).toInt()),
                    sessionSubtitle(s),
                )
            }
        }
    }

    if (addingHours) {
        AddHoursDialog(
            onDismiss = { addingHours = false },
            defaultBreakMinutes = settings.manualBreakMinutes,
            onAdd = { start, end, breakMillis, tookBreak ->
                repo.addManualSession(start, end, breakMillis, tookBreak)
                onChanged()
                addingHours = false
            },
        )
    }

    askEnergyFor?.let { id ->
        AlertDialog(
            onDismissRequest = { askEnergyFor = null },
            title = { Text("Session saved") },
            text = {
                Column {
                    Text("How's your energy right now?")
                    Spacer(Modifier.height(12.dp))
                    EnergyLabels.forEachIndexed { i, label ->
                        TextButton(onClick = { repo.setEnergy(id, i + 1); askEnergyFor = null }) {
                            Text("${i + 1}  ·  $label")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { askEnergyFor = null }) { Text("Skip") } },
        )
    }
}

@Composable
private fun LogRow(title: String, value: String, sub: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

private fun sessionSubtitle(s: WorkSession): String =
    if (s.manual) manualLabel(s)
    else listOfNotNull("${s.breakCount} break(s)", s.energy?.let { EnergyLabels[it - 1] }).joinToString(" · ")

/** "Added manually · 1h paid break" or "Added manually · skipped break +1h". */
fun manualLabel(s: WorkSession): String = "Added manually · " + when {
    s.creditMillis > 0 -> "skipped break +${formatMinutes((s.creditMillis / 60_000).toInt())}"
    s.paidBreakMillis > 0 -> "${formatMinutes((s.paidBreakMillis / 60_000).toInt())} paid break"
    s.breakMillis > 0 -> "${formatMinutes((s.breakMillis / 60_000).toInt())} break"
    else -> "no break"
}

private fun fmt(millis: Long, zone: ZoneId) = Instant.ofEpochMilli(millis).atZone(zone).format(timeFmt)
