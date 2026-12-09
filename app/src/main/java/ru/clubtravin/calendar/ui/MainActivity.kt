package ru.clubtravin.calendar.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.widget.GridLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.appbar.MaterialToolbar
import ru.clubtravin.calendar.R
import ru.clubtravin.calendar.api.GoogleSheetsClient
import ru.clubtravin.calendar.model.Event
import ru.clubtravin.calendar.util.DateFormatter
import java.util.Calendar
import kotlin.math.abs

/**
 * Главный экран: сетка месяца с выделением дней, где есть события, и список событий.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var eventsList: RecyclerView
    private lateinit var monthGrid: GridLayout
    private lateinit var monthHeader: TextView
    private lateinit var eventsTitleView: TextView
    private lateinit var eventsCountView: TextView
    private lateinit var displayedMonth: Calendar
    private lateinit var adapter: EventAdapter

    /** Обработчик свайпов по календарю: свайп влево — следующий месяц, вправо — предыдущий. */
    private var swipeHandled = false

    /** GestureDetector создаётся лениво — в onCreate (при создании в конструкторе это падает с NPE). */
    private val gestureDetector by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (abs(velocityX) <= abs(velocityY) || abs(velocityX) < 300) return false
                swipeHandled = true
                if (velocityX < 0) shiftMonth(1) else shiftMonth(-1)
                return true
            }
        })
    }

    /** Ячейка сетки месяца: число (или пустая строка для дней других месяцев) и её дата. */
    private data class MonthCell(val dateMillis: Long?, val text: String)

    private var currentEvents: List<Event> = emptyList()
    private var cells: List<MonthCell> = emptyList()
    private var cellViews: List<TextView> = emptyList()
    private var selectedDayMillis: Long? = null

    /** Приёмник от фонового сканера: при появлении новых событий обновляет список. */
    private val newEventsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            loadEvents()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val toolbar: MaterialToolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)

        // При первом запуске запрашиваем разрешение на уведомления (Android 13+),
        // чтобы фоновый сканер и напоминания могли их показывать
        requestNotificationsPermissionOnFirstLaunch()

        // Кнопка «Настройки» в верхней плашке: открывает меню («Мои напоминания», «Мы», «О приложения»)
        val settingsButton: TextView = findViewById(R.id.settingsButton)
        settingsButton.setOnClickListener {
            PopupMenu(this, settingsButton).apply {
                menuInflater.inflate(R.menu.popup_settings, menu)
                // Иконка пункта «Мы» — по размеру заглавной буквы «М»
                menu.findItem(R.id.action_my_vk)?.icon?.let { icon ->
                    val size = (18f * resources.displayMetrics.density).toInt()
                    icon.setBounds(0, 0, size, size)
                }
                setOnMenuItemClickListener { item ->
                    when (item.itemId) {
                        R.id.action_my_reminders -> startActivity(RemindersActivity.intent(this@MainActivity))
                        R.id.action_my_vk -> startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(getString(R.string.vk_tourclub_url))
                            )
                        )
                        R.id.action_check_updates -> checkForUpdates(manual = true)
                        R.id.action_about_app -> startActivity(AboutActivity.intent(this@MainActivity))
                    }
                    true
                }
                show()
            }
        }

        swipeRefresh = findViewById(R.id.swipeRefresh)
        eventsList = findViewById(R.id.eventsList)
        monthGrid = findViewById(R.id.monthGrid)
        eventsTitleView = findViewById(R.id.eventsTitle)
        eventsCountView = findViewById(R.id.eventsCount)

        monthHeader = findViewById(R.id.monthHeader)
        displayedMonth = Calendar.getInstance()
        monthHeader.text = DateFormatter.monthYearHeader(displayedMonth.timeInMillis)
        findViewById<android.view.View>(R.id.prevMonth).setOnClickListener { shiftMonth(-1) }
        findViewById<android.view.View>(R.id.nextMonth).setOnClickListener { shiftMonth(1) }
        findViewById<TextView>(R.id.todayBtn).setOnClickListener {
            val now = Calendar.getInstance()
            displayedMonth = Calendar.getInstance().apply { set(now.get(Calendar.YEAR), now.get(Calendar.MONTH), 1, 0, 0, 0) }
            monthHeader.text = DateFormatter.monthYearHeader(displayedMonth.timeInMillis)
            selectedDayMillis = Calendar.getInstance().apply {
                set(now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            buildMonthGrid()
            refreshEventsList()
        }

        // Свайп по календарю: влево — следующий месяц, вправо — предыдущий.
        // Ячейки не clickable — так сетка получает события и обрабатывает свайп даже над датами.
        monthGrid.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) swipeHandled = false
            gestureDetector.onTouchEvent(event)
            if (!swipeHandled && event.action == MotionEvent.ACTION_UP) {
                cellAt(event.x, event.y)?.let { onDayClick(it) }
            }
            swipeHandled = false
            true // сетка всегда получает следующие тач-события (так свайп и тап работают даже над ячейками)
        }

        adapter = EventAdapter(this, emptyList())
        eventsList.layoutManager = LinearLayoutManager(this)
        eventsList.adapter = adapter
        swipeRefresh.setOnRefreshListener { loadEvents() }

        // Фоновый сканер таблицы: каждые 15 минут проверяет новые записи
        NewEventsPoller.startPolling(this)

        buildMonthGrid()
        loadEvents()
        checkForUpdates()
    }

    private fun checkForUpdates(manual: Boolean = false) {
        val onUpdate: (ru.clubtravin.calendar.api.UpdateChecker.UpdateInfo) -> Unit = { info ->
            val url = info.apkUrl ?: info.htmlUrl
            if (url.isNotBlank() && !isFinishing && !isDestroyed) {
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle(R.string.update_available_title)
                    .setMessage(getString(R.string.update_available_message, info.name.ifBlank { info.tag }))
                    .setPositiveButton(R.string.update_action) { _, _ ->
                        startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                    }
                    .setNegativeButton(R.string.update_later, null)
                    .show()
            }
        }
        if (manual) {
            ru.clubtravin.calendar.api.UpdateChecker.checkManual(this, onUpdate)
        } else {
            ru.clubtravin.calendar.api.UpdateChecker.check(this, onUpdate)
        }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            newEventsReceiver,
            IntentFilter(NewEventsReceiver.ACTION_NEW_EVENTS),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStop() {
        unregisterReceiver(newEventsReceiver)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // При возврате в приложение перечитываем таблицу (изменения: добавленные/удалённые события)
        loadEvents()
    }

    /** Загружает события из таблицы в фоновом потоке, обновляет выделение в сетке и список. */
    private fun loadEvents() {
        swipeRefresh.isRefreshing = true
        // Во время загрузки список сбрасываем — чтобы не видели старые события,
        // пока идёт перечитывание таблицы
        runOnUiThread {
            currentEvents = emptyList()
            refreshEventsList()
        }
        Thread {
            val events = try {
                GoogleSheetsClient.fetchEvents(this@MainActivity).sortedBy { it.startMillis }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity, e.message ?: getString(R.string.error_fetch_failed), Toast.LENGTH_LONG
                    ).show()
                }
                emptyList()
            }
            runOnUiThread {
                currentEvents = events
                refreshGridHighlight()
                refreshEventsList()
                swipeRefresh.isRefreshing = false
            }
        }.start()
    }

    /**
     * События для ленты: без выбранного дня — только не прошедшие;
     * с выбранным днём — все события этого дня.
     */
    private fun eventsToShow(): List<Event> =
        if (selectedDayMillis != null) {
            currentEvents.filter { DateFormatter.isSameDay(it.startMillis, selectedDayMillis!!) }
        } else {
            currentEvents.filter { !it.isPast }
        }

    private fun refreshEventsList() {
        val list = eventsToShow()
        adapter.update(list)
        if (selectedDayMillis != null) {
            eventsTitleView.text = DateFormatter.dayMonthYear(selectedDayMillis!!)
        } else {
            eventsTitleView.text = getString(R.string.events_upcoming)
        }
        eventsCountView.text = if (list.isNotEmpty()) pluralizeEvents(list.size) else ""
    }

    private fun pluralizeEvents(n: Int): String {
        val mod10 = n % 10
        val mod100 = n % 100
        return when {
            mod10 == 1 && mod100 != 11 -> "$n событие"
            mod10 in 2..4 && mod100 !in 12..14 -> "$n события"
            else -> "$n событий"
        }
    }

    /** Строит сетку месяца: 42 ячейки 7×6, дни других месяцев — пустые. */
    private fun buildMonthGrid() {
        monthGrid.removeAllViews()
        val firstOfMonth = Calendar.getInstance().apply {
            clear()
            set(displayedMonth.get(Calendar.YEAR), displayedMonth.get(Calendar.MONTH), 1, 0, 0, 0)
        }
        val daysInMonth = firstOfMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
        // Monday-first: Mon=0 ... Sun=6
        val startOffset = (firstOfMonth.get(Calendar.DAY_OF_WEEK) + 5) % 7

        val cells = mutableListOf<MonthCell>()
        for (position in 0 until 42) {
            val dayIndex = position - startOffset
            if (dayIndex in 1..daysInMonth) {
                val day = Calendar.getInstance().apply {
                    set(firstOfMonth.get(Calendar.YEAR), firstOfMonth.get(Calendar.MONTH), dayIndex)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                }
                cells += MonthCell(day.timeInMillis, dayIndex.toString())
            } else {
                cells += MonthCell(null, "")
            }
        }
        this.cells = cells

        cellViews = cells.map { cell ->
            TextView(this).apply {
                gravity = Gravity.CENTER
                setPadding(8, 8, 8, 8)
                textSize = 22f
                text = cell.text
            }
        }
        cellViews.forEach { view ->
            val params = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            )
            monthGrid.addView(view, params)
        }
        refreshGridHighlight()
    }

        /** ???????? ?????? ?????????: ????????? ????, ???????, ??? ? ?????????. */
    private fun refreshGridHighlight() {
        val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        cellViews.forEachIndexed { index, view ->
            val dateMillis = cells[index].dateMillis
            if (dateMillis == null) {
                view.background = null
                view.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                view.typeface = Typeface.DEFAULT
                view.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, 0)
                return@forEachIndexed
            }
            val dayEvents = currentEvents.filter { DateFormatter.isSameDay(it.startMillis, dateMillis) }
            val hasFutureEvents = dayEvents.any { !it.isPast }
            val isSelected = selectedDayMillis != null && DateFormatter.isSameDay(dateMillis, selectedDayMillis!!)
            val isToday = DateFormatter.isSameDay(dateMillis, today)
            view.typeface = if (dayEvents.isNotEmpty() || isToday) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            view.setTextColor(
                when {
                    isSelected -> Color.WHITE
                    hasFutureEvents -> ContextCompat.getColor(this, R.color.primary_dark)
                    dayEvents.isNotEmpty() -> ContextCompat.getColor(this, R.color.day_past)
                    else -> ContextCompat.getColor(this, R.color.text_secondary)
                }
            )
            when {
                isSelected -> view.setBackgroundResource(R.drawable.selected_day_bg)
                isToday -> view.setBackgroundResource(R.drawable.today_ring)
                else -> view.background = null
            }
            if (dayEvents.isNotEmpty()) {
                val dot = ContextCompat.getDrawable(this, R.drawable.event_dot)?.mutate()
                val dotColor = when {
                    isSelected -> Color.WHITE
                    hasFutureEvents -> ContextCompat.getColor(this, R.color.primary)
                    else -> ContextCompat.getColor(this, R.color.day_past)
                }
                dot?.setTint(dotColor)
                view.setCompoundDrawablesWithIntrinsicBounds(null, null, null, dot)
                view.compoundDrawablePadding = 2
            } else {
                view.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, 0)
            }
        }
    }

/** Сдвигает отображаемый месяц: -1 — предыдущий, +1 — следующий. */
    private fun shiftMonth(delta: Int) {
        displayedMonth.add(Calendar.MONTH, delta)
        monthHeader.text = DateFormatter.monthYearHeader(displayedMonth.timeInMillis)
        buildMonthGrid()
    }

    /** Ячейка сетки, которая содержит точку (x, y) относительно сетки (для тапов и свайпов). */
    private fun cellAt(x: Float, y: Float): MonthCell? {
        cellViews.forEachIndexed { index, view ->
            if (x >= view.left && x < view.right && y >= view.top && y < view.bottom) return cells[index]
        }
        return null
    }

    /** Выбор дня: если день выбран — в списке показываются его события, если нет — все. */
    private fun onDayClick(cell: MonthCell) {
        val dateMillis = cell.dateMillis ?: return
        selectedDayMillis = if (selectedDayMillis != null && DateFormatter.isSameDay(dateMillis, selectedDayMillis!!)) {
            null
        } else {
            dateMillis
        }
        refreshGridHighlight()
        refreshEventsList()
    }

    /**
     * Один раз при первом запуске запрашивает runtime-разрешение на уведомления
     * (Android 13+). Если разрешение ещё не выдано — выводит пользователю
     * системный диалог. На последующих запусках не запрашивает повторно.
     */
    private fun requestNotificationsPermissionOnFirstLaunch() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(PREF_NOTIF_REQUESTED, false)) return
        prefs.edit().putBoolean(PREF_NOTIF_REQUESTED, true).apply()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED) return
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            REQUEST_POST_NOTIFICATIONS
        )
    }

    companion object {
        private const val PREFS_NAME = "main"
        private const val PREF_NOTIF_REQUESTED = "notifications_requested"
        private const val REQUEST_POST_NOTIFICATIONS = 1002
    }
}
