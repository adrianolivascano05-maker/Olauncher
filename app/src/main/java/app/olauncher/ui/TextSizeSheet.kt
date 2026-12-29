package app.olauncher.ui

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.FontWeight
import app.olauncher.helper.OlDialog
import app.olauncher.helper.appTypeface
import app.olauncher.helper.dpToPx
import app.olauncher.helper.formatHomeDate
import app.olauncher.helper.haptic
import java.util.Date
import kotlin.math.roundToInt

/**
 * How big everything is written: a slider for the whole launcher and one for each part of it,
 * in steps of 5 %. A sample on top shows the part being changed at its real size; home changes
 * behind as well. The size of everything needs the screens built again, so it waits for the
 * sheet to close.
 */
object TextSizeSheet {

    private const val STEP = 5
    private const val PLAIN = 100
    private const val SAMPLE_DP = 112
    /** Most of the screen's height it takes: every slider in view at once on a common phone */
    private const val HEIGHT_FRACTION = 0.88f
    /** Height of a line against its letters */
    private const val LINE = 1.4f
    /** Home is written again once the finger rests, not at every step. */
    private const val SETTLE_MS = 180L

    private class Part(
        @StringRes val name: Int,
        val from: Int,
        val to: Int,
        val get: () -> Float,
        val set: (Float) -> Unit,
    ) {
        val percent get() = (get() * 100).roundToInt()
    }

    private fun parts(prefs: Prefs) = listOf(
        Part(R.string.text_size_all, 80, 150, { prefs.textSizeScale }, { prefs.textSizeScale = it }),
        Part(R.string.text_size_clock, 70, 140, { prefs.clockScale }, { prefs.clockScale = it }),
        Part(R.string.text_size_day, 80, 150, { prefs.dayScale }, { prefs.dayScale = it }),
        Part(R.string.text_size_favourites, 70, 160, { prefs.favScale }, { prefs.favScale = it }),
        Part(R.string.agenda, 80, 150, { prefs.agendaScale }, { prefs.agendaScale = it }),
        Part(R.string.drawer_section, 80, 160, { prefs.listScale }, { prefs.listScale = it }),
    )

    /** "115 %" for the whole launcher, or that its parts have sizes of their own. */
    fun label(context: Context, prefs: Prefs): String {
        val parts = parts(prefs)
        return if (parts.drop(1).any { it.percent != PLAIN }) context.getString(R.string.text_size_custom)
        else "${parts.first().percent} %"
    }

    fun show(
        context: Context,
        /** The names on home, for the sample. */
        apps: List<String>,
        onChanged: () -> Unit,
        /** Closed with another size for everything: the screens have to be built again. */
        onAllChanged: () -> Unit,
    ) {
        val prefs = Prefs(context)
        val parts = parts(prefs)
        val dialog = OlDialog(context)
        val accent = Constants.Accent.color(prefs.accent)
        val allBefore = parts.first().percent
        val sample = Sample(context, prefs, apps.ifEmpty {
            listOf(context.getString(R.string.gesture_calendar), context.getString(R.string.gesture_camera))
        })
        val refreshers = mutableListOf<() -> Unit>()

        var waiting = false
        val apply = Runnable {
            waiting = false
            onChanged()
        }
        val changed = {
            waiting = true
            sample.view.removeCallbacks(apply)
            sample.view.postDelayed(apply, SETTLE_MS)
        }

        val reset = action(context, R.string.text_size_reset)
        val showReset = {
            reset.visibility = if (parts.all { it.percent == PLAIN }) View.INVISIBLE else View.VISIBLE
        }

        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 0, 20.dpToPx(), 8.dpToPx())
        }
        parts.forEachIndexed { i, part ->
            val name = context.getString(part.name)
            val value = text(context, R.style.TextSmallBold, "")
            val bar = SeekBar(context).apply {
                max = (part.to - part.from) / STEP
                contentDescription = name
                progressTintList = ColorStateList.valueOf(accent)
                thumbTintList = ColorStateList.valueOf(accent)
                progressBackgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(value.currentTextColor, 0x80))
                minimumHeight = 48.dpToPx()
            }
            val write = {
                val label = "${part.percent} %"
                value.text = label
                bar.progress = ((part.percent - part.from) / STEP.toFloat()).roundToInt()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) bar.stateDescription = label
            }
            write()
            refreshers.add(write)
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val percent = part.from + progress * STEP
                    if (percent == part.percent) return
                    part.set(percent / 100f)
                    seekBar.haptic(HapticFeedbackConstants.CLOCK_TICK)
                    write()
                    showReset()
                    sample.show(i)
                    // The size of everything is only written when the sheet closes
                    if (i > 0) changed()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) = sample.show(i)
                override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
            })
            list.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 8.dpToPx(), 0, 0)
                addView(text(context, R.style.TextSmall, name), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(value)
            })
            // The bar's own padding, where its thumb hangs over at the ends, goes out to the margins
            list.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 48.dpToPx()).apply {
                marginStart = -bar.paddingStart
                marginEnd = -bar.paddingEnd
            })
        }
        list.clipToPadding = false

        reset.setOnClickListener {
            it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
            parts.forEach { part -> if (part.percent != PLAIN) part.set(1f) }
            refreshers.forEach { write -> write() }
            showReset()
            sample.show(0)
            changed()
        }
        showReset()

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(context, R.style.TextLarge, context.getString(R.string.text_size)).apply {
                setPadding(24.dpToPx(), 22.dpToPx(), 20.dpToPx(), 4.dpToPx())
            })
            addView(sample.view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SAMPLE_DP.dpToPx()))
        }
        val footer = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12.dpToPx(), 2.dpToPx(), 16.dpToPx(), 8.dpToPx())
            addView(reset)
            addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(action(context, R.string.close).apply { setOnClickListener { dialog.dismiss() } })
        }
        val scroll = MaxHeightScrollView(context).apply {
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        sample.show(0)
        dialog.setView(pinnedSheet(context, header, scroll, footer, HEIGHT_FRACTION))
        dialog.setOnDismissListener {
            sample.view.removeCallbacks(apply)
            if (waiting) apply.run()
            if (parts.first().percent != allBefore) onAllChanged()
        }
        dialog.showRespectingStatusBar()
    }

    /** One or two lines of the part being changed, as big as they will be on its screen. */
    private class Sample(private val context: Context, private val prefs: Prefs, private val apps: List<String>) {
        private val first = line()
        private val second = line()
        val view = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24.dpToPx(), 0, 20.dpToPx(), 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(first)
            addView(second)
        }

        private var metrics: DisplayMetrics = context.resources.displayMetrics
        private var metricsScale = 0f

        private fun line() = text(context, R.style.TextSmall, "").apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        /** Android grows small text more than big text, so the size is asked of it, not multiplied. */
        private fun pixels(sp: Float): Float {
            val scale = prefs.textSizeScale
            if (scale != metricsScale) {
                val config = Configuration(context.resources.configuration).apply { fontScale = scale }
                metrics = context.createConfigurationContext(config).resources.displayMetrics
                metricsScale = scale
            }
            return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)
        }

        /** The clock and the names grow in full, as [app.olauncher.helper.fullSp] writes them. */
        private fun big(sp: Float) = sp * context.resources.displayMetrics.density * prefs.textSizeScale

        private fun write(view: TextView, value: String, pixels: Float, light: Boolean = false) {
            // Too big for two lines, one is enough to see the size
            val room = SAMPLE_DP.dpToPx() / LINE
            val fits = view === first || first.textSize + pixels <= room
            view.visibility = if (value.isEmpty() || !fits) View.GONE else View.VISIBLE
            view.text = value
            view.typeface = context.appTypeface(if (light) FontWeight.LIGHT else FontWeight.REGULAR)
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, minOf(pixels, room))
        }

        fun show(part: Int) {
            val date = formatHomeDate(context, prefs.dateFormat)
            val event = context.getString(R.string.text_size_sample_event)
            when (part) {
                1 -> {
                    val large = prefs.clockStyle == Constants.ClockStyle.LARGE
                    write(first, DateFormat.getTimeFormat(context).format(Date()), big((if (large) 64f else 32f) * prefs.clockScale), large)
                    write(second, "", 0f)
                }
                2 -> {
                    write(first, date, pixels(17f * prefs.dayScale))
                    write(second, context.getString(R.string.home_info_battery, 82), pixels(13f * prefs.dayScale))
                }
                3 -> {
                    write(first, apps.first(), big(24f * prefs.favScale))
                    write(second, apps.getOrElse(1) { "" }, big(24f * prefs.favScale))
                }
                4 -> {
                    write(first, event, pixels(14f * prefs.agendaScale))
                    write(second, "", 0f)
                }
                5 -> {
                    write(first, apps.first(), big(18f * prefs.listScale))
                    write(second, apps.getOrElse(1) { "" }, big(18f * prefs.listScale))
                }
                else -> {
                    write(first, date, pixels(17f * prefs.dayScale))
                    write(second, apps.first(), big(24f * prefs.favScale))
                }
            }
        }
    }

    private fun action(context: Context, @StringRes label: Int) = text(context, R.style.TextSmallBold, context.getString(label)).apply {
        gravity = Gravity.CENTER
        minHeight = 48.dpToPx()
        setPadding(12.dpToPx(), 0, 12.dpToPx(), 0)
    }

    private fun text(context: Context, style: Int, value: String) = TextView(context).apply {
        TextViewCompat.setTextAppearance(this, style)
        text = value
    }
}
