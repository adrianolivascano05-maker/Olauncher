package app.olauncher.ui

import app.olauncher.helper.haptic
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
 *
 * Tapping a day unfolds the card in place with everything on that day, and a way to add an
 * event or open the day in Calendar; tapping it again folds it. A long press on a day starts
 * a new event on it; a long press on an event opens its menu ([onEventHold]). Folded, every size is fixed, so [heightFor] knows the card's height for
 * a number of event rows without measuring, and the home screen can give the favourites
 * priority; unfolded, the home screen lends it the favourites' room ([setUnfoldedRoom]).
 */
class AgendaCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    var onDay: ((Long) -> Unit)? = null
    var onEvent: ((AgendaEvent) -> Unit)? = null
    /** A long press on an event: its menu (hide it, hide its calendar). */
    var onEventHold: ((AgendaEvent) -> Unit)? = null
    var onOpen: (() -> Unit)? = null
    var onNewEvent: ((Long) -> Unit)? = null
    var onUnfoldChanged: ((Boolean) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    /** The card's text against its design, on top of the size of everything. */
    private var textScale = 1f
    private var grown = growth()

    /** How much bigger the text really is than designed: its rows and days make room for it. */
    private fun growth() = maxOf(1f, TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, CELL_SP * textScale, resources.displayMetrics) / (CELL_SP * density))

    /** A height that holds text. */
    private fun textDp(v: Int) = (v * density * grown).toInt()

    private val strip = LinearLayout(context).apply { orientation = HORIZONTAL }
    private val rows = LinearLayout(context).apply { orientation = VERTICAL }
    private val rowsScroll = MaxHeightScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        addView(rows, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private var events: List<AgendaEvent> = emptyList()
    private var maxRows = MAX_ROWS
    private var accent = Color.rgb(0x8A, 0xB4, 0xF8)
    private var ink = Color.WHITE
    private var shownDay = -1

    /** True while what the card would show is newer than its views (it changed out of sight). */
    private var stale = false

    /** The day unfolded, as a Julian day number, or null while folded. */
    private var openDay: Int? = null
    val unfolded: Boolean get() = openDay != null

    init {
        orientation = VERTICAL
        setPadding(dp(10), dp(PAD_DP), dp(12), dp(PAD_DP))
        background = GradientDrawable().apply {
            cornerRadius = 22 * density
            setColor(CARD_DARK)
            setStroke(dp(1).coerceAtLeast(1), Color.argb(0x1A, 0xFF, 0xFF, 0xFF))
        }
        addView(strip, LayoutParams(LayoutParams.MATCH_PARENT, textDp(STRIP_DP)))
        addView(rowsScroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(GAP_DP) })
        setOnClickListener { press(it); if (unfolded) fold() else onOpen?.invoke() }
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

    fun setTextScale(scale: Float) {
        if (scale == textScale) return
        textScale = scale
        grown = growth()
        ruler = null
        strip.layoutParams = strip.layoutParams.apply { height = textDp(STRIP_DP) }
        rebuild()
        // Hidden for want of room, it may fit now
        requestLayout()
    }

    fun setColors(accentColor: Int, inkColor: Int) {
        if (accentColor == accent && inkColor == ink) return
        accent = accentColor
        ink = inkColor
        // Dark glass under light text; a light card when the theme writes in dark ink
        val lightCard = ColorUtils.calculateLuminance(ink) < 0.5
        (background as? GradientDrawable)?.apply {
            setColor(if (lightCard) CARD_LIGHT else CARD_DARK)
            setStroke(dp(1).coerceAtLeast(1), if (lightCard) Color.argb(0x1A, 0, 0, 0) else Color.argb(0x1A, 0xFF, 0xFF, 0xFF))
        }
        rebuild()
    }

    /** How many event rows to show while folded (0 leaves only the strip). */
    fun setMaxRows(count: Int) {
        val clamped = count.coerceIn(0, MAX_ROWS)
        if (clamped == maxRows) return
        maxRows = clamped
        if (!unfolded) rebuild()
    }

    /** Height the unfolded list may take before it scrolls. */
    fun setUnfoldedRoom(px: Int) {
        rowsScroll.maxHeight = if (unfolded) maxOf(px, textDp(OPEN_ROW_DP)) else MaxHeightScrollView.NO_LIMIT
    }

    /** Folds the card back to the next few events. */
    fun fold() {
        if (!unfolded) return
        openDay = null
        rowsScroll.maxHeight = MaxHeightScrollView.NO_LIMIT
        rowsScroll.scrollTo(0, 0)
        rebuild()
        onUnfoldChanged?.invoke(false)
    }

    private fun unfold(day: Int) {
        val was = unfolded
        openDay = day
        rowsScroll.scrollTo(0, 0)
        rebuild()
        if (!was) onUnfoldChanged?.invoke(true)
    }

    /** The card's full height, margins included, folded with at most [rowCount] event rows. */
    fun heightFor(rowCount: Int): Int {
        val shown = shownRows(rowCount.coerceIn(0, MAX_ROWS))
        val lp = layoutParams as? MarginLayoutParams
        val margins = (lp?.topMargin ?: 0) + (lp?.bottomMargin ?: 0)
        return margins + 2 * dp(PAD_DP) + textDp(STRIP_DP) + if (shown > 0) dp(GAP_DP) + shown * textDp(ROW_DP) else 0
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

    override fun setVisibility(visibility: Int) {
        super.setVisibility(visibility)
        if (visibility == VISIBLE && stale) rebuild()
    }

    private fun rebuild() {
        // Out of sight nothing is built: home sets colours, rows and events one after another
        // before the card shows, and it is built once, when it does
        if (visibility != VISIBLE) {
            stale = true
            return
        }
        stale = false
        val now = System.currentTimeMillis()
        val today = julianDay(now)
        // A new day folds the card: the day it showed has moved along the strip
        if (openDay != null && shownDay != today) {
            openDay = null
            rowsScroll.maxHeight = MaxHeightScrollView.NO_LIMIT
            post { onUnfoldChanged?.invoke(false) }
        }
        shownDay = today
        buildStrip(today)

        rows.removeAllViews()
        val day = openDay
        if (day != null) {
            buildDay(day, today, now)
            rowsScroll.visibility = View.VISIBLE
            return
        }
        val list = upcoming()
        val count = shownRows(maxRows)
        rowsScroll.visibility = if (count > 0) View.VISIBLE else View.GONE
        if (count == 0) return
        if (list.isEmpty()) {
            addNote(context.getString(R.string.agenda_nothing), ROW_DP)
            return
        }
        addLines(upcomingLines(list.take(count), today, now), ROW_DP)
    }

    /** Everything on [day], then a row to add an event or open the day in Calendar. */
    private fun buildDay(day: Int, today: Int, now: Long) {
        val dayEvents = events.filter { day in it.startDay..it.endDay }
            .sortedWith(compareBy({ !it.allDay }, { it.begin }))
        if (dayEvents.isEmpty()) {
            addNote(context.getString(R.string.agenda_nothing_day), OPEN_ROW_DP)
        }
        addLines(dayEvents.map { event ->
            val label = when {
                event.allDay -> context.getString(R.string.agenda_all_day)
                day == today && event.begin <= now && event.end > now -> context.getString(R.string.agenda_now)
                else -> DateFormat.getTimeFormat(context).format(Date(event.begin))
            }
            val past = !event.allDay && event.end <= now
            Line(event, "", label, event.title.ifBlank { "…" }, label, faded = past)
        }, OPEN_ROW_DP)
        val start = dayStartMillis(day)
        rows.addView(LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(action(context.getString(R.string.agenda_new_event)) { onNewEvent?.invoke(start) }.apply {
                setIcons(start = Glyphs.icon(context, R.drawable.ic_plus, accent, 18))
            },
                LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            addView(action(context.getString(R.string.agenda_open_day)) { onDay?.invoke(start) }.apply {
                setIcons(end = Glyphs.icon(context, R.drawable.ic_chevron_right, accent, 18), gapDp = 2)
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
            }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }, LayoutParams(LayoutParams.MATCH_PARENT, textDp(OPEN_ROW_DP)))
    }

    private fun action(text: String, onTap: () -> Unit) = TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * textScale)
        setTextColor(accent)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6), 0, dp(6), 0)
        background = ripple()
        setOnClickListener { press(it); onTap() }
    }

    private fun buildStrip(today: Int) {
        strip.removeAllViews()
        val letter = SimpleDateFormat("EEEEE", Locale.getDefault())
        // Each busy day gets a dot in the colour of its first event, as in Calendar
        val busy = mutableMapOf<Int, Int>()
        events.forEach { e -> for (d in maxOf(e.startDay, today)..minOf(e.endDay, today + 6)) busy.putIfAbsent(d, e.color) }
        for (i in 0 until 7) {
            val day = today + i
            val start = dayStartMillis(day)
            val open = day == openDay
            val cell = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                isLongClickable = true
                background = ripple()
                contentDescription = DateFormat.format("EEEE d", Date(start))
                setOnClickListener {
                    press(it)
                    if (openDay == day) fold() else unfold(day)
                }
                setOnLongClickListener {
                    it.haptic(HapticFeedbackConstants.LONG_PRESS)
                    onNewEvent?.invoke(start)
                    true
                }
            }
            cell.addView(TextView(context).apply {
                text = letter.format(Date(start)).uppercase(Locale.getDefault())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f * textScale)
                setTextColor(if (open) accent else ink)
                alpha = if (open) 1f else 0.6f
                gravity = Gravity.CENTER
                includeFontPadding = false
            }, LayoutParams(LayoutParams.WRAP_CONTENT, textDp(14)))
            cell.addView(FrameLayout(context).apply {
                addView(TextView(context).apply {
                    text = DateFormat.format("d", Date(start))
                    fontFeatureSettings = "tnum"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * textScale)
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    when {
                        i == 0 -> {
                            setTextColor(Color.rgb(0x20, 0x21, 0x24))
                            typeface = Typeface.DEFAULT_BOLD
                            background = GradientDrawable().apply {
                                shape = GradientDrawable.OVAL
                                setColor(accent)
                                if (open) setStroke(dp(2), ink)
                            }
                        }

                        open -> {
                            setTextColor(accent)
                            typeface = Typeface.DEFAULT_BOLD
                            background = GradientDrawable().apply {
                                shape = GradientDrawable.OVAL
                                setColor(Color.TRANSPARENT)
                                setStroke(dp(2), accent)
                            }
                        }

                        else -> setTextColor(ink)
                    }
                }, FrameLayout.LayoutParams(textDp(26), textDp(26), Gravity.CENTER))
            }, LayoutParams(LayoutParams.WRAP_CONTENT, textDp(28)))
            cell.addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(busy[day]?.let { tone(it) } ?: accent)
                }
                alpha = if (day in busy) 1f else 0f
            }, LayoutParams(dp(4), dp(4)).apply { topMargin = dp(3) })
            strip.addView(cell, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
    }

    /** What one row says: the [day] when the list spans several, the [time], and the [title]. */
    private class Line(
        val event: AgendaEvent,
        val day: String,
        val time: String,
        val title: String,
        val spoken: String,
        val faded: Boolean = false,
    )

    /** The rows with their days and times in columns, each as wide as its widest text. */
    private fun addLines(lines: List<Line>, heightDp: Int) {
        val dayWidth = lines.maxOfOrNull { columnWidth(it.day) } ?: 0
        val timeWidth = lines.maxOfOrNull { columnWidth(it.time) } ?: 0
        lines.forEach { line ->
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), 0, dp(4), 0)
                background = ripple()
                contentDescription = "${line.spoken}, ${line.title}"
                setOnClickListener { press(it); onEvent?.invoke(line.event) }
                setOnLongClickListener {
                    it.haptic(HapticFeedbackConstants.LONG_PRESS)
                    onEventHold?.invoke(line.event)
                    true
                }
                addView(View(context).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = 2 * density
                        setColor(tone(line.event.color))
                    }
                    alpha = if (line.faded) 0.5f else 1f
                }, LayoutParams(dp(3), textDp(16)).apply { marginEnd = dp(9) })
                if (dayWidth > 0) addView(cell(line.day, ink, if (line.faded) 0.5f else 0.7f), LayoutParams(dayWidth, LayoutParams.WRAP_CONTENT))
                if (timeWidth > 0) addView(cell(line.time, accent, if (line.faded) 0.6f else 1f), LayoutParams(timeWidth, LayoutParams.WRAP_CONTENT))
                addView(TextView(context).apply {
                    text = line.title
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * textScale)
                    setTextColor(ink)
                    alpha = if (line.faded) 0.6f else 1f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            }
            rows.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, textDp(heightDp)))
        }
    }

    /** One cell of the day or time column; its digits all have one width, so the hours line up. */
    private fun cell(value: String, color: Int, opacity: Float) = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, CELL_SP * textScale)
        fontFeatureSettings = "tnum"
        setTextColor(color)
        alpha = opacity
        maxLines = 1
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Built once for each size: measuring a text needs the typeface and size a real cell has. */
    private var ruler: TextView? = null

    private fun columnWidth(value: String): Int =
        if (value.isEmpty()) 0 else kotlin.math.ceil((ruler ?: cell("", Color.WHITE, 1f).also { ruler = it }).paint.measureText(value)).toInt() + dp(COLUMN_GAP_DP)

    /** The row that says there is nothing. */
    private fun addNote(text: String, heightDp: Int) {
        rows.addView(TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * textScale)
            setTextColor(ink)
            alpha = 0.6f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(4), 0)
            background = ripple()
            setOnClickListener { press(it); onOpen?.invoke() }
        }, LayoutParams(LayoutParams.MATCH_PARENT, textDp(heightDp)))
    }

    /**
     * A calendar's colour as the card draws it: the accent when it is nearly the same hue (two
     * blues side by side look like a mistake), and at night, when everything is one amber.
     */
    private fun tone(color: Int): Int {
        if (color == 0 || accent == ink) return accent
        ColorUtils.colorToHSL(color, hsl)
        val hue = hsl[0]
        if (hsl[1] < 0.15f) return color
        ColorUtils.colorToHSL(accent, hsl)
        if (hsl[1] < 0.15f) return color
        val apart = kotlin.math.abs(hue - hsl[0]).let { minOf(it, 360f - it) }
        return if (apart < SAME_HUE) accent else color
    }

    private val hsl = FloatArray(3)

    /** "Hoy", "Mañana" or "jue": the day an event shows under. */
    private fun dayName(event: AgendaEvent, today: Int): String {
        val startDay = maxOf(event.startDay, today)
        return when (startDay - today) {
            0 -> context.getString(R.string.agenda_today)
            1 -> context.getString(R.string.agenda_tomorrow)
            else -> SimpleDateFormat("EEE", Locale.getDefault()).format(Date(dayStartMillis(startDay))).trimEnd('.')
        }
    }

    /** The folded list. The day column is only there when something is not today. */
    private fun upcomingLines(list: List<AgendaEvent>, today: Int, now: Long): List<Line> {
        val days = list.any { maxOf(it.startDay, today) != today }
        return list.map { event ->
            val day = dayName(event, today)
            val on = !event.allDay && event.begin <= now
            val time = when {
                on -> context.getString(R.string.agenda_now)
                event.allDay -> if (days) "" else context.getString(R.string.agenda_all_day)
                else -> DateFormat.getTimeFormat(context).format(Date(event.begin))
            }
            // Read out as one phrase: "Ahora", "10:30", "Mañana 9:00", or the day alone
            val spoken = when {
                event.allDay -> day
                on || maxOf(event.startDay, today) == today -> time
                else -> "$day $time"
            }
            Line(event, if (days) day else "", time, event.title.ifBlank { "…" }, spoken)
        }
    }

    private fun ripple() = TypedValue().let {
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true)
        context.getDrawable(it.resourceId)
    }

    private fun press(view: View) = view.haptic(HapticFeedbackConstants.VIRTUAL_KEY)

    companion object {
        const val MAX_ROWS = 3
        private const val PAD_DP = 8
        private const val STRIP_DP = 52
        private const val GAP_DP = 4
        private const val ROW_DP = 36
        /** Unfolded there is room for rows of a full touch target. */
        private const val OPEN_ROW_DP = 48
        private const val COLUMN_GAP_DP = 12
        private const val CELL_SP = 13f
        /** Degrees of hue under which a calendar's colour is taken for the accent. */
        private const val SAME_HUE = 28f
        private val CARD_DARK = Color.argb(0xD2, 0x20, 0x21, 0x24)
        private val CARD_LIGHT = Color.argb(0xE0, 0xFF, 0xFF, 0xFF)
    }
}
