package ru.clubtravin.calendar.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import ru.clubtravin.calendar.R
import ru.clubtravin.calendar.api.RemindersStore
import ru.clubtravin.calendar.api.ReminderScheduler
import ru.clubtravin.calendar.util.DateFormatter

/**
 * Обработчик локального напоминания: публикует push-уведомление с звуковым сигналом.
 * Срабатывает через AlarmManager по запланированному времени.
 */
class RemindersAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val eventId = intent.getStringExtra(ReminderScheduler.KEY_EVENT_ID) ?: return
        val entry = RemindersStore.get(context, eventId) ?: return
        // Если звуковой сигнал отключён — не высылаем уведомление
        if (!entry.soundEnabled) return

        val title = intent.getStringExtra(ReminderScheduler.KEY_EVENT_TITLE)
            ?: context.getString(R.string.reminder_notify_title)
        val text = DateFormatter.dateShort(entry.remindAtMillis) + " в " + DateFormatter.timeShort(entry.remindAtMillis)

        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Удаляем старый канал без настроенного звука (настройки канала неизменяемы после создания)
        manager.deleteNotificationChannel(OLD_CHANNEL_ID)

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .build()
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(soundUri, audioAttributes)
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)

        val contentIntent = PendingIntent.getActivity(
            context,
            CONTENT_REQUEST_CODE,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val OLD_CHANNEL_ID = "reminders_channel"
        const val CHANNEL_ID = "reminders_channel_v2"
        const val NOTIFICATION_ID = 7001
        const val CONTENT_REQUEST_CODE = 7002
    }
}
