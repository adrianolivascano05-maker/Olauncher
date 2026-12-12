package app.olauncher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * A thin ring around the clock: a faint full circle, and an arc from midnight (top)
 * clockwise to the current time, ending in a small dot. Half the ring is midday.
 * Today's calendar events sit on the ring as dots: done ones faded, the next one larger
 * in the ring's colour. Call [refresh] every minute or when the screen comes back;
 * [playIntro] draws the arc from zero, for the moment the home screen appears.
 */
class DayRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val stroke = 1.75f * density
    private val dotRadius = 3.5f * density
    private val oval = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val eventPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var inkColor = Color.WHITE
    private var eventMinutes: List<Int> = emptyList()

    private var dayFraction = currentDayFraction()
    private var shown = 1f
    private var animator: ValueAnimator? = null

    init {
        setColor(Color.WHITE)
    }

    /** [color] for the arc, [ink] for the track and the coming events. */
    fun setColor(color: Int, ink: Int = color) {
        arcPaint.color = color
        dotPaint.color = color
        inkColor = ink
        trackPaint.color = Color.argb(40, Color.red(ink), Color.green(ink), Color.blue(ink))
        invalidate()
    }

    /** Start of each of today's events, in minutes after midnight. */
    fun setEvents(minutes: List<Int>) {
        if (minutes == eventMinutes) return
        eventMinutes = minutes
        invalidate()
    }

    fun refresh() {
        dayFraction = currentDayFraction()
        invalidate()
    }

    fun playIntro(animate: Boolean) {
        animator?.cancel()
        refresh()
        if (!animate) {
            shown = 1f
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val half = min(width, height) / 2f
        val radius = half - 4.75f * density - stroke / 2
        val cx = width / 2f
        val cy = height / 2f
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)

        canvas.drawCircle(cx, cy, radius, trackPaint)
        val sweep = 360f * dayFraction * shown
        if (sweep > 0f) canvas.drawArc(oval, -90f, sweep, false, arcPaint)
        drawEvents(canvas, cx, cy, radius)
        if (sweep <= 0f) return

        val angle = Math.toRadians((sweep - 90f).toDouble())
        canvas.drawCircle(
            cx + radius * cos(angle).toFloat(),
            cy + radius * sin(angle).toFloat(),
            dotRadius,
            dotPaint
        )
    }

    private fun drawEvents(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        if (eventMinutes.isEmpty()) return
        val nowMinute = dayFraction * 24f * 60f
        val next = eventMinutes.firstOrNull { it >= nowMinute }
        eventMinutes.forEach { minute ->
            val angle = Math.toRadians((minute / (24f * 60f) * 360f - 90f).toDouble())
            val x = cx + radius * cos(angle).toFloat()
            val y = cy + radius * sin(angle).toFloat()
            when {
                minute == next -> {
                    eventPaint.color = arcPaint.color
                    eventPaint.alpha = (255 * shown).toInt()
                    canvas.drawCircle(x, y, 4.5f * density, eventPaint)
                }

                minute < nowMinute -> {
                    eventPaint.color = inkColor
                    eventPaint.alpha = (70 * shown).toInt()
                    canvas.drawCircle(x, y, 2.75f * density, eventPaint)
                }

                else -> {
                    eventPaint.color = inkColor
                    eventPaint.alpha = (200 * shown).toInt()
                    canvas.drawCircle(x, y, 2.75f * density, eventPaint)
                }
            }
        }
    }

    private fun currentDayFraction(): Float {
        val now = Calendar.getInstance()
        val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        return minutes / (24f * 60f)
    }
}
