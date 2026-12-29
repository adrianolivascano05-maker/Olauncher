package app.olauncher.listener

import android.content.Context
import android.view.GestureDetector
import android.view.GestureDetector.SimpleOnGestureListener
import android.view.MotionEvent
import android.view.View
import android.view.View.OnTouchListener
import kotlin.math.abs

/** [OnSwipeTouchListener] for a view that also shows itself pressed: a favourite on home. */
internal open class ViewSwipeTouchListener(c: Context?, v: View) : OnTouchListener {
    private val gestureDetector: GestureDetector
    private val earlyDistance =
        OnSwipeTouchListener.EARLY_SWIPE_DP * (c?.resources?.displayMetrics?.density ?: 2.5f)

    /** This touch already ran its swipe. */
    private var swiped = false

    override fun onTouch(view: View, motionEvent: MotionEvent): Boolean {
        when (motionEvent.action) {
            MotionEvent.ACTION_DOWN -> view.isPressed = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.isPressed = false
        }
        return gestureDetector.onTouchEvent(motionEvent)
    }

    private inner class GestureListener(private val view: View) : SimpleOnGestureListener() {
        private val SWIPE_THRESHOLD: Int = 100
        private val SWIPE_VELOCITY_THRESHOLD: Int = 100

        override fun onDown(e: MotionEvent): Boolean {
            swiped = false
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            onClick(view)
            return super.onSingleTapUp(e)
        }

        override fun onLongPress(e: MotionEvent) {
            if (!swiped) onLongClick(view)
            super.onLongPress(e)
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (swiped || e1 == null) return false
            val diffX = e2.x - e1.x
            val diffY = e2.y - e1.y
            if (maxOf(abs(diffX), abs(diffY)) < earlyDistance) return false
            swiped = true
            view.isPressed = false
            // This touch has done its gesture: the home screen must not read a second one
            // (a sideways swipe) into what is left of it
            view.parent?.requestDisallowInterceptTouchEvent(true)
            swipe(diffX, diffY)
            return true
        }

        override fun onFling(
            event1: MotionEvent?,
            event2: MotionEvent,
            velocityX: Float,
            velocityY: Float,
        ): Boolean {
            if (swiped) return false
            try {
                val diffY = event2.y - (event1?.y ?: 0F)
                val diffX = event2.x - (event1?.x ?: 0F)
                if (abs(diffX) > abs(diffY)) {
                    if (abs(diffX) > SWIPE_THRESHOLD && abs(velocityX) > SWIPE_VELOCITY_THRESHOLD) swipe(diffX, diffY)
                } else {
                    if (abs(diffY) > SWIPE_THRESHOLD && abs(velocityY) > SWIPE_VELOCITY_THRESHOLD) swipe(diffX, diffY)
                }
            } catch (exception: Exception) {
                exception.printStackTrace()
            }
            return false
        }
    }

    private fun swipe(diffX: Float, diffY: Float) {
        if (abs(diffX) > abs(diffY)) {
            if (diffX > 0) onSwipeRight() else onSwipeLeft()
        } else {
            if (diffY < 0) onSwipeUp() else onSwipeDown()
        }
    }

    open fun onSwipeRight() {}
    open fun onSwipeLeft() {}
    open fun onSwipeUp() {}
    open fun onSwipeDown() {}
    open fun onLongClick(view: View) {}
    open fun onClick(view: View) {}

    init {
        gestureDetector = GestureDetector(c, GestureListener(v))
    }
}
