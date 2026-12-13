package app.olauncher.ui

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.widget.TextViewCompat
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.OlDialog
import app.olauncher.helper.dpToPx
import app.olauncher.helper.hasCalendarPermission
import app.olauncher.helper.visibleCalendars

/**
 * One blurred sheet with the home-screen choices: wallpaper photo, how much to dim it,
 * night mode, and what each gesture does. Tapping a row cycles its value.
 */
object PersonalizeDialog {

    private val DIM_STEPS = listOf(0, 20, 40, 60)
    private const val MAX_HEIGHT_FRACTION = 0.8f

    fun show(
        context: Context,
        onPickPhoto: () -> Unit,
        onChanged: () -> Unit,
        onAddWidget: (() -> Unit)? = null,
        onRingEventsOn: () -> Unit = {},
    ) {
        val prefs = Prefs(context)
        val dialog = OlDialog(context)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 22.dpToPx(), 20.dpToPx(), 14.dpToPx())
        }

        list.addView(text(context, R.style.TextLarge, context.getString(R.string.personalize_home)).apply {
            setPadding(0, 0, 0, 12.dpToPx())
        })

        list.addView(section(context, R.string.appearance))
        list.addView(row(context, R.string.wallpaper, { context.getString(R.string.choose) }) {
            dialog.dismiss()
            onPickPhoto()
        })
        list.addView(row(context, R.string.dim_wallpaper, { "${prefs.wallpaperDim} %" }) {
            val next = DIM_STEPS.firstOrNull { it > prefs.wallpaperDim } ?: DIM_STEPS.first()
            prefs.wallpaperDim = next
            onChanged()
        })
        list.addView(row(context, R.string.night_mode, { onOff(context, prefs.nightMode) }) {
            prefs.nightMode = !prefs.nightMode
            onChanged()
        })
        list.addView(row(context, R.string.accent, { "● " + context.getString(Constants.Accent.NAMES[prefs.accent.coerceIn(0, Constants.Accent.NAMES.lastIndex)]) },
            tint = { Constants.Accent.color(prefs.accent) }) {
            prefs.accent = (prefs.accent + 1) % Constants.Accent.COLORS.size
            onChanged()
        })

        list.addView(section(context, R.string.home_section))
        list.addView(row(context, R.string.home_icons, { onOff(context, prefs.homeIcons) }) {
            prefs.homeIcons = !prefs.homeIcons
            onChanged()
        })
        list.addView(row(context, R.string.clock_ring, { onOff(context, prefs.clockRing) }) {
            prefs.clockRing = !prefs.clockRing
            onChanged()
        })

        list.addView(section(context, R.string.agenda_section))
        list.addView(row(context, R.string.ring_events, { onOff(context, prefs.ringEvents) }) {
            prefs.ringEvents = !prefs.ringEvents
            if (prefs.ringEvents) onRingEventsOn()
            onChanged()
        })
        lateinit var calendarsRow: LinearLayout
        calendarsRow = row(context, R.string.agenda_calendars, { calendarsLabel(context, prefs) }) {
            if (!context.hasCalendarPermission()) {
                onRingEventsOn()
                return@row
            }
            CalendarChooser.show(context) {
                onChanged()
                refreshValue(calendarsRow, calendarsLabel(context, prefs))
            }
        }
        list.addView(calendarsRow)
        list.addView(row(context, R.string.agenda_all_day_events, { onOff(context, prefs.agendaAllDay) }) {
            prefs.agendaAllDay = !prefs.agendaAllDay
            onChanged()
        })

        list.addView(section(context, R.string.drawer_section))
        list.addView(row(context, R.string.drawer_size, {
            context.getString(if (prefs.drawerSheet) R.string.drawer_size_sheet else R.string.drawer_size_full)
        }) {
            prefs.drawerSheet = !prefs.drawerSheet
        })
        list.addView(row(context, R.string.drawer_icons, { onOff(context, prefs.drawerIcons) }) {
            prefs.drawerIcons = !prefs.drawerIcons
        })
        list.addView(row(context, R.string.drawer_letters, { onOff(context, prefs.drawerLetters) }) {
            prefs.drawerLetters = !prefs.drawerLetters
        })
        list.addView(row(context, R.string.drawer_background, {
            context.getString(drawerBackgroundLabel(prefs.drawerBackground))
        }) {
            val all = Constants.DrawerBackground.ALL
            prefs.drawerBackground = all[(all.indexOf(prefs.drawerBackground) + 1) % all.size]
        })

        if (onAddWidget != null) {
            list.addView(row(context, R.string.widgets, { context.getString(R.string.add_widget) }) {
                dialog.dismiss()
                onAddWidget()
            })
        }

        list.addView(section(context, R.string.gesture_tap_to_change))
        list.addView(gestureRow(context, R.string.gesture_up, { prefs.gestureUp }, { prefs.gestureUp = it }, sideways = false, onChanged = onChanged))
        list.addView(gestureRow(context, R.string.gesture_down, { prefs.gestureDown }, { prefs.gestureDown = it }, sideways = false, onChanged = onChanged))
        list.addView(gestureRow(context, R.string.gesture_left, { prefs.gestureLeft }, { prefs.gestureLeft = it }, sideways = true, onChanged = onChanged))
        list.addView(gestureRow(context, R.string.gesture_right, { prefs.gestureRight }, { prefs.gestureRight = it }, sideways = true, onChanged = onChanged))
        list.addView(gestureRow(context, R.string.gesture_double_tap, { prefs.gestureDoubleTap }, { prefs.gestureDoubleTap = it }, sideways = false, onChanged = onChanged))

        list.addView(text(context, R.style.TextSmallBold, context.getString(R.string.close)).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            minHeight = 48.dpToPx()
            setPadding(0, 8.dpToPx(), 8.dpToPx(), 0)
            setOnClickListener { dialog.dismiss() }
        })

        // Never taller than the screen: a window that overflows the display took touches
        // a row below where its rows were drawn. Past this height the rows scroll.
        dialog.setView(MaxHeightScrollView(context).apply {
            maxHeight = (context.resources.displayMetrics.heightPixels * MAX_HEIGHT_FRACTION).toInt()
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(24.dpToPx())
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        dialog.showRespectingStatusBar()
    }

    private fun gestureRow(
        context: Context,
        @StringRes label: Int,
        get: () -> Int,
        set: (Int) -> Unit,
        sideways: Boolean,
        onChanged: () -> Unit,
    ) = row(context, label, { context.getString(gestureLabel(get())) }) {
        // "App chosen in settings" only exists for the sideways swipes
        val options = if (sideways) Constants.Gesture.ALL else Constants.Gesture.ALL - Constants.Gesture.APP
        val index = options.indexOf(get())
        set(options[(index + 1) % options.size])
        onChanged()
    }

    @StringRes
    private fun drawerBackgroundLabel(value: Int): Int = when (value) {
        Constants.DrawerBackground.GLASS -> R.string.drawer_background_glass
        Constants.DrawerBackground.CLEAR -> R.string.drawer_background_clear
        else -> R.string.drawer_background_dark
    }

    @StringRes
    fun gestureLabel(action: Int): Int = when (action) {
        Constants.Gesture.DRAWER -> R.string.gesture_drawer
        Constants.Gesture.GOOGLE -> R.string.gesture_google
        Constants.Gesture.NOTIFICATIONS -> R.string.gesture_notifications
        Constants.Gesture.LOCK -> R.string.gesture_lock
        Constants.Gesture.CAMERA -> R.string.gesture_camera
        Constants.Gesture.CALENDAR -> R.string.gesture_calendar
        Constants.Gesture.APP -> R.string.gesture_app
        else -> R.string.gesture_none
    }

    /** "Todos", "2 de 3", or "Ninguno" for the calendars the agenda shows. */
    private fun calendarsLabel(context: Context, prefs: Prefs): String {
        if (!context.hasCalendarPermission()) return context.getString(R.string.agenda_calendars_all)
        val all = context.visibleCalendars()
        val shown = all.count { it.id.toString() !in prefs.agendaHiddenCalendars }
        return when {
            all.isEmpty() || shown == all.size -> context.getString(R.string.agenda_calendars_all)
            shown == 0 -> context.getString(R.string.agenda_calendars_none)
            else -> context.getString(R.string.agenda_calendars_some, shown, all.size)
        }
    }

    /** Sets the value text of a row made by [row]. */
    private fun refreshValue(row: LinearLayout, value: String) {
        (row.getChildAt(1) as? TextView)?.text = value
    }

    private fun onOff(context: Context, on: Boolean) =
        context.getString(if (on) R.string.on else R.string.off)

    private fun section(context: Context, @StringRes title: Int) =
        text(context, R.style.TextSmall, context.getString(title)).apply {
            alpha = 0.6f
            textSize = 12f
            setPadding(0, 14.dpToPx(), 0, 4.dpToPx())
        }

    /** Label on the left, current value on the right; a tap runs [onTap] and refreshes the value. */
    private fun row(
        context: Context,
        @StringRes label: Int,
        value: () -> String,
        tint: (() -> Int)? = null,
        onTap: () -> Unit,
    ) =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = 44.dpToPx()
            val outValue = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            setBackgroundResource(outValue.resourceId)

            val labelView = text(context, R.style.TextSmall, context.getString(label))
            val valueView = text(context, R.style.TextSmallBold, value())
            tint?.let { valueView.setTextColor(it()) }
            addView(labelView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(valueView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onTap()
                valueView.text = value()
                tint?.let { valueView.setTextColor(it()) }
            }
        }

    private fun text(context: Context, style: Int, value: String) = TextView(context).apply {
        TextViewCompat.setTextAppearance(this, style)
        text = value
    }
}
