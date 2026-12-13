package app.olauncher.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.view.View
import androidx.recyclerview.widget.RecyclerView

/**
 * Small letters over the app list (A, B, C…), above the first app of each letter, so the eye
 * finds its place at a glance. They are space above a row, not rows of their own, so the
 * list, its search and its animations stay as they are. Hidden while searching.
 */
class LetterHeaders(
    private val letterAt: (Int) -> String?,
    private val shown: () -> Boolean,
    color: Int,
    typeface: Typeface,
    private val density: Float,
    private val atEnd: Boolean,
) : RecyclerView.ItemDecoration() {

    private val space = (30 * density).toInt()
    private val inset = 24 * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.typeface = typeface
        textSize = 13 * density
        letterSpacing = 0.04f
        textAlign = if (atEnd) Paint.Align.RIGHT else Paint.Align.LEFT
    }

    private fun startsLetter(position: Int): String? {
        if (position == RecyclerView.NO_POSITION) return null
        val letter = letterAt(position) ?: return null
        return if (position == 0 || letterAt(position - 1) != letter) letter else null
    }

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        outRect.set(0, 0, 0, 0)
        if (!shown()) return
        if (startsLetter(parent.getChildAdapterPosition(view)) != null) outRect.top = space
    }

    override fun onDraw(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        if (!shown()) return
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val letter = startsLetter(parent.getChildAdapterPosition(child)) ?: continue
            val baseline = child.top + child.translationY - space * 0.28f
            val x = if (atEnd) child.right - inset else child.left + inset
            paint.alpha = (255 * child.alpha).toInt()
            c.drawText(letter, x, baseline, paint)
        }
    }
}
