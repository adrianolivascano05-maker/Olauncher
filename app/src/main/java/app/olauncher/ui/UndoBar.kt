package app.olauncher.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.TextViewCompat
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.dpToPx
import app.olauncher.helper.haptic
import app.olauncher.helper.isSystemAnimationsDisabled

/**
 * A bar at the bottom for a few seconds after something is taken away, with a way to put it
 * back. One at a time: a new one settles the one before it. A tap on the text sends it away.
 */
object UndoBar {

    private const val SHOWN_MS = 5000
    private const val SLIDE_MS = 180L

    private val handler = Handler(Looper.getMainLooper())
    private var bar: View? = null
    private var onGone: (() -> Unit)? = null
    private val timeout = Runnable { dismiss() }

    /**
     * Shows [message]. It sits just over [above] when given (the search field of the app list),
     * else over the navigation bar. [onGone] runs once if it ends without an undo.
     */
    fun show(activity: Activity, message: String, above: View? = null, onGone: () -> Unit = {}, onUndo: () -> Unit) {
        dismiss(animate = false)
        val content = activity.findViewById<FrameLayout>(android.R.id.content) ?: return onGone()
        var undone = false
        val view = build(activity, message) {
            // A second tap while the bar leaves must not put it back twice
            if (undone || this.onGone == null) return@build
            undone = true
            // Undone: nothing left to settle
            this.onGone = null
            dismiss()
            onUndo()
        }
        val params = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        params.setMargins(16.dpToPx(), 0, 16.dpToPx(), bottomGap(content, above))
        content.addView(view, params)
        bar = view
        this.onGone = onGone
        if (!activity.isSystemAnimationsDisabled()) {
            view.translationY = 24.dpToPx().toFloat()
            view.animate().translationY(0f).setDuration(SLIDE_MS).setInterpolator(DecelerateInterpolator()).start()
        }
        handler.postDelayed(timeout, shownFor(activity))
    }

    /** Takes the bar away for good: what it could have undone is settled. */
    fun dismiss(animate: Boolean = true) {
        handler.removeCallbacks(timeout)
        val gone = onGone
        onGone = null
        val view = bar
        bar = null
        if (view != null) {
            view.isEnabled = false
            if (animate && view.isAttachedToWindow && !view.context.isSystemAnimationsDisabled())
                view.animate().translationY(24.dpToPx().toFloat()).alpha(0f).setDuration(SLIDE_MS)
                    .withEndAction { remove(view) }.start()
            else remove(view)
        }
        gone?.invoke()
    }

    private fun remove(view: View) {
        (view.parent as? ViewGroup)?.removeView(view)
    }

    private fun bottomGap(content: View, above: View?): Int {
        if (above != null && above.isShown) {
            val at = IntArray(2)
            above.getLocationInWindow(at)
            val top = at[1]
            content.getLocationInWindow(at)
            return (at[1] + content.height - top + 10.dpToPx()).coerceAtLeast(16.dpToPx())
        }
        val bars = ViewCompat.getRootWindowInsets(content)?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        return bars + 16.dpToPx()
    }

    /** Longer for whoever has asked Android for more time to act. */
    private fun shownFor(context: Context): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return SHOWN_MS.toLong()
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        return (manager?.getRecommendedTimeoutMillis(
            SHOWN_MS, AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS
        ) ?: SHOWN_MS).toLong()
    }

    private fun build(activity: Activity, message: String, onUndo: () -> Unit): View = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = 52.dpToPx()
        elevation = 6.dpToPx().toFloat()
        setPadding(18.dpToPx(), 0, 6.dpToPx(), 0)
        background = GradientDrawable().apply {
            cornerRadius = 26.dpToPx().toFloat()
            setColor(Color.rgb(0x2B, 0x2C, 0x30))
        }
        isClickable = true
        setOnClickListener { dismiss() }
        addView(TextView(activity).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextSmall)
            setShadowLayer(0f, 0f, 0f, 0)
            setTextColor(Color.WHITE)
            textSize = 14f
            text = message
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 8.dpToPx(), 8.dpToPx(), 8.dpToPx())
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(TextView(activity).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextSmallBold)
            setShadowLayer(0f, 0f, 0f, 0)
            setTextColor(Constants.Accent.color(Prefs.shared(activity).accent))
            textSize = 15f
            text = activity.getString(R.string.undo)
            gravity = Gravity.CENTER
            minHeight = 48.dpToPx()
            minWidth = 48.dpToPx()
            setPadding(14.dpToPx(), 0, 14.dpToPx(), 0)
            val outValue = TypedValue()
            activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            setBackgroundResource(outValue.resourceId)
            setOnClickListener {
                it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                onUndo()
            }
        })
    }
}
