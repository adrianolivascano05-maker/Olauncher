package app.olauncher.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * The app list's background: a dim veil over the home screen and, from [top] down, the panel
 * with rounded top corners and a grab handle. [offset] moves the panel down with the finger
 * while it is dragged; the veil fades as it goes. With [top] at 0 it is the whole screen, with
 * no veil, corners or handle.
 */
class SheetBackground(
    private val top: Int,
    private val radius: Float,
    panelColor: Int,
    veilColor: Int,
    handleColor: Int,
    private val handleWidth: Float,
    private val handleHeight: Float,
    private val handleGap: Float,
) : Drawable() {

    private val sheet = top > 0
    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = panelColor }
    private val veilPaint = Paint().apply { color = veilColor }
    private val veilAlpha = Color.alpha(veilColor)
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = handleColor }
    private val path = Path()
    private val rect = RectF()

    var offset = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val panelHeight = (b.height() - top).coerceAtLeast(1)
        if (sheet && veilAlpha > 0) {
            val shown = 1f - (offset / panelHeight).coerceIn(0f, 1f)
            veilPaint.alpha = (veilAlpha * shown).toInt()
            canvas.drawRect(b, veilPaint)
        }
        val panelTop = b.top + top + offset
        if (panelTop >= b.bottom) return
        if (!sheet) {
            canvas.drawRect(b.left.toFloat(), panelTop, b.right.toFloat(), b.bottom.toFloat(), panelPaint)
            return
        }
        rect.set(b.left.toFloat(), panelTop, b.right.toFloat(), b.bottom + radius)
        path.reset()
        path.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipRect(b)
        canvas.drawPath(path, panelPaint)
        canvas.restore()
        val left = b.exactCenterX() - handleWidth / 2
        rect.set(left, panelTop + handleGap, left + handleWidth, panelTop + handleGap + handleHeight)
        canvas.drawRoundRect(rect, handleHeight / 2, handleHeight / 2, handlePaint)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
