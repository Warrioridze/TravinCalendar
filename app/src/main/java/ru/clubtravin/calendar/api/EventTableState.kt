package ru.clubtravin.calendar.api

import android.content.Context

/** Хранит набор ID событий, уже обработанных фоновым сканером таблицы. */
object EventTableState {

    private const val PREFS_NAME = "event_table_state"
    private const val KEY_EVENT_IDS = "event_ids"

    fun seenEventIds(context: Context): Set<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_EVENT_IDS, null) ?: return emptySet()
        return raw.lineSequence().filter { it.isNotEmpty() }.toSet()
    }

    fun markSeen(context: Context, eventIds: Collection<String>) {
        val merged = (seenEventIds(context) + eventIds).distinct()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_EVENT_IDS, merged.joinToString("\n"))
            .apply()
    }
}
