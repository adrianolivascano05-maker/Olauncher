package app.olauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.style.ReplacementSpan
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import app.olauncher.helper.dpToPx

/** The launcher's own small icons, drawn in one colour and sized to sit beside text. */
internal object Glyphs {

    fun icon(context: Context, @DrawableRes res: Int, color: Int, sizeDp: Int): Drawable? =
        AppCompatResources.getDrawable(context, res)?.mutate()?.apply {
            setTint(color)
            setBounds(0, 0, sizeDp.dpToPx(), sizeDp.dpToPx())
        }

    fun dot(color: Int, sizeDp: Int): Drawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setSize(sizeDp.dpToPx(), sizeDp.dpToPx())
        setBounds(0, 0, sizeDp.dpToPx(), sizeDp.dpToPx())
    }
}

/** Puts [start] and [end] at the sides of the text, at the size each was given. */
internal fun TextView.setIcons(start: Drawable? = null, end: Drawable? = null, gapDp: Int = 6) {
    compoundDrawablePadding = gapDp.dpToPx()
    setCompoundDrawablesRelative(start, null, end, null)
}

/**
 * The mark of an app just installed: a four-pointed star drawn in the colour and to the size of
 * the text it stands in, in place of a character each font draws its own way.
 */
internal class SparkSpan : ReplacementSpan() {

    private val path = Path()

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) paint.getFontMetricsInt(fm)
        return (paint.textSize * SIZE).toInt()
    }

    override fun draw(
        canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint,
    ) {
        val r = paint.textSize * SIZE / 2f
        val cx = x + r
        // Level with the middle of the capitals
        val cy = y - paint.textSize * 0.36f
        val waist = r * 0.16f
        path.rewind()
        path.moveTo(cx, cy - r)
        path.quadTo(cx + waist, cy - waist, cx + r, cy)
        path.quadTo(cx + waist, cy + waist, cx, cy + r)
        path.quadTo(cx - waist, cy + waist, cx - r, cy)
        path.quadTo(cx - waist, cy - waist, cx, cy - r)
        path.close()
        canvas.drawPath(path, paint)
    }

    private companion object {
        const val SIZE = 0.56f
    }
}

/**
 * A sheet whose [header] and [footer] stay put while what is between them scrolls. Never taller
 * than [fraction] of the screen: a window that overflows the display took touches a row below
 * where its rows were drawn.
 */
internal fun pinnedSheet(
    context: Context,
    header: View,
    scroll: MaxHeightScrollView,
    footer: View,
    fraction: Float = 0.8f,
): LinearLayout {
    val metrics = context.resources.displayMetrics
    val width = View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.AT_MOST)
    val free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    header.measure(width, free)
    footer.measure(width, free)
    scroll.maxHeight = ((metrics.heightPixels * fraction).toInt() - header.measuredHeight - footer.measuredHeight)
        .coerceAtLeast(96.dpToPx())
    scroll.isVerticalFadingEdgeEnabled = true
    scroll.setFadingEdgeLength(24.dpToPx())
    val fill = ViewGroup.LayoutParams.MATCH_PARENT
    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(header, LinearLayout.LayoutParams(fill, wrap))
        // The weight only matters when the window is squeezed (the keyboard): then the middle shrinks
        addView(scroll, LinearLayout.LayoutParams(fill, wrap, 1f))
        addView(footer, LinearLayout.LayoutParams(fill, wrap))
    }
}
