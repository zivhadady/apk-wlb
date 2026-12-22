package com.wlb.balance.ui

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wlb.balance.data.AppData
import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import com.wlb.balance.data.Repository
import com.wlb.balance.data.isHebrew
import com.wlb.balance.data.tr
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(data: AppData, repo: Repository, onChanged: () -> Unit, modifier: Modifier = Modifier) {
    val s = data.settings
    var confirmClear by remember { mutableStateOf(false) }

    val thisMonth = YearMonth.now()
    val netMonthDays = BalanceCalculator.monthNetWorkDays(thisMonth, s, data.absences)
    val monthGoal = netMonthDays * s.dailyGoalMinutes

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(tr("Settings", "הגדרות"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(14.dp))

        if (Build.VERSION.SDK_INT >= 33) {
            val locales = LocalContext.current.getSystemService(LocaleManager::class.java)
            Text("Language · שפה", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("en" to "English", "he" to "עברית").forEach { (tag, name) ->
                    FilterChip(
                        selected = isHebrew == (tag == "he"),
                        onClick = { locales.applicationLocales = LocaleList.forLanguageTags(tag) },
                        label = { Text(name) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        SliderSetting(
            tr("Hours per work day", "שעות ליום עבודה"),
            formatMinutes(s.dailyGoalMinutes),
            value = s.dailyGoalMinutes / 30f,
            range = 2f..24f, // 1h – 12h in 30 min steps
        ) { v -> repo.updateSettings { it.copy(dailyGoalMinutes = v.roundToInt() * 30) }; onChanged() }

        Spacer(Modifier.height(6.dp))
        Text(tr("Work days", "ימי עבודה"), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        val offBg = offDayBackground()
        val offFg = offDayContentColor()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (0L..6L).map { DayOfWeek.SUNDAY.plus(it) }.forEach { day ->
                val selected = day in s.workDays
                FilterChip(
                    selected = selected,
                    onClick = {
                        repo.updateSettings {
                            it.copy(workDays = if (selected) it.workDays - day else it.workDays + day)
                        }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = offBg,
                        labelColor = offFg,
                    ),
                    label = { Text(day.getDisplayName(TextStyle.SHORT, LocalConfiguration.current.locales[0])) },
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    tr(
                        "This month: ${formatMinutes(monthGoal)} ($netMonthDays work days × ${formatMinutes(s.dailyGoalMinutes)})",
                        "החודש: ${formatMinutes(monthGoal)} ($netMonthDays ימי עבודה × ${formatMinutes(s.dailyGoalMinutes)})",
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    tr(
                        "${s.workDays.size} days/week = ${formatMinutes(s.weeklyGoalMinutes)} per week",
                        "${s.workDays.size} ימים בשבוע = ${formatMinutes(s.weeklyGoalMinutes)} בשבוע",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 14.dp))

        SliderSetting(
            tr("Default break", "אורך הפסקה"),
            formatMinutes(s.manualBreakMinutes),
            value = s.manualBreakMinutes / 15f,
            range = 1f..16f, // 15 min – 4 h
        ) { v -> repo.updateSettings { it.copy(manualBreakMinutes = v.roundToInt() * 15) } }

        SliderSetting(
            tr("Break reminder", "תזכורת להפסקה"),
            if (s.breakEveryMinutes == 0) tr("Off", "כבוי") else tr("every ", "כל ") + formatMinutes(s.breakEveryMinutes),
            value = s.breakEveryMinutes / 15f,
            range = 0f..12f, // off, 15 min – 3 h
        ) { v -> repo.updateSettings { it.copy(breakEveryMinutes = v.roundToInt() * 15) }; onChanged() }

        HorizontalDivider(Modifier.padding(vertical = 14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Notifications", "התראות"), style = MaterialTheme.typography.titleMedium)
                Text(
                    tr("Live timer and break reminders", "שעון פעיל ותזכורות להפסקה"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = s.notificationsEnabled,
                onCheckedChange = { on -> repo.updateSettings { it.copy(notificationsEnabled = on) }; onChanged() },
            )
        }

        HorizontalDivider(Modifier.padding(vertical = 14.dp))
        OutlinedButton(onClick = { confirmClear = true }) {
            Text(tr("Clear all history", "מחיקת כל ההיסטוריה"), color = BadColor)
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(tr("Clear all history?", "למחוק את כל ההיסטוריה?")) },
            text = { Text(tr("This deletes every tracked session and stops the running timer.", "כל המשמרות יימחקו והשעון הפעיל ייעצר.")) },
            confirmButton = {
                TextButton(onClick = { repo.clearHistory(); onChanged(); confirmClear = false }) {
                    Text(tr("Delete", "מחיקה"), color = BadColor)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(tr("Cancel", "ביטול")) } },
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
    Column(Modifier.padding(vertical = 4.dp)) {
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
