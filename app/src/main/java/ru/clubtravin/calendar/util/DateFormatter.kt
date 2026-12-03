package ru.clubtravin.calendar.util

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Форматирование временных меток событий.
 * Использует русский локал устройства (или системный, если задан), названия
 * месяцев — на русском: "декабрь", "январь" и т.д.
 */
object DateFormatter {

    private val locale: Locale = Locale("ru")

    private fun sdf(pattern: String): SimpleDateFormat =
        SimpleDateFormat(pattern, locale).apply { isLenient = false }

    fun dateShort(millis: Long): String = sdf("dd.MM.yyyy").format(Date(millis))

    fun timeShort(millis: Long): String = sdf("HH:mm").format(Date(millis))

    fun dateTime(millis: Long): String = sdf("dd.MM.yyyy HH:mm").format(Date(millis))

    /** Названия месяцев в именительном падеже (Январь, Февраль, Март, ..., Ноябрь, Декабрь). */
    private val monthNames = arrayOf(
        "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
        "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
    )

    /** Название месяца с годом для заголовка (с большой буквы): "Декабрь 2026". */
    fun monthYearHeader(millis: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        return "${monthNames[cal.get(Calendar.MONTH)]} ${cal.get(Calendar.YEAR)}"
    }

    /** Дата для заголовка списка: "3 декабря 2026". */
    fun dayMonthYear(millis: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        val month = monthNames[cal.get(Calendar.MONTH)].lowercase(locale)
        return "${cal.get(Calendar.DAY_OF_MONTH)} $month ${cal.get(Calendar.YEAR)}"
    }

    /** Проверяет, что две даты относятся к одному календарному дню (по местному часовому поясу). */
    fun isSameDay(a: Long, b: Long): Boolean {
        val calA = Calendar.getInstance()
        calA.timeInMillis = a
        val calB = Calendar.getInstance()
        calB.timeInMillis = b
        return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR)
            && calA.get(Calendar.MONTH) == calB.get(Calendar.MONTH)
            && calA.get(Calendar.DAY_OF_MONTH) == calB.get(Calendar.DAY_OF_MONTH)
    }

    /**
     * Разбор времени суток из текста ("15:30", "7:05").
     * Возвращает минуты с полуночи (15:30 -> 930) или null, если формат не распознан.
     */
    fun parseTimeOfDay(text: String): Int? {
        val m = Regex("""(\d{1,2}):(\d{1,2})""").find(text.trim()) ?: return null
        val h = m.groupValues[1].toIntOrNull() ?: return null
        val min = m.groupValues[2].toIntOrNull() ?: return null
        return if (h <= 23 && min <= 59) h * 60 + min else null
    }

    /**
     * Разбор даты из произвольного текста: "2026-12-25", "25.12.2026", "26.12", "2026-12-25 15:30".
     * Администратор может вносить даты и в ISO, и в формате с ведущими нулями.
     */
    fun parseDate(text: String): Date? {
        val t = text.trim()
        if (t.isEmpty()) return null
        val formats = listOf(
            "yyyy-MM-dd", "dd.MM.yyyy", "d.M.yyyy", "yyyy-MM-dd HH:mm",
            "dd.MM.yyyy HH:mm", "dd.MM", "d MMMM yyyy", "MMM d, yyyy", "yyyy-MM-dd'T'HH:mm:ss"
        )
        for (pattern in formats) {
            try {
                val date = sdf(pattern).parse(t)
                if (date != null) return date
            } catch (_: ParseException) {
                // попробуем следующий формат
            }
        }
        return null
    }

    /** Дата сегодня в 00:00 плюс [minutes] минут с полуночи. */
    fun todayAt(minutes: Int): Long {
        val today = sdf("yyyy-MM-dd").parse(sdf("yyyy-MM-dd").format(Date()))
        return today.time + minutes * 60_000L
    }
}
