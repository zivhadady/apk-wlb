package com.wlb.balance.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class DayStats(
    val date: LocalDate,
    val workedMinutes: Int,
    val breakMinutes: Int,
    val lateMinutes: Int,
    val sessions: Int,
    val isWorkDay: Boolean,
)

/** How a single day went. [score] is null when nothing was worked (a rest day). */
data class DayScore(
    val date: LocalDate,
    val workedMinutes: Int,
    val score: Int?,
    val label: String,
    val hoursPoints: Int,
    val breakPoints: Int,
    val energyPoints: Int,
    val eveningPoints: Int,
    val overworkPenalty: Int,
    /**
     * Minutes over (+) or under (−) the daily goal. On days off and non-work days the goal is 0,
     * so anything worked counts as over.
     */
    val overUnderMinutes: Int = 0,
) {
    companion object {
        const val HOURS_MAX = 60
        const val BREAKS_MAX = 15
        const val ENERGY_MAX = 15
        const val EVENING_MAX = 10
    }
}

/**
 * One month of the time account. [target] is auto-calculated from work days × daily goal
 * (minus absences, and prorated for the first past tracked month if started mid-month).
 * [carryIn] is the balance brought in from earlier months (+ = overtime).
 */
data class MonthSummary(
    val month: YearMonth,
    val workedMinutes: Int,
    val breakMinutes: Int = 0,
    /** Monthly target after taking off days off (and prorating the first past tracked month). */
    val target: Int,
    /** Scheduled work days counted in this month before absences. */
    val scheduledWorkDays: Int = 0,
    val carryIn: Int,
    val isCurrent: Boolean,
    /** Work days off in this month and the hours they took off the target. */
    val absenceDays: Int = 0,
    val absenceMinutes: Int = 0,
) {
    val netWorkDays: Int get() = (scheduledWorkDays - absenceDays).coerceAtLeast(0)
    val effectiveTarget: Int get() = (target - carryIn).coerceAtLeast(0)
    val difference: Int get() = workedMinutes - target
    val balance: Int get() = carryIn + difference
}

/**
 * All-time balance across only the days where completed shifts were actually put in.
 * Never counts unlogged calendar days from the start of a month or year.
 */
data class CareerSummary(
    val loggedDays: Int,
    val loggedWorkDays: Int,
    val offDaysLogged: Int,
    val workedMinutes: Int,
    val expectedMinutes: Int,
    val breakMinutes: Int,
) {
    val balanceMinutes: Int get() = workedMinutes - expectedMinutes
}

enum class BalanceLevel(private val en: String, private val he: String) {
    BALANCED("Balanced", "מאוזן"),
    WATCH("Watch out", "שימו לב"),
    STRAINED("Strained", "עמוס"),
    BURNOUT("Burnout risk", "סכנת שחיקה");

    val label: String get() = tr(en, he)
}

data class MonthBalance(
    val month: YearMonth,
    val days: List<DayStats>,
    val totalMinutes: Int,
    val targetMinutes: Int,
    val workDaysCount: Int,
    val breakMinutes: Int,
    val overtimeMinutes: Int,
    val lateMinutes: Int,
    val offDaysWorked: Int,
    val avgPerActiveDayMinutes: Int,
    val score: Int,
    val level: BalanceLevel,
    val insights: List<String>,
)

/**
 * Pure functions that turn raw sessions into daily/monthly stats, auto-calculated targets,
 * and a 0–100 balance score. Kept free of Android types so it can be unit tested on the JVM.
 */
object BalanceCalculator {

    private const val MINUTE = 60_000L

    /** Auto-calculated target minutes for a full calendar [month]: (workDays − absences) × dailyGoal. */
    fun monthTargetMinutes(
        month: YearMonth,
        settings: Settings,
        absences: List<Absence> = emptyList(),
    ): Int {
        val all = workDaysBetween(month.atDay(1), month.atEndOfMonth(), settings.workDays)
        val off = absentWorkDays(month.atDay(1), month.atEndOfMonth(), absences, settings.workDays)
        return ((all - off).coerceAtLeast(0)) * settings.dailyGoalMinutes
    }

    /** Net work days in [month] after subtracting absences on work days. */
    fun monthNetWorkDays(
        month: YearMonth,
        settings: Settings,
        absences: List<Absence> = emptyList(),
    ): Int {
        val all = workDaysBetween(month.atDay(1), month.atEndOfMonth(), settings.workDays)
        val off = absentWorkDays(month.atDay(1), month.atEndOfMonth(), absences, settings.workDays)
        return (all - off).coerceAtLeast(0)
    }

    /** Stats for one calendar day. Sessions are attributed to the day they started on. */
    fun dayStats(
        date: LocalDate,
        sessions: List<WorkSession>,
        settings: Settings,
        zone: ZoneId,
    ): DayStats {
        val todays = sessions.filter { it.end != null && startDate(it.start, zone) == date }
        val cutoff = date.atTime(settings.eveningCutoffHour, 0).atZone(zone).toInstant().toEpochMilli()
        val earlyMorningEnd = date.plusDays(1).atTime(6, 0).atZone(zone).toInstant().toEpochMilli()
        val late = todays.sumOf { s ->
            val end = s.end ?: return@sumOf 0L
            val overlap = minOf(end, earlyMorningEnd) - maxOf(s.start, cutoff)
            overlap.coerceAtLeast(0).coerceAtMost(s.workedMillis)
        }
        return DayStats(
            date = date,
            workedMinutes = (todays.sumOf { it.workedMillis } / MINUTE).toInt(),
            breakMinutes = (todays.sumOf { it.takenBreakMillis } / MINUTE).toInt(),
            lateMinutes = (late / MINUTE).toInt(),
            sessions = todays.size,
            isWorkDay = date.dayOfWeek in settings.workDays,
        )
    }

    /** Monthly balance overview for [month] (all days 1..end of month). */
    fun monthBalance(
        month: YearMonth,
        today: LocalDate,
        sessions: List<WorkSession>,
        settings: Settings,
        zone: ZoneId,
        absences: List<Absence> = emptyList(),
    ): MonthBalance {
        val days = (1..month.lengthOfMonth()).map { dayStats(month.atDay(it), sessions, settings, zone) }
        val monthSessions = sessions.filter {
            it.end != null && YearMonth.from(startDate(it.start, zone)) == month
        }

        val total = days.sumOf { it.workedMinutes }
        val breakMin = days.sumOf { it.breakMinutes }
        val netWorkDays = monthNetWorkDays(month, settings, absences)
        val target = netWorkDays * settings.dailyGoalMinutes

        // Measure overtime against elapsed work days in the current month (or full month for past months).
        val currentMonth = YearMonth.from(today)
        val elapsedEnd = when {
            month.isBefore(currentMonth) -> month.atEndOfMonth()
            month == currentMonth -> today
            else -> month.atDay(1).minusDays(1)
        }
        val elapsedWorkDays = if (elapsedEnd.isBefore(month.atDay(1))) 0 else {
            val all = workDaysBetween(month.atDay(1), elapsedEnd, settings.workDays)
            val off = absentWorkDays(month.atDay(1), elapsedEnd, absences, settings.workDays)
            (all - off).coerceAtLeast(0)
        }
        val elapsedGoal = elapsedWorkDays * settings.dailyGoalMinutes
        val overtime = (total - maxOf(elapsedGoal, settings.dailyGoalMinutes)).coerceAtLeast(0)

        val longDays = days.count { it.workedMinutes > settings.dailyGoalMinutes + 60 }
        val late = days.sumOf { it.lateMinutes }
        val offDaysWorked = days.count { !it.isWorkDay && it.workedMinutes >= 30 }
        val activeDays = days.filter { it.workedMinutes > 0 }
        val avgPerActive = if (activeDays.isEmpty()) 0 else total / activeDays.size

        val longSessions = monthSessions.filter { it.workedMillis >= 2 * 60 * MINUTE }
        val lowBreaks = longSessions.isNotEmpty() &&
            longSessions.sumOf { it.takenBreakMillis }.toDouble() / longSessions.sumOf { it.workedMillis } < 0.05

        var score = 100
        score -= minOf(30, overtime / 60 * 3)
        score -= minOf(25, longDays * 3)
        score -= minOf(20, late / 30)
        score -= minOf(15, offDaysWorked * 5)
        if (lowBreaks) score -= 10
        score = score.coerceIn(0, 100)

        val level = when {
            score >= 80 -> BalanceLevel.BALANCED
            score >= 60 -> BalanceLevel.WATCH
            score >= 40 -> BalanceLevel.STRAINED
            else -> BalanceLevel.BURNOUT
        }

        val insights = buildList {
            if (total == 0) {
                add(tr("No hours logged this month yet.", "עדיין לא נרשמו שעות החודש."))
                return@buildList
            }
            if (total >= target && target > 0) {
                val over = total - target
                if (over > 0) add(tr("${formatMinutes(over)} over this month's ${formatMinutes(target)} target.", "${formatMinutes(over)} מעל היעד החודשי (${formatMinutes(target)})."))
                else add(tr("Monthly target of ${formatMinutes(target)} reached.", "הגעתם ליעד החודשי (${formatMinutes(target)})."))
            } else if (target > 0) {
                add(tr("${formatMinutes(target - total)} left of ${formatMinutes(target)} monthly target.", "נשארו ${formatMinutes(target - total)} מתוך ${formatMinutes(target)} החודש."))
            }
            if (longDays > 0) add(tr("$longDays day(s) ran >1h past your ${formatMinutes(settings.dailyGoalMinutes)} daily goal.", "ימים שחרגו ביותר משעה מהיעד היומי: $longDays."))
            if (late >= 60) add(tr("${formatMinutes(late)} worked after ${settings.eveningCutoffHour}:00.", "${formatMinutes(late)} עבודה אחרי ${settings.eveningCutoffHour}:00."))
            if (offDaysWorked > 0) add(tr("Worked on $offDaysWorked non-work day(s).", "עבודה בימי מנוחה: $offDaysWorked."))
            if (lowBreaks) add(tr("Long shifts with little break time.", "משמרות ארוכות עם מעט הפסקות."))
            if (score >= 80 && longDays == 0 && offDaysWorked == 0) add(tr("Steady pace — staying balanced.", "קצב מאוזן וטוב החודש."))
        }

        return MonthBalance(
            month = month,
            days = days,
            totalMinutes = total,
            targetMinutes = target,
            workDaysCount = netWorkDays,
            breakMinutes = breakMin,
            overtimeMinutes = overtime,
            lateMinutes = late,
            offDaysWorked = offDaysWorked,
            avgPerActiveDayMinutes = avgPerActive,
            score = score,
            level = level,
            insights = insights,
        )
    }

    /** Minutes worked in sessions that started between [from] and [to], both inclusive. */
    fun minutesBetween(from: LocalDate, to: LocalDate, sessions: List<WorkSession>, zone: ZoneId): Int {
        val millis = sessions
            .filter { val d = startDate(it.start, zone); !d.isBefore(from) && !d.isAfter(to) }
            .sumOf { it.workedMillis }
        return (millis / MINUTE).toInt()
    }

    /** Break minutes taken in completed sessions that started between [from] and [to], both inclusive. */
    fun breakMinutesBetween(from: LocalDate, to: LocalDate, sessions: List<WorkSession>, zone: ZoneId): Int {
        val millis = sessions
            .filter { it.end != null && startDate(it.start, zone).let { d -> !d.isBefore(from) && !d.isAfter(to) } }
            .sumOf { it.takenBreakMillis }
        return (millis / MINUTE).toInt()
    }

    /** First day of the calendar week containing [date], using the given first day of week. */
    fun weekStart(date: LocalDate, firstDay: DayOfWeek = DayOfWeek.MONDAY): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(firstDay))

    /**
     * A 0–100 score for one day: reaching the daily goal (60), taking breaks (15),
     * energy ratings (15) and keeping the evening free (10), minus 5 points for every
     * 30 minutes worked beyond goal + 1h (max 30). A day with no work is a rest day.
     */
    fun dayScore(
        date: LocalDate,
        sessions: List<WorkSession>,
        settings: Settings,
        zone: ZoneId,
        absences: List<Absence> = emptyList(),
    ): DayScore {
        val day = sessions.filter { it.end != null && startDate(it.start, zone) == date }
        val stats = dayStats(date, sessions, settings, zone)
        val worked = stats.workedMinutes
        val absence = absences.firstOrNull { it.date == date }
        val overUnder = worked - if (stats.isWorkDay && absence == null) settings.dailyGoalMinutes else 0
        if (absence != null) {
            return DayScore(date, worked, null, absence.type.label, 0, 0, 0, 0, 0, overUnder)
        }
        if (worked == 0) {
            return DayScore(date, 0, null, if (stats.isWorkDay) tr("Nothing logged", "לא נרשם") else tr("Rest day", "יום מנוחה"), 0, 0, 0, 0, 0, overUnder)
        }
        val goal = settings.dailyGoalMinutes.coerceAtLeast(1)
        val hours = (DayScore.HOURS_MAX * minOf(worked, goal) / goal)

        val restMillis = day.sumOf { it.takenBreakMillis }
        val skippedBreak = day.any { it.creditMillis > 0 }
        val breaks = when {
            skippedBreak -> 0
            worked < 120 -> DayScore.BREAKS_MAX
            restMillis.toDouble() / (worked * MINUTE) >= 0.05 -> DayScore.BREAKS_MAX
            restMillis > 0 -> DayScore.BREAKS_MAX / 2
            else -> 0
        }

        val energies = day.mapNotNull { it.energy }
        val energy = if (energies.isEmpty()) 10
        else ((energies.average() - 1) / 4 * DayScore.ENERGY_MAX).toInt()

        val evening = when {
            stats.lateMinutes == 0 -> DayScore.EVENING_MAX
            stats.lateMinutes < 30 -> DayScore.EVENING_MAX / 2
            else -> 0
        }

        val overtime = worked - goal - 60
        val penalty = if (overtime <= 0) 0 else minOf(30, ((overtime + 29) / 30) * 5)

        val score = (hours + breaks + energy + evening - penalty).coerceIn(0, 100)
        val label = when {
            penalty >= 15 -> tr("Overdid it", "יותר מדי")
            score >= 85 -> tr("Great day", "יום מצוין")
            score >= 70 -> tr("Productive", "יום פורה")
            score >= 50 -> tr("Okay", "בסדר")
            else -> tr("Light day", "יום קל")
        }
        return DayScore(date, worked, score, label, hours, breaks, energy, evening, penalty, overUnder)
    }

    /**
     * All-time time put in vs time that should have been put in, counting ONLY the distinct days
     * on which the user actually logged completed shifts (ignoring any unlogged calendar days).
     * Shifts logged on non-work days or marked days off expect 0 minutes, so all their hours count as extra.
     */
    fun careerSummary(
        sessions: List<WorkSession>,
        settings: Settings,
        zone: ZoneId,
        absences: List<Absence> = emptyList(),
    ): CareerSummary {
        val completed = sessions.filter { it.end != null }
        if (completed.isEmpty()) return CareerSummary(0, 0, 0, 0, 0, 0)
        val absenceDates = absences.map { it.date }.toSet()
        val dates = completed.map { startDate(it.start, zone) }.toSet()
        val workDaysLogged = dates.count { it.dayOfWeek in settings.workDays && it !in absenceDates }
        val offDaysLogged = dates.size - workDaysLogged
        val workedMinutes = (completed.sumOf { it.workedMillis } / MINUTE).toInt()
        val breakMinutes = (completed.sumOf { it.takenBreakMillis } / MINUTE).toInt()
        val expectedMinutes = workDaysLogged * settings.dailyGoalMinutes
        return CareerSummary(
            loggedDays = dates.size,
            loggedWorkDays = workDaysLogged,
            offDaysLogged = offDaysLogged,
            workedMinutes = workedMinutes,
            expectedMinutes = expectedMinutes,
            breakMinutes = breakMinutes,
        )
    }

    /** Summary for a single calendar [month] with no prior carry-in (used when no history exists yet). */
    fun emptyMonthSummary(
        month: YearMonth,
        settings: Settings,
        absences: List<Absence> = emptyList(),
        isCurrent: Boolean = true,
    ): MonthSummary {
        val start = month.atDay(1)
        val end = month.atEndOfMonth()
        val scheduled = workDaysBetween(start, end, settings.workDays)
        val offDays = absentWorkDays(start, end, absences, settings.workDays)
        val offMinutes = offDays * settings.dailyGoalMinutes
        val target = ((scheduled - offDays).coerceAtLeast(0)) * settings.dailyGoalMinutes
        return MonthSummary(
            month = month,
            workedMinutes = 0,
            breakMinutes = 0,
            target = target,
            scheduledWorkDays = scheduled,
            carryIn = 0,
            isCurrent = isCurrent,
            absenceDays = offDays,
            absenceMinutes = offMinutes,
        )
    }

    /**
     * The time account from the first tracked month up to the month of [today], oldest first.
     * Each month's target is auto-calculated as (workDays − absences) × dailyGoalMinutes
     * (prorated from the first tracked day for past months so pre-install days don't create debt).
     */
    fun monthSummaries(
        today: LocalDate,
        sessions: List<WorkSession>,
        settings: Settings,
        zone: ZoneId,
        absences: List<Absence> = emptyList(),
    ): List<MonthSummary> {
        val completed = sessions.filter { it.end != null }
        if (completed.isEmpty() || settings.dailyGoalMinutes <= 0 || settings.workDays.isEmpty()) return emptyList()
        val firstDay = completed.minOf { startDate(it.start, zone) }
        val current = YearMonth.from(today)
        var month = YearMonth.from(firstDay)
        var carry = 0
        val out = mutableListOf<MonthSummary>()
        while (!month.isAfter(current)) {
            val start = month.atDay(1)
            val end = month.atEndOfMonth()
            val worked = minutesBetween(start, end, completed, zone)
            val breaks = breakMinutesBetween(start, end, completed, zone)
            // Prorate a past first month from the day tracking began; current month uses full calendar month.
            val prorate = month == YearMonth.from(firstDay) && month.isBefore(current)
            val from = if (prorate) firstDay else start
            val scheduled = workDaysBetween(from, end, settings.workDays)
            val offDays = absentWorkDays(from, end, absences, settings.workDays)
            val offMinutes = offDays * settings.dailyGoalMinutes
            val target = ((scheduled - offDays).coerceAtLeast(0)) * settings.dailyGoalMinutes
            val summary = MonthSummary(
                month = month,
                workedMinutes = worked,
                breakMinutes = breaks,
                target = target,
                scheduledWorkDays = scheduled,
                carryIn = carry,
                isCurrent = month == current,
                absenceDays = offDays,
                absenceMinutes = offMinutes,
            )
            out += summary
            carry = summary.balance
            month = month.plusMonths(1)
        }
        return out
    }

    /** Work days from [from] to [to], both inclusive, skipping any dates in [excluded]. */
    fun workDaysBetween(
        from: LocalDate,
        to: LocalDate,
        workDays: Set<DayOfWeek>,
        excluded: Set<LocalDate> = emptySet(),
    ): Int = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }
        .count { it.dayOfWeek in workDays && it !in excluded }

    /** Days off that fall on work days between [from] and [to]. */
    fun absentWorkDays(from: LocalDate, to: LocalDate, absences: List<Absence>, workDays: Set<DayOfWeek>): Int =
        absences.count { !it.date.isBefore(from) && !it.date.isAfter(to) && it.date.dayOfWeek in workDays }

    fun startDate(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /** "+45 min" over, "−30 min" under, "±0 min" right on the goal. */
    fun formatOverUnder(minutes: Int): String = when {
        minutes > 0 -> tr("+$minutes min", "\u200E+$minutes דק׳")
        minutes < 0 -> tr("−${-minutes} min", "\u200E−${-minutes} דק׳")
        else -> tr("±0 min", "\u200E±0 דק׳")
    }

    fun formatMinutes(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0 -> tr("${m}m", "$m דק׳")
            m == 0 -> tr("${h}h", "$h שע׳")
            else -> tr("${h}h ${m}m", "$h שע׳ $m דק׳")
        }
    }
}
