package ru.clubtravin.calendar.api

import android.content.Context
import android.util.Log
import ru.clubtravin.calendar.R
import ru.clubtravin.calendar.model.Event
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Чтение таблицы событий по прямой ссылке (URL) — например, файл CSV или JSON,
 * размещённый администратором на любом сервисе (GitHub, статический хостинг,
 * Яндекс Диск с публичной ссылкой, другие — главное, чтобы ссылка возвращала
 * сам файл по GET). Приложение при открытии загружает таблицу и парсит её:
 * формат JSON (как у Sheets API) или CSV (первая строка — заголовки).
 */
object UrlTableClient {

    private const val LOG_TAG = "UrlTableClient"
    private const val PLACEHOLDER_URL = "ВСТАВЬТЕ_URL_ФАЙЛА_СЮДА"

    /** Загружает таблицу по URL из strings.xml (`table_url`). При ошибке — IOException с причиной. */
    fun load(context: Context): List<Event> {
        val url = context.getString(R.string.table_url).trim()
        if (url.isEmpty() || url == PLACEHOLDER_URL) return emptyList()
        val text = try {
            httpGet(url)
        } catch (e: Exception) {
            throw IOException("${context.getString(R.string.error_url_load)}: ${e.message ?: e}")
        }
        val events = parseTable(text)
        if (events.isEmpty()) {
            throw IOException(context.getString(R.string.error_url_empty) + " ($url)")
        }
        return events
    }

    /** Парсит текст таблицы: JSON (`values`) или CSV. */
    fun parseTable(text: String): List<Event> {
        val t = text.trim()
        return if (t.startsWith("{")) {
            GoogleSheetsClient.parseValues(t)
        } else {
            parseCsv(t)
        }
    }

    private fun parseCsv(text: String): List<Event> {
        val rows = mutableListOf<List<String>>()
        for (line in text.lineSequence()) {
            if (line.trim().isBlank()) continue
            rows += splitCsvLine(line)
        }
        return GoogleSheetsClient.rowsToEvents(rows)
    }

    /** Простой CSV-разбор с учётом кавычек ("..." и двойные "" внутри). */
    private fun splitCsvLine(line: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inQuotes && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i += 2
                }
                inQuotes && c == '"' -> { inQuotes = false; i++ }
                !inQuotes && c == '"' -> { inQuotes = true; i++ }
                !inQuotes && c == ',' -> { fields += current.toString(); current.clear(); i++ }
                else -> { current.append(c); i++ }
            }
        }
        fields += current.toString()
        return fields
    }

    /** HTTP GET таблицы; на ошибки бросает IOException со списком причин попыток. */
    private fun httpGet(url: String): String {
        val attempts = mutableListOf<String>()
        // Попытка 1 — обычный запрос
        try {
            return request(url, emptyMap())
        } catch (e: Exception) {
            attempts += "1: ${e.message ?: e}"
        }
        // Попытка 2 — с User-Agent и Accept (Google иногда реагирует на них)
        try {
            return request(url, mapOf("User-Agent" to "Mozilla/5.0 (Windows NT 10.0)", "Accept" to "text/csv,*/*;q=0.8"))
        } catch (e: Exception) {
            attempts += "2: ${e.message ?: e}"
        }
        // Попытка 3 — вариант ссылки с single=true
        if (!url.contains("single=true")) {
            try {
                return request(url + "&single=true", emptyMap())
            } catch (e: Exception) {
                attempts += "3: ${e.message ?: e}"
            }
        }
        throw IOException("Все попытки загрузки не удались: " + attempts.joinToString("; "))
    }

    private fun request(url: String, headers: Map<String, String>): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                Log.w(LOG_TAG, "HTTP $code для $url")
                throw IOException("HTTP $code для $url")
            }
            connection.inputStream.use { input -> input.readBytes().toString(StandardCharsets.UTF_8) }
        } finally {
            connection.disconnect()
        }
    }
}
