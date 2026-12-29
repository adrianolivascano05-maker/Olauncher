package app.olauncher.ui

import app.olauncher.helper.haptic
import android.text.InputFilter
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import app.olauncher.helper.FontWeight
import app.olauncher.helper.appTypeface
import app.olauncher.helper.createDialog
import app.olauncher.helper.fontName
import app.olauncher.helper.formatHomeDate
import kotlin.math.roundToInt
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
 * The settings, in one sheet: how home, the agenda and the app list look, what each gesture
 * does, app control, and a last row that leads to the system page. Tapping a row cycles its
 * value or opens its chooser.
 */
object PersonalizeDialog {

    private val DIM_STEPS = listOf(0, 20, 40, 60)
    private const val MAX_HEIGHT_FRACTION = 0.8f
    private val TEXT_SIZES = listOf(0.85f, 1.0f, 1.15f, 1.3f)
    private val ALIGNMENTS = listOf(Gravity.START, Gravity.CENTER, Gravity.END)
    private const val PHRASE_PREVIEW = 16
    private const val PHRASE_MAX = 80

    fun show(
        context: Context,
        onPickPhoto: () -> Unit,
        onChanged: () -> Unit,
        onAddWidget: (() -> Unit)? = null,
        onRingEventsOn: () -> Unit = {},
        onRecreate: () -> Unit = {},
        onAlignment: (Int) -> Unit = {},
        onExport: () -> Unit = {},
        onImport: () -> Unit = {},
        onSystem: () -> Unit = {},
    ) {
        val prefs = Prefs(context)
        val dialog = OlDialog(context)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 22.dpToPx(), 20.dpToPx(), 14.dpToPx())
        }

        list.addView(text(context, R.style.TextLarge, context.getString(R.string.home_menu_settings)).apply {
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
        list.addView(row(context, R.string.font, { context.getString(fontName(prefs.appFont)) }) {
            val fonts = Constants.AppFont.ALL
            OptionChooser.show(
                context, R.string.font,
                fonts.map { OptionChooser.Option(context.getString(fontName(it)), context.appTypeface(FontWeight.REGULAR, it)) },
                fonts.indexOf(prefs.appFont),
            ) { index ->
                prefs.appFont = fonts[index]
                dialog.dismiss()
                onRecreate()
            }
        })
        list.addView(row(context, R.string.text_size, { textSizeLabel(context, prefs.textSizeScale) }) {
            val nearest = TEXT_SIZES.indices.minByOrNull { kotlin.math.abs(TEXT_SIZES[it] - prefs.textSizeScale) } ?: 1
            OptionChooser.show(
                context, R.string.text_size,
                TEXT_SIZES.map { OptionChooser.Option(textSizeLabel(context, it)) },
                nearest,
            ) { index ->
                prefs.textSizeScale = TEXT_SIZES[index]
                dialog.dismiss()
                onRecreate()
            }
        })
        list.addView(row(context, R.string.mono_icons, { onOff(context, prefs.monoIcons) }) {
            prefs.monoIcons = !prefs.monoIcons
            onChanged()
        })

        list.addView(section(context, R.string.home_section))
        list.addView(row(context, R.string.clock_style, {
            context.getString(if (prefs.clockStyle == Constants.ClockStyle.LARGE) R.string.clock_style_large else R.string.clock_style_ring)
        }) {
            prefs.clockStyle = if (prefs.clockStyle == Constants.ClockStyle.LARGE) Constants.ClockStyle.RING else Constants.ClockStyle.LARGE
            onChanged()
        })
        list.addView(row(context, R.string.clock_ring, { onOff(context, prefs.clockRing) }) {
            prefs.clockRing = !prefs.clockRing
            onChanged()
        })
        list.addView(row(context, R.string.date_format, { formatHomeDate(context, prefs.dateFormat) }) {
            val all = Constants.DateFormat.ALL
            prefs.dateFormat = all[(all.indexOf(prefs.dateFormat) + 1) % all.size]
            onChanged()
        })
        lateinit var phraseRow: LinearLayout
        phraseRow = row(context, R.string.home_phrase, { phraseLabel(context, prefs) }) {
            editPhrase(context, prefs) {
                onChanged()
                refreshValue(phraseRow, phraseLabel(context, prefs))
            }
        }
        list.addView(phraseRow)
        list.addView(row(context, R.string.home_alignment, { context.getString(alignmentLabel(prefs.homeAlignment)) }) {
            val next = ALIGNMENTS[(ALIGNMENTS.indexOf(prefs.homeAlignment) + 1) % ALIGNMENTS.size]
            onAlignment(next)
            onChanged()
        })
        list.addView(row(context, R.string.fav_size, { context.getString(favSizeLabel(prefs.favSize)) }) {
            val all = Constants.FavSize.ALL
            prefs.favSize = all[(all.indexOf(prefs.favSize) + 1) % all.size]
            onChanged()
        })
        list.addView(row(context, R.string.home_icons, { onOff(context, prefs.homeIcons) }) {
            prefs.homeIcons = !prefs.homeIcons
            onChanged()
        })
        list.addView(row(context, R.string.corner_button, { context.getString(cornerLabel(prefs.cornerAction)) }) {
            val all = Constants.CornerAction.ALL
            prefs.cornerAction = all[(all.indexOf(prefs.cornerAction) + 1) % all.size]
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
        list.addView(row(context, R.string.agenda_private_events, { onOff(context, prefs.agendaPrivate) }) {
            prefs.agendaPrivate = !prefs.agendaPrivate
            onChanged()
        })
        lateinit var hiddenRow: LinearLayout
        hiddenRow = row(context, R.string.agenda_hidden_events, { hiddenEventsLabel(context, prefs) }) {
            HiddenEventsChooser.show(context) {
                onChanged()
                refreshValue(hiddenRow, hiddenEventsLabel(context, prefs))
            }
        }
        list.addView(hiddenRow)

        list.addView(section(context, R.string.drawer_section))
        list.addView(row(context, R.string.drawer_size, {
            context.getString(if (prefs.drawerSheet) R.string.drawer_size_sheet else R.string.drawer_size_full)
        }) {
            prefs.drawerSheet = !prefs.drawerSheet
        })
        list.addView(row(context, R.string.drawer_sort, {
            context.getString(if (prefs.drawerSort == Constants.DrawerSort.MOST_USED) R.string.drawer_sort_used else R.string.drawer_sort_az)
        }) {
            prefs.drawerSort = if (prefs.drawerSort == Constants.DrawerSort.MOST_USED) Constants.DrawerSort.ALPHABETICAL
            else Constants.DrawerSort.MOST_USED
        })
        list.addView(row(context, R.string.drawer_recents, { onOff(context, prefs.drawerRecents) }) {
            prefs.drawerRecents = !prefs.drawerRecents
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

        list.addView(section(context, R.string.control_title))
        lateinit var controlRow: LinearLayout
        controlRow = row(context, R.string.control_row, { controlLabel(context) }) {
            ControlDialog.show(context) {
                onChanged()
                refreshValue(controlRow, controlLabel(context))
            }
        }
        list.addView(controlRow)

        list.addView(section(context, R.string.general_section))
        list.addView(row(context, R.string.haptics, { onOff(context, prefs.haptics) }) {
            prefs.haptics = !prefs.haptics
        })
        list.addView(row(context, R.string.animations, { onOff(context, prefs.animations) }) {
            prefs.animations = !prefs.animations
        })
        list.addView(row(context, R.string.backup_export, { "›" }) {
            dialog.dismiss()
            onExport()
        })
        list.addView(row(context, R.string.backup_import, { "›" }) {
            dialog.dismiss()
            onImport()
        })
        // What belongs to the phone rather than to how home looks: default launcher, theme,
        // status bar, keyboard, the apps of the sideways swipes, hidden apps
        list.addView(row(context, R.string.system_settings, { "›" }) {
            dialog.dismiss()
            onSystem()
        })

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

    private fun textSizeLabel(context: Context, scale: Float): String {
        val name = when {
            scale < 0.95f -> R.string.size_small
            scale < 1.07f -> R.string.size_normal
            scale < 1.22f -> R.string.size_large
            else -> R.string.size_huge
        }
        return context.getString(name) + " · " + (scale * 100).roundToInt() + " %"
    }

    @StringRes
    private fun favSizeLabel(size: Int) = when (size) {
        Constants.FavSize.SMALL -> R.string.size_small
        Constants.FavSize.LARGE -> R.string.size_large
        else -> R.string.size_normal
    }

    @StringRes
    private fun alignmentLabel(gravity: Int) = when (gravity) {
        Gravity.CENTER -> R.string.center
        Gravity.END -> R.string.right
        else -> R.string.left
    }

    @StringRes
    private fun cornerLabel(action: Int) = when (action) {
        Constants.CornerAction.TORCH -> R.string.corner_torch
        Constants.CornerAction.PHONE -> R.string.corner_phone
        Constants.CornerAction.NONE -> R.string.corner_none
        else -> R.string.camera
    }

    private fun phraseLabel(context: Context, prefs: Prefs): String {
        val phrase = prefs.homePhrase.trim()
        if (phrase.isEmpty()) return context.getString(R.string.home_phrase_none)
        return if (phrase.length > PHRASE_PREVIEW) phrase.take(PHRASE_PREVIEW - 1).trimEnd() + "…" else phrase
    }

    /** A field for the line under the date; empty takes it away. */
    private fun editPhrase(context: Context, prefs: Prefs, onSaved: () -> Unit) {
        val field = EditText(context).apply {
            setText(prefs.homePhrase)
            setSelection(text.length)
            isSingleLine = true
            hint = context.getString(R.string.home_phrase_hint)
            imeOptions = EditorInfo.IME_ACTION_DONE
            contentDescription = context.getString(R.string.home_phrase)
            filters = arrayOf(InputFilter.LengthFilter(PHRASE_MAX))
        }
        val save = {
            prefs.homePhrase = field.text.toString().trim()
            onSaved()
        }
        val dialog = context.createDialog(
            title = R.string.home_phrase,
            action = R.string.save,
            onAction = save,
            content = { field },
        )
        field.setOnEditorActionListener { _, actionId, _ ->
            if (actionId != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
            save()
            dialog.dismiss()
            true
        }
        dialog.setOnShowListener {
            field.requestFocus()
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
            field.postDelayed({
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.showSoftInput(field, 0)
            }, 200)
        }
        dialog.showRespectingStatusBar()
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

    /** "Ninguno" or how many events are hidden from the agenda. */
    private fun hiddenEventsLabel(context: Context, prefs: Prefs): String {
        val count = prefs.agendaHiddenEvents.size
        return if (count == 0) context.getString(R.string.agenda_hidden_events_none) else count.toString()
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

    /** "Off", or how many apps have rules (and focus when it is on). */
    private fun controlLabel(context: Context): String {
        val control = app.olauncher.data.AppControl(context)
        val until = control.focusUntil
        if (until > 0) return context.getString(R.string.focus_until, ControlUi.clock(context, until))
        val count = control.rules().size
        return if (count == 0 && control.schedules().isEmpty()) context.getString(R.string.off)
        else context.resources.getQuantityString(R.plurals.control_apps_count, count, count)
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
                it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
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
