package com.wlb.balance.ui

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.compose.ui.platform.LocalContext
import com.wlb.balance.data.isHebrew
import com.wlb.balance.data.tr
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
        Text(tr("Settings", "הגדרות"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Text(tr("Set the boundaries that keep you balanced", "הגבולות ששומרים על האיזון"), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))

        // Android 13 and up can change the language of a single app.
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
            tr("Daily goal", "יעד יומי"), formatMinutes(s.dailyGoalMinutes),
            value = s.dailyGoalMinutes / 30f, range = 2f..24f, // 1h – 12h in 30 min steps
        ) { v -> repo.updateSettings { it.copy(dailyGoalMinutes = v.roundToInt() * 30) }; onChanged() }

        SliderSetting(
            tr("Weekly limit", "מגבלה שבועית"), formatMinutes(s.weeklyLimitMinutes),
            value = s.weeklyLimitMinutes / 60f, range = 10f..70f,
        ) { v -> repo.updateSettings { it.copy(weeklyLimitMinutes = v.roundToInt() * 60) } }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text(tr("Targets", "יעדים"), style = MaterialTheme.typography.titleMedium)
        Text(
            tr("Hours you want to reach. Progress shows on Today and Insights. Slide to 0 to hide.", "השעות שאתם רוצים להגיע אליהן. ההתקדמות מוצגת במסך התובנות. 0 מסתיר את היעד."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SliderSetting(
            tr("Weekly target", "יעד שבועי"), if (s.weeklyTargetMinutes == 0) tr("Off", "כבוי") else formatMinutes(s.weeklyTargetMinutes),
            value = s.weeklyTargetMinutes / 60f, range = 0f..80f, // off, 1h – 80h
        ) { v -> repo.updateSettings { it.copy(weeklyTargetMinutes = v.roundToInt() * 60) } }

        SliderSetting(
            tr("Monthly target", "יעד חודשי"), if (s.monthlyTargetMinutes == 0) tr("Off", "כבוי") else formatMinutes(s.monthlyTargetMinutes),
            value = s.monthlyTargetMinutes / 300f, range = 0f..80f, // off, 5h – 400h in 5h steps
        ) { v -> repo.updateSettings { it.copy(monthlyTargetMinutes = v.roundToInt() * 300) } }

        SliderSetting(
            tr("Break length", "אורך הפסקה"), formatMinutes(s.manualBreakMinutes),
            value = s.manualBreakMinutes / 15f, range = 1f..16f, // 15 min – 4 h
        ) { v -> repo.updateSettings { it.copy(manualBreakMinutes = v.roundToInt() * 15) } }
        Text(
            tr("Used when you add hours by hand. A break you take is paid; a skipped one adds this much work.", "לעריכת משמרת: הפסקה שנלקחה היא בתשלום, הפסקה שלא נוצלה מתווספת לשעות העבודה."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        SliderSetting(
            tr("Break reminder", "תזכורת להפסקה"),
            if (s.breakEveryMinutes == 0) tr("Off", "כבוי") else tr("every ", "כל ") + formatMinutes(s.breakEveryMinutes),
            value = s.breakEveryMinutes / 15f, range = 0f..12f, // off, 15 min – 3 h
        ) { v -> repo.updateSettings { it.copy(breakEveryMinutes = v.roundToInt() * 15) }; onChanged() }

        SliderSetting(
            tr("Evening starts at", "הערב מתחיל ב"), "%02d:00".format(s.eveningCutoffHour),
            value = s.eveningCutoffHour.toFloat(), range = 15f..23f,
        ) { v -> repo.updateSettings { it.copy(eveningCutoffHour = v.roundToInt()) } }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text(tr("Week starts on", "תחילת השבוע"), style = MaterialTheme.typography.titleMedium)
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
        Text(tr("Work days", "ימי עבודה"), style = MaterialTheme.typography.titleMedium)
        Text(
            tr("Work on other days counts against your balance", "עבודה בימים אחרים פוגעת באיזון"),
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
                Text(tr("Notifications", "התראות"), style = MaterialTheme.typography.titleMedium)
                Text(
                    tr("Live timer, break reminders and end-of-day nudges", "שעון פעיל, תזכורות להפסקה וסיום יום"),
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
        OutlinedButton(onClick = { confirmClear = true }) { Text(tr("Clear all history", "מחיקת כל ההיסטוריה"), color = BadColor) }
        Spacer(Modifier.height(24.dp))
        Text(
            tr("All data stays on this device.", "כל המידע נשמר במכשיר בלבד."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(tr("Clear all history?", "למחוק את כל ההיסטוריה?")) },
            text = { Text(tr("This deletes every tracked session and stops the running timer. It can't be undone.", "כל המשמרות יימחקו והשעון הפעיל ייעצר. אי אפשר לבטל.")) },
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
