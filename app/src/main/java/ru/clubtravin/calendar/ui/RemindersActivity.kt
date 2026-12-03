package ru.clubtravin.calendar.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import java.util.Calendar
import ru.clubtravin.calendar.R
import ru.clubtravin.calendar.api.GoogleSheetsClient
import ru.clubtravin.calendar.api.RemindersStore
import ru.clubtravin.calendar.api.ReminderScheduler
import ru.clubtravin.calendar.model.Event
import ru.clubtravin.calendar.util.DateFormatter

/**
 * «Мои напоминания»: список событий, для которых поставлено напоминание.
 * Внутренние напоминания: локальное уведомление (push + звуковой сигнал) по расписанию AlarmManager.
 * Удаление напоминания — удаление из локального хранилища.
 */
class RemindersActivity : AppCompatActivity() {

    private lateinit var remindersList: RecyclerView
    private lateinit var emptyText: TextView
    private val adapter = RemindersAdapter(this, emptyList(), { updateEmptyState() }, ::onEditReminderTime)

    private val remindersById = mutableMapOf<String, RemindersStore.Entry>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reminders)
        val toolbar: MaterialToolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.my_reminders)

        remindersList = findViewById(R.id.remindersList)
        emptyText = findViewById(R.id.emptyText)
        remindersList.layoutManager = LinearLayoutManager(this)
        remindersList.adapter = adapter

        loadReminders()
    }

    override fun onResume() {
        super.onResume()
        loadReminders()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        if (item.itemId == android.R.id.home) {
            finish()
            true
        } else {
            super.onOptionsItemSelected(item)
        }

    private fun updateEmptyState() {
        emptyText.visibility = if (adapter.itemCount == 0) View.VISIBLE else View.GONE
    }

    /** Загружает события, для которых есть напоминания, и связывает их с временем оповещения. */
    private fun loadReminders() {
        Thread {
            val events = try {
                GoogleSheetsClient.fetchEvents(this@RemindersActivity).sortedBy { it.startMillis }
            } catch (_: Exception) {
                emptyList()
            }
            runOnUiThread {
                val entries = RemindersStore.load(this@RemindersActivity)
                remindersById.clear()
                entries.forEach { remindersById[it.eventId] = it }
                adapter.setReminders(remindersById)
                adapter.items = events.filter { event -> entries.any { it.eventId == event.id } }
                adapter.notifyDataSetChanged()
                updateEmptyState()
            }
        }.start()
    }

    /** Открывает диалог выбора даты и времени оповещения (по умолчанию — текущее напоминание). */
    fun onEditReminderTime(event: Event) {
        val entry = remindersById[event.id]
        val baseMillis = entry?.remindAtMillis ?: event.startMillis
        val cal = Calendar.getInstance().apply { timeInMillis = baseMillis }
        DatePickerDialog(
            this,
            { _, year, month, day ->
                TimePickerDialog(
                    this,
                    { _, hourOfDay, minute ->
                        val target = Calendar.getInstance().apply {
                            set(year, month, day, hourOfDay, minute, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        val eventId = event.id
                        val remindAtMillis = target.timeInMillis
                        RemindersStore.save(this@RemindersActivity, eventId, remindAtMillis, soundEnabled = true)
                        ReminderScheduler.schedule(this@RemindersActivity, eventId, remindAtMillis, event.title)
                        remindersById[eventId] = RemindersStore.get(this@RemindersActivity, eventId)
                            ?: RemindersStore.Entry(eventId, remindAtMillis, soundEnabled = true)
                        adapter.notifyDataSetChanged()
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    true
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    companion object {
        fun intent(context: Context): android.content.Intent =
            android.content.Intent(context, RemindersActivity::class.java)
    }

    class RemindersAdapter(
        private val context: Context,
        var items: List<Event> = emptyList(),
        val onChanged: () -> Unit = {},
        val onEditTime: (Event) -> Unit = {}
    ) : RecyclerView.Adapter<RemindersAdapter.ViewHolder>() {

        private var remindersById: MutableMap<String, RemindersStore.Entry> = mutableMapOf()

        fun setReminders(reminders: MutableMap<String, RemindersStore.Entry>) {
            remindersById = reminders
        }

        class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val eventTitle: TextView = itemView.findViewById(R.id.eventTitle)
            val eventDate: TextView = itemView.findViewById(R.id.eventDate)
            val eventStartTime: TextView = itemView.findViewById(R.id.eventStartTime)
            val eventTime: TextView = itemView.findViewById(R.id.eventTime)
            val deleteReminder: TextView = itemView.findViewById(R.id.deleteReminder)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
            ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_reminder, parent, false))

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val event = items[position]
            holder.eventTitle.text = event.title
            val entry = remindersById[event.id]
            holder.eventDate.text = DateFormatter.dateShort(event.startMillis)
            holder.eventStartTime.text = context.getString(R.string.time_start).trim() + " " + DateFormatter.timeShort(event.startMillis)
            val remindAt = entry?.remindAtMillis ?: event.startMillis
            holder.eventTime.text = context.getString(R.string.remind_at, DateFormatter.dateShort(remindAt) + " в " + DateFormatter.timeShort(remindAt))
            holder.deleteReminder.setOnClickListener { onDelete(event) }
            holder.itemView.setOnClickListener { onEditTime(event) }
        }

        /** Удаление напоминания: отмена локального расписания и очистка хранилища. */
        private fun onDelete(event: Event) {
            ReminderScheduler.cancel(context, event.id)
            RemindersStore.remove(context, event.id)
            val position = items.indexOf(event)
            if (position >= 0) items = items.filterIndexed { i, _ -> i != position }
            remindersById.remove(event.id)
            notifyDataSetChanged()
            onChanged()
        }

        override fun getItemCount(): Int = items.size
    }
}
