package com.wlb.balance.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wlb.balance.data.BalanceLevel
import com.wlb.balance.data.DayStats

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
            val stroke = 16.dp.toPx()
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

/** One bar per day of the month, with distinct colors for work days, non-work days, and overtime. */
@Composable
fun MonthBars(days: List<DayStats>, goalMinutes: Int, modifier: Modifier = Modifier) {
    if (days.isEmpty()) return
    val workColor = MaterialTheme.colorScheme.primary
    val offColor = offDayBarColor()
    val offTrack = offDayBackground()
    val goalColor = MaterialTheme.colorScheme.onSurfaceVariant
    val maxMinutes = maxOf(goalMinutes * 1.3f, (days.maxOfOrNull { it.workedMinutes } ?: 0).toFloat(), 60f)

    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val slot = size.width / days.size
            val barW = (slot * 0.68f).coerceAtLeast(3.dp.toPx())
            days.forEachIndexed { i, d ->
                val column = if (layoutDirection == LayoutDirection.Rtl) days.size - 1 - i else i
                val x = column * slot + (slot - barW) / 2
                // Subtle distinct tint column on non-work days so weekends are obvious even with 0 hours
                if (!d.isWorkDay) {
                    drawRoundRect(
                        color = offTrack,
                        topLeft = Offset(column * slot + 1.dp.toPx(), 0f),
                        size = Size((slot - 2.dp.toPx()).coerceAtLeast(1f), size.height),
                        cornerRadius = CornerRadius(3.dp.toPx()),
                    )
                }
                if (d.workedMinutes > 0) {
                    val h = size.height * (d.workedMinutes / maxMinutes)
                    val color = when {
                        d.workedMinutes > goalMinutes + 60 -> BadColor
                        !d.isWorkDay -> offColor
                        else -> workColor
                    }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(x, size.height - h),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(3.dp.toPx()),
                    )
                }
            }
            if (goalMinutes > 0) {
                val goalY = size.height * (1 - goalMinutes / maxMinutes)
                drawLine(
                    goalColor, Offset(0f, goalY), Offset(size.width, goalY), strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(1, 8, 15, 22, days.size).distinct().forEach { dayNum ->
                Text(
                    "$dayNum",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

fun formatClock(millis: Long): String {
    val total = millis / 1000
    return "%d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
}
