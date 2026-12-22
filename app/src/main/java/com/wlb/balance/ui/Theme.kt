package com.wlb.balance.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Calm sage / deep teal palette with a warm coral for warnings and distinct violet for non-work days.
private val Teal = Color(0xFF1F6F6B)
private val TealLight = Color(0xFF7FC8BE)
private val Sage = Color(0xFFDCEFE9)
private val Coral = Color(0xFFE76F51)
private val Amber = Color(0xFFE9A23B)

val GoodColor = Color(0xFF2A9D8F)
val WatchColor = Amber
val BadColor = Coral

// Distinct non-work-day (weekend / rest day) colors — completely different hue from teal/white work days.
@Composable
fun offDayBackground(): Color = if (isSystemInDarkTheme()) Color(0xFF34265A) else Color(0xFFDCD3FF)

@Composable
fun offDayContentColor(): Color = if (isSystemInDarkTheme()) Color(0xFFE8E0FF) else Color(0xFF2B1E5C)

@Composable
fun offDayBarColor(): Color = if (isSystemInDarkTheme()) Color(0xFFB5A0FF) else Color(0xFF6E52D8)

@Composable
fun absenceRowBackground(): Color = if (isSystemInDarkTheme()) Color(0xFF3E3018) else Color(0xFFFFEBC7)

private val Light = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = Sage,
    onPrimaryContainer = Color(0xFF0B2E2C),
    secondary = Color(0xFF52796F),
    tertiary = Coral,
    background = Color(0xFFF7FAF9),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE6EEEC),
)

private val Dark = darkColorScheme(
    primary = TealLight,
    onPrimary = Color(0xFF00201E),
    primaryContainer = Color(0xFF1B3F3C),
    onPrimaryContainer = Sage,
    secondary = Color(0xFF9EC5B8),
    tertiary = Color(0xFFF4A28C),
    background = Color(0xFF0F1716),
    surface = Color(0xFF162120),
    surfaceVariant = Color(0xFF223130),
)

@Composable
fun WlbTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
