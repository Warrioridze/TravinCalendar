package ru.clubtravin.calendar.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import ru.clubtravin.calendar.R
import ru.clubtravin.calendar.model.Event
import ru.clubtravin.calendar.util.DateFormatter

/**
 * Адаптер списка событий:
 * - краткое описание события (вместо колонки «Место»);
 * - полное описание раскрывается при нажатии на карточку;
 * - кнопка-колокольчик (`reminderBellButton`) ставит напоминание.
 */
class EventAdapter(
    private val context: Context,
    private var events: List<Event>
) : RecyclerView.Adapter<EventAdapter.ViewHolder>() {

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val cardBody: LinearLayout = itemView.findViewById(R.id.eventCardBody)
        val typeBadge: TextView = itemView.findViewById(R.id.typeBadge)
        val doneBadge: TextView = itemView.findViewById(R.id.doneBadge)
        val eventTitle: TextView = itemView.findViewById(R.id.eventTitle)
        val eventDate: TextView = itemView.findViewById(R.id.eventDate)
        val eventTime: TextView = itemView.findViewById(R.id.eventTime)
        val eventShortDesc: TextView = itemView.findViewById(R.id.eventShortDesc)
        val eventDescription: TextView = itemView.findViewById(R.id.eventDescription)
        val reminderBellButton: TextView = itemView.findViewById(R.id.reminderBellButton)
        val expandButton: com.google.android.material.button.MaterialButton = itemView.findViewById(R.id.expandButton)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_event, parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val event = events[position]
        holder.typeBadge.text = event.type.label
        holder.cardBody.background = null
        // Текст бейджа — белый (заливки бейджей достаточно насыщенные для читаемости)
        holder.typeBadge.setTextColor(ContextCompat.getColor(context, android.R.color.white))
        // Значок типа — скруглённая заливка цвета (как было в старом дизайне)
        holder.typeBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 20f
            setColor(ContextCompat.getColor(context, event.type.colorRes))
        }
        // Зелёная плашка «ЗАВЕРШЕНО» (стиль как у типа, зелёная заливка) — для прошедших событий
        val isPast = event.isPast
        holder.doneBadge.text = context.getString(R.string.done)
        holder.doneBadge.visibility = if (isPast) View.VISIBLE else View.GONE
        // Карточка прошедшего по времени события — серый фон
        setCardBackground(holder, isPast)
        holder.doneBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 20f
            setColor(ContextCompat.getColor(context, R.color.done))
        }
        // У прошедших событий колокольчик убирается — вместо него плашка «ЗАВЕРШЕНО»
        holder.reminderBellButton.visibility = if (isPast) View.GONE else View.VISIBLE
        holder.eventTitle.text = event.title
        holder.eventDate.text = DateFormatter.dateShort(event.startMillis)
        holder.eventTime.text = context.getString(R.string.time_start).trim() + " " + DateFormatter.timeShort(event.startMillis)
        // Краткое описание: столбец «Кратко», если нет — первая строка «Описания» или «Место»
        holder.eventShortDesc.text = event.shortDesc ?: shortDesc(event)
        holder.eventShortDesc.visibility = View.VISIBLE
        // Полное описание — по умолчанию свёрнуто, раскрывается при нажатии на карточку
        val fullText = event.description.orEmpty().trim()
        holder.eventDescription.text = fullText
        holder.eventDescription.movementMethod = android.text.method.LinkMovementMethod.getInstance()
        holder.eventDescription.visibility = View.GONE
        if (fullText.isNotEmpty()) {
            holder.expandButton.visibility = View.VISIBLE
            holder.expandButton.text = context.getString(R.string.details_show)
            val toggle: (View) -> Unit = {
                val expanded = holder.eventDescription.visibility == View.VISIBLE
                holder.eventDescription.visibility = if (expanded) View.GONE else View.VISIBLE
                holder.expandButton.text = context.getString(
                    if (expanded) R.string.details_show else R.string.details_hide
                )
            }
            holder.expandButton.setOnClickListener(toggle)
            holder.itemView.setOnClickListener { v ->
                if (v.id != R.id.expandButton) toggle(v)
            }
        } else {
            holder.expandButton.visibility = View.GONE
            holder.expandButton.setOnClickListener(null)
            holder.itemView.setOnClickListener(null)
        }
        // Кнопка-колокольчик — ставит напоминание
        holder.reminderBellButton.setOnClickListener { ReminderPicker.showWithPermission(context as Activity, event) }
    }

    /** Краткое описание: первая строка полного описания или место, если оно есть. */
    private fun shortDesc(event: Event): String =
        event.description?.lineSequence()?.firstOrNull()?.trim() ?: event.location.orEmpty()

    /**
     * Фон карточки: прошедшие по времени события — серый, остальные — обычный белый.
     */
    private fun setCardBackground(holder: ViewHolder, isPast: Boolean) {
        (holder.itemView as MaterialCardView).setCardBackgroundColor(
            ColorStateList.valueOf(ContextCompat.getColor(context, if (isPast) R.color.card_past else R.color.card))
        )
    }

    override fun getItemCount(): Int = events.size

    fun update(newEvents: List<Event>) {
        events = newEvents
        notifyDataSetChanged()
    }
}
