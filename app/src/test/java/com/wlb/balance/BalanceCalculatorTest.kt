package com.wlb.balance

import com.wlb.balance.data.Absence
import com.wlb.balance.data.AbsenceType
import com.wlb.balance.data.ActiveSession
import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.BalanceLevel
import com.wlb.balance.data.Settings
import com.wlb.balance.data.WorkSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class BalanceCalculatorTest {
    private val zone = ZoneOffset.UTC
    private val settings = Settings() // 8h/day, Mon–Fri -> auto 40h/week
    private val monday = LocalDate.of(2026, 11, 30)

    private fun session(day: LocalDate, fromH: Int, toH: Int, breakMin: Int = 30, energy: Int? = 4): WorkSession {
        val start = day.atTime(fromH, 0).toInstant(zone).toEpochMilli()
        val end = if (toH >= 24) day.plusDays(1).atTime(toH - 24, 0).toInstant(zone).toEpochMilli()
        else day.atTime(toH, 0).toInstant(zone).toEpochMilli()
        return WorkSession(start, start, end, breakMin * 60_000L, if (breakMin > 0) 1 else 0, energy)
    }

    @Test fun autoCalculatesWeeklyAndMonthlyTargetsFromWorkDaysAndDailyGoal() {
        val nineHourFiveDay = Settings(
            dailyGoalMinutes = 9 * 60,
            workDays = setOf(
                DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
            ),
        )
        assertEquals(45 * 60, nineHourFiveDay.weeklyGoalMinutes)

        // Dec 2026 has 23 Sun–Thu work days -> 23 * 9h = 207h
        val dec = YearMonth.of(2026, 12)
        assertEquals(23, BalanceCalculator.monthNetWorkDays(dec, nineHourFiveDay))
        assertEquals(207 * 60, BalanceCalculator.monthTargetMinutes(dec, nineHourFiveDay))

        // 1 vacation day on a work day (Tue 1 Dec) reduces target by 9h -> 198h
        val off = listOf(Absence(LocalDate.of(2026, 12, 1), AbsenceType.VACATION))
        assertEquals(22, BalanceCalculator.monthNetWorkDays(dec, nineHourFiveDay, off))
        assertEquals(198 * 60, BalanceCalculator.monthTargetMinutes(dec, nineHourFiveDay, off))
    }

    @Test fun healthyMonthScoresBalanced() {
        val dec = YearMonth.of(2026, 12)
        // Tue 1 Dec .. Fri 4 Dec (4 work days), 9–17 with 30m break = 7.5h each
        val sessions = (1..4).map { session(LocalDate.of(2026, 12, it), 9, 17, breakMin = 30) }
        val mb = BalanceCalculator.monthBalance(dec, LocalDate.of(2026, 12, 4), sessions, settings, zone)
        assertEquals(31, mb.days.size)
        assertEquals(4 * 450, mb.totalMinutes)
        assertEquals(4 * 30, mb.breakMinutes)
        assertEquals(0, mb.overtimeMinutes)
        assertEquals(100, mb.score)
        assertEquals(BalanceLevel.BALANCED, mb.level)
    }

    @Test fun skippingBreaksOnLongSessionsCostsPoints() {
        val dec = YearMonth.of(2026, 12)
        val sessions = (1..4).map { session(LocalDate.of(2026, 12, it), 9, 17, breakMin = 0) }
        val mb = BalanceCalculator.monthBalance(dec, LocalDate.of(2026, 12, 4), sessions, settings, zone)
        assertEquals(90, mb.score)
    }

    @Test fun lateWorkIsCountedAfterCutoff() {
        val s = session(monday, 17, 22, breakMin = 0)
        val day = BalanceCalculator.dayStats(monday, listOf(s), settings, zone)
        assertEquals(300, day.workedMinutes)
        assertEquals(180, day.lateMinutes) // 19:00 – 22:00
    }

    @Test fun overworkedMonthLosesPoints() {
        val dec = YearMonth.of(2026, 12)
        // 12h net days across 10 straight days including weekend days, late evenings
        val sessions = (1..10).map { session(LocalDate.of(2026, 12, it), 8, 22, breakMin = 0, energy = 1) }
        val mb = BalanceCalculator.monthBalance(dec, LocalDate.of(2026, 12, 10), sessions, settings, zone)
        assertTrue(mb.offDaysWorked >= 2)
        assertTrue(mb.overtimeMinutes > 0)
        assertEquals(BalanceLevel.BURNOUT, mb.level)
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

    @Test fun weekStartHonoursLocaleFirstDay() {
        val wed = LocalDate.of(2026, 12, 2)
        assertEquals(LocalDate.of(2026, 11, 30), BalanceCalculator.weekStart(wed, DayOfWeek.MONDAY))
        assertEquals(LocalDate.of(2026, 11, 29), BalanceCalculator.weekStart(wed, DayOfWeek.SUNDAY))
    }

    @Test fun manualSessionsCountAsWorkAndTrackPaidBreakMinutes() {
        val start = monday.atTime(9, 0).toInstant(zone).toEpochMilli()
        val end = monday.atTime(18, 0).toInstant(zone).toEpochMilli()
        val hour = 60 * 60_000L
        val took = WorkSession(1, start, end, 0, 1, manual = true, paidBreakMillis = hour)
        val skipped = WorkSession(2, start, end, 0, 0, manual = true, creditMillis = hour)
        assertEquals(9 * 60L, took.workedMillis / 60_000)
        assertEquals(60L, took.takenBreakMillis / 60_000)
        assertEquals(10 * 60L, skipped.workedMillis / 60_000)
        assertEquals(0L, skipped.takenBreakMillis / 60_000)

        val stats = BalanceCalculator.dayStats(monday, listOf(took), settings, zone)
        assertEquals(9 * 60, stats.workedMinutes)
        assertEquals(60, stats.breakMinutes)
    }

    @Test fun workDaysLeftCountsTodayThroughEndOfWeek() {
        val wed = LocalDate.of(2026, 12, 2)
        assertEquals(3, BalanceCalculator.workDaysBetween(wed, LocalDate.of(2026, 12, 6), settings.workDays))
    }

    @Test fun fullGoalDayWithBreakScoresGreat() {
        val start = monday.atTime(9, 0).toInstant(zone).toEpochMilli()
        val end = monday.atTime(17, 30).toInstant(zone).toEpochMilli()
        val s = WorkSession(1, start, end, 30 * 60_000L, 1, energy = 4)
        val d = BalanceCalculator.dayScore(monday, listOf(s), settings, zone)
        assertEquals(96, d.score)
        assertEquals("Great day", d.label)
    }

    @Test fun longLateDayIsOverdone() {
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
        // Nov 2026 has 21 Mon–Fri work days -> auto target = 21 * 8h = 168h.
        // Work 21 days x 9h = 189h in Nov -> +21h carries into Dec (23 work days * 8h = 184h -> effective 163h).
        val nov = (1..30).map { LocalDate.of(2026, 11, it) }.filter { it.dayOfWeek.value <= 5 }
        assertEquals(21, nov.size)
        val sessions = nov.map { session(it, 9, 18, breakMin = 0) }
        val months = BalanceCalculator.monthSummaries(LocalDate.of(2026, 12, 2), sessions, settings, zone)
        assertEquals(2, months.size)
        assertEquals(168 * 60, months[0].target)
        assertEquals(21 * 60, months[0].balance)
        assertEquals(21 * 60, months[1].carryIn)
        assertEquals(23 * 8 * 60, months[1].target)
        assertEquals((184 - 21) * 60, months[1].effectiveTarget)
    }

    @Test fun undertimeRaisesNextTargetAndPastFirstMonthIsProrated() {
        // Start Mon 16 Nov: 11 work days left in Nov -> target = 11 * 8h = 88h.
        // Work 10 days x 8h = 80h -> -8h carries into Dec (184h + 8h = 192h).
        val days = (16..30).map { LocalDate.of(2026, 11, it) }.filter { it.dayOfWeek.value <= 5 }.take(10)
        val months = BalanceCalculator.monthSummaries(
            LocalDate.of(2026, 12, 2), days.map { session(it, 9, 17, breakMin = 0) }, settings, zone,
        )
        assertEquals(88 * 60, months[0].target)
        assertEquals(-8 * 60, months[0].balance)
        assertEquals(192 * 60, months[1].effectiveTarget)
    }

    @Test fun daysOffLowerTheMonthlyTarget() {
        // Nov 2026: 21 Mon–Fri work days; 3 sick work days + 1 Saturday vacation (not a work day).
        // Target = (21 - 3) * 8h = 144h. Work 18 days x 9h = 162h -> +18h carries.
        val nov = (1..30).map { LocalDate.of(2026, 11, it) }.filter { it.dayOfWeek.value <= 5 }
        val off = listOf(
            Absence(nov[3], AbsenceType.SICK),
            Absence(nov[4], AbsenceType.SICK),
            Absence(nov[5], AbsenceType.SICK),
            Absence(LocalDate.of(2026, 11, 7), AbsenceType.VACATION),
        )
        val worked = nov.filterIndexed { i, _ -> i !in 3..5 }.map { session(it, 9, 18, breakMin = 0) }
        val m = BalanceCalculator.monthSummaries(LocalDate.of(2026, 12, 2), worked, settings, zone, off)[0]
        assertEquals(3, m.absenceDays)
        assertEquals(144 * 60, m.target)
        assertEquals(18 * 60, m.balance)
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

        val completed = open.copy(end = monday.atTime(17, 0).toInstant(zone).toEpochMilli())
        assertEquals(9 * 60, BalanceCalculator.dayStats(monday, listOf(completed), settings, zone).workedMinutes)
    }

    @Test fun editedActiveSessionHonoursStartAndBreakCredit() {
        val start = monday.atTime(8, 30).toInstant(zone).toEpochMilli()
        val now = monday.atTime(12, 0).toInstant(zone).toEpochMilli()
        val active = ActiveSession(
            start = start,
            manual = true,
            creditMillis = 60 * 60_000L,
        )
        assertEquals(270L, active.workedMillis(now) / 60_000)

        val editedEarlier = active.copy(start = monday.atTime(8, 0).toInstant(zone).toEpochMilli())
        assertEquals(300L, editedEarlier.workedMillis(now) / 60_000)
    }

    @Test fun careerSummaryCountsOnlyLoggedDaysAcrossAllTime() {
        val nineHourSettings = Settings(dailyGoalMinutes = 9 * 60) // Mon–Fri, 9h/day
        // Put in 3 scattered work days across different months/years (ignoring all unlogged days!):
        // - Mon 12 Jan 2026: 11h (+2h)
        // - Wed 20 May 2026: two shifts (4h + 6h = 10h, still 1 day -> +1h)
        // - Thu 17 Dec 2026: 11h (+2h)
        // Total worked = 32h, expected = 3 * 9h = 27h -> balance = +5h (300 min)
        val sessionsPlus5 = listOf(
            session(LocalDate.of(2026, 1, 12), 8, 19, breakMin = 0),
            session(LocalDate.of(2026, 5, 20), 8, 12, breakMin = 0),
            session(LocalDate.of(2026, 5, 20), 13, 19, breakMin = 0),
            session(LocalDate.of(2026, 12, 17), 8, 19, breakMin = 0),
        )
        val plus = BalanceCalculator.careerSummary(sessionsPlus5, nineHourSettings, zone)
        assertEquals(3, plus.loggedWorkDays)
        assertEquals(32 * 60, plus.workedMinutes)
        assertEquals(27 * 60, plus.expectedMinutes)
        assertEquals(5 * 60, plus.balanceMinutes)

        // Now 2 work days where 5h less was worked in total: 7h + 6h = 13h vs 18h expected -> -5h (-300 min)
        val sessionsMinus5 = listOf(
            session(LocalDate.of(2026, 3, 2), 9, 16, breakMin = 0),
            session(LocalDate.of(2026, 12, 14), 9, 15, breakMin = 0),
            // An unfinished open shift (end == null) on another day must NOT count yet
            WorkSession(id = 99, start = LocalDate.of(2026, 12, 15).atTime(9, 0).toInstant(zone).toEpochMilli(), end = null),
        )
        val minus = BalanceCalculator.careerSummary(sessionsMinus5, nineHourSettings, zone)
        assertEquals(2, minus.loggedWorkDays)
        assertEquals(13 * 60, minus.workedMinutes)
        assertEquals(18 * 60, minus.expectedMinutes)
        assertEquals(-5 * 60, minus.balanceMinutes)

        // Working 3h on a Saturday (non-work day) adds +3h with 0h expected
        val sat = LocalDate.of(2026, 12, 19)
        val withWeekend = BalanceCalculator.careerSummary(
            sessionsMinus5 + session(sat, 10, 13, breakMin = 0),
            nineHourSettings,
            zone,
        )
        assertEquals(2, withWeekend.loggedWorkDays)
        assertEquals(1, withWeekend.offDaysLogged)
        assertEquals(-2 * 60, withWeekend.balanceMinutes)
    }
}
