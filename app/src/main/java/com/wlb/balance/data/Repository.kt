package com.wlb.balance.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.Executors

/**
 * Single source of truth. Everything is kept in one small JSON file in app storage,
 * so a running session survives the app being closed or killed.
 */
class Repository private constructor(private val file: File) {

    private val io = Executors.newSingleThreadExecutor()
    private val _data = MutableStateFlow(load())
    val data: StateFlow<AppData> = _data.asStateFlow()

    val current: AppData get() = _data.value

    @Synchronized
    private fun update(transform: (AppData) -> AppData) {
        val next = transform(_data.value)
        _data.value = next
        val json = toJson(next).toString()
        io.execute {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json)
            tmp.renameTo(file)
        }
    }

    fun startWork(now: Long = System.currentTimeMillis()) = update {
        if (it.active != null) it else it.copy(active = ActiveSession(start = now))
    }

    fun startBreak(now: Long = System.currentTimeMillis()) = update {
        val a = it.active ?: return@update it
        if (a.onBreak) it else it.copy(active = a.copy(breakStart = now, breakCount = a.breakCount + 1))
    }

    fun endBreak(now: Long = System.currentTimeMillis()) = update {
        val a = it.active ?: return@update it
        val bs = a.breakStart ?: return@update it
        it.copy(active = a.copy(breakStart = null, breakMillis = a.breakMillis + (now - bs), focusSince = now))
    }

    /** Ends the running session. Returns the saved session id, or null if nothing was running. */
    fun stopWork(now: Long = System.currentTimeMillis()): Long? {
        var id: Long? = null
        update {
            val a = it.active ?: return@update it
            val session = WorkSession(
                id = now,
                start = a.start,
                end = now,
                breakMillis = a.breakMillis(now),
                breakCount = a.breakCount,
            )
            id = session.id
            it.copy(active = null, sessions = it.sessions + session)
        }
        return id
    }

    /**
     * Logs hours worked without the timer. Breaks are paid, so a taken break still counts as work;
     * a skipped break is credited on top of the shift.
     */
    fun addManualSession(start: Long, end: Long, breakMillis: Long, tookBreak: Boolean) = update {
        val session = WorkSession(
            id = System.currentTimeMillis(),
            start = start,
            end = end,
            breakMillis = 0,
            breakCount = if (tookBreak && breakMillis > 0) 1 else 0,
            manual = true,
            paidBreakMillis = if (tookBreak) breakMillis else 0,
            creditMillis = if (tookBreak) 0 else breakMillis,
        )
        it.copy(sessions = it.sessions + session)
    }

    /** Marks every day from [from] to [to] as [type]. Replaces any absence already on those days. */
    fun addAbsences(from: LocalDate, to: LocalDate, type: AbsenceType) = update {
        val days = generateSequence(from) { d -> d.plusDays(1) }.takeWhile { d -> !d.isAfter(to) }.toSet()
        it.copy(absences = (it.absences.filterNot { a -> a.date in days } + days.map { d -> Absence(d, type) })
            .sortedBy { a -> a.date })
    }

    fun removeAbsence(date: LocalDate) = update { it.copy(absences = it.absences.filterNot { a -> a.date == date }) }

    fun setEnergy(sessionId: Long, energy: Int) = update {
        it.copy(sessions = it.sessions.map { s -> if (s.id == sessionId) s.copy(energy = energy) else s })
    }

    fun deleteSession(sessionId: Long) = update {
        it.copy(sessions = it.sessions.filterNot { s -> s.id == sessionId })
    }

    fun updateSettings(transform: (Settings) -> Settings) = update { it.copy(settings = transform(it.settings)) }

    fun clearHistory() = update { it.copy(sessions = emptyList(), active = null) }

    private fun load(): AppData = try {
        if (file.exists()) fromJson(JSONObject(file.readText())) else AppData()
    } catch (e: Exception) {
        AppData()
    }

    companion object {
        @Volatile private var instance: Repository? = null

        fun get(context: Context): Repository = instance ?: synchronized(this) {
            instance ?: Repository(File(context.applicationContext.filesDir, "wlb.json")).also { instance = it }
        }

        private fun toJson(d: AppData) = JSONObject().apply {
            put("sessions", JSONArray().apply {
                d.sessions.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id); put("start", s.start); put("end", s.end)
                        put("breakMillis", s.breakMillis); put("breakCount", s.breakCount)
                        s.energy?.let { put("energy", it) }
                        if (s.manual) put("manual", true)
                        if (s.paidBreakMillis > 0) put("paidBreakMillis", s.paidBreakMillis)
                        if (s.creditMillis > 0) put("creditMillis", s.creditMillis)
                    })
                }
            })
            d.active?.let { a ->
                put("active", JSONObject().apply {
                    put("start", a.start); put("breakMillis", a.breakMillis)
                    put("breakCount", a.breakCount); put("focusSince", a.focusSince)
                    a.breakStart?.let { put("breakStart", it) }
                })
            }
            put("absences", JSONArray().apply {
                d.absences.forEach { a -> put(JSONObject().apply { put("date", a.date.toString()); put("type", a.type.name) }) }
            })
            val st = d.settings
            put("settings", JSONObject().apply {
                put("dailyGoalMinutes", st.dailyGoalMinutes)
                put("weeklyLimitMinutes", st.weeklyLimitMinutes)
                put("weeklyTargetMinutes", st.weeklyTargetMinutes)
                put("monthlyTargetMinutes", st.monthlyTargetMinutes)
                put("manualBreakMinutes", st.manualBreakMinutes)
                put("breakEveryMinutes", st.breakEveryMinutes)
                put("eveningCutoffHour", st.eveningCutoffHour)
                put("notificationsEnabled", st.notificationsEnabled)
                put("weekStart", st.weekStart.value)
                put("workDays", JSONArray(st.workDays.map { it.value }))
            })
        }

        private fun fromJson(o: JSONObject): AppData {
            val sessions = o.optJSONArray("sessions")?.let { arr ->
                (0 until arr.length()).map { i ->
                    val s = arr.getJSONObject(i)
                    WorkSession(
                        id = s.getLong("id"), start = s.getLong("start"), end = s.getLong("end"),
                        breakMillis = s.optLong("breakMillis"), breakCount = s.optInt("breakCount"),
                        energy = if (s.has("energy")) s.getInt("energy") else null,
                        manual = s.optBoolean("manual", false),
                        paidBreakMillis = s.optLong("paidBreakMillis"),
                        creditMillis = s.optLong("creditMillis"),
                    )
                }
            } ?: emptyList()
            val active = o.optJSONObject("active")?.let { a ->
                val start = a.getLong("start")
                ActiveSession(
                    start = start,
                    breakStart = if (a.has("breakStart")) a.getLong("breakStart") else null,
                    breakMillis = a.optLong("breakMillis"),
                    breakCount = a.optInt("breakCount"),
                    focusSince = a.optLong("focusSince", start),
                )
            }
            val defaults = Settings()
            val settings = o.optJSONObject("settings")?.let { s ->
                Settings(
                    dailyGoalMinutes = s.optInt("dailyGoalMinutes", defaults.dailyGoalMinutes),
                    weeklyLimitMinutes = s.optInt("weeklyLimitMinutes", defaults.weeklyLimitMinutes),
                    weeklyTargetMinutes = s.optInt("weeklyTargetMinutes", defaults.weeklyTargetMinutes),
                    monthlyTargetMinutes = s.optInt("monthlyTargetMinutes", defaults.monthlyTargetMinutes),
                    manualBreakMinutes = s.optInt("manualBreakMinutes", defaults.manualBreakMinutes),
                    breakEveryMinutes = s.optInt("breakEveryMinutes", defaults.breakEveryMinutes),
                    eveningCutoffHour = s.optInt("eveningCutoffHour", defaults.eveningCutoffHour),
                    notificationsEnabled = s.optBoolean("notificationsEnabled", true),
                    weekStart = DayOfWeek.of(s.optInt("weekStart", defaults.weekStart.value)),
                    workDays = s.optJSONArray("workDays")?.let { arr ->
                        (0 until arr.length()).map { DayOfWeek.of(arr.getInt(it)) }.toSet()
                    } ?: defaults.workDays,
                )
            } ?: defaults
            val absences = o.optJSONArray("absences")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val a = arr.getJSONObject(i)
                    runCatching { Absence(LocalDate.parse(a.getString("date")), AbsenceType.valueOf(a.getString("type"))) }.getOrNull()
                }
            } ?: emptyList()
            return AppData(sessions, active, settings, absences)
        }
    }
}
