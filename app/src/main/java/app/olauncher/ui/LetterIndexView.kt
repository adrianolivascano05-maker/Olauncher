package app.olauncher.ui

import app.olauncher.helper.haptic
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import app.olauncher.helper.manrope
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The letters of the app list down the right edge. Sliding a finger over them jumps the
 * list to that letter; the letters near the finger swell and lean out to the left, so
 * the one under the thumb can be read.
 */
class LetterIndexView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var onLetter: ((String) -> Unit)? = null

    /** Called when a finger goes down on the index and when it lifts. */
    var onTouching: ((Boolean) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val scaled = resources.displayMetrics.scaledDensity
    private var letters: List<String> = emptyList()
    private var touchY = -1f
    private var current = -1
    private var ink = Color.WHITE

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = context.manrope(app.olauncher.R.font.manrope_semibold)
    }

    fun setLetters(value: List<String>) {
        if (value == letters) return
        letters = value
        current = -1
        invalidate()
    }

    fun setColor(color: Int) {
        ink = color
        invalidate()
    }

    private fun rowHeight(): Float {
        if (letters.isEmpty()) return 0f
        val available = (height - paddingTop - paddingBottom).toFloat()
        return min(22f * density, available / letters.size)
    }

    private fun firstRowTop(): Float {
        val total = rowHeight() * letters.size
        return paddingTop + ((height - paddingTop - paddingBottom) - total) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (letters.isEmpty()) return
        val row = rowHeight()
        val top = firstRowTop()
        val baseSize = min(12f * scaled, row * 0.72f)
        val restX = width - 16f * density
        letters.forEachIndexed { index, letter ->
            val centerY = top + row * (index + 0.5f)
            // 1 under the finger, fading to 0 three and a half rows away
            val near = if (touchY < 0f) 0f else max(0f, 1f - abs(centerY - touchY) / (row * 3.5f))
            val swell = near * near
            paint.textSize = baseSize * (1f + 1.1f * swell)
            paint.color = ink
            paint.alpha = if (touchY < 0f) 150 else (110 + 145 * swell).toInt()
            paint.isFakeBoldText = index == current
            val x = restX - swell * 34f * density
            canvas.drawText(letter, x, centerY - (paint.ascent() + paint.descent()) / 2f, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (letters.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    onTouching?.invoke(true)
                }
                touchY = event.y
                val index = ((event.y - firstRowTop()) / rowHeight()).toInt().coerceIn(0, letters.size - 1)
                if (index != current) {
                    current = index
                    haptic(HapticFeedbackConstants.CLOCK_TICK)
                    onLetter?.invoke(letters[index])
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touchY = -1f
                current = -1
                onTouching?.invoke(false)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
