package ru.clubtravin.calendar.ui

import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import ru.clubtravin.calendar.R
import ru.clubtravin.calendar.model.Event
import ru.clubtravin.calendar.util.DateFormatter

/** Экран с подробностями выбранного события (название, тип, дата, место, описание, ссылка). */
class EventDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_EVENT = "extra_event"
    }

    private lateinit var detailType: TextView
    private lateinit var detailTitle: TextView
    private lateinit var detailDate: TextView
    private lateinit var detailTime: TextView
    private lateinit var detailLocation: TextView
    private lateinit var detailDescription: TextView
    private lateinit var linkButton: Button
    private lateinit var reminderButton: Button
    private var detailEvent: Event? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_event_detail)

        val toolbar: MaterialToolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val event = intent.getSerializableExtra(EXTRA_EVENT) as? Event ?: run { finish(); return }
        detailEvent = event

        detailType = findViewById(R.id.detailType)
        detailTitle = findViewById(R.id.detailTitle)
        detailDate = findViewById(R.id.detailDate)
        detailTime = findViewById(R.id.detailTime)
        detailLocation = findViewById(R.id.detailLocation)
        detailDescription = findViewById(R.id.detailDescription)
        linkButton = findViewById(R.id.detailLinkButton)

        detailType.text = event.type.label
        detailTitle.text = event.title
        detailDate.text = DateFormatter.dateShort(event.startMillis)
        detailTime.text = DateFormatter.timeShort(event.startMillis)
        detailLocation.text = event.location ?: ""
        detailLocation.visibility = if (event.location.isNullOrBlank()) View.GONE else View.VISIBLE
        detailDescription.text = event.description ?: ""
        detailDescription.visibility = if (event.description.isNullOrBlank()) View.GONE else View.VISIBLE
        linkButton.visibility = if (event.url.isNullOrBlank()) View.GONE else View.VISIBLE
        linkButton.setOnClickListener {
            event.url?.let { url -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }

        // Напоминание — через общий ReminderPicker (локальное уведомление + звуковой сигнал, с разрешением)
        reminderButton = findViewById(R.id.detailReminderButton)
        reminderButton.setOnClickListener {
            detailEvent?.let { ev -> ReminderPicker.showWithPermission(this, ev) }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == ReminderPicker.REQUEST_NOTIFICATIONS && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            detailEvent?.let { ev -> ReminderPicker.showWithPermission(this, ev) }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        if (item.itemId == android.R.id.home) {
            finish()
            true
        } else {
            super.onOptionsItemSelected(item)
        }
}
