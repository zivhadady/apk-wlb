package com.wlb.balance.data

import java.time.DayOfWeek
import java.time.LocalDate

/** A block of work. [end] is null when the end time was left empty to fill in later. Times are epoch millis. */
data class WorkSession(
    val id: Long,
    val start: Long,
    val end: Long? = null,
    val breakMillis: Long = 0,
    val breakCount: Int = 0,
    val energy: Int? = null, // 1 (drained) .. 5 (great), asked when a session ends
    /** True when the user typed the hours in instead of tracking them live. */
    val manual: Boolean = false,
    /** Manual entries: length of a paid break that was taken inside the shift (counted as work). */
    val paidBreakMillis: Long = 0,
    /** Manual entries: a break that was skipped, credited as extra work on top of the shift. */
    val creditMillis: Long = 0,
) {
    val workedMillis: Long get() = if (end == null) 0L else (end - start - breakMillis + creditMillis).coerceAtLeast(0)
    /** Total break time actually taken (paused timer breaks + manual paid breaks). */
    val takenBreakMillis: Long get() = if (end == null) 0L else breakMillis + paidBreakMillis
}

/** The session that is currently running, if any. */
data class ActiveSession(
    val start: Long,
    val breakStart: Long? = null,
    val breakMillis: Long = 0,
    val breakCount: Int = 0,
    /** When the user last started (or resumed) focused work — used for break reminders. */
    val focusSince: Long = start,
    val manual: Boolean = false,
    val paidBreakMillis: Long = 0,
    val creditMillis: Long = 0,
) {
    val onBreak: Boolean get() = breakStart != null

    fun workedMillis(now: Long): Long {
        val currentBreak = breakStart?.let { now - it } ?: 0
        return (now - start - breakMillis - currentBreak + creditMillis).coerceAtLeast(0)
    }

    fun breakMillis(now: Long): Long = breakMillis + (breakStart?.let { now - it } ?: 0)

    fun takenBreakMillis(now: Long): Long = if (manual) paidBreakMillis else breakMillis(now)
}

data class Settings(
    val dailyGoalMinutes: Int = 8 * 60,
    /** Default break length for hours added by hand. Breaks are paid; a skipped one adds this much work. */
    val manualBreakMinutes: Int = 60,
    /** 0 = reminders off. */
    val breakEveryMinutes: Int = 90,
    /** Work after this hour (local time) counts as "late". */
    val eveningCutoffHour: Int = 19,
    val workDays: Set<DayOfWeek> = setOf(
        DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY,
    ),
    val notificationsEnabled: Boolean = true,
) {
    /** Automatically calculated weekly hours from work days × daily goal. */
    val weeklyGoalMinutes: Int get() = workDays.size * dailyGoalMinutes
}

enum class AbsenceType(private val en: String, private val he: String) {
    SICK("Sick day", "מחלה"),
    VACATION("Vacation", "חופשה"),
    HOLIDAY("Public holiday", "חג"),
    OTHER("Day off", "יום חופש");

    val label: String get() = tr(en, he)
}

/** A day the user was away. On a work day it takes the daily goal off the week and month targets. */
data class Absence(val date: LocalDate, val type: AbsenceType)

data class AppData(
    val sessions: List<WorkSession> = emptyList(),
    val active: ActiveSession? = null,
    val settings: Settings = Settings(),
    val absences: List<Absence> = emptyList(),
)
