package app.olauncher.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ScrollView
import kotlin.math.abs

/**
 * The list of favourite apps on the home screen. While every app fits it is invisible to
 * touch, so swipes and long presses reach the home screen's own gestures. Once there are
 * more favourites than room it scrolls up and down, leaves sideways swipes to the apps
 * and the home screen, and hands touches on its empty space to [gestureListener].
 */
class HomeAppsScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ScrollView(context, attrs) {

    /** Gets touches that land on the list's empty space while it scrolls (sideways swipes, long press). */
    var gestureListener: View.OnTouchListener? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var sideways = false
    private var ownStream = false

    private fun canScroll() = canScrollVertically(1) || canScrollVertically(-1)

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!canScroll()) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                sideways = false
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                if (!sideways && dx > touchSlop && dx > dy) sideways = true
            }
        }
        if (sideways) return false
        val intercept = super.onInterceptTouchEvent(ev)
        if (intercept) ownStream = false
        return intercept
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!canScroll()) return false
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) ownStream = true
        if (ownStream) gestureListener?.onTouch(this, ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) ownStream = false
        return super.onTouchEvent(ev)
    }
}
