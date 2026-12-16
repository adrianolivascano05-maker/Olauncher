package app.olauncher.ui

import android.content.Context
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.TextViewCompat
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.OlDialog
import app.olauncher.helper.dpToPx
import app.olauncher.helper.haptic
import java.util.Date

/**
 * The events hidden from the home agenda (long press on one there). Tapping one shows it on
 * home again; [onChanged] runs after each change.
 */
object HiddenEventsChooser {

    fun show(context: Context, onChanged: () -> Unit) {
        val prefs = Prefs(context)
        val dialog = OlDialog(context)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 22.dpToPx(), 20.dpToPx(), 14.dpToPx())
        }
        list.addView(text(context, R.style.TextLarge, context.getString(R.string.agenda_hidden_events)))
        val hint = text(context, R.style.TextSmall, "").apply {
            alpha = 0.6f
            textSize = 13f
            setPadding(0, 6.dpToPx(), 0, 10.dpToPx())
        }
        list.addView(hint)
        val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        list.addView(rows)

        val accent = Constants.Accent.color(prefs.accent)
        fun refresh() {
            rows.removeAllViews()
            val hidden = prefs.agendaHiddenEvents.sortedBy { it.substringAfter('|').lowercase() }
            hint.text = context.getString(if (hidden.isEmpty()) R.string.agenda_hidden_events_empty else R.string.agenda_hidden_events_hint)
            hidden.forEach { entry ->
                val key = entry.substringBefore('|')
                val title = entry.substringAfter('|', "").ifBlank { context.getString(R.string.agenda_untitled) }
                val scope = if (key.startsWith("o:")) {
                    val begin = key.substringAfterLast(':').toLongOrNull() ?: 0L
                    context.getString(R.string.agenda_hidden_day_only, DateFormat.format("EEE d MMM", Date(begin)))
                } else context.getString(R.string.agenda_hidden_always)
                rows.addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = 56.dpToPx()
                    val outValue = TypedValue()
                    context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                    setBackgroundResource(outValue.resourceId)
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(text(context, R.style.TextSmall, title).apply {
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        })
                        addView(text(context, R.style.TextSmall, scope).apply {
                            alpha = 0.55f
                            textSize = 12f
                        })
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(text(context, R.style.TextSmallBold, context.getString(R.string.agenda_show_again)).apply {
                        setTextColor(accent)
                        setPadding(12.dpToPx(), 0, 4.dpToPx(), 0)
                    })
                    contentDescription = context.getString(R.string.agenda_show_again_desc, title)
                    setOnClickListener {
                        it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                        prefs.agendaHiddenEvents = prefs.agendaHiddenEvents - entry
                        onChanged()
                        refresh()
                    }
                })
            }
        }
        refresh()

        list.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(0, 8.dpToPx(), 0, 0)
            if (prefs.agendaHiddenEvents.size > 1) {
                addView(text(context, R.style.TextSmallBold, context.getString(R.string.agenda_show_all)).apply {
                    minHeight = 48.dpToPx()
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(8.dpToPx(), 0, 16.dpToPx(), 0)
                    setOnClickListener {
                        prefs.agendaHiddenEvents = emptySet()
                        onChanged()
                        dialog.dismiss()
                    }
                })
            }
            addView(text(context, R.style.TextSmallBold, context.getString(R.string.close)).apply {
                minHeight = 48.dpToPx()
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8.dpToPx(), 0, 8.dpToPx(), 0)
                setOnClickListener { dialog.dismiss() }
            })
        })

        dialog.setView(MaxHeightScrollView(context).apply {
            maxHeight = (context.resources.displayMetrics.heightPixels * 0.8f).toInt()
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(24.dpToPx())
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        dialog.showRespectingStatusBar()
    }

    private fun text(context: Context, style: Int, value: String) = TextView(context).apply {
        TextViewCompat.setTextAppearance(this, style)
        text = value
    }
}
