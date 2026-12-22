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
 * One month of the time account. [target] is the plain monthly target (prorated for the first
 * tracked month); [carryIn] is the balance brought in from earlier months (+ = overtime).
 * The month's effective target is target - carryIn. [balance] = carryIn + worked - target,
 * which is what carries into the next month (still changing for the current month).
 */
data class MonthSummary(
    val month: YearMonth,
    val workedMinutes: Int,
    /** Monthly target after taking off days off (and prorating the first tracked month). */
    val target: Int,
    val carryIn: Int,
    val isCurrent: Boolean,
    /** Work days off in this month and the hours they took off the target. */
    val absenceDays: Int = 0,
    val absenceMinutes: Int = 0,
) {
    val effectiveTarget: Int get() = (target - carryIn).coerceAtLeast(0)
    val difference: Int get() = workedMinutes - target
    val balance: Int get() = carryIn + difference
}

data class PeriodTotals(val weekMinutes: Int, val monthMinutes: Int)

enum class BalanceLevel(private val en: String, private val he: String) {
    BALANCED("Balanced", "מאוזן"),
    WATCH("Watch out", "שימו לב"),
    STRAINED("Strained", "עמוס"),
    BURNOUT("Burnout risk", "סכנת שחיקה");

    val label: String get() = tr(en, he)
}

data class WeekSummary(
    val days: List<DayStats>, // oldest first, last entry is today
    val totalMinutes: Int,
    val overtimeMinutes: Int,
    val lateMinutes: Int,
    val offDaysWorked: Int,
    val averageEnergy: Double?,
    val score: Int,
    val level: BalanceLevel,
    val insights: List<String>,
)

/**
 * Pure functions that turn raw sessions into daily stats and a 0–100 balance score.
 * Kept free of Android types so it can be unit tested on the JVM.
 */
object BalanceCalculator {

    private const val MINUTE = 60_000L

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
            breakMinutes = (todays.sumOf { it.breakMillis } / MINUTE).toInt(),
            lateMinutes = (late / MINUTE).toInt(),
            sessions = todays.size,
            isWorkDay = date.dayOfWeek in settings.workDays,
        )
    }

    fun weekSummary(
        today: LocalDate,
        sessions: List<WorkSession>,
        settings: Settings,
        zone: ZoneId,
    ): WeekSummary {
        val days = (6 downTo 0).map { dayStats(today.minusDays(it.toLong()), sessions, settings, zone) }
        val weekStart = days.first().date
        val weekSessions = sessions.filter { it.end != null && !startDate(it.start, zone).isBefore(weekStart) }

        val total = days.sumOf { it.workedMinutes }
        val weeklyOver = (total - settings.weeklyLimitMinutes).coerceAtLeast(0)
        val longDays = days.count { it.workedMinutes > settings.dailyGoalMinutes + 60 }
        val dailyOver = days.sumOf { (it.workedMinutes - settings.dailyGoalMinutes).coerceAtLeast(0) }
        val late = days.sumOf { it.lateMinutes }
        val offDaysWorked = days.count { !it.isWorkDay && it.workedMinutes >= 30 }

        val longSessions = weekSessions.filter { it.workedMillis >= 2 * 60 * MINUTE }
        val lowBreaks = longSessions.isNotEmpty() &&
            longSessions.sumOf { it.breakMillis }.toDouble() / longSessions.sumOf { it.workedMillis } < 0.05

        val energies = weekSessions.mapNotNull { it.energy }
        val avgEnergy = if (energies.isEmpty()) null else energies.average()

        var score = 100
        score -= minOf(30, weeklyOver / 60 * 5)
        score -= minOf(20, longDays * 4)
        score -= minOf(20, late / 15)
        score -= minOf(15, offDaysWorked * 5)
        if (lowBreaks) score -= 10
        if (avgEnergy != null && avgEnergy <= 2.0) score -= 10
        score = score.coerceIn(0, 100)

        val level = when {
            score >= 80 -> BalanceLevel.BALANCED
            score >= 60 -> BalanceLevel.WATCH
            score >= 40 -> BalanceLevel.STRAINED
            else -> BalanceLevel.BURNOUT
        }

        val insights = buildList {
            if (total == 0) {
                add(tr("No work tracked in the last 7 days yet. Tap Start on the Hours tab to begin.", "עדיין לא נרשמה עבודה ב-7 הימים האחרונים. לחצו על התחלה במסך השעות."))
                return@buildList
            }
            if (weeklyOver > 0) add(tr("You're ${formatMinutes(weeklyOver)} over your weekly limit. Plan a lighter day soon.", "עברתם את המגבלה השבועית ב-${formatMinutes(weeklyOver)}. כדאי לתכנן יום קל."))
            else add(tr("${formatMinutes(settings.weeklyLimitMinutes - total)} left before your weekly limit.", "נשארו ${formatMinutes(settings.weeklyLimitMinutes - total)} עד המגבלה השבועית."))
            if (longDays > 0) add(tr("$longDays day(s) ran more than an hour past your daily goal.", "ימים שחרגו ביותר משעה מהיעד היומי: $longDays."))
            if (late >= 60) add(tr("${formatMinutes(late)} of work happened after ${settings.eveningCutoffHour}:00. Protect your evenings.", "${formatMinutes(late)} של עבודה אחרי ${settings.eveningCutoffHour}:00. שמרו על הערבים."))
            if (offDaysWorked > 0) add(tr("You worked on $offDaysWorked day(s) off. Rest days help you recover.", "ימי מנוחה שעבדתם בהם: $offDaysWorked. מנוחה עוזרת להתאושש."))
            if (lowBreaks) add(tr("Long sessions with few breaks. Short breaks every ${settings.breakEveryMinutes.takeIf { it > 0 } ?: 90} min keep focus up.", "משמרות ארוכות עם מעט הפסקות. הפסקה קצרה כל ${settings.breakEveryMinutes.takeIf { it > 0 } ?: 90} דקות שומרת על ריכוז."))
            if (avgEnergy != null && avgEnergy <= 2.0) add(tr("Your energy ratings are low this week. Consider slowing down.", "רמת האנרגיה נמוכה השבוע. כדאי להאט."))
            if (score >= 80 && dailyOver == 0) add(tr("Great rhythm — you're staying within your goals.", "קצב מצוין — אתם עומדים ביעדים."))
        }

        return WeekSummary(days, total, weeklyOver, late, offDaysWorked, avgEnergy, score, level, insights)
    }

    /** Minutes worked in sessions that started between [from] and [to], both inclusive. */
    fun minutesBetween(from: LocalDate, to: LocalDate, sessions: List<WorkSession>, zone: ZoneId): Int {
        val millis = sessions
            .filter { val d = startDate(it.start, zone); !d.isBefore(from) && !d.isAfter(to) }
            .sumOf { it.workedMillis }
        return (millis / MINUTE).toInt()
    }

    /** First day of the calendar week containing [date], using the given first day of week. */
    fun weekStart(date: LocalDate, firstDay: DayOfWeek = DayOfWeek.MONDAY): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(firstDay))

    /** Minutes worked so far in the calendar week and month that contain [today]. */
    fun periodTotals(
        today: LocalDate,
        sessions: List<WorkSession>,
        zone: ZoneId,
        firstDay: DayOfWeek = DayOfWeek.MONDAY,
    ): PeriodTotals = PeriodTotals(
        weekMinutes = minutesBetween(weekStart(today, firstDay), today, sessions, zone),
        monthMinutes = minutesBetween(today.withDayOfMonth(1), today, sessions, zone),
    )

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

        val restMillis = day.sumOf { it.breakMillis + it.paidBreakMillis }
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
     * The time account from the first tracked month up to the month of [today], oldest first.
     * Over- and under-time of each finished month carries into the next one.
     * Empty when there are no sessions or the monthly target is off.
     */
    fun monthSummaries(
        today: LocalDate,
        sessions: List<WorkSession>,
        settings: Settings,
        zone: ZoneId,
        absences: List<Absence> = emptyList(),
    ): List<MonthSummary> {
        val completed = sessions.filter { it.end != null }
        if (completed.isEmpty() || settings.monthlyTargetMinutes <= 0) return emptyList()
        val firstDay = completed.minOf { startDate(it.start, zone) }
        val current = YearMonth.from(today)
        var month = YearMonth.from(firstDay)
        var carry = 0
        val out = mutableListOf<MonthSummary>()
        while (!month.isAfter(current)) {
            val start = month.atDay(1)
            val end = month.atEndOfMonth()
            val worked = minutesBetween(start, end, completed, zone)
            // Prorate the first month from the day tracking began.
            val first = month == YearMonth.from(firstDay)
            val base = if (first) {
                val all = workDaysBetween(start, end, settings.workDays)
                val tracked = workDaysBetween(firstDay, end, settings.workDays)
                if (all == 0) 0 else settings.monthlyTargetMinutes * tracked / all
            } else settings.monthlyTargetMinutes
            val offDays = absentWorkDays(if (first) firstDay else start, end, absences, settings.workDays)
            val offMinutes = offDays * settings.dailyGoalMinutes
            val summary = MonthSummary(
                month, worked, (base - offMinutes).coerceAtLeast(0), carry,
                isCurrent = month == current, absenceDays = offDays, absenceMinutes = offMinutes,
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
