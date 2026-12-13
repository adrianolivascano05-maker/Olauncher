package app.olauncher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.ColorUtils
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * A thin ring around the clock that shows the battery: a faint full circle, and an arc
 * from the top clockwise to the charge level, ending in a small dot. A full battery closes
 * the ring. Below [LOW_LEVEL] % (and not charging) the arc turns a soft red. Plugging the
 * charger in fills the arc again from zero, and while it charges a soft light runs along it.
 * Call [setBattery] whenever the level changes; [playIntro] draws the arc from zero, for the
 * moment the home screen appears.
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
    private var arcColor = Color.WHITE

    private var level = -1
    private var charging = false
    private var shown = 1f
    private var animator: ValueAnimator? = null
    /** Where the light running along the arc is, 0 to 1, while charging. */
    private var glow = -1f
    private var glowAnimator: ValueAnimator? = null
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke * 1.9f
        strokeCap = Paint.Cap.ROUND
    }

    init {
        setColor(Color.WHITE)
    }

    /** [color] for the arc, [ink] for the faint track. */
    fun setColor(color: Int, ink: Int = color) {
        arcColor = color
        trackPaint.color = Color.argb(40, Color.red(ink), Color.green(ink), Color.blue(ink))
        applyArcColor()
    }

    /** Battery level in percent (0–100, or below 0 when unknown) and whether it is charging. */
    fun setBattery(percent: Int, isCharging: Boolean) {
        val clamped = if (percent < 0) -1 else percent.coerceAtMost(100)
        if (clamped == level && isCharging == charging) return
        val pluggedIn = isCharging && !charging && level >= 0
        level = clamped
        charging = isCharging
        if (pluggedIn) playIntro(animationsOn())
        updateGlow()
        contentDescription = if (level >= 0) "$level %" else null
        applyArcColor()
    }

    private fun applyArcColor() {
        val color = if (level in 0..LOW_LEVEL && !charging) LOW_COLOR else arcColor
        arcPaint.color = color
        dotPaint.color = color
        invalidate()
    }

    fun playIntro(animate: Boolean) {
        animator?.cancel()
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

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateGlow()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        stopGlow()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) updateGlow() else stopGlow()
    }

    private fun animationsOn(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

    /** The running light only while charging, below full, on screen and with animations on. */
    private fun updateGlow() {
        val wanted = charging && level in 1..99 && isAttachedToWindow && isShown && animationsOn()
        if (!wanted) {
            stopGlow()
            return
        }
        if (glowAnimator?.isRunning == true) return
        glowAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = GLOW_MS
            startDelay = 900
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                glow = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopGlow() {
        glowAnimator?.cancel()
        glowAnimator = null
        if (glow >= 0f) {
            glow = -1f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val half = min(width, height) / 2f
        val radius = half - 4.75f * density - stroke / 2
        val cx = width / 2f
        val cy = height / 2f
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)

        canvas.drawCircle(cx, cy, radius, trackPaint)
        if (level <= 0) return
        val sweep = 360f * (level / 100f) * shown
        if (sweep <= 0f) return
        canvas.drawArc(oval, -90f, sweep, false, arcPaint)
        drawGlow(canvas, sweep)
        if (level >= 100 && shown >= 1f) return

        val angle = Math.toRadians((sweep - 90f).toDouble())
        canvas.drawCircle(
            cx + radius * cos(angle).toFloat(),
            cy + radius * sin(angle).toFloat(),
            dotRadius,
            dotPaint
        )
    }

    /** A short comet of light along the filled arc: a bright head and a fading tail. */
    private fun drawGlow(canvas: Canvas, sweep: Float) {
        if (glow < 0f || shown < 1f || sweep < 12f) return
        val head = -90f + sweep * glow
        val light = ColorUtils.blendARGB(arcPaint.color, Color.WHITE, 0.55f)
        for (i in 0 until GLOW_STEPS) {
            val start = head - (i + 1) * GLOW_STEP_DEG
            val clippedStart = maxOf(start, -90f)
            val length = head - i * GLOW_STEP_DEG - clippedStart
            if (length <= 0f) break
            glowPaint.color = light
            glowPaint.alpha = 210 * (GLOW_STEPS - i) / GLOW_STEPS
            canvas.drawArc(oval, clippedStart, length, false, glowPaint)
        }
    }

    companion object {
        private const val GLOW_MS = 2600L
        private const val GLOW_STEPS = 5
        private const val GLOW_STEP_DEG = 5f
        const val LOW_LEVEL = 15
        private val LOW_COLOR = Color.parseColor("#F28B82")
    }
}
