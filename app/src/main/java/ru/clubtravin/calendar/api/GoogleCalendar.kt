package ru.clubtravin.calendar.api

import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import android.widget.Toast
import ru.clubtravin.calendar.R
import ru.clubtravin.calendar.model.Event
import java.util.TimeZone

/**
 * Напоминания через Google Календарь (CalendarProvider на устройстве).
 * Создание напоминания = создание события в календаре с алертом;
 * удаление напоминания = удаление этого события из календаря.
 */
object GoogleCalendar {

    /** На сколько минут до начала события поставит алерт в созданном календаре. */
    private const val ALERT_MINUTES = 10

    /**
     * Создаёт событие-напоминание в календаре провайдера (Google Календарь).
     * @return ID созданного события или null, если календарь недоступен.
     */
    fun addReminder(context: Context, event: Event, dateMillis: Long): Long? {
        val calendarId = writableCalendarId(context) ?: return null
        val values = ContentValues().apply {
            put(Events.CALENDAR_ID, calendarId)
            put(Events.TITLE, event.title)
            put(Events.DTSTART, dateMillis)
            put(Events.DTEND, event.endMillis ?: dateMillis + 30 * 60_000L)
            put(Events.ALL_DAY, 0)
            put(Events.HAS_ALARM, 1)
            put(Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(Events.AVAILABILITY, Events.AVAILABILITY_BUSY)
        }
        val eventUri = try {
            context.contentResolver.insert(Events.CONTENT_URI, values)
        } catch (_: SecurityException) {
            null
        } ?: return null
        val eventId = eventUri.lastPathSegment?.toLongOrNull() ?: return null
        try {
            context.contentResolver.insert(
                Reminders.CONTENT_URI,
                ContentValues().apply {
                    put(Reminders.EVENT_ID, eventId)
                    put(Reminders.METHOD, Reminders.METHOD_ALERT)
                    put(Reminders.MINUTES, ALERT_MINUTES)
                }
            )
        } catch (_: Exception) {
            // Если алерт не удалось добавить — событие уже создано, возвращаем его ID
        }
        return eventId
    }

    /** Удаляет событие-напоминание из Google Календаря по ID. */
    fun removeReminder(context: Context, calendarEventId: Long) {
        try {
            context.contentResolver.delete(
                Events.CONTENT_URI,
                "${Events._ID} = ?",
                arrayOf(calendarEventId.toString())
            )
        } catch (_: Exception) {
            // Календарь уже недоступен — запись в локальном хранилище удалится ниже
        }
    }

    /** ID календаря: приоритет у основного (primary), если его нет — первый доступный. */
    private fun writableCalendarId(context: Context): Long? {
        val projection = arrayOf(Calendars._ID, Calendars.IS_PRIMARY)
        val cursor = try {
            context.contentResolver.query(Calendars.CONTENT_URI, projection, null, null, null)
        } catch (_: Exception) {
            null
        }
        cursor?.use { c ->
            if (c.moveToFirst()) {
                var fallback: Long? = null
                do {
                    val id = c.getLong(0)
                    if (fallback == null) fallback = id
                    if (c.getInt(1) == 1) return id
                } while (c.moveToNext())
                return fallback
            }
        }
        return null
    }
}
