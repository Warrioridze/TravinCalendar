package ru.clubtravin.calendar.api

import android.content.Context
import android.util.Log
import org.json.JSONObject
import ru.clubtravin.calendar.R
import ru.clubtravin.calendar.model.Event
import ru.clubtravin.calendar.model.EventType
import ru.clubtravin.calendar.util.DateFormatter
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Загрузка списка событий из Google Таблицы (Google Sheets API v4).
 *
 * Администратор клуба вносит события (походы, лекции, семинары и прочие
 * активности и события клуба) в таблицу; приложение читает данные
 * при открытии. Колонки таблицы определяются по заголовкам, формат
 * см. README.md в корне проекта.
 */
object GoogleSheetsClient {

    private const val LOG_TAG = "GoogleSheetsClient"

    /** Шаблон запроса: GET spreadsheets/{id}/values/{sheet}?key={apiKey} */
    private const val API_URL =
        "https://sheets.googleapis.com/v4/spreadsheets/%s/values/%s?key=%s"

    /** Значения по умолчанию из strings.xml означают, что настройки не внесены. */
    private const val PLACEHOLDER_ID = "ВСТАВЬТЕ_ID_ТАБЛИЦЫ_СЮДА"
    private const val PLACEHOLDER_KEY = "ВСТАВЬТЕ_API_KEY_СЮДА"

    /**
     * Возвращает события отсортированными по дате:
     * 1) из таблицы по прямой ссылке (`table_url`);
     * 2) из Google Таблицы. Всегда заново читает источник — кэш не используется,
     * чтобы удалённые строки не возвращались.
     * @throws IOException, если настройки не внесены или запрос закончился ошибкой.
     */
    fun fetchEvents(context: Context): List<Event> {
        // 1) Таблица по прямой ссылке
        val fromUrl = UrlTableClient.load(context)
        if (fromUrl.isNotEmpty()) return fromUrl
        // 2) Google Таблицы
        return parseValues(fetchRaw(context))
    }

    /** Необработанный JSON-ответ API (для кэширования). */
    private fun fetchRaw(context: Context): String {
        val spreadsheetId = context.getString(R.string.gsheets_spreadsheet_id)
        val sheetName = context.getString(R.string.gsheets_sheet_name)
        val apiKey = context.getString(R.string.gsheets_api_key)
        if (spreadsheetId == PLACEHOLDER_ID || apiKey == PLACEHOLDER_KEY) {
            throw IOException(context.getString(R.string.error_sheets_not_configured))
        }
        val url = String.format(
            API_URL, spreadsheetId, URLEncoder.encode(sheetName, StandardCharsets.UTF_8.name()), apiKey
        )
        val response = httpGet(url)
        if (response.isEmpty()) {
            throw IOException(context.getString(R.string.error_fetch_failed))
        }
        return response
    }

    /** Простая синхронная GET-операция через HttpURLConnection (нет сторонних зависимостей). */
    private fun httpGet(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(LOG_TAG, "HTTP ${connection.responseCode} для URL: $url")
                ""
            } else {
                connection.inputStream.use { input -> input.readBytes().toString(StandardCharsets.UTF_8) }
            }
        } finally {
            connection.disconnect()
        }
    }

    /** Парсинг JSON-ответа: массив массивов значений (первая строка — заголовки). */
    fun parseValues(json: String): List<Event> {
        val values = JSONObject(json).optJSONArray("values") ?: return emptyList()
        val rows = mutableListOf<List<String>>()
        for (i in 0 until values.length()) {
            val arr = values.getJSONArray(i)
            rows += List(arr.length()) { c -> arr.optString(c) }
        }
        return rowsToEvents(rows)
    }

    fun rowsToEvents(rows: List<List<String>>): List<Event> {
        if (rows.size <= 1) return emptyList()
        val cols = Columns.find(rows[0])
        val events = rows.drop(1).mapNotNull { row -> buildEvent(cols, row) }
        return events.sortedWith(compareBy({ it.startMillis }, { it.title }))
    }

    private fun buildEvent(cols: Columns, row: List<String>): Event? {
        val title = cell(row, cols.title).ifBlank { return null }
        val typeText = cell(row, cols.type)
        val type = if (typeText.isNotBlank()) {
            EventType.byLabel(typeText) ?: EventType.byTitleKeywords(title) ?: EventType.CLUB
        } else {
            EventType.byTitleKeywords(title) ?: EventType.CLUB
        }
        val startMillis = startMillis(cell(row, cols.date), cell(row, cols.startTime))
        val endMillis = cell(row, cols.endTime).let { endText ->
            if (endText.isBlank()) null else DateFormatter.parseDate(endText)?.time
        }
        return Event(
            id = row.hashCode().toString(),
            title = title,
            type = type,
            startMillis = startMillis,
            endMillis = endMillis,
            location = cell(row, cols.location).ifBlank { null },
            shortDesc = cell(row, cols.shortDesc).ifBlank { null },
            description = cell(row, cols.description).ifBlank { null },
            url = cell(row, cols.url).ifBlank { null }
        )
    }

    /** Слияние даты и времени суток в метку времени (ms). */
    private fun startMillis(dateText: String, timeText: String): Long {
        val date = DateFormatter.parseDate(dateText)
        val minutes = DateFormatter.parseTimeOfDay(timeText)
        return when {
            date != null && minutes != null -> date.time + minutes * 60_000L
            date != null -> date.time
            minutes != null -> DateFormatter.todayAt(minutes)
            else -> DateFormatter.parseDate(dateText + " " + timeText)?.time ?: System.currentTimeMillis()
        }
    }

    private fun cell(row: List<String>, index: Int?): String =
        if (index != null && index in row.indices) row[index].trim() else ""

    /**
     * Позиции столбцов по заголовкам: ищет названия события, тип, дату, время начала/конца,
     * место и т.д. Понимает варианты названий колонок (дата/начало/старт, место/локация...).
     */
    private class Columns(
        val title: Int?, val type: Int?, val date: Int?, val startTime: Int?,
        val endTime: Int?, val location: Int?, val shortDesc: Int?, val description: Int?, val url: Int?
    ) {
        companion object {
            private fun findColumn(headers: List<String>, vararg words: String): Int? =
                headers.indexOfFirst { h -> words.any { h.contains(it, ignoreCase = true) } }

            fun find(headers: List<String>): Columns {
                fun f(vararg words: String): Int? = findColumn(headers, *words)
                return Columns(
                    title = f("название", "название", "тема", "заголовок", "событие"),
                    type = f("тип", "категория", "вид"),
                    date = f("дата", "начало", "старт", "когда"),
                    startTime = f("время", "начало в", "старт в", "время начала"),
                    endTime = f("конец", "до ", "время конца"),
                    location = f("место", "локация", "где"),
                    shortDesc = f("кратко", "краткое описание", "краткий описание"),
                    description = f("описание", "подробности"),
                    url = f("ссылка", "url")
                )
            }
        }
    }
}
