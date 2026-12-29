package app.olauncher.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import kotlin.math.min

/**
 * Holds the home screen's widget cards. It is as tall as the cards until they reach
 * [maxHeight]; past that the cards scroll, so the favourite apps below always keep their room.
 */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ScrollView(context, attrs) {

    var maxHeight = NO_LIMIT
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    /** Told of every new touch, whether it scrolls or lands on something inside. */
    var onFingerDown: (() -> Unit)? = null

    /** True while the finger is on something inside that scrolls by itself (a widget's list). */
    private var innerScrolls = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            onFingerDown?.invoke()
            val x = ev.rawX.toInt()
            val y = ev.rawY.toInt()
            innerScrolls = (0 until childCount).any { scrollsUnder(getChildAt(it), x, y) }
        }
        // A widget's own list (Calendar's agenda, mail…) keeps its vertical drags
        if (innerScrolls) return false
        return super.onInterceptTouchEvent(ev)
    }

    private fun scrollsUnder(view: View, x: Int, y: Int): Boolean {
        if (!view.isShown) return false
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        if (x < location[0] || y < location[1] || x >= location[0] + view.width || y >= location[1] + view.height)
            return false
        if (view.canScrollVertically(1) || view.canScrollVertically(-1)) return true
        if (view is ViewGroup) for (i in 0 until view.childCount) if (scrollsUnder(view.getChildAt(i), x, y)) return true
        return false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (maxHeight == NO_LIMIT) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val given = MeasureSpec.getSize(heightMeasureSpec)
        val limit = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) maxHeight
        else min(given, maxHeight)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST))
    }

    companion object {
        const val NO_LIMIT = Int.MAX_VALUE
    }
}
