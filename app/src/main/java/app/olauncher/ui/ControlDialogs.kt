package app.olauncher.ui

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.icu.text.DateFormatSymbols
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.provider.Settings
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.annotation.DrawableRes
import androidx.core.widget.TextViewCompat
import app.olauncher.R
import app.olauncher.data.AppControl
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.AppGuard
import app.olauncher.helper.DeviceAuth
import app.olauncher.helper.OlDialog
import app.olauncher.helper.createDialog
import app.olauncher.helper.dpToPx
import app.olauncher.helper.haptic
import app.olauncher.helper.showToast
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Small building blocks shared by the app-control sheets. */
internal object ControlUi {

    /** A blurred sheet: a title, a body that can be rebuilt, and a footer of buttons. */
    class Sheet(val context: Context, title: String) {
        val dialog = OlDialog(context)
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        private val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(16.dpToPx(), 2.dpToPx(), 16.dpToPx(), 8.dpToPx())
        }
        private val header = ControlUi.text(context, R.style.TextLarge, title).apply {
            setPadding(24.dpToPx(), 22.dpToPx(), 20.dpToPx(), 6.dpToPx())
        }

        /** Run when the sheet is in front again: back from Android's settings or from a sheet over it. */
        var onReturn: (() -> Unit)? = null

        init {
            body.setPadding(24.dpToPx(), 0, 20.dpToPx(), 0)
        }

        fun button(label: String, onClick: () -> Unit): TextView =
            ControlUi.text(context, R.style.TextSmallBold, label).apply {
                minHeight = 48.dpToPx()
                minWidth = 48.dpToPx()
                gravity = Gravity.CENTER
                setPadding(12.dpToPx(), 0, 12.dpToPx(), 0)
                setOnClickListener {
                    it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                    onClick()
                }
                footer.addView(this)
            }

        /**
         * For a sheet that holds something being made: a tap outside does not close it, and going
         * back asks first when [changed] says there is something to lose.
         */
        fun keepUntilDone(changed: () -> Boolean) {
            dialog.setCanceledOnTouchOutside(false)
            dialog.holdsWork = changed
            dialog.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!changed()) {
                        dialog.dismiss()
                        return
                    }
                    context.createDialog(
                        R.string.discard_title, R.string.discard, message = R.string.discard_message,
                        neutral = R.string.keep_editing, onAction = { dialog.dismiss() },
                    ).showRespectingStatusBar()
                }
            })
        }

        fun show() {
            val scroll = MaxHeightScrollView(context).apply {
                addView(body, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            dialog.setView(pinnedSheet(context, header, scroll, footer))
            dialog.showRespectingStatusBar()
            var away = false
            scroll.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
                if (focused && away) onReturn?.invoke()
                away = !focused
            }
        }
    }

    fun text(context: Context, style: Int, value: CharSequence) = TextView(context).apply {
        TextViewCompat.setTextAppearance(this, style)
        text = value
    }

    fun section(context: Context, title: String) = text(context, R.style.TextSmall, title).apply {
        alpha = 0.6f
        textSize = 12f
        setPadding(0, 14.dpToPx(), 0, 4.dpToPx())
    }

    fun hint(context: Context, value: String) = text(context, R.style.TextSmall, value).apply {
        alpha = 0.6f
        textSize = 13f
        setPadding(0, 2.dpToPx(), 0, 8.dpToPx())
    }

    /** Label (and an optional line under it) on the left, value on the right. */
    fun row(
        context: Context, label: String, value: String, sub: String? = null, tint: Int? = null,
        /** A small icon in place of a value: an arrow, a plus. */
        @DrawableRes icon: Int = 0,
        onTap: () -> Unit,
    ) =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = 48.dpToPx()
            val outValue = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            setBackgroundResource(outValue.resourceId)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(context, R.style.TextSmall, label).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                })
                if (!sub.isNullOrBlank()) addView(text(context, R.style.TextSmall, sub).apply {
                    alpha = 0.55f
                    textSize = 12f
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(text(context, R.style.TextSmallBold, value).apply {
                setPadding(12.dpToPx(), 0, 4.dpToPx(), 0)
                tint?.let { setTextColor(it) }
                if (icon != 0) setIcons(end = Glyphs.icon(context, icon, tint ?: currentTextColor, 20), gapDp = 0)
            })
            contentDescription = listOf(label, sub, value).filterNot { it.isNullOrBlank() }.joinToString(", ")
            setOnClickListener {
                it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                onTap()
            }
        }

    fun yesNo(context: Context, on: Boolean) = context.getString(if (on) R.string.on else R.string.off)

    fun accent(context: Context) = Constants.Accent.color(Prefs(context).accent)

    fun pauseLabel(context: Context, seconds: Int) =
        if (seconds == 0) context.getString(R.string.control_pause_none) else context.getString(R.string.control_seconds, seconds)

    fun limitLabel(context: Context, minutes: Int) =
        if (minutes == 0) context.getString(R.string.control_limit_none) else minutesLabel(context, minutes)

    fun minutesLabel(context: Context, minutes: Int): String =
        if (minutes >= 60 && minutes % 60 == 0) context.getString(R.string.control_hours, minutes / 60)
        else if (minutes > 60) context.getString(R.string.control_hours_minutes, minutes / 60, minutes % 60)
        else context.getString(R.string.control_minutes, minutes)

    fun timeOfDay(context: Context, minuteOfDay: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
            set(Calendar.MINUTE, minuteOfDay % 60)
        }
        return DateFormat.getTimeFormat(context).format(cal.time)
    }

    fun clock(context: Context, millis: Long): String = DateFormat.getTimeFormat(context).format(Date(millis))

    /** Short names, Monday first: "lun", "mar"… */
    fun weekdayNames(width: Int): List<String> {
        val names = DateFormatSymbols.getInstance(Locale.getDefault())
            .getWeekdays(DateFormatSymbols.FORMAT, width)
        // Calendar order is Sunday first (index 1)
        return (0 until 7).map { i -> names[(i + 1) % 7 + 1].trimEnd('.') }
    }

    fun daysLabel(context: Context, days: Int): String = when (days) {
        AppControl.EVERY_DAY -> context.getString(R.string.schedule_every_day)
        AppControl.WEEKDAYS -> context.getString(R.string.schedule_weekdays)
        0b1100000 -> context.getString(R.string.schedule_weekend)
        0 -> context.getString(R.string.schedule_no_days)
        else -> weekdayNames(DateFormatSymbols.ABBREVIATED).filterIndexed { i, _ -> (days and (1 shl i)) != 0 }.joinToString(", ")
    }

    fun scheduleSummary(context: Context, s: AppControl.Schedule) =
        context.getString(R.string.schedule_summary, daysLabel(context, s.days), timeOfDay(context, s.start), timeOfDay(context, s.end))

    fun ruleSummary(context: Context, rule: AppControl.Rule): String = listOfNotNull(
        rule.pause.takeIf { it > 0 }?.let { context.getString(R.string.control_summary_pause, it) },
        rule.limit.takeIf { it > 0 }?.let { context.getString(R.string.control_summary_limit, minutesLabel(context, it)) },
        context.getString(R.string.control_summary_lock).takeIf { rule.lock },
        context.getString(R.string.control_summary_schedules).takeIf { rule.distracting },
    ).joinToString(" · ")

    fun openUsageAccess(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            e.printStackTrace()
            context.showToast(context.getString(R.string.control_usage_unavailable))
        }
    }

    /** The label of [pkg] as the launcher shows it, or the package name. */
    fun appLabel(context: Context, pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }
}

/**
 * Self-protection: loosening a rule waits a minute first, so a moment of temptation passes.
 * Off in the control sheet (which itself waits). Tightening never waits.
 */
object ProtectWait {

    fun confirm(context: Context, what: String, onConfirm: () -> Unit) {
        if (!AppControl(context).protection) {
            onConfirm()
            return
        }
        val sheet = ControlUi.Sheet(context, context.getString(R.string.protect_title))
        // A minute half waited is not lost to a stray tap; back or Cancel leave
        sheet.dialog.setCanceledOnTouchOutside(false)
        sheet.body.addView(ControlUi.hint(context, context.getString(R.string.protect_message, what, AppControl.PROTECT_SECONDS)))
        val count = CountView(context, ControlUi.text(context, R.style.TextLarge, ""), 44f).apply {
            setPadding(0, 18.dpToPx(), 0, 18.dpToPx())
        }
        sheet.body.addView(count, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val handler = Handler(Looper.getMainLooper())
        sheet.button(context.getString(R.string.cancel)) { sheet.dialog.dismiss() }
        val ok = sheet.button(context.getString(R.string.protect_confirm)) {}
        ok.isEnabled = false
        ok.alpha = 0.6f
        ok.setOnClickListener {
            if (!ok.isEnabled) return@setOnClickListener
            it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
            sheet.dialog.dismiss()
            onConfirm()
        }
        var left = AppControl.PROTECT_SECONDS
        val tick = object : Runnable {
            override fun run() {
                if (left <= 0) {
                    count.ready = true
                    count.say(context.getString(R.string.protect_ready))
                    ok.isEnabled = true
                    ok.alpha = 1f
                    ok.setTextColor(ControlUi.accent(context))
                    return
                }
                count.value = left.toString()
                if (CountView.worthSaying(left, AppControl.PROTECT_SECONDS))
                    count.say(context.resources.getQuantityString(R.plurals.gate_seconds_left, left, left))
                left--
                handler.postDelayed(this, 1000)
            }
        }
        sheet.dialog.setOnDismissListener { handler.removeCallbacks(tick) }
        tick.run()
        sheet.show()
    }
}

/** The rules of one app: pause, daily limit, the phone's lock, schedules and focus. */
object AppRulesDialog {

    fun show(context: Context, label: String, pkg: String, onChanged: () -> Unit = {}) {
        val control = AppControl(context)
        val sheet = ControlUi.Sheet(context, context.getString(R.string.control_app_title, label))
        val main = Handler(Looper.getMainLooper())
        var used = -2 // -2 still counting, -1 no usage access

        fun save(old: AppControl.Rule, new: AppControl.Rule, refresh: () -> Unit) {
            val apply = {
                control.setRule(pkg, new)
                onChanged()
                refresh()
            }
            when {
                !old.loosenedBy(new) -> apply()
                old.lock && context is Activity -> DeviceAuth.authenticate(context, context.getString(R.string.auth_change_title, label)) {
                    ProtectWait.confirm(context, context.getString(R.string.protect_what_rule, label), apply)
                }
                else -> ProtectWait.confirm(context, context.getString(R.string.protect_what_rule, label), apply)
            }
        }

        lateinit var refresh: () -> Unit
        refresh = {
            sheet.body.removeAllViews()
            val rule = control.rule(pkg)
            sheet.body.addView(ControlUi.hint(context, context.getString(R.string.control_app_hint)))

            sheet.body.addView(ControlUi.row(context, context.getString(R.string.control_pause), ControlUi.pauseLabel(context, rule.pause),
                context.getString(R.string.control_pause_sub)) {
                OptionChooser.show(context, R.string.control_pause, AppControl.PAUSES.map { OptionChooser.Option(ControlUi.pauseLabel(context, it)) },
                    AppControl.PAUSES.indexOf(rule.pause)) { i -> save(rule, rule.copy(pause = AppControl.PAUSES[i]), refresh) }
            })

            val usageLine = when {
                rule.limit == 0 -> context.getString(R.string.control_limit_sub)
                used == -1 -> context.getString(R.string.control_limit_needs_usage)
                used >= 0 -> {
                    val left = (rule.limit + control.extraMinutes(pkg) - used).coerceAtLeast(0)
                    context.getString(R.string.control_limit_today, ControlUi.minutesLabel(context, used), ControlUi.minutesLabel(context, left))
                }
                else -> null
            }
            sheet.body.addView(ControlUi.row(context, context.getString(R.string.control_limit), ControlUi.limitLabel(context, rule.limit), usageLine) {
                // Without access a limit can still be taken off, but not set: nothing would count it
                if (!AppGuard.hasUsageAccess(context) && rule.limit == 0) {
                    context.showToast(context.getString(R.string.control_limit_grant))
                    ControlUi.openUsageAccess(context)
                    return@row
                }
                if (!AppGuard.hasUsageAccess(context)) {
                    HomeAppMenu.showActions(context, context.getString(R.string.control_limits_off), listOf(
                        MenuAction(context.getString(R.string.gate_give_access)) { ControlUi.openUsageAccess(context) },
                        MenuAction(context.getString(R.string.control_limit_none)) { save(rule, rule.copy(limit = 0), refresh) },
                    ))
                    return@row
                }
                OptionChooser.show(context, R.string.control_limit, AppControl.LIMITS.map { OptionChooser.Option(ControlUi.limitLabel(context, it)) },
                    AppControl.LIMITS.indexOf(rule.limit).coerceAtLeast(0)) { i -> save(rule, rule.copy(limit = AppControl.LIMITS[i]), refresh) }
            })

            sheet.body.addView(ControlUi.row(context, context.getString(R.string.control_lock), ControlUi.yesNo(context, rule.lock),
                context.getString(if (DeviceAuth.isAvailable(context)) R.string.control_lock_sub else R.string.control_lock_no_screen_lock)) {
                if (!rule.lock && !DeviceAuth.isAvailable(context)) {
                    context.showToast(context.getString(R.string.control_lock_no_screen_lock))
                    return@row
                }
                save(rule, rule.copy(lock = !rule.lock), refresh)
            })

            sheet.body.addView(ControlUi.row(context, context.getString(R.string.control_schedules_block), ControlUi.yesNo(context, rule.distracting),
                context.getString(R.string.control_schedules_block_sub)) {
                save(rule, rule.copy(distracting = !rule.distracting), refresh)
            })

            val allowed = pkg in AppGuard.focusAllowed(context, control)
            sheet.body.addView(ControlUi.row(context, context.getString(R.string.control_focus_allowed), ControlUi.yesNo(context, allowed),
                context.getString(R.string.control_focus_allowed_sub)) {
                val now = AppGuard.focusAllowed(context, control)
                val change = {
                    control.focusAllowed = if (allowed) now - pkg else now + pkg
                    onChanged()
                    refresh()
                }
                // Letting one more app through during a focus session is loosening it
                if (!allowed && control.focusUntil > 0) ProtectWait.confirm(context, context.getString(R.string.protect_what_focus_app, label), change)
                else change()
            })
        }
        refresh()
        sheet.button(context.getString(R.string.close)) { sheet.dialog.dismiss() }
        sheet.show()

        val appContext = context.applicationContext
        val readUsed = {
            Thread {
                val minutes = AppGuard.usedMinutesToday(appContext, pkg)
                main.post {
                    val changed = used != minutes
                    used = minutes
                    if (changed && sheet.dialog.isShowing) refresh()
                }
            }.start()
        }
        readUsed()
        // Access may have just been given in Android's settings
        sheet.onReturn = { if (used < 0) readUsed() }
    }
}

/** Everything about app control in one sheet: focus, schedules, the apps with rules, protection. */
object ControlDialog {

    fun show(context: Context, onChanged: () -> Unit = {}) {
        val control = AppControl(context)
        val sheet = ControlUi.Sheet(context, context.getString(R.string.control_title))
        val accent = ControlUi.accent(context)

        lateinit var refresh: () -> Unit
        refresh = {
            sheet.body.removeAllViews()
            sheet.body.addView(ControlUi.hint(context, context.getString(R.string.control_hint)))
            val usage = AppGuard.hasUsageAccess(context)
            if (!usage && control.rules().values.any { it.limit > 0 }) sheet.body.addView(ControlUi.row(
                context, context.getString(R.string.control_limits_off), context.getString(R.string.gate_give_access),
                context.getString(R.string.control_limits_off_sub), tint = accent,
            ) { ControlUi.openUsageAccess(context) })

            // Focus
            sheet.body.addView(ControlUi.section(context, context.getString(R.string.focus_section)))
            val until = control.focusUntil
            sheet.body.addView(ControlUi.row(
                context, context.getString(R.string.focus_mode),
                if (until > 0) context.getString(R.string.focus_until, ControlUi.clock(context, until)) else context.getString(R.string.focus_start),
                context.getString(R.string.focus_sub), tint = accent,
            ) {
                if (control.focusUntil > 0) ProtectWait.confirm(context, context.getString(R.string.protect_what_end_focus)) {
                    control.focusUntil = 0
                    onChanged()
                    refresh()
                } else startFocus(context) {
                    onChanged()
                    refresh()
                }
            })
            val allowed = AppGuard.focusAllowed(context, control)
            sheet.body.addView(ControlUi.row(context, context.getString(R.string.focus_allowed_apps),
                context.resources.getQuantityString(R.plurals.control_apps_count, allowed.size, allowed.size)) {
                AppPicker.show(context, context.getString(R.string.focus_allowed_apps), allowed) { picked ->
                    val apply = {
                        control.focusAllowed = picked
                        onChanged()
                        refresh()
                    }
                    if (control.focusUntil > 0 && !allowed.containsAll(picked))
                        ProtectWait.confirm(context, context.getString(R.string.protect_what_focus_apps), apply)
                    else apply()
                }
            })

            // Schedules
            sheet.body.addView(ControlUi.section(context, context.getString(R.string.schedule_section)))
            val schedules = control.schedules()
            if (schedules.isEmpty()) sheet.body.addView(ControlUi.hint(context, context.getString(R.string.schedule_empty)))
            schedules.forEach { s ->
                val name = s.name.ifBlank { context.getString(R.string.schedule_default_name) }
                val active = control.activeSchedule()?.id == s.id
                sheet.body.addView(ControlUi.row(
                    context, name,
                    context.getString(when {
                        !s.enabled -> R.string.off
                        active -> R.string.schedule_active
                        else -> R.string.on
                    }),
                    ControlUi.scheduleSummary(context, s) + if (s.strict) " · " + context.getString(R.string.schedule_strict_short) else "",
                    tint = if (active) accent else null,
                ) {
                    ScheduleEditor.show(context, s) {
                        onChanged()
                        refresh()
                    }
                })
            }
            sheet.body.addView(ControlUi.row(context, context.getString(R.string.schedule_add), "", tint = accent, icon = R.drawable.ic_plus) {
                ScheduleEditor.show(context, null) {
                    onChanged()
                    refresh()
                }
            })
            val blocked = control.rules().count { it.value.distracting }
            sheet.body.addView(ControlUi.hint(context,
                if (blocked == 0) context.getString(R.string.schedule_no_apps)
                else context.resources.getQuantityString(R.plurals.schedule_apps_blocked, blocked, blocked)))

            // Apps with rules
            sheet.body.addView(ControlUi.section(context, context.getString(R.string.control_apps_section)))
            val rules = control.rules().toList().map { (pkg, rule) -> Triple(pkg, ControlUi.appLabel(context, pkg), rule) }
                .sortedBy { it.second.lowercase() }
            if (rules.isEmpty()) sheet.body.addView(ControlUi.hint(context, context.getString(R.string.control_apps_empty)))
            rules.forEach { (pkg, label, rule) ->
                sheet.body.addView(ControlUi.row(context, label, "", ControlUi.ruleSummary(context, rule), icon = R.drawable.ic_chevron_right) {
                    AppRulesDialog.show(context, label, pkg) {
                        onChanged()
                        refresh()
                    }
                })
            }
            sheet.body.addView(ControlUi.row(context, context.getString(R.string.control_add_app), "", tint = accent, icon = R.drawable.ic_plus) {
                AppPicker.showSingle(context, context.getString(R.string.control_add_app)) { pkg, label ->
                    AppRulesDialog.show(context, label, pkg) {
                        onChanged()
                        refresh()
                    }
                }
            })

            // Protection and permissions
            sheet.body.addView(ControlUi.section(context, context.getString(R.string.protect_section)))
            sheet.body.addView(ControlUi.row(context, context.getString(R.string.protect_setting), ControlUi.yesNo(context, control.protection),
                context.getString(R.string.protect_setting_sub, AppControl.PROTECT_SECONDS)) {
                if (control.protection) ProtectWait.confirm(context, context.getString(R.string.protect_what_off)) {
                    control.protection = false
                    refresh()
                } else {
                    control.protection = true
                    refresh()
                }
            })
            sheet.body.addView(ControlUi.row(context, context.getString(R.string.control_usage_access),
                context.getString(if (usage) R.string.control_usage_granted else R.string.control_usage_grant),
                context.getString(R.string.control_usage_sub), tint = if (usage) null else accent) {
                ControlUi.openUsageAccess(context)
            })
            sheet.body.addView(ControlUi.hint(context, context.getString(R.string.control_limits_note)))
        }
        refresh()
        var access = AppGuard.hasUsageAccess(context)
        sheet.onReturn = {
            val now = AppGuard.hasUsageAccess(context)
            if (now != access) {
                access = now
                refresh()
                onChanged()
            }
        }
        sheet.button(context.getString(R.string.close)) { sheet.dialog.dismiss() }
        sheet.show()
    }

    /** Asks how long, then starts a focus session. */
    fun startFocus(context: Context, onStarted: () -> Unit) {
        val control = AppControl(context)
        val choices = AppControl.FOCUS_MINUTES
        OptionChooser.show(context, R.string.focus_how_long, choices.map { OptionChooser.Option(ControlUi.minutesLabel(context, it)) },
            -1) { i ->
            val minutes = choices[i]
            control.focusMinutes = minutes
            control.focusUntil = System.currentTimeMillis() + minutes * 60_000L
            context.showToast(context.getString(R.string.focus_started, ControlUi.clock(context, control.focusUntil)))
            onStarted()
        }
    }
}

/** Adds or edits a schedule: name, days, from and to, strict. */
object ScheduleEditor {

    fun show(context: Context, existing: AppControl.Schedule?, onChanged: () -> Unit) {
        val control = AppControl(context)
        val accent = ControlUi.accent(context)
        val sheet = ControlUi.Sheet(context, context.getString(if (existing == null) R.string.schedule_new else R.string.schedule_edit))
        var days = existing?.days ?: AppControl.WEEKDAYS
        var start = existing?.start ?: (9 * 60)
        var end = existing?.end ?: (14 * 60)
        var strict = existing?.strict ?: false
        var enabled = existing?.enabled ?: true

        val name = EditText(context).apply {
            setText(existing?.name.orEmpty())
            hint = context.getString(R.string.schedule_name_hint)
            isSingleLine = true
            contentDescription = context.getString(R.string.schedule_name)
        }
        sheet.body.addView(name)

        val dayRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 10.dpToPx(), 0, 6.dpToPx())
        }
        sheet.body.addView(dayRow)
        val narrow = ControlUi.weekdayNames(DateFormatSymbols.NARROW)
        val full = ControlUi.weekdayNames(DateFormatSymbols.WIDE)
        val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        sheet.body.addView(rows)

        lateinit var refresh: () -> Unit
        refresh = {
            dayRow.removeAllViews()
            (0 until 7).forEach { i ->
                val on = (days and (1 shl i)) != 0
                dayRow.addView(ControlUi.text(context, R.style.TextSmallBold, narrow[i]).apply {
                    gravity = Gravity.CENTER
                    if (on) setTextColor(android.graphics.Color.rgb(0x20, 0x21, 0x24))
                    // A 40 dp circle in a 48 dp target
                    background = InsetDrawable(GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        if (on) setColor(accent) else setStroke(1.dpToPx(), currentTextColor and 0x00FFFFFF or 0x66000000)
                    }, 2.dpToPx(), 4.dpToPx(), 2.dpToPx(), 4.dpToPx())
                    contentDescription = full[i]
                    isSelected = on
                    setOnClickListener {
                        it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                        days = days xor (1 shl i)
                        refresh()
                    }
                }, LinearLayout.LayoutParams(0, 48.dpToPx(), 1f))
            }
            rows.removeAllViews()
            rows.addView(ControlUi.row(context, context.getString(R.string.schedule_from), ControlUi.timeOfDay(context, start)) {
                TimePickerDialog(context, { _, h, m -> start = h * 60 + m; refresh() }, start / 60, start % 60,
                    DateFormat.is24HourFormat(context)).show()
            })
            rows.addView(ControlUi.row(context, context.getString(R.string.schedule_to), ControlUi.timeOfDay(context, end),
                if (end <= start) context.getString(R.string.schedule_next_day) else null) {
                TimePickerDialog(context, { _, h, m -> end = h * 60 + m; refresh() }, end / 60, end % 60,
                    DateFormat.is24HourFormat(context)).show()
            })
            rows.addView(ControlUi.row(context, context.getString(R.string.schedule_strict), ControlUi.yesNo(context, strict),
                context.getString(R.string.schedule_strict_sub)) {
                strict = !strict
                refresh()
            })
            if (existing != null) rows.addView(ControlUi.row(context, context.getString(R.string.schedule_enabled), ControlUi.yesNo(context, enabled)) {
                enabled = !enabled
                refresh()
            })
        }
        refresh()

        if (existing != null) sheet.button(context.getString(R.string.schedule_delete)) {
            ProtectWait.confirm(context, context.getString(R.string.protect_what_delete_schedule)) {
                control.deleteSchedule(existing.id)
                sheet.dialog.dismiss()
                onChanged()
            }
        }
        sheet.button(context.getString(R.string.cancel)) { sheet.dialog.dismiss() }
        sheet.button(context.getString(R.string.save)) {
            if (days == 0) {
                context.showToast(context.getString(R.string.schedule_pick_days))
                return@button
            }
            if (start == end) {
                context.showToast(context.getString(R.string.schedule_same_time))
                return@button
            }
            val schedule = AppControl.Schedule(
                existing?.id ?: System.currentTimeMillis(), name.text.toString().trim(), days, start, end, enabled, strict,
            )
            val save = {
                control.saveSchedule(schedule)
                sheet.dialog.dismiss()
                onChanged()
            }
            if (existing != null && looser(existing, schedule))
                ProtectWait.confirm(context, context.getString(R.string.protect_what_schedule), save)
            else save()
        }.setTextColor(accent)
        val before = listOf(name.text.toString().trim(), days, start, end, strict, enabled)
        sheet.keepUntilDone { listOf(name.text.toString().trim(), days, start, end, strict, enabled) != before }
        sheet.show()
    }

    /** True when [new] blocks less than [old] in any way (fewer days, other hours, off, not strict). */
    private fun looser(old: AppControl.Schedule, new: AppControl.Schedule): Boolean =
        (old.enabled && !new.enabled) || (old.strict && !new.strict) || ((old.days and new.days.inv()) != 0) ||
                old.start != new.start || old.end != new.end
}

/** The launchable apps of this profile, to pick one or several. */
object AppPicker {

    private data class Entry(val pkg: String, val label: String)

    private fun apps(context: Context): List<Entry> {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
        return userManager.userProfiles.flatMap { user ->
            try {
                launcherApps.getActivityList(null, user)
            } catch (e: Exception) {
                emptyList()
            }
        }.filter { it.applicationInfo.packageName != context.packageName }
            .map { Entry(it.applicationInfo.packageName, it.label.toString()) }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    fun show(context: Context, title: String, selected: Set<String>, onDone: (Set<String>) -> Unit) {
        val sheet = ControlUi.Sheet(context, title)
        val accent = ControlUi.accent(context)
        val picked = selected.toMutableSet()
        apps(context).forEach { app ->
            lateinit var tick: TextView
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = 48.dpToPx()
                val outValue = TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                setBackgroundResource(outValue.resourceId)
                addView(ControlUi.text(context, R.style.TextSmall, app.label).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                tick = ControlUi.text(context, R.style.TextSmallBold, "").apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                addView(tick)
                contentDescription = app.label
            }
            fun paint() {
                val on = app.pkg in picked
                tick.setIcons(end = if (on) Glyphs.icon(context, R.drawable.ic_check, accent, 22) else null, gapDp = 0)
                row.isSelected = on
                row.setAccessibilityDelegate(object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.isCheckable = true
                        info.isChecked = on
                    }
                })
            }
            paint()
            row.setOnClickListener {
                it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                if (!picked.remove(app.pkg)) picked.add(app.pkg)
                paint()
            }
            sheet.body.addView(row)
        }
        sheet.button(context.getString(R.string.cancel)) { sheet.dialog.dismiss() }
        sheet.button(context.getString(R.string.save)) {
            sheet.dialog.dismiss()
            onDone(picked.toSet())
        }.setTextColor(accent)
        sheet.keepUntilDone { picked != selected }
        sheet.show()
    }

    fun showSingle(context: Context, title: String, onPick: (String, String) -> Unit) {
        val sheet = ControlUi.Sheet(context, title)
        apps(context).forEach { app ->
            sheet.body.addView(ControlUi.row(context, app.label, "") {
                sheet.dialog.dismiss()
                onPick(app.pkg, app.label)
            })
        }
        sheet.button(context.getString(R.string.cancel)) { sheet.dialog.dismiss() }
        sheet.show()
    }
}
