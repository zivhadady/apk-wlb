package com.wlb.balance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wlb.balance.data.AppData
import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import com.wlb.balance.data.Repository
import com.wlb.balance.data.WorkSession
import com.wlb.balance.data.tr
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val monthFmt get() = DateTimeFormatter.ofPattern("MMMM yyyy")

@Composable
fun InsightsScreen(
    data: AppData,
    repo: Repository,
    onChanged: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    var monthOffset by rememberSaveable { mutableIntStateOf(0) }
    val selectedMonth = YearMonth.from(today).plusMonths(monthOffset.toLong())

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

    val month = BalanceCalculator.monthBalance(selectedMonth, today, allSessions, data.settings, zone, data.absences)

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr("Insights", "תובנות"),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { monthOffset-- }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = tr("Previous month", "חודש קודם"))
                }
                Text(
                    selectedMonth.format(monthFmt),
                    modifier = Modifier.clickable { monthOffset = 0 },
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = { monthOffset++ }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = tr("Next month", "חודש הבא"))
                }
            }
        }

        item {
            val c = levelColor(month.level)
            Card(colors = CardDefaults.cardColors(containerColor = c.copy(alpha = 0.14f))) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(month.score / 100f, c, Modifier.size(84.dp)) {
                        Text("${month.score}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(18.dp))
                    Column {
                        Text(tr("Monthly balance", "איזון חודשי"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(month.level.label, style = MaterialTheme.typography.headlineSmall, color = c, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        item {
            Card {
                Column(Modifier.padding(16.dp)) {
                    Text(tr("Daily hours", "שעות יומיות"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        LegendDot(MaterialTheme.colorScheme.primary, tr("Work day", "יום עבודה"))
                        LegendDot(offDayBarColor(), tr("Non-work day", "יום מנוחה"))
                        LegendDot(BadColor, tr("Over goal", "מעל היעד"))
                    }
                    Spacer(Modifier.height(12.dp))
                    MonthBars(month.days, data.settings.dailyGoalMinutes)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    tr(
                        "of ${formatMinutes(month.targetMinutes)} (${month.workDaysCount}×${formatMinutes(data.settings.dailyGoalMinutes)})",
                        "מתוך ${formatMinutes(month.targetMinutes)} (${month.workDaysCount}×${formatMinutes(data.settings.dailyGoalMinutes)})",
                    ),
                    formatMinutes(month.totalMinutes),
                    Modifier.weight(1f),
                    valueColor = if (month.overtimeMinutes > 0) WatchColor else GoodColor,
                )
                StatCard(
                    tr("Break time", "זמן הפסקות"),
                    formatMinutes(month.breakMinutes),
                    Modifier.weight(1f),
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    tr("Avg / active day", "ממוצע ליום"),
                    formatMinutes(month.avgPerActiveDayMinutes),
                    Modifier.weight(1f),
                )
                StatCard(
                    tr("Non-work days", "עבודה בימי מנוחה"),
                    "${month.offDaysWorked}",
                    Modifier.weight(1f),
                    valueColor = if (month.offDaysWorked > 0) BadColor else Color.Unspecified,
                )
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    month.insights.forEach { tip ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Lightbulb, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text(tip, color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
