package com.takazch.schedulewidget

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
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
    val colors: WidgetColors = WidgetColors(),
    val autoSyncCalendar: Boolean = false,
    val calendarId: Long? = null // null = все календари пользователя
)

data class DeviceCalendarInfo(
    val id: Long,
    val title: String,
    val accountName: String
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
            "Физическая культура",
            "Английский язык / Робототехника",
            "Литература",
            "Русский язык",
            "Обществознание",
            "Русский язык",
            "-"
        )
    )

    private val workingDays = listOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
        DayOfWeek.SATURDAY
    )

    private val gson = Gson()

    fun hasCalendarPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun getAvailableCalendars(context: Context): List<DeviceCalendarInfo> {
        if (!hasCalendarPermission(context)) return emptyList()
        val result = mutableListOf<DeviceCalendarInfo>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME
        )
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                null,
                null,
                "${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val accIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
                while (cursor.moveToNext()) {
                    result.add(
                        DeviceCalendarInfo(
                            id = cursor.getLong(idIdx),
                            title = cursor.getString(nameIdx).orEmpty().ifBlank { "Без названия" },
                            accountName = cursor.getString(accIdx).orEmpty()
                        )
                    )
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return result
    }

    /**
     * Тянет события календаря на текущую учебную неделю (Пн–Сб) и раскладывает по 7 слотам уроков.
     * Если событий в календаре нет — сохраняет fallback (текущее расписание или шаблон 10Г).
     */
    fun syncScheduleFromCalendar(
        context: Context,
        calendarId: Long? = null,
        referenceDate: LocalDate = LocalDate.now()
    ): Map<DayOfWeek, List<String>> {
        val currentOrTemplate = loadLocalSchedule(context)
        if (!hasCalendarPermission(context)) return currentOrTemplate

        val zone = ZoneId.systemDefault()
        val monday = referenceDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val saturdayEnd = monday.plusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()
        val mondayStart = monday.atStartOfDay(zone).toInstant().toEpochMilli()

        val groupedByDay = mutableMapOf<DayOfWeek, MutableList<Pair<LocalTime, String>>>().apply {
            workingDays.forEach { put(it, mutableListOf()) }
        }

        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uriBuilder, mondayStart)
        ContentUris.appendId(uriBuilder, saturdayEnd)

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.CALENDAR_ID
        )

        val selection = if (calendarId != null) {
            "${CalendarContract.Instances.CALENDAR_ID} = ?"
        } else {
            null
        }
        val selectionArgs = if (calendarId != null) {
            arrayOf(calendarId.toString())
        } else {
            null
        }

        var foundAnyEvent = false

        try {
            context.contentResolver.query(
                uriBuilder.build(),
                projection,
                selection,
                selectionArgs,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                val titleIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
                while (cursor.moveToNext()) {
                    val title = cursor.getString(titleIdx)?.trim().orEmpty()
                    if (title.isEmpty()) continue

                    val zdt = Instant.ofEpochMilli(cursor.getLong(beginIdx)).atZone(zone)
                    val day = zdt.dayOfWeek
                    if (day in groupedByDay) {
                        groupedByDay[day]?.add(zdt.toLocalTime() to title)
                        foundAnyEvent = true
                    }
                }
            }
        } catch (_: Exception) {
            return currentOrTemplate
        }

        if (!foundAnyEvent) return currentOrTemplate

        val syncedSchedule = mutableMapOf<DayOfWeek, List<String>>()
        for (day in workingDays) {
            val events = groupedByDay[day].orEmpty().sortedBy { it.first }
            val baseDay = currentOrTemplate[day] ?: List(7) { "-" }
            val slots = MutableList(7) { idx -> baseDay.getOrElse(idx) { "-" } }

            if (events.isNotEmpty()) {
                // Очищаем слоты дня перед заполнением событиями из календаря
                for (i in 0 until 7) slots[i] = "-"
                events.take(7).forEachIndexed { idx, (_, title) ->
                    slots[idx] = title
                }
            }
            syncedSchedule[day] = slots
        }

        saveSchedule(context, syncedSchedule)
        return syncedSchedule
    }

    /**
     * Загружает расписание. Если включена автосинхронизация с календарём — пытается обновить из него.
     */
    fun loadSchedule(context: Context): Map<DayOfWeek, List<String>> {
        val settings = loadSettings(context)
        if (settings.autoSyncCalendar && hasCalendarPermission(context)) {
            return syncScheduleFromCalendar(context, settings.calendarId)
        }
        return loadLocalSchedule(context)
    }

    fun loadLocalSchedule(context: Context): Map<DayOfWeek, List<String>> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SCHEDULE, null)
            ?: return schoolTemplate10G.mapValues { it.value.toMutableList() }

        return try {
            val root = JSONObject(raw)
            val result = mutableMapOf<DayOfWeek, List<String>>()

            for (day in workingDays) {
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
