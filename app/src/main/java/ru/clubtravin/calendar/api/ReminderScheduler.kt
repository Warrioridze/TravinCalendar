package ru.clubtravin.calendar.api

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import ru.clubtravin.calendar.ui.RemindersAlarmReceiver

/**
 * Внутреннее планирование напоминаний: локальный AlarmManager + broadcast receiver.
 * Срабатывает на выбранное время (вместо Google Календаря).
 */
object ReminderScheduler {

    const val ACTION_REMINDER = "ru.clubtravin.calendar.action.REMINDER"
    const val KEY_EVENT_ID = "event_id"
    const val KEY_EVENT_TITLE = "event_title"

    /** Планирует локальное напоминание: push-уведомление + звуковой сигнал. */
    fun schedule(context: Context, eventId: String, remindAtMillis: Long, title: String): Boolean {
        val intent = Intent(context, RemindersAlarmReceiver::class.java).apply {
            action = ACTION_REMINDER
            putExtra(KEY_EVENT_ID, eventId)
            putExtra(KEY_EVENT_TITLE, title)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            eventId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // Android 13+: точные будильники доступны только при разрешении SCHEDULE_EXACT_ALARM
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || alarmManager.canScheduleExactAlarms()
        return try {
            if (canExact) {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, remindAtMillis, pendingIntent)
            } else {
                // Без разрешения — планируем неточный будильник (может опоздать на пару минут)
                alarmManager.set(AlarmManager.RTC_WAKEUP, remindAtMillis, pendingIntent)
            }
            true
        } catch (_: Exception) {
            // SecurityException (exact запрещён) и прочие ограничения ОС — fallback на неточный
            try {
                alarmManager.set(AlarmManager.RTC_WAKEUP, remindAtMillis, pendingIntent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    /** Отменяет напоминание. */
    fun cancel(context: Context, eventId: String) {
        val intent = Intent(context, RemindersAlarmReceiver::class.java).apply { action = ACTION_REMINDER }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            eventId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pendingIntent)
        } catch (_: Exception) {
            // Игнорируем: напоминание могло быть ещё не запланировано
        }
    }
}
