package com.wlb.balance

import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.BalanceLevel
import com.wlb.balance.data.Settings
import com.wlb.balance.data.WorkSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class BalanceCalculatorTest {
    private val zone = ZoneOffset.UTC
    private val settings = Settings() // 8h/day, 40h/week, evening at 19:00, Mon–Fri
    private val monday = LocalDate.of(2026, 11, 30)

    private fun session(day: LocalDate, fromH: Int, toH: Int, breakMin: Int = 30, energy: Int? = 4): WorkSession {
        val start = day.atTime(fromH, 0).toInstant(zone).toEpochMilli()
        val end = if (toH >= 24) day.plusDays(1).atTime(toH - 24, 0).toInstant(zone).toEpochMilli()
        else day.atTime(toH, 0).toInstant(zone).toEpochMilli()
        return WorkSession(start, start, end, breakMin * 60_000L, 1, energy)
    }

    @Test fun healthyWeekScoresBalanced() {
        // Mon–Fri, 9–17 with a 30 min break = 7.5h each
        val sessions = (0..4).map { session(monday.plusDays(it.toLong()), 9, 17, breakMin = 30) }
        val week = BalanceCalculator.weekSummary(monday.plusDays(6), sessions, settings, zone)
        assertEquals(5 * 450, week.totalMinutes)
        assertEquals(0, week.overtimeMinutes)
        assertEquals(100, week.score)
        assertEquals(BalanceLevel.BALANCED, week.level)
    }

    @Test fun skippingBreaksOnLongSessionsCostsPoints() {
        val sessions = (0..4).map { session(monday.plusDays(it.toLong()), 9, 17, breakMin = 0) }
        val week = BalanceCalculator.weekSummary(monday.plusDays(6), sessions, settings, zone)
        assertEquals(90, week.score)
    }

    @Test fun lateWorkIsCountedAfterCutoff() {
        val s = session(monday, 17, 22, breakMin = 0)
        val day = BalanceCalculator.dayStats(monday, listOf(s), settings, zone)
        assertEquals(300, day.workedMinutes)
        assertEquals(180, day.lateMinutes) // 19:00 – 22:00
    }

    @Test fun overworkedWeekLosesPoints() {
        // 12h days all week including the weekend, rated as drained
        val sessions = (0..6).map { session(monday.plusDays(it.toLong()), 8, 21, breakMin = 60, energy = 1) }
        val week = BalanceCalculator.weekSummary(monday.plusDays(6), sessions, settings, zone)
        assertEquals(2, week.offDaysWorked)
        assertTrue(week.overtimeMinutes > 0)
        assertEquals(BalanceLevel.BURNOUT, week.level)
    }

    @Test fun dayOverUnderIsMinutesAgainstDailyGoal() {
        // 9–17 with 30 min break = 450 min, goal 480 → 30 under
        val under = BalanceCalculator.dayScore(monday, listOf(session(monday, 9, 17)), settings, zone)
        assertEquals(-30, under.overUnderMinutes)
        // 9–18 with 15 min break = 525 min → 45 over
        val over = BalanceCalculator.dayScore(monday, listOf(session(monday, 9, 18, breakMin = 15)), settings, zone)
        assertEquals(45, over.overUnderMinutes)
        // Nothing logged on a work day → whole goal under; Saturday has no goal
        assertEquals(-480, BalanceCalculator.dayScore(monday, emptyList(), settings, zone).overUnderMinutes)
        val saturday = monday.plusDays(5)
        assertEquals(120, BalanceCalculator.dayScore(saturday, listOf(session(saturday, 10, 12, breakMin = 0)), settings, zone).overUnderMinutes)
        assertEquals("+45 min", BalanceCalculator.formatOverUnder(45))
        assertEquals("−30 min", BalanceCalculator.formatOverUnder(-30))
        assertEquals("±0 min", BalanceCalculator.formatOverUnder(0))
    }

    @Test fun formatMinutes() {
        assertEquals("45m", BalanceCalculator.formatMinutes(45))
        assertEquals("2h", BalanceCalculator.formatMinutes(120))
        assertEquals("7h 30m", BalanceCalculator.formatMinutes(450))
    }

    @Test fun periodTotalsCountCalendarWeekAndMonth() {
        // Wed 2 Dec 2026. Week starts Mon 30 Nov (still November); month starts 1 Dec.
        val wed = LocalDate.of(2026, 12, 2)
        val sessions = listOf(
            session(LocalDate.of(2026, 11, 27), 9, 17, breakMin = 0), // previous week, previous month
            session(LocalDate.of(2026, 11, 30), 9, 13, breakMin = 0), // this week, previous month: 4h
            session(LocalDate.of(2026, 12, 1), 9, 11, breakMin = 0),  // this week + month: 2h
            session(wed, 9, 10, breakMin = 0),                         // this week + month: 1h
            session(LocalDate.of(2026, 12, 3), 9, 17, breakMin = 0),  // future, ignored
        )
        val t = BalanceCalculator.periodTotals(wed, sessions, zone)
        assertEquals(7 * 60, t.weekMinutes)
        assertEquals(3 * 60, t.monthMinutes)
    }

    @Test fun weekStartHonoursLocaleFirstDay() {
        val wed = LocalDate.of(2026, 12, 2)
        assertEquals(LocalDate.of(2026, 11, 30), BalanceCalculator.weekStart(wed, java.time.DayOfWeek.MONDAY))
        assertEquals(LocalDate.of(2026, 11, 29), BalanceCalculator.weekStart(wed, java.time.DayOfWeek.SUNDAY))
    }

    @Test fun manualSessionsCountAsWork() {
        val start = monday.atTime(10, 0).toInstant(zone).toEpochMilli()
        val manual = WorkSession(1, start, start + 150 * 60_000L, 0, 0, manual = true)
        assertEquals(150, BalanceCalculator.dayStats(monday, listOf(manual), settings, zone).workedMinutes)
    }

    @Test fun manualPaidBreakCountsAndSkippedBreakAddsHour() {
        val start = monday.atTime(9, 0).toInstant(zone).toEpochMilli()
        val end = monday.atTime(18, 0).toInstant(zone).toEpochMilli()
        val hour = 60 * 60_000L
        val took = WorkSession(1, start, end, 0, 1, manual = true, paidBreakMillis = hour)
        val skipped = WorkSession(2, start, end, 0, 0, manual = true, creditMillis = hour)
        assertEquals(9 * 60L, took.workedMillis / 60_000)
        assertEquals(10 * 60L, skipped.workedMillis / 60_000)
    }

    @Test fun workDaysLeftCountsTodayThroughEndOfWeek() {
        val wed = LocalDate.of(2026, 12, 2)
        // Mon–Fri work week: Wed, Thu, Fri left
        assertEquals(3, BalanceCalculator.workDaysBetween(wed, LocalDate.of(2026, 12, 6), settings.workDays))
    }

    @Test fun fullGoalDayWithBreakScoresGreat() {
        // 9–17:30 with 30 min break = 8h, energy 4 -> 60 + 15 + 11 + 10 = 96
        val start = monday.atTime(9, 0).toInstant(zone).toEpochMilli()
        val end = monday.atTime(17, 30).toInstant(zone).toEpochMilli()
        val s = WorkSession(1, start, end, 30 * 60_000L, 1, energy = 4)
        val d = BalanceCalculator.dayScore(monday, listOf(s), settings, zone)
        assertEquals(96, d.score)
        assertEquals("Great day", d.label)
    }

    @Test fun longLateDayIsOverdone() {
        // 9–23, no break: 14h worked, 5h late, 5h over goal+1h -> 60+0+11+0-30 = 41
        val s = session(monday, 9, 23, breakMin = 0)
        val d = BalanceCalculator.dayScore(monday, listOf(s), settings, zone)
        assertEquals(41, d.score)
        assertEquals("Overdid it", d.label)
    }

    @Test fun emptyDayHasNoScore() {
        val d = BalanceCalculator.dayScore(monday.plusDays(5), emptyList(), settings, zone)
        assertEquals(null, d.score)
        assertEquals("Rest day", d.label)
    }

    @Test fun overtimeCarriesIntoNextMonth() {
        // Tracking starts Mon 2 Nov 2026 (first work day of Nov, so the full 160h applies).
        // Work 21 days x 8h = 168h in Nov -> +8h carries into Dec, so Dec needs 152h.
        val nov = (1..30).map { LocalDate.of(2026, 11, it) }.filter { it.dayOfWeek.value <= 5 }
        assertEquals(21, nov.size)
        val sessions = nov.map { session(it, 9, 17, breakMin = 0) }
        val months = BalanceCalculator.monthSummaries(LocalDate.of(2026, 12, 2), sessions, settings, zone)
        assertEquals(2, months.size)
        assertEquals(160 * 60, months[0].target)
        assertEquals(8 * 60, months[0].balance)
        assertEquals(8 * 60, months[1].carryIn)
        assertEquals(152 * 60, months[1].effectiveTarget)
    }

    @Test fun undertimeRaisesNextTargetAndFirstMonthIsProrated() {
        // Start Mon 16 Nov: 11 of 21 work days left -> target 160h * 11/21 = 83h 48m.
        // Work 10 days x 8h = 80h -> -3h 48m carries, Dec target becomes 163h 48m.
        val days = (16..30).map { LocalDate.of(2026, 11, it) }.filter { it.dayOfWeek.value <= 5 }.take(10)
        val months = BalanceCalculator.monthSummaries(
            LocalDate.of(2026, 12, 2), days.map { session(it, 9, 17, breakMin = 0) }, settings, zone,
        )
        assertEquals(160 * 60 * 11 / 21, months[0].target)
        assertEquals(80 * 60 - 160 * 60 * 11 / 21, months[0].balance)
        assertEquals(160 * 60 - months[0].balance, months[1].effectiveTarget)
    }

    @Test fun daysOffLowerTheMonthlyTarget() {
        // Full Nov tracked from Mon 2 Nov; 3 sick work days + 1 Saturday vacation (not a work day).
        // Target 160h - 3 x 8h = 136h. Work 18 days x 8h = 144h -> +8h carries.
        val nov = (1..30).map { LocalDate.of(2026, 11, it) }.filter { it.dayOfWeek.value <= 5 }
        val off = listOf(
            com.wlb.balance.data.Absence(nov[3], com.wlb.balance.data.AbsenceType.SICK),
            com.wlb.balance.data.Absence(nov[4], com.wlb.balance.data.AbsenceType.SICK),
            com.wlb.balance.data.Absence(nov[5], com.wlb.balance.data.AbsenceType.SICK),
            com.wlb.balance.data.Absence(LocalDate.of(2026, 11, 7), com.wlb.balance.data.AbsenceType.VACATION),
        )
        val worked = nov.filterIndexed { i, _ -> i !in 3..5 }.map { session(it, 9, 17, breakMin = 0) }
        val m = BalanceCalculator.monthSummaries(LocalDate.of(2026, 12, 2), worked, settings, zone, off)[0]
        assertEquals(3, m.absenceDays)
        assertEquals(136 * 60, m.target)
        assertEquals(8 * 60, m.balance)
        assertEquals("Sick day", BalanceCalculator.dayScore(nov[3], worked, settings, zone, off).label)
    }

    @Test fun sessionWithEmptyEndDoesNotCountUntilCompleted() {
        val start = monday.atTime(9, 0).toInstant(zone).toEpochMilli()
        val open = WorkSession(id = 1, start = start, end = null, manual = true, creditMillis = 60 * 60_000L)
        assertEquals(0L, open.workedMillis)

        val day = BalanceCalculator.dayStats(monday, listOf(open), settings, zone)
        assertEquals(0, day.workedMinutes)
        assertEquals(0, day.sessions)

        val score = BalanceCalculator.dayScore(monday, listOf(open), settings, zone)
        assertEquals(null, score.score)
        assertEquals("Nothing logged", score.label)

        assertTrue(BalanceCalculator.monthSummaries(monday.plusDays(2), listOf(open), settings, zone).isEmpty())

        // Once an end time is edited in (17:00, skipped 1h break -> 9h), it counts normally.
        val completed = open.copy(end = monday.atTime(17, 0).toInstant(zone).toEpochMilli())
        assertEquals(9 * 60, BalanceCalculator.dayStats(monday, listOf(completed), settings, zone).workedMinutes)
    }

    @Test fun editedActiveSessionHonoursStartAndBreakCredit() {
        val start = monday.atTime(8, 30).toInstant(zone).toEpochMilli()
        val now = monday.atTime(12, 0).toInstant(zone).toEpochMilli()
        val active = com.wlb.balance.data.ActiveSession(
            start = start,
            manual = true,
            creditMillis = 60 * 60_000L,
        )
        // 3h 30m elapsed + 1h skipped break credit = 4h 30m
        assertEquals(270L, active.workedMillis(now) / 60_000)

        val editedEarlier = active.copy(start = monday.atTime(8, 0).toInstant(zone).toEpochMilli())
        assertEquals(300L, editedEarlier.workedMillis(now) / 60_000)
    }
}
