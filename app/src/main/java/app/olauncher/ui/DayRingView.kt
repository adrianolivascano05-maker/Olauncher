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
 * Call [refresh] every minute or when the screen comes back; [playIntro] draws the
 * arc from zero, for the moment the home screen appears.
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

    private var dayFraction = currentDayFraction()
    private var shown = 1f
    private var animator: ValueAnimator? = null

    init {
        setColor(Color.WHITE)
    }

    fun setColor(color: Int) {
        arcPaint.color = color
        dotPaint.color = color
        trackPaint.color = Color.argb(36, Color.red(color), Color.green(color), Color.blue(color))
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
        val radius = half - dotRadius - stroke
        val cx = width / 2f
        val cy = height / 2f
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)

        canvas.drawCircle(cx, cy, radius, trackPaint)
        val sweep = 360f * dayFraction * shown
        if (sweep <= 0f) return
        canvas.drawArc(oval, -90f, sweep, false, arcPaint)

        val angle = Math.toRadians((sweep - 90f).toDouble())
        canvas.drawCircle(
            cx + radius * cos(angle).toFloat(),
            cy + radius * sin(angle).toFloat(),
            dotRadius,
            dotPaint
        )
    }

    private fun currentDayFraction(): Float {
        val now = Calendar.getInstance()
        val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        return minutes / (24f * 60f)
    }
}
