package com.wlb.balance.ui

import androidx.compose.ui.unit.LayoutDirection
import com.wlb.balance.data.isHebrew
import com.wlb.balance.data.ltr
import com.wlb.balance.data.tr
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.Canvas
import com.wlb.balance.data.DayScore
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.BalanceLevel
import com.wlb.balance.data.BalanceCalculator.formatMinutes
import com.wlb.balance.data.DayStats
import java.time.format.TextStyle

fun levelColor(level: BalanceLevel): Color = when (level) {
    BalanceLevel.BALANCED -> GoodColor
    BalanceLevel.WATCH -> WatchColor
    BalanceLevel.STRAINED, BalanceLevel.BURNOUT -> BadColor
}

@Composable
fun ProgressRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val over = BadColor
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 18.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)
            drawArc(track, -90f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            drawArc(
                color, -90f, 360f * progress.coerceIn(0f, 1f), false, topLeft, arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            if (progress > 1f) {
                drawArc(
                    over, -90f, 360f * (progress - 1f).coerceAtMost(1f), false, topLeft, arcSize,
                    style = Stroke(stroke * 0.55f, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.Unspecified) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = valueColor)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Seven bars, one per day, with a dashed line at the daily goal. */
@Composable
fun WeekBars(days: List<DayStats>, goalMinutes: Int, modifier: Modifier = Modifier) {
    val normal = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)
    val goalColor = MaterialTheme.colorScheme.onSurfaceVariant
    val maxMinutes = maxOf(goalMinutes * 1.3f, (days.maxOfOrNull { it.workedMinutes } ?: 0).toFloat(), 60f)
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(150.dp)) {
            val slot = size.width / days.size
            val barW = slot * 0.55f
            days.forEachIndexed { i, d ->
                // Canvas does not mirror itself: in Hebrew the first day is on the right, like its label.
                val column = if (layoutDirection == LayoutDirection.Rtl) days.size - 1 - i else i
                val h = size.height * (d.workedMinutes / maxMinutes)
                val color = when {
                    d.workedMinutes > goalMinutes + 60 -> BadColor
                    !d.isWorkDay -> off
                    else -> normal
                }
                if (d.workedMinutes > 0) {
                    drawRoundRect(
                        color,
                        topLeft = Offset(column * slot + (slot - barW) / 2, size.height - h),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(6.dp.toPx()),
                    )
                }
            }
            val goalY = size.height * (1 - goalMinutes / maxMinutes)
            drawLine(
                goalColor, Offset(0f, goalY), Offset(size.width, goalY), strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            days.forEach { d ->
                Text(
                    d.date.dayOfWeek.getDisplayName(if (isHebrew) TextStyle.NARROW else TextStyle.SHORT, LocalConfiguration.current.locales[0]).take(3),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Progress toward the weekly and monthly hour targets. Rows with a 0 target are hidden. */
@Composable
fun TargetsCard(
    weekMinutes: Int,
    weekTarget: Int,
    monthMinutes: Int,
    monthTarget: Int,
    modifier: Modifier = Modifier,
    weekWorkDaysLeft: Int = 0,
    monthWorkDaysLeft: Int = 0,
    monthNote: String? = null,
) {
    if (weekTarget <= 0 && monthTarget <= 0) return
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(tr("Targets", "יעדים"), style = MaterialTheme.typography.titleMedium)
            if (weekTarget > 0) TargetRow(tr("This week", "השבוע"), weekMinutes, weekTarget, weekWorkDaysLeft, tr("You've done your hours. Take the rest of the week off.", "השלמתם את השעות. אפשר לנוח עד סוף השבוע."))
            if (monthTarget > 0) {
                TargetRow(tr("This month", "החודש"), monthMinutes, monthTarget, monthWorkDaysLeft, tr("You've done your hours. Ease off for the rest of the month.", "השלמתם את השעות. אפשר להוריד קצב עד סוף החודש."))
                monthNote?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun TargetRow(label: String, minutes: Int, target: Int, workDaysLeft: Int, restHint: String) {
    val progress = minutes.toFloat() / target
    val left = target - minutes
    val over = left < 0
    val reached = left == 0
    val accent = when {
        over -> WatchColor
        reached -> GoodColor
        else -> MaterialTheme.colorScheme.primary
    }
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                when {
                    over -> tr("+${formatMinutes(-left)} over target", "${formatMinutes(-left)} מעל היעד")
                    reached -> tr("Target reached", "היעד הושג")
                    else -> tr("${formatMinutes(left)} left", "נשארו ${formatMinutes(left)}")
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp),
            color = accent,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
        Spacer(Modifier.height(4.dp))
        Text(
            tr("${formatMinutes(minutes)} of ${formatMinutes(target)} done", "בוצעו ${formatMinutes(minutes)} מתוך ${formatMinutes(target)}") + " · ${(progress * 100).toInt()}%",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            over || reached -> Text(
                restHint,
                style = MaterialTheme.typography.bodySmall,
                color = if (over) WatchColor else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            workDaysLeft > 0 -> Text(
                tr(
                    "≈ ${formatMinutes((left + workDaysLeft - 1) / workDaysLeft)} a day over $workDaysLeft work day" +
                        (if (workDaysLeft == 1) "" else "s") + " left",
                    "כ-${formatMinutes((left + workDaysLeft - 1) / workDaysLeft)} ליום · ימי עבודה שנותרו: $workDaysLeft",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

fun scoreColor(d: DayScore): Color = when {
    d.score == null -> Color.Gray
    d.overworkPenalty >= 15 -> BadColor
    d.score >= 70 -> GoodColor
    d.score >= 50 -> WatchColor
    else -> BadColor
}

/** Today's score with a breakdown of where the points came from. */
@Composable
fun DayScoreCard(d: DayScore, modifier: Modifier = Modifier) {
    val c = scoreColor(d)
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = c.copy(alpha = 0.12f))) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing((d.score ?: 0) / 100f, c, Modifier.size(72.dp)) {
                    Text(d.score?.toString() ?: "–", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(tr("Today's score", "הציון להיום"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(d.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = c)
                }
            }
            if (d.score != null) {
                Spacer(Modifier.height(12.dp))
                ScorePart(tr("Hours toward goal", "שעות מול היעד"), d.hoursPoints, DayScore.HOURS_MAX)
                ScorePart(tr("Breaks", "הפסקות"), d.breakPoints, DayScore.BREAKS_MAX)
                ScorePart(tr("Energy", "אנרגיה"), d.energyPoints, DayScore.ENERGY_MAX)
                ScorePart(tr("Evening free", "ערב פנוי"), d.eveningPoints, DayScore.EVENING_MAX)
                if (d.overworkPenalty > 0) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(tr("Overwork", "עבודת יתר"), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = BadColor)
                        Text(ltr("−${d.overworkPenalty}"), style = MaterialTheme.typography.bodySmall, color = BadColor, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScorePart(label: String, points: Int, max: Int) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(
            progress = { points.toFloat() / max },
            modifier = Modifier.width(80.dp).height(6.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
        Text("$points/$max", Modifier.width(48.dp), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End)
    }
}

/** One line per day: date, hours, score and label. */
@Composable
fun DailyScoresCard(days: List<DayScore>, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(tr("Daily scores", "ציונים יומיים"), style = MaterialTheme.typography.titleMedium)
            Text(
                tr("Goal hours, breaks, energy and free evenings. Overwork costs points.", "שעות יעד, הפסקות, אנרגיה וערבים פנויים. עבודת יתר מורידה נקודות."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            days.forEach { d ->
                val c = scoreColor(d)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.date.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM")))
                        Row {
                            Text(
                                if (d.workedMinutes > 0) formatMinutes(d.workedMinutes) + tr(" worked", " עבודה") else "—",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (d.workedMinutes > 0 || d.overUnderMinutes != 0) {
                                Text(
                                    " · " + BalanceCalculator.formatOverUnder(d.overUnderMinutes),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = overUnderColor(d.overUnderMinutes),
                                )
                            }
                        }
                    }
                    Text(d.label, style = MaterialTheme.typography.bodySmall, color = c)
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.size(40.dp).background(c.copy(alpha = 0.18f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(d.score?.toString() ?: "–", fontWeight = FontWeight.Bold, color = c)
                    }
                }
            }
        }
    }
}

/** Over the goal in the good color, under it in amber, on the goal neutral. */
@Composable
fun overUnderColor(minutes: Int): Color = when {
    minutes > 0 -> GoodColor
    minutes < 0 -> WatchColor
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

fun formatClock(millis: Long): String {
    val total = millis / 1000
    return "%d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
}
