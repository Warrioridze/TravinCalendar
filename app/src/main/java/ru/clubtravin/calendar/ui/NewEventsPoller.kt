package ru.clubtravin.calendar.ui

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock

/**
 * Запускает фоновый опрос таблицы: раз в 15 минут (AlarmManager) срабатывает [NewEventsReceiver],
 * который уведомляет о появившихся новых записях.
 */
object NewEventsPoller {

    private const val ACTION_CHECK_NEW_EVENTS = "ru.clubtravin.calendar.action.CHECK_NEW_EVENTS"
    private const val POLL_INTERVAL_MS = 15 * 60_000L

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, NewEventsReceiver::class.java).apply { action = ACTION_CHECK_NEW_EVENTS },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun startPolling(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.setInexactRepeating(
            // WAKEUP-будильник может включать устройство — надёжнее в Doze
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + POLL_INTERVAL_MS,
            POLL_INTERVAL_MS,
            pendingIntent(context)
        )
    }
}
