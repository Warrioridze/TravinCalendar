package ru.clubtravin.calendar.ui

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import ru.clubtravin.calendar.R
import ru.clubtravin.calendar.api.RemindersStore
import ru.clubtravin.calendar.api.ReminderScheduler
import ru.clubtravin.calendar.model.Event
import java.util.Calendar

/**
 * Постановка напоминания через выбор дня и времени (DatePicker + TimePicker):
 * планирует локальное напоминание (push-уведомление + звуковой сигнал).
 */
object ReminderPicker {

    const val REQUEST_NOTIFICATIONS = 1001

    /** Открывает диалог: сначала выбор даты, затем времени (по умолчанию — время события). */
    fun show(context: Context, event: Event) {
        val start = Calendar.getInstance().apply { timeInMillis = event.startMillis }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                TimePickerDialog(
                    context,
                    { _, hourOfDay, minute ->
                        val target = Calendar.getInstance().apply {
                            set(year, month, day, hourOfDay, minute, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        setReminder(context, event, target.timeInMillis)
                    },
                    start.get(Calendar.HOUR_OF_DAY),
                    start.get(Calendar.MINUTE),
                    true
                ).show()
            },
            start.get(Calendar.YEAR),
            start.get(Calendar.MONTH),
            start.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    /**
     * Открывает диалог напоминания, запрашивая runtime-разрешение на уведомления
     * (Android 13+), если оно ещё не выдано. Без разрешения уведомление показано бы не смогли.
     */
    fun showWithPermission(activity: Activity, event: Event) {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (permissions.isEmpty()) {
            show(activity, event)
            return
        }
        val granted = permissions.all {
            ContextCompat.checkSelfPermission(activity, it) == PackageManager.PERMISSION_GRANTED
        }
        if (granted) {
            show(activity, event)
        } else {
            ActivityCompat.requestPermissions(activity, permissions.toTypedArray(), REQUEST_NOTIFICATIONS)
        }
    }

    /** Ставит напоминание: планирует локальное уведомление (push + звук) во время [dateMillis]. */
    private fun setReminder(context: Context, event: Event, dateMillis: Long) {
        RemindersStore.save(context, event.id, dateMillis, soundEnabled = true)
        val scheduled = ReminderScheduler.schedule(context, event.id, dateMillis, event.title)
        if (scheduled) {
            Toast.makeText(context, context.getString(R.string.reminder_set), Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, context.getString(R.string.calendar_not_available), Toast.LENGTH_SHORT).show()
        }
    }
}
