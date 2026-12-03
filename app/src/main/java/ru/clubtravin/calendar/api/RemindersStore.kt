package ru.clubtravin.calendar.api

import android.content.Context

/**
 * Локальное хранилище напоминаний: связь eventId -> время оповещения и включён ли звуковой сигнал.
 * Напоминания внутренние (push-уведомление + звуковой сигнал), а не через Google Календарь.
 */
object RemindersStore {

    data class Entry(val eventId: String, val remindAtMillis: Long, val soundEnabled: Boolean = true)

    private const val PREFS_NAME = "reminders_store"
    private const val KEY_ENTRIES = "entries"
    private const val KEY_SEPARATOR = "|"

    fun load(context: Context): List<Entry> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return raw.lineSequence()
            .mapNotNull { line ->
                val parts = line.split(KEY_SEPARATOR)
                if (parts.size < 3) return@mapNotNull null
                val eventId = parts[0]
                val remindAtMillis = parts[1].toLongOrNull() ?: return@mapNotNull null
                val soundEnabled = parts[2] == "1"
                Entry(eventId, remindAtMillis, soundEnabled)
            }
            .toList()
    }

    fun save(context: Context, eventId: String, remindAtMillis: Long, soundEnabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val entries = load(context).filter { it.eventId != eventId }.toMutableList()
        entries.add(Entry(eventId, remindAtMillis, soundEnabled))
        prefs.edit().putString(
            KEY_ENTRIES,
            entries.joinToString("\n") { "${it.eventId}|${it.remindAtMillis}|${if (it.soundEnabled) 1 else 0}" }
        ).apply()
    }

    fun remove(context: Context, eventId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val entries = load(context).filter { it.eventId != eventId }
        prefs.edit().putString(
            KEY_ENTRIES,
            entries.joinToString("\n") { "${it.eventId}|${it.remindAtMillis}|${if (it.soundEnabled) 1 else 0}" }
        ).apply()
    }

    fun get(context: Context, eventId: String): Entry? =
        load(context).firstOrNull { it.eventId == eventId }

    fun getAll(context: Context): List<Entry> = load(context)
}
