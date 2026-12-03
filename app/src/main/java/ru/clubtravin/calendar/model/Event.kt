package ru.clubtravin.calendar.model

import ru.clubtravin.calendar.R
import java.io.Serializable

/**
 * Тип события: события клуба, водный/пешеходный/лыжный туризм, аттестация,
 * лекция, турсекция, прочее.
 * Подпись (label) и цвет (colorRes) берутся из ресурсов приложения.
 */
enum class EventType(val label: String, val colorRes: Int) : Serializable {
    CLUB("Событие клуба", R.color.type_club),
    VODA("Водный туризм", R.color.type_vod),
    HIKING("Пешеходный туризм", R.color.type_hiking),
    SKI("Лыжный туризм", R.color.type_ski),
    ATTEST("Аттестация", R.color.type_attest),
    LEKTSIYA("Лекция", R.color.type_lektsiya),
    TURSECTION("Турсекция", R.color.type_tursection),
    PROCH("Прочее", R.color.type_proch);

    companion object {
        /** Восстановление по текстовому заголовку типа, введённому в таблицу. */
        fun byLabel(label: String): EventType? =
            values().firstOrNull { it.label.equals(label.trim(), ignoreCase = true) }

        /** Догадка по словам в заголовке события (если колонки типа нет). */
        fun byTitleKeywords(title: String): EventType? {
            val t = title.lowercase()
            return when {
                t.contains("вод") || t.contains("протава") || t.contains("фото") || t.contains("дайв") -> VODA
                t.contains("пеш") || t.contains("поход") || t.contains("экспедиц") || t.contains("трек") -> HIKING
                t.contains("лыж") || t.contains("сноуборд") -> SKI
                t.contains("аттест") -> ATTEST
                t.contains("лекция") || t.contains("лектор") -> LEKTSIYA
                t.contains("турсекц") || t.contains("секция") -> TURSECTION
                t.contains("собрание") || t.contains("форум") || t.contains("клуб") -> CLUB
                else -> null
            }
        }
    }
}

/** Одно событие календаря: название, тип, дата/время, место, краткое описание, полное описание, ссылка. */
data class Event(
    val id: String,
    val title: String,
    val type: EventType = EventType.CLUB,
    val startMillis: Long,
    val endMillis: Long? = null,
    val location: String? = null,
    val shortDesc: String? = null,
    val description: String? = null,
    val url: String? = null
) : Serializable {
    fun hasUrl(): Boolean = !url.isNullOrBlank()

    /**
     * Событие считается завершённым, когда прошло его окончание.
     * Если время окончания не задано — событие считается завершённым после конца дня начала.
     */
    val isPast: Boolean get() {
        val now = System.currentTimeMillis()
        val end = endMillis ?: endOfDay(startMillis)
        return end < now
    }

    private fun endOfDay(millis: Long): Long {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = millis
        cal.set(java.util.Calendar.HOUR_OF_DAY, 23)
        cal.set(java.util.Calendar.MINUTE, 59)
        cal.set(java.util.Calendar.SECOND, 59)
        cal.set(java.util.Calendar.MILLISECOND, 999)
        return cal.timeInMillis
    }
}
