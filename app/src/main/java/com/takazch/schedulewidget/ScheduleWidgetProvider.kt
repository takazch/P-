package com.takazch.schedulewidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.widget.RemoteViews
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime

class ScheduleWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val settings = ScheduleRepository.loadSettings(context)
            val schedule = ScheduleRepository.loadSchedule(context)
            val bells = ScheduleRepository.defaultBells

            val nowDateTime = LocalDateTime.now()
            val nowTime = nowDateTime.toLocalTime()
            val dayOfWeek = nowDateTime.dayOfWeek
            val lessonsForToday = schedule[dayOfWeek] ?: List(7) { "—" }

            val views = RemoteViews(context.packageName, R.layout.widget_schedule)

            val bgColor = parseColorSafe(settings.colors.bgHex, Color.parseColor("#1E1E24"))
            val statusColor = parseColorSafe(settings.colors.statusHex, Color.parseColor("#FF4D6D"))
            val titleColor = parseColorSafe(settings.colors.titleHex, Color.WHITE)
            val timerColor = parseColorSafe(settings.colors.timerHex, Color.parseColor("#FFD166"))
            val nextColor = parseColorSafe(settings.colors.nextHex, Color.parseColor("#B8B8C2"))

            views.setInt(R.id.widget_root, "setBackgroundColor", bgColor)
            views.setTextColor(R.id.tv_status, statusColor)
            views.setTextColor(R.id.tv_current_lesson, titleColor)
            views.setTextColor(R.id.chrono_remaining, timerColor)
            views.setTextColor(R.id.tv_next_lesson, nextColor)

            val isSchoolDay = dayOfWeek in listOf(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY
            )

            if (!isSchoolDay) {
                views.setTextViewText(R.id.tv_status, "ВЫХОДНОЙ")
                views.setTextViewText(R.id.tv_current_lesson, "Уроков нет")
                views.setTextViewText(R.id.tv_next_lesson, "Далее: Понедельник — ${lessonsForToday.firstOrNull { it != "—" } ?: "—"}")
                views.setChronometer(R.id.chrono_remaining, SystemClock.elapsedRealtime(), "--:--", false)
            } else {
                val state = resolveLessonState(nowTime, bells, lessonsForToday)
                views.setTextViewText(R.id.tv_status, state.statusLabel)
                views.setTextViewText(R.id.tv_current_lesson, state.currentTitle)
                views.setTextViewText(R.id.tv_next_lesson, "Далее: ${state.nextTitle}")

                val targetSeconds = state.remainingSeconds.coerceAtLeast(0L)
                val baseTime = SystemClock.elapsedRealtime() + targetSeconds * 1000L
                views.setChronometer(R.id.chrono_remaining, baseTime, null, targetSeconds > 0L)
                if (targetSeconds == 0L) {
                    views.setTextViewText(R.id.chrono_remaining, "00:00")
                }
            }

            val intent = Intent(context, MainActivity::class.java)
            val pendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                android.content.ComponentName(context, ScheduleWidgetProvider::class.java)
            )
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        private data class LessonState(
            val statusLabel: String,
            val currentTitle: String,
            val nextTitle: String,
            val remainingSeconds: Long
        )

        private fun resolveLessonState(
            now: LocalTime,
            bells: List<BellPeriod>,
            lessons: List<String>
        ): LessonState {
            for (i in bells.indices) {
                val period = bells[i]
                val lessonName = lessons.getOrElse(i) { "—" }

                if (!now.isBefore(period.start) && now.isBefore(period.end)) {
                    val remaining = java.time.Duration.between(now, period.end).seconds
                    val nextLesson = findNextLesson(lessons, i + 1, bells.getOrNull(i + 1)?.start)
                    return LessonState(
                        statusLabel = "УРОК ${period.lessonNumber} • ${period.start}–${period.end}",
                        currentTitle = lessonName,
                        nextTitle = nextLesson,
                        remainingSeconds = remaining
                    )
                }

                if (i < bells.lastIndex) {
                    val nextPeriod = bells[i + 1]
                    if (!now.isBefore(period.end) && now.isBefore(nextPeriod.start)) {
                        val remaining = java.time.Duration.between(now, nextPeriod.start).seconds
                        val nextLesson = findNextLesson(lessons, i + 1, nextPeriod.start)
                        return LessonState(
                            statusLabel = "ПЕРЕМЕНА",
                            currentTitle = "До ${nextPeriod.lessonNumber} урока (${nextPeriod.start})",
                            nextTitle = nextLesson,
                            remainingSeconds = remaining
                        )
                    }
                }
            }

            val firstBell = bells.first()
            if (now.isBefore(firstBell.start)) {
                val remaining = java.time.Duration.between(now, firstBell.start).seconds
                val firstLesson = findNextLesson(lessons, 0, firstBell.start)
                return LessonState(
                    statusLabel = "ДО НАЧАЛА",
                    currentTitle = "Первый звонок в ${firstBell.start}",
                    nextTitle = firstLesson,
                    remainingSeconds = remaining
                )
            }

            return LessonState(
                statusLabel = "ЗАНЯТИЯ ОКОНЧЕНЫ",
                currentTitle = "На сегодня всё",
                nextTitle = findNextLesson(lessons, 0, bells.first().start) ?: "—",
                remainingSeconds = 0L
            )
        }

        private fun findNextLesson(
            lessons: List<String>,
            startIndex: Int,
            startTime: LocalTime?
        ): String {
            for (idx in startIndex until lessons.size) {
                val title = lessons[idx]
                if (title.isNotBlank() && title != "—") {
                    return if (startTime != null) "$title ($startTime)" else title
                }
            }
            return "—"
        }

        private fun parseColorSafe(hex: String, fallback: Int): Int {
            return try {
                val normalized = if (hex.startsWith("#")) hex else "#$hex"
                Color.parseColor(normalized)
            } catch (_: Exception) {
                fallback
            }
        }
    }
}
