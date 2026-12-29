package app.olauncher.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.LinearLayout
import kotlin.math.abs

/**
 * The home screen's column. A clear sideways swipe that starts on anything in it (a widget,
 * the clock, a favourite, the list while it scrolls) is taken over here and reported once
 * through [onSideSwipe], so the swipe to the app list works wherever the finger lands.
 * Taps, long presses and up-and-down movement are left to the views underneath.
 */
class SideSwipeLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    /** Called once the finger has clearly gone sideways, while it is still down; true for right-to-left. */
    var onSideSwipe: ((toLeft: Boolean) -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minDistance = 56 * resources.displayMetrics.density
    private var downX = 0f
    private var downY = 0f
    private var stolen = false
    private var reported = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                stolen = false
                reported = false
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                if (!stolen && dx > touchSlop * 3 && dx > dy * 2) stolen = true
            }
        }
        return stolen
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!stolen) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            // Answered as the finger gets there, not when it lifts
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val dx = ev.x - downX
                if (!reported && abs(dx) > minDistance && abs(dx) > abs(ev.y - downY)) {
                    reported = true
                    onSideSwipe?.invoke(dx < 0)
                }
                if (ev.actionMasked == MotionEvent.ACTION_UP) stolen = false
            }

            MotionEvent.ACTION_CANCEL -> stolen = false
        }
        return true
    }
}
