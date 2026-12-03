package ru.clubtravin.calendar.ui

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ru.clubtravin.calendar.R
import ru.clubtravin.calendar.api.EventTableState
import ru.clubtravin.calendar.api.GoogleSheetsClient
import ru.clubtravin.calendar.model.Event

/**
 * Фоновый сканер таблицы: подключён к AlarmManager (см. [NewEventsPoller]).
 * При срабатывании (раз в 15 минут) проверяет: появились ли в таблице новые записи
 * (ID событий ещё не сохранены). Если есть — помечает их обработанными и высылает
 * push-уведомление со звуковым сигналом с данными о новом событии.
 */
class NewEventsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // Сетевые вызовы в BroadcastReceiver выполняем в фоновом потоке —
        // сеть нельзя делать в main-thread (NetworkOnMainThreadException).
        Thread { checkAndNotify(context) }.start()
    }

    private fun checkAndNotify(context: Context) {
        val seenIds = EventTableState.seenEventIds(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val newEvents: List<Event> = try {
            GoogleSheetsClient.fetchEvents(context).filter { it.id !in seenIds }
        } catch (_: Exception) {
            emptyList()
        }
        if (newEvents.isEmpty()) return

        // Помечаем найденные события обработанными — повторных уведомлений не будет
        EventTableState.markSeen(context, newEvents.map { it.id })

        // Если главный экран открыт — сообщаем ему, чтобы обновил список событий
        context.sendBroadcast(Intent(NewEventsReceiver.ACTION_NEW_EVENTS))

        // Android 13+: если доступ к уведомлениям ещё не выдан, пока пропускаем
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
        ) return

        // Удаляем старый канал без настроенного звука (настройки канала неизменяемы после создания)
        manager.deleteNotificationChannel(OLD_CHANNEL_ID)

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .build()
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.new_events_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(soundUri, audioAttributes)
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)

        val titles = newEvents.take(MAX_NOTIFY).joinToString("\n") { it.title }
        val contentIntent = PendingIntent.getActivity(
            context,
            CONTENT_REQUEST_CODE,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.new_events_title))
            .setContentText(titles)
            .setStyle(NotificationCompat.BigTextStyle().bigText(titles))
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val OLD_CHANNEL_ID = "new_events_channel"
        const val CHANNEL_ID = "new_events_channel_v2"
        const val NOTIFICATION_ID = 7009
        const val CONTENT_REQUEST_CODE = 7010
        const val ACTION_NEW_EVENTS = "ru.clubtravin.calendar.action.NEW_EVENTS"
        private const val MAX_NOTIFY = 5
    }
}
