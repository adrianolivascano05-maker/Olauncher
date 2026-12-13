package app.olauncher.ui

import app.olauncher.helper.haptic
import android.content.Context
import android.appwidget.AppWidgetHostView
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * A widget on home, shown as its app draws it, with nothing of ours around it. A tap goes to
 * the widget as always; holding a finger still on it opens our menu for it (size, order,
 * remove), and the widget then gets no click from that touch.
 */
class HomeWidgetView(context: Context) : AppWidgetHostView(context) {

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val timeout = ViewConfiguration.getLongPressTimeout().toLong()
    private var downX = 0f
    private var downY = 0f
    private var longPressed = false

    private val longPress = Runnable {
        if (!isAttachedToWindow) return@Runnable
        longPressed = true
        parent?.requestDisallowInterceptTouchEvent(true)
        haptic(HapticFeedbackConstants.LONG_PRESS)
        performLongClick()
    }

    private fun track(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                longPressed = false
                downX = ev.x
                downY = ev.y
                removeCallbacks(longPress)
                postDelayed(longPress, timeout)
            }
            MotionEvent.ACTION_MOVE ->
                if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) removeCallbacks(longPress)
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                removeCallbacks(longPress)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        val handled = super.dispatchTouchEvent(ev)
        // Keep the rest of the touch even over a part of the widget that takes none, so a
        // long press there is still seen (the scroll and side-swipe around can still take it)
        return handled || ev.actionMasked == MotionEvent.ACTION_DOWN
    }

    /** After a long press the widget's own views get a cancel, so they open nothing. */
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean =
        longPressed || super.onInterceptTouchEvent(ev)

    override fun onTouchEvent(ev: MotionEvent): Boolean =
        if (longPressed) true else super.onTouchEvent(ev)

    override fun onDetachedFromWindow() {
        removeCallbacks(longPress)
        super.onDetachedFromWindow()
    }
}
