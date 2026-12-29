package app.olauncher.ui

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.TextViewCompat
import app.olauncher.R
import app.olauncher.data.AppControl
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.AppGuard
import app.olauncher.helper.DeviceAuth
import app.olauncher.helper.dpToPx
import app.olauncher.helper.haptic
import app.olauncher.helper.hideStatusBar
import app.olauncher.helper.isSystemAnimationsDisabled
import java.util.Date

/**
 * The screen between a tap and an app with rules: blocked by focus or a schedule (opens anyway
 * only after a long wait), its daily limit reached (a few more minutes after a wait), a pause
 * to breathe before it opens, then the phone's lock if it asks for one. "Better not" is always
 * there and goes back home.
 */
object GateScreen {

    private var current: Dialog? = null

    /**
     * Works out the steps for [pkg], then shows them; [onOpen] opens it. Only a daily limit
     * needs today's usage to decide what to show, and reading it takes a moment: without one
     * the gate is there at once, and the "used today" line is filled in when it is known.
     */
    fun show(activity: Activity, label: String, pkg: String, onOpen: () -> Unit) {
        dismiss()
        val appContext = activity.applicationContext
        val main = Handler(Looper.getMainLooper())
        if (AppControl(appContext).rule(pkg).limit <= 0) {
            val flow = Flow(activity, label, AppGuard.check(appContext, pkg, withUsage = false), onOpen)
            flow.start()
            // Nothing on screen (a lock only, or no step left): nothing to fill in
            if (!flow.showing) return
            Thread {
                val used = AppGuard.usedMinutesToday(appContext, pkg)
                main.post { flow.usedKnown(used) }
            }.start()
            return
        }
        Thread {
            val check = AppGuard.check(appContext, pkg)
            main.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                Flow(activity, label, check, onOpen).start()
            }
        }.start()
    }

    /** The launcher went to the background: the gate goes too, and the app stays closed. */
    fun dismiss() {
        current?.dismiss()
        current = null
    }

    private class Flow(
        private val activity: Activity,
        private val label: String,
        private val check: AppGuard.Check,
        private val onOpen: () -> Unit,
    ) {
        private val control = AppControl(activity)
        private val accent = Constants.Accent.color(Prefs(activity).accent)
        private val handler = Handler(Looper.getMainLooper())
        private var dialog: Dialog? = null
        private var tick: Runnable? = null
        private var waited = false
        private var usedMinutes = check.usedMinutes

        private lateinit var message: TextView
        private lateinit var count: CountView
        private lateinit var hint: TextView
        private lateinit var stats: TextView
        private lateinit var primary: TextView
        private lateinit var secondary: TextView
        private lateinit var breath: BreathView

        val showing: Boolean get() = dialog != null

        /** Today's minutes arrived after the screen was shown. */
        fun usedKnown(minutes: Int) {
            usedMinutes = minutes
            if (dialog != null && ::stats.isInitialized) stats.text = statsText()
        }

        fun start() {
            when {
                check.blockedBy != null -> blockStep(check.blockedBy)
                else -> afterBlock()
            }
        }

        private fun afterBlock() = when {
            check.limitReached -> limitStep()
            check.limitUncounted && !control.limitWarned(check.pkg) -> uncountedStep()
            check.rule.pause > 0 && !waited -> pauseStep()
            else -> finish()
        }

        // ------------------------------------------------------------ steps

        private fun blockStep(block: AppGuard.Block) {
            val until = DateFormat.getTimeFormat(activity).format(Date(block.until))
            val text = when (block) {
                is AppGuard.Block.Focus -> activity.getString(R.string.gate_blocked_focus, until)
                is AppGuard.Block.Schedule -> activity.getString(
                    R.string.gate_blocked_schedule, block.name.ifBlank { activity.getString(R.string.schedule_default_name) }, until
                )
            }
            if (block.strict) {
                showStep(text, null, activity.getString(R.string.gate_back), 0) {}
                count.ready = false
                count.value = until
                count.say(activity.getString(R.string.gate_blocked_until, until))
                hint.text = activity.getString(R.string.gate_blocked_until, until)
                return
            }
            showStep(text, activity.getString(R.string.gate_open_anyway), activity.getString(R.string.gate_back),
                AppControl.BLOCK_WAIT_SECONDS) {
                waited = true
                afterBlock()
            }
        }

        private fun limitStep() {
            showStep(
                activity.getString(R.string.gate_limit_reached, check.rule.limit),
                activity.getString(R.string.gate_more_minutes, AppControl.EXTRA_MINUTES),
                activity.getString(R.string.gate_close),
                AppControl.EXTRA_WAIT_SECONDS,
            ) {
                control.addExtraMinutes(check.pkg, AppControl.EXTRA_MINUTES)
                waited = true
                finish()
            }
        }

        /** Its limit is not being counted: said once a day, with the way to fix it. No wait. */
        private fun uncountedStep() {
            val limit = ControlUi.minutesLabel(activity, check.rule.limit)
            val go = {
                control.countLimitWarning(check.pkg)
                afterBlock()
            }
            showStep(
                activity.getString(R.string.gate_limit_unknown, limit),
                activity.getString(R.string.gate_open),
                activity.getString(R.string.gate_give_access),
                0,
                onSecondary = {
                    close()
                    ControlUi.openUsageAccess(activity)
                },
                onPrimary = go,
            )
            count.ready = false
            count.value = limit
            count.say(limit)
            hint.text = ""
        }

        private fun pauseStep() {
            showStep(
                activity.getString(R.string.gate_pause_message),
                activity.getString(R.string.gate_open),
                activity.getString(R.string.gate_better_not),
                check.rule.pause,
            ) {
                waited = true
                finish()
            }
        }

        /** Past every step: the phone's lock if asked for, then the app. */
        private fun finish() {
            close()
            if (check.rule.lock) DeviceAuth.authenticate(activity, activity.getString(R.string.auth_title, label)) { onOpen() }
            else onOpen()
        }

        private fun skip() {
            control.countSkip(check.pkg)
            close()
        }

        private fun close() {
            tick?.let { handler.removeCallbacks(it) }
            tick = null
            if (::breath.isInitialized) breath.stop()
            dialog?.setOnCancelListener(null)
            dialog?.dismiss()
            if (current === dialog) current = null
            dialog = null
        }

        // ------------------------------------------------------------ the screen

        /** One step on the screen; with no [primaryText] there is only the way back. */
        private fun showStep(
            text: String, primaryText: String?, secondaryText: String, seconds: Int,
            onSecondary: () -> Unit = { skip() },
            onPrimary: () -> Unit,
        ) {
            if (dialog == null) build()
            message.text = text
            primary.visibility = if (primaryText == null) View.GONE else View.VISIBLE
            primary.text = primaryText.orEmpty()
            secondary.text = secondaryText
            secondary.setOnClickListener { it.haptic(HapticFeedbackConstants.VIRTUAL_KEY); onSecondary() }
            primary.setOnClickListener {
                if (!primary.isEnabled) return@setOnClickListener
                it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                onPrimary()
            }
            if (primaryText == null) {
                tick?.let { handler.removeCallbacks(it) }
                tick = null
                return
            }
            countDown(seconds)
        }

        private fun countDown(seconds: Int) {
            tick?.let { handler.removeCallbacks(it) }
            var left = seconds
            setReady(false)
            val runnable = object : Runnable {
                override fun run() {
                    if (left <= 0) {
                        count.ready = true
                        count.say(activity.getString(R.string.gate_ready))
                        hint.text = activity.getString(R.string.gate_ready)
                        setReady(true)
                        return
                    }
                    count.ready = false
                    count.value = left.toString()
                    if (CountView.worthSaying(left, seconds))
                        count.say(activity.resources.getQuantityString(R.plurals.gate_seconds_left, left, left))
                    hint.text = activity.getString(if ((seconds - left) / BREATH_SECONDS % 2 == 0) R.string.gate_breathe_in else R.string.gate_breathe_out)
                    left--
                    handler.postDelayed(this, 1000)
                }
            }
            tick = runnable
            runnable.run()
        }

        private fun setReady(ready: Boolean) {
            primary.isEnabled = ready
            // Waiting it is a quiet grey button that can still be read; ready it takes the accent
            primary.setTextColor(if (ready) Color.rgb(0x20, 0x21, 0x24) else Color.argb(0xB3, 0xFF, 0xFF, 0xFF))
            (primary.background as? GradientDrawable)?.setColor(if (ready) accent else Color.argb(0x24, 0xFF, 0xFF, 0xFF))
        }

        private fun build() {
            val d = Dialog(activity, R.style.GateTheme)
            d.requestWindowFeature(Window.FEATURE_NO_TITLE)
            // Sideways there is little height: the circle keeps what the margins give up
            val short = activity.resources.configuration.screenHeightDp < 480
            val side = 32.dpToPx()
            val top = (if (short) 12 else 48).dpToPx()
            val bottom = (if (short) 8 else 24).dpToPx()
            val root = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(side, top, side, bottom)
            }
            // The colour reaches every edge of the display; what is written keeps clear of the bars
            ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                view.setPadding(side + bars.left, top + bars.top, side + bars.right, bottom + bars.bottom)
                insets
            }
            root.addView(text(R.style.TextLarge, label).apply {
                textSize = 30f
                gravity = Gravity.CENTER
            })
            message = text(R.style.TextSmall, "").apply {
                textSize = 16f
                alpha = 0.8f
                gravity = Gravity.CENTER
                setPadding(0, 14.dpToPx(), 0, 0)
            }
            root.addView(message)

            val circle = FrameLayout(activity)
            breath = BreathView(activity, accent)
            circle.addView(breath, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            count = CountView(activity, text(R.style.TextLarge, ""), 76f, room = 0.5f)
            circle.addView(count, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            root.addView(circle, LinearLayout.LayoutParams(0, 0, 1f).apply {
                width = ViewGroup.LayoutParams.MATCH_PARENT
                topMargin = 24.dpToPx()
                bottomMargin = 8.dpToPx()
            })
            hint = text(R.style.TextSmall, "").apply {
                textSize = 15f
                alpha = 0.7f
                gravity = Gravity.CENTER
            }
            root.addView(hint)
            stats = text(R.style.TextSmall, statsText()).apply {
                textSize = 13f
                alpha = 0.55f
                gravity = Gravity.CENTER
                setPadding(0, 10.dpToPx(), 0, (if (short) 8 else 28).dpToPx())
            }
            root.addView(stats)

            primary = text(R.style.TextSmallBold, "").apply {
                gravity = Gravity.CENTER
                textSize = 16f
                setTextColor(Color.rgb(0x20, 0x21, 0x24))
                minHeight = 52.dpToPx()
                background = GradientDrawable().apply {
                    cornerRadius = 26.dpToPx().toFloat()
                    setColor(accent)
                }
            }
            root.addView(primary, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            secondary = text(R.style.TextSmallBold, "").apply {
                gravity = Gravity.CENTER
                textSize = 16f
                minHeight = 52.dpToPx()
                val outValue = TypedValue()
                activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                setBackgroundResource(outValue.resourceId)
            }
            root.addView(secondary, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = 8.dpToPx()
            })

            d.setContentView(root)
            d.setCancelable(true)
            d.setOnCancelListener { skip() }
            d.window?.apply {
                WindowCompat.setDecorFitsSystemWindows(this, false)
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            d.show()
            if (!Prefs(activity).showStatusBar) d.window?.hideStatusBar()
            if (!activity.isSystemAnimationsDisabled()) breath.start()
            dialog = d
            current = d
        }

        private fun statsText(): String {
            val opens = activity.resources.getQuantityString(R.plurals.gate_opens_today, check.opensToday, check.opensToday)
            return if (usedMinutes >= 0) activity.getString(R.string.gate_stats_used, usedMinutes, opens)
            else activity.getString(R.string.gate_stats_opens, opens)
        }

        private fun text(style: Int, value: String) = TextView(activity).apply {
            TextViewCompat.setTextAppearance(this, style)
            setTextColor(Color.WHITE)
            // The gate is a screen of its own: no wallpaper behind, no shadow under the text
            setShadowLayer(0f, 0f, 0f, 0)
            text = value
        }
    }

    /** A circle that grows and shrinks slowly, to breathe with. */
    private class BreathView(context: Context, tint: Int) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint; alpha = 0x30 }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            style = Paint.Style.STROKE
            strokeWidth = 3.dpToPx().toFloat()
        }
        private var phase = 0.5f
        private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = BREATH_SECONDS * 1000L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
        }

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun start() = animator.start()
        fun stop() = animator.cancel()

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val max = minOf(width, height) / 2f - ring.strokeWidth
            if (max <= 0) return
            val r = max * (0.55f + 0.45f * phase)
            canvas.drawCircle(width / 2f, height / 2f, r, fill)
            canvas.drawCircle(width / 2f, height / 2f, r, ring)
        }
    }

    private const val BREATH_SECONDS = 4
}

/**
 * A big countdown number drawn by hand. A TextView whose text changed every second would send an accessibility
 * event every second, so the window would never be quiet: screen readers get flooded and UI tools that wait for
 * a quiet moment never get one. Here the number only redraws, and what is spoken ([say]) changes now and then.
 * [room] is the part of the view's shorter side it may fill: anything longer is drawn smaller to fit.
 */
internal class CountView(context: Context, like: TextView, sizeSp: Float, private val room: Float = 1f) : View(context) {
    private val fullSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, context.resources.displayMetrics)
    private val check by lazy { Glyphs.icon(context, R.drawable.ic_check, like.currentTextColor, 24) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = like.currentTextColor
        typeface = like.typeface
        textAlign = Paint.Align.CENTER
        textSize = fullSize
        // Digits of one width: the number does not shift as it counts
        fontFeatureSettings = "tnum"
    }

    var value: String = ""
        set(v) {
            if (field == v) return
            field = v
            invalidate()
        }

    /** The wait is over: a tick in place of the number. */
    var ready = false
        set(v) {
            if (field == v) return
            field = v
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun say(text: String) {
        if (contentDescription?.toString() != text) contentDescription = text
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val fm = paint.fontMetrics
        val h = (fm.descent - fm.ascent).toInt() + paddingTop + paddingBottom
        val w = paint.measureText(value).toInt() + paddingLeft + paddingRight
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val cy = paddingTop + (height - paddingTop - paddingBottom) / 2f
        val most = if (room < 1f) minOf(width, height) * room else width.toFloat()
        if (ready) {
            val half = minOf(fullSize * 0.6f, most / 2f).toInt()
            check?.setBounds(width / 2 - half, cy.toInt() - half, width / 2 + half, cy.toInt() + half)
            check?.draw(canvas)
            return
        }
        paint.textSize = fullSize
        val wide = paint.measureText(value)
        if (wide > most && wide > 0) paint.textSize = fullSize * most / wide
        if (paint.textSize > most) paint.textSize = most
        val fm = paint.fontMetrics
        canvas.drawText(value, width / 2f, cy - (fm.ascent + fm.descent) / 2f, paint)
    }

    companion object {
        /** Speak the time left at the start and every ten seconds, not every second. */
        fun worthSaying(left: Int, total: Int) = left == total || left % 10 == 0
    }
}
