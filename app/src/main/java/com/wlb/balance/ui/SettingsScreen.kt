package com.wlb.balance.ui

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import com.wlb.balance.data.Repository
import java.time.DayOfWeek
import java.time.format.TextStyle

import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(data: AppData, repo: Repository, onChanged: () -> Unit, modifier: Modifier = Modifier) {
    val s = data.settings
    var confirmClear by remember { mutableStateOf(false) }

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Text("Set the boundaries that keep you balanced", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))

        SliderSetting(
            "Daily goal", formatMinutes(s.dailyGoalMinutes),
            value = s.dailyGoalMinutes / 30f, range = 2f..24f, // 1h – 12h in 30 min steps
        ) { v -> repo.updateSettings { it.copy(dailyGoalMinutes = v.roundToInt() * 30) }; onChanged() }

        SliderSetting(
            "Weekly limit", formatMinutes(s.weeklyLimitMinutes),
            value = s.weeklyLimitMinutes / 60f, range = 10f..70f,
        ) { v -> repo.updateSettings { it.copy(weeklyLimitMinutes = v.roundToInt() * 60) } }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Targets", style = MaterialTheme.typography.titleMedium)
        Text(
            "Hours you want to reach. Progress shows on Today and Insights. Slide to 0 to hide.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SliderSetting(
            "Weekly target", if (s.weeklyTargetMinutes == 0) "Off" else formatMinutes(s.weeklyTargetMinutes),
            value = s.weeklyTargetMinutes / 60f, range = 0f..80f, // off, 1h – 80h
        ) { v -> repo.updateSettings { it.copy(weeklyTargetMinutes = v.roundToInt() * 60) } }

        SliderSetting(
            "Monthly target", if (s.monthlyTargetMinutes == 0) "Off" else formatMinutes(s.monthlyTargetMinutes),
            value = s.monthlyTargetMinutes / 300f, range = 0f..80f, // off, 5h – 400h in 5h steps
        ) { v -> repo.updateSettings { it.copy(monthlyTargetMinutes = v.roundToInt() * 300) } }

        SliderSetting(
            "Break length", formatMinutes(s.manualBreakMinutes),
            value = s.manualBreakMinutes / 15f, range = 1f..16f, // 15 min – 4 h
        ) { v -> repo.updateSettings { it.copy(manualBreakMinutes = v.roundToInt() * 15) } }
        Text(
            "Used when you add hours by hand. A break you take is paid; a skipped one adds this much work.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        SliderSetting(
            "Break reminder",
            if (s.breakEveryMinutes == 0) "Off" else "every ${formatMinutes(s.breakEveryMinutes)}",
            value = s.breakEveryMinutes / 15f, range = 0f..12f, // off, 15 min – 3 h
        ) { v -> repo.updateSettings { it.copy(breakEveryMinutes = v.roundToInt() * 15) }; onChanged() }

        SliderSetting(
            "Evening starts at", "%02d:00".format(s.eveningCutoffHour),
            value = s.eveningCutoffHour.toFloat(), range = 15f..23f,
        ) { v -> repo.updateSettings { it.copy(eveningCutoffHour = v.roundToInt()) } }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Week starts on", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.SATURDAY).forEach { day ->
                FilterChip(
                    selected = s.weekStart == day,
                    onClick = { repo.updateSettings { it.copy(weekStart = day) } },
                    label = { Text(day.getDisplayName(TextStyle.FULL, LocalConfiguration.current.locales[0])) },
                )
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Work days", style = MaterialTheme.typography.titleMedium)
        Text(
            "Work on other days counts against your balance",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (0L..6L).map { s.weekStart.plus(it) }.forEach { day ->
                val selected = day in s.workDays
                FilterChip(
                    selected = selected,
                    onClick = {
                        repo.updateSettings {
                            it.copy(workDays = if (selected) it.workDays - day else it.workDays + day)
                        }
                    },
                    label = { Text(day.getDisplayName(TextStyle.SHORT, LocalConfiguration.current.locales[0])) },
                )
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Notifications", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Live timer, break reminders and end-of-day nudges",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = s.notificationsEnabled,
                onCheckedChange = { on -> repo.updateSettings { it.copy(notificationsEnabled = on) }; onChanged() },
            )
        }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        OutlinedButton(onClick = { confirmClear = true }) { Text("Clear all history", color = BadColor) }
        Spacer(Modifier.height(24.dp))
        Text(
            "All data stays on this device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all history?") },
            text = { Text("This deletes every tracked session and stops the running timer. It can't be undone.") },
            confirmButton = {
                TextButton(onClick = { repo.clearHistory(); onChanged(); confirmClear = false }) {
                    Text("Delete", color = BadColor)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SliderSetting(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(valueLabel, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range),
            onValueChange = onChange,
            valueRange = range,
            steps = (range.endInclusive - range.start).roundToInt() - 1,
        )
    }
}
