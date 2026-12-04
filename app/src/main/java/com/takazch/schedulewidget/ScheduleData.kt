package com.takazch.schedulewidget

import android.content.Context
import com.google.gson.Gson
import java.time.DayOfWeek
import java.time.LocalTime
import org.json.JSONObject

data class BellPeriod(
    val lessonNumber: Int,
    val start: LocalTime,
    val end: LocalTime
)

data class WidgetColors(
    val bgHex: String = "#1E1E24",
    val statusHex: String = "#FF4D6D",
    val titleHex: String = "#FFFFFF",
    val timerHex: String = "#FFD166",
    val nextHex: String = "#B8B8C2"
)

data class AppSettings(
    val isDarkTheme: Boolean = true,
    val accentHex: String = "#E11D48",
    val colors: WidgetColors = WidgetColors()
)

object ScheduleRepository {
    private const val PREFS_NAME = "schedule_prefs"
    private const val KEY_SCHEDULE = "schedule_map"
    private const val KEY_SETTINGS = "app_settings"

    val defaultBells: List<BellPeriod> = listOf(
        BellPeriod(1, LocalTime.of(8, 30), LocalTime.of(9, 15)),
        BellPeriod(2, LocalTime.of(9, 25), LocalTime.of(10, 10)),
        BellPeriod(3, LocalTime.of(10, 25), LocalTime.of(11, 10)),
        BellPeriod(4, LocalTime.of(11, 25), LocalTime.of(12, 10)),
        BellPeriod(5, LocalTime.of(12, 20), LocalTime.of(13, 5)),
        BellPeriod(6, LocalTime.of(13, 15), LocalTime.of(14, 0)),
        BellPeriod(7, LocalTime.of(14, 5), LocalTime.of(14, 45))
    )

    val schoolTemplate10G: Map<DayOfWeek, List<String>> = mapOf(
        DayOfWeek.MONDAY to listOf(
            "Разговоры о важном",
            "Алгебра",
            "История",
            "Английский язык",
            "Физика",
            "Информатика",
            "Физкультура"
        ),
        DayOfWeek.TUESDAY to listOf(
            "Геометрия",
            "Русский язык",
            "Литература",
            "Обществознание",
            "Химия",
            "Английский язык",
            "-"
        ),
        DayOfWeek.WEDNESDAY to listOf(
            "Алгебра",
            "История",
            "Информатика",
            "Осетинский язык",
            "География",
            "Физкультура",
            "-"
        ),
        DayOfWeek.THURSDAY to listOf(
            "Геометрия",
            "Русский язык",
            "Литература",
            "Физика",
            "Вероятность и статистика",
            "Обществознание",
            "-"
        ),
        DayOfWeek.FRIDAY to listOf(
            "Алгебра",
            "Английский язык",
            "Химия",
            "История",
            "Осетинский язык",
            "Информатика",
            "-"
        ),
        DayOfWeek.SATURDAY to listOf(
            "-",
            "-",
            "-",
            "-",
            "-",
            "-",
            "-"
        )
    )

    private val gson = Gson()

    fun loadSchedule(context: Context): Map<DayOfWeek, List<String>> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SCHEDULE, null)
            ?: return schoolTemplate10G.mapValues { it.value.toMutableList() }

        return try {
            val root = JSONObject(raw)
            val result = mutableMapOf<DayOfWeek, List<String>>()

            for (day in listOf(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
                DayOfWeek.SATURDAY
            )) {
                val fallback = schoolTemplate10G[day].orEmpty()
                val arr = root.optJSONArray(day.name)
                val lessons = if (arr != null) {
                    List(arr.length()) { idx -> arr.optString(idx, "-").ifBlank { "-" } }
                } else {
                    fallback
                }
                result[day] = MutableList(7) { idx -> lessons.getOrElse(idx) { "-" } }
            }
            result
        } catch (_: Exception) {
            schoolTemplate10G.mapValues { it.value.toMutableList() }
        }
    }

    fun saveSchedule(context: Context, schedule: Map<DayOfWeek, List<String>>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val serializable = schedule.mapKeys { it.key.name }
        prefs.edit().putString(KEY_SCHEDULE, gson.toJson(serializable)).apply()
    }

    fun loadSettings(context: Context): AppSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
        return try {
            gson.fromJson(raw, AppSettings::class.java) ?: AppSettings()
        } catch (_: Exception) {
            AppSettings()
        }
    }

    fun saveSettings(context: Context, settings: AppSettings) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_SETTINGS, gson.toJson(settings)).apply()
    }
}
