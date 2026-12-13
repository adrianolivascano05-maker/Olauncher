package app.olauncher.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.olauncher.R
import app.olauncher.helper.AgendaEvent
import app.olauncher.helper.dayStartMillis
import app.olauncher.helper.julianDay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The launcher's own agenda, in place of the Calendar widget: a strip with today and the
 * next six days (a dot under each day that has something), then the next few events.
 * Every size is fixed, so [heightFor] knows the card's height for a number of event rows
 * without measuring, and the home screen can give the favourites priority.
 */
class AgendaCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    var onDay: ((Long) -> Unit)? = null
    var onEvent: ((AgendaEvent) -> Unit)? = null
    var onOpen: (() -> Unit)? = null

    private val density = resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    private val strip = LinearLayout(context).apply { orientation = HORIZONTAL }
    private val rows = LinearLayout(context).apply { orientation = VERTICAL }

    private var events: List<AgendaEvent> = emptyList()
    private var maxRows = MAX_ROWS
    private var accent = Color.rgb(0x8A, 0xB4, 0xF8)
    private var ink = Color.WHITE
    private var shownDay = -1

    init {
        orientation = VERTICAL
        setPadding(dp(10), dp(PAD_DP), dp(12), dp(PAD_DP))
        background = GradientDrawable().apply {
            cornerRadius = 22 * density
            setColor(Color.argb(0xB8, 0x20, 0x21, 0x24))
            setStroke(dp(1).coerceAtLeast(1), Color.argb(0x1A, 0xFF, 0xFF, 0xFF))
        }
        addView(strip, LayoutParams(LayoutParams.MATCH_PARENT, dp(STRIP_DP)))
        addView(rows, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(GAP_DP) })
        setOnClickListener { press(it); onOpen?.invoke() }
        contentDescription = context.getString(R.string.agenda)
        rebuild()
    }

    fun setEvents(list: List<AgendaEvent>) {
        if (list == events && shownDay == julianDay(System.currentTimeMillis())) return
        events = list
        rebuild()
    }

    /** Re-reads the clock: past events drop off the list, and the strip moves on at midnight. */
    fun refresh() = rebuild()

    fun setColors(accentColor: Int, inkColor: Int) {
        if (accentColor == accent && inkColor == ink) return
        accent = accentColor
        ink = inkColor
        // Dark glass under light text; a light card when the theme writes in dark ink
        val lightCard = ColorUtils.calculateLuminance(ink) < 0.5
        (background as? GradientDrawable)?.apply {
            setColor(if (lightCard) Color.argb(0xCC, 0xFF, 0xFF, 0xFF) else Color.argb(0xB8, 0x20, 0x21, 0x24))
            setStroke(dp(1).coerceAtLeast(1), if (lightCard) Color.argb(0x1A, 0, 0, 0) else Color.argb(0x1A, 0xFF, 0xFF, 0xFF))
        }
        rebuild()
    }

    /** How many event rows to show (0 leaves only the strip). */
    fun setMaxRows(count: Int) {
        val clamped = count.coerceIn(0, MAX_ROWS)
        if (clamped == maxRows) return
        maxRows = clamped
        rebuild()
    }

    /** The card's full height, margins included, with at most [rowCount] event rows. */
    fun heightFor(rowCount: Int): Int {
        val shown = shownRows(rowCount.coerceIn(0, MAX_ROWS))
        val lp = layoutParams as? MarginLayoutParams
        val margins = (lp?.topMargin ?: 0) + (lp?.bottomMargin ?: 0)
        return margins + 2 * dp(PAD_DP) + dp(STRIP_DP) + if (shown > 0) dp(GAP_DP) + shown * dp(ROW_DP) else 0
    }

    private fun upcoming(): List<AgendaEvent> {
        val now = System.currentTimeMillis()
        val today = julianDay(now)
        return events.filter { if (it.allDay) it.endDay >= today else it.end > now }
    }

    /** One row says "nothing coming up" when there are no events at all. */
    private fun shownRows(limit: Int): Int {
        if (limit <= 0) return 0
        val count = upcoming().size
        return if (count == 0) 1 else minOf(limit, count)
    }

    private fun rebuild() {
        val now = System.currentTimeMillis()
        val today = julianDay(now)
        shownDay = today
        buildStrip(today)

        rows.removeAllViews()
        val list = upcoming()
        val count = shownRows(maxRows)
        rows.visibility = if (count > 0) View.VISIBLE else View.GONE
        if (count == 0) return
        if (list.isEmpty()) {
            rows.addView(row(null, context.getString(R.string.agenda_nothing), "", faded = true))
            return
        }
        list.take(count).forEach { event ->
            rows.addView(row(event, whenLabel(event, today, now), event.title.ifBlank { "…" }, faded = false))
        }
    }

    private fun buildStrip(today: Int) {
        strip.removeAllViews()
        val letter = SimpleDateFormat("EEEEE", Locale.getDefault())
        val busy = events.flatMap { e -> (maxOf(e.startDay, today)..minOf(e.endDay, today + 6)).toList() }.toSet()
        for (i in 0 until 7) {
            val day = today + i
            val start = dayStartMillis(day)
            val cell = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                background = ripple()
                contentDescription = DateFormat.format("EEEE d", Date(start))
                setOnClickListener { press(it); onDay?.invoke(start) }
            }
            cell.addView(TextView(context).apply {
                text = letter.format(Date(start)).uppercase(Locale.getDefault())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setTextColor(ink)
                alpha = 0.6f
                gravity = Gravity.CENTER
                includeFontPadding = false
            }, LayoutParams(LayoutParams.WRAP_CONTENT, dp(14)))
            cell.addView(FrameLayout(context).apply {
                addView(TextView(context).apply {
                    text = DateFormat.format("d", Date(start))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    if (i == 0) {
                        setTextColor(Color.rgb(0x20, 0x21, 0x24))
                        typeface = Typeface.DEFAULT_BOLD
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(accent)
                        }
                    } else {
                        setTextColor(ink)
                    }
                }, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
            }, LayoutParams(LayoutParams.WRAP_CONTENT, dp(28)))
            cell.addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (i == 0) accent else ink)
                }
                alpha = if (day in busy) (if (i == 0) 1f else 0.7f) else 0f
            }, LayoutParams(dp(4), dp(4)).apply { topMargin = dp(3) })
            strip.addView(cell, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
    }

    private fun row(event: AgendaEvent?, whenText: String, title: String, faded: Boolean) =
        LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(4), 0)
            background = ripple()
            if (event != null) {
                contentDescription = "$whenText, $title"
                setOnClickListener { press(it); onEvent?.invoke(event) }
            } else {
                setOnClickListener { press(it); onOpen?.invoke() }
            }
            addView(TextView(context).apply {
                text = whenText
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(if (faded) ink else accent)
                alpha = if (faded) 0.6f else 1f
                maxLines = 1
                minWidth = dp(if (faded) 0 else 52)
                setPadding(0, 0, dp(10), 0)
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            addView(TextView(context).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(ink)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }.also { it.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(ROW_DP)) }

    /** "Ahora", "10:30", "Mañana 9:00", "jue 18:00", or the day alone for all-day events. */
    private fun whenLabel(event: AgendaEvent, today: Int, now: Long): String {
        val time = DateFormat.getTimeFormat(context).format(Date(event.begin))
        val startDay = maxOf(event.startDay, today)
        val dayName = when (startDay - today) {
            0 -> context.getString(R.string.agenda_today)
            1 -> context.getString(R.string.agenda_tomorrow)
            else -> SimpleDateFormat("EEE", Locale.getDefault()).format(Date(dayStartMillis(startDay))).trimEnd('.')
        }
        return when {
            event.allDay -> dayName
            event.begin <= now -> context.getString(R.string.agenda_now)
            startDay == today -> time
            else -> "$dayName $time"
        }
    }

    private fun ripple() = TypedValue().let {
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true)
        context.getDrawable(it.resourceId)
    }

    private fun press(view: View) = view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)

    companion object {
        const val MAX_ROWS = 3
        private const val PAD_DP = 8
        private const val STRIP_DP = 52
        private const val GAP_DP = 4
        private const val ROW_DP = 30
    }
}
