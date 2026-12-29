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
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.view.doOnLayout
import androidx.core.widget.TextViewCompat
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.AppGuard
import app.olauncher.helper.OlDialog
import app.olauncher.helper.dpToPx
import app.olauncher.helper.hasCalendarPermission
import app.olauncher.helper.isSystemAnimationsDisabled
import app.olauncher.helper.showToast
import app.olauncher.helper.visibleCalendars

/**
 * The settings, in one sheet: how home, the agenda and the app list look, what each gesture
 * does, app control, and a last row that leads to the system page. Tapping a row cycles its
 * value or opens its chooser over the sheet; what has to leave it comes back to the same place.
 */
object PersonalizeDialog {

    private val DIM_STEPS = listOf(0, 20, 40, 60)
    private const val MAX_HEIGHT_FRACTION = 0.8f
    private val TEXT_SIZES = listOf(0.85f, 1.0f, 1.15f, 1.3f)
    private val ALIGNMENTS = listOf(Gravity.START, Gravity.CENTER, Gravity.END)
    private const val PHRASE_PREVIEW = 16
    private const val PHRASE_MAX = 80
    private const val APP_PREVIEW = 14

    /** The sheet on screen, and how to write its values again (a permission was just answered). */
    private var open: OlDialog? = null
    private var refreshOpen: (() -> Unit)? = null

    /** Where the sheet was when it was left for a screen of the launcher; -1 when it was not. */
    private var placeLeft = -1

    /** "2 de 3", as last read: shown at once while it is read again. */
    private var calendarsText: String? = null

    fun refresh() {
        refreshOpen?.invoke()
    }

    /** Going home, or anywhere but back, starts the sheet from the top the next time. */
    fun forgetPlace() {
        placeLeft = -1
    }

    /** The place to open the sheet at again, once; null when it was closed for good. */
    fun takePlace(): Int? = placeLeft.takeIf { it >= 0 }.also { placeLeft = -1 }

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
        /** Chooses the app of the swipe to the left (true) or to the right. */
        onSwipeApp: (Boolean) -> Unit = {},
        /** A gesture now locks the screen: ask Android for it if it is not allowed yet. */
        onLockChosen: () -> Unit = {},
        onHiddenApps: () -> Unit = {},
        startAt: Int = 0,
    ) {
        val prefs = Prefs(context)
        val dialog = OlDialog(context)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 0, 20.dpToPx(), 8.dpToPx())
        }
        val scroll = MaxHeightScrollView(context).apply {
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val refreshers = mutableListOf<() -> Unit>()
        val refreshAll = { refreshers.forEach { it() } }
        val index = SectionIndex(context, scroll, Constants.Accent.color(prefs.accent))

        fun section(@StringRes title: Int) {
            val header = text(context, R.style.TextSmall, context.getString(title)).apply {
                alpha = 0.6f
                textSize = 12f
                setPadding(0, 14.dpToPx(), 0, 4.dpToPx())
            }
            list.addView(header)
            index.add(context.getString(title), header)
        }

        /** Label on the left, value (or a small icon) on the right; a tap runs [onTap] and writes the values again. */
        fun row(
            @StringRes label: Int,
            value: () -> String,
            color: (() -> Int)? = null,
            dot: Boolean = false,
            arrow: Boolean = false,
            onTap: () -> Unit,
        ) {
            val valueView = text(context, R.style.TextSmallBold, "")
            val plain = valueView.textColors
            if (arrow) valueView.setIcons(end = Glyphs.icon(context, R.drawable.ic_chevron_right, plain.defaultColor, 20), gapDp = 0)
            val write = {
                val now = value()
                if (valueView.text.toString() != now) valueView.text = now
                val tint = color?.invoke() ?: 0
                if (tint != 0) valueView.setTextColor(tint) else valueView.setTextColor(plain)
                if (dot) valueView.setIcons(start = Glyphs.dot(tint, 10), gapDp = 8)
            }
            write()
            refreshers.add(write)
            list.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = 48.dpToPx()
                val outValue = TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                setBackgroundResource(outValue.resourceId)
                addView(text(context, R.style.TextSmall, context.getString(label)),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(valueView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                setOnClickListener {
                    it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                    onTap()
                    refreshAll()
                }
            })
        }

        /** Closes the sheet for a screen of the launcher that comes back to it. */
        fun leaveFor(go: () -> Unit) {
            placeLeft = scroll.scrollY
            dialog.dismiss()
            go()
        }

        section(R.string.appearance)
        row(R.string.wallpaper, { context.getString(R.string.choose) }) { onPickPhoto() }
        row(R.string.dim_wallpaper, { "${prefs.wallpaperDim} %" }) {
            val next = DIM_STEPS.firstOrNull { it > prefs.wallpaperDim } ?: DIM_STEPS.first()
            prefs.wallpaperDim = next
            onChanged()
        }
        row(R.string.night_mode, { onOff(context, prefs.nightMode) }) {
            prefs.nightMode = !prefs.nightMode
            onChanged()
        }
        row(R.string.accent, { context.getString(Constants.Accent.NAMES[prefs.accent.coerceIn(0, Constants.Accent.NAMES.lastIndex)]) },
            color = { Constants.Accent.color(prefs.accent) }, dot = true) {
            prefs.accent = (prefs.accent + 1) % Constants.Accent.COLORS.size
            index.setAccent(Constants.Accent.color(prefs.accent))
            onChanged()
        }
        row(R.string.font, { context.getString(fontName(prefs.appFont)) }) {
            val fonts = Constants.AppFont.ALL
            OptionChooser.show(
                context, R.string.font,
                fonts.map { OptionChooser.Option(context.getString(fontName(it)), context.appTypeface(FontWeight.REGULAR, it)) },
                fonts.indexOf(prefs.appFont),
            ) { i ->
                prefs.appFont = fonts[i]
                leaveFor(onRecreate)
            }
        }
        row(R.string.text_size, { textSizeLabel(context, prefs.textSizeScale) }) {
            val nearest = TEXT_SIZES.indices.minByOrNull { kotlin.math.abs(TEXT_SIZES[it] - prefs.textSizeScale) } ?: 1
            OptionChooser.show(
                context, R.string.text_size,
                TEXT_SIZES.map { OptionChooser.Option(textSizeLabel(context, it)) },
                nearest,
            ) { i ->
                prefs.textSizeScale = TEXT_SIZES[i]
                leaveFor(onRecreate)
            }
        }
        row(R.string.mono_icons, { onOff(context, prefs.monoIcons) }) {
            prefs.monoIcons = !prefs.monoIcons
            onChanged()
        }

        section(R.string.home_section)
        row(R.string.clock_style, {
            context.getString(if (prefs.clockStyle == Constants.ClockStyle.LARGE) R.string.clock_style_large else R.string.clock_style_ring)
        }) {
            prefs.clockStyle = if (prefs.clockStyle == Constants.ClockStyle.LARGE) Constants.ClockStyle.RING else Constants.ClockStyle.LARGE
            onChanged()
        }
        row(R.string.clock_ring, { onOff(context, prefs.clockRing) }) {
            prefs.clockRing = !prefs.clockRing
            onChanged()
        }
        row(R.string.date_format, { formatHomeDate(context, prefs.dateFormat) }) {
            val all = Constants.DateFormat.ALL
            prefs.dateFormat = all[(all.indexOf(prefs.dateFormat) + 1) % all.size]
            onChanged()
        }
        row(R.string.home_phrase, { phraseLabel(context, prefs) }) {
            editPhrase(context, prefs) {
                onChanged()
                refreshAll()
            }
        }
        row(R.string.home_alignment, { context.getString(alignmentLabel(prefs.homeAlignment)) }) {
            val next = ALIGNMENTS[(ALIGNMENTS.indexOf(prefs.homeAlignment) + 1) % ALIGNMENTS.size]
            onAlignment(next)
            onChanged()
        }
        row(R.string.fav_size, { context.getString(favSizeLabel(prefs.favSize)) }) {
            val all = Constants.FavSize.ALL
            prefs.favSize = all[(all.indexOf(prefs.favSize) + 1) % all.size]
            onChanged()
        }
        row(R.string.home_icons, { onOff(context, prefs.homeIcons) }) {
            prefs.homeIcons = !prefs.homeIcons
            onChanged()
        }
        row(R.string.corner_button, { context.getString(cornerLabel(prefs.cornerAction)) }) {
            val all = Constants.CornerAction.ALL
            prefs.cornerAction = all[(all.indexOf(prefs.cornerAction) + 1) % all.size]
            onChanged()
        }

        section(R.string.agenda_section)
        row(R.string.ring_events, {
            if (prefs.ringEvents && !context.hasCalendarPermission()) context.getString(R.string.permission_missing)
            else onOff(context, prefs.ringEvents)
        }) {
            // On but without permission shows nothing: the tap asks for it instead of turning it off
            if (prefs.ringEvents && !context.hasCalendarPermission()) {
                onRingEventsOn()
                return@row
            }
            prefs.ringEvents = !prefs.ringEvents
            if (prefs.ringEvents) onRingEventsOn()
            onChanged()
        }
        val readCalendars = {
            val appContext = context.applicationContext
            Thread {
                val label = calendarsLabel(appContext, prefs)
                scroll.post {
                    calendarsText = label
                    if (open === dialog) refreshAll()
                }
            }.start()
        }
        row(R.string.agenda_calendars, { calendarsText ?: context.getString(R.string.agenda_calendars_all) }) {
            if (!context.hasCalendarPermission()) {
                onRingEventsOn()
                return@row
            }
            CalendarChooser.show(context) {
                onChanged()
                readCalendars()
            }
        }
        row(R.string.agenda_all_day_events, { onOff(context, prefs.agendaAllDay) }) {
            prefs.agendaAllDay = !prefs.agendaAllDay
            onChanged()
        }
        row(R.string.agenda_private_events, { onOff(context, prefs.agendaPrivate) }) {
            prefs.agendaPrivate = !prefs.agendaPrivate
            onChanged()
        }
        row(R.string.agenda_hidden_events, { hiddenEventsLabel(context, prefs) }) {
            HiddenEventsChooser.show(context) {
                onChanged()
                refreshAll()
            }
        }

        section(R.string.drawer_section)
        row(R.string.drawer_size, {
            context.getString(if (prefs.drawerSheet) R.string.drawer_size_sheet else R.string.drawer_size_full)
        }) {
            prefs.drawerSheet = !prefs.drawerSheet
        }
        row(R.string.drawer_sort, {
            context.getString(if (prefs.drawerSort == Constants.DrawerSort.MOST_USED) R.string.drawer_sort_used else R.string.drawer_sort_az)
        }) {
            prefs.drawerSort = if (prefs.drawerSort == Constants.DrawerSort.MOST_USED) Constants.DrawerSort.ALPHABETICAL
            else Constants.DrawerSort.MOST_USED
        }
        row(R.string.drawer_recents, { onOff(context, prefs.drawerRecents) }) {
            prefs.drawerRecents = !prefs.drawerRecents
        }
        row(R.string.drawer_icons, { onOff(context, prefs.drawerIcons) }) {
            prefs.drawerIcons = !prefs.drawerIcons
        }
        row(R.string.drawer_letters, { onOff(context, prefs.drawerLetters) }) {
            prefs.drawerLetters = !prefs.drawerLetters
        }
        row(R.string.drawer_background, {
            context.getString(drawerBackgroundLabel(prefs.drawerBackground))
        }) {
            val all = Constants.DrawerBackground.ALL
            prefs.drawerBackground = all[(all.indexOf(prefs.drawerBackground) + 1) % all.size]
        }
        row(R.string.hidden_apps, {
            prefs.hiddenApps.size.let { if (it == 0) context.getString(R.string.settings_none) else it.toString() }
        }) {
            if (prefs.hiddenApps.isEmpty()) context.showToast(R.string.hidden_apps_hint)
            else leaveFor(onHiddenApps)
        }

        if (onAddWidget != null) {
            row(R.string.widgets, { context.getString(R.string.add_widget) }) {
                dialog.dismiss()
                onAddWidget()
            }
        }

        section(R.string.gestures)
        val gestures = listOf(
            Gesture(R.string.gesture_up, { prefs.gestureUp }, { prefs.gestureUp = it }),
            Gesture(R.string.gesture_down, { prefs.gestureDown }, { prefs.gestureDown = it }),
            Gesture(R.string.gesture_left, { prefs.gestureLeft }, { prefs.gestureLeft = it }, left = true, app = { prefs.appNameSwipeLeft.takeIf { _ -> prefs.appPackageSwipeLeft.isNotEmpty() } }),
            Gesture(R.string.gesture_right, { prefs.gestureRight }, { prefs.gestureRight = it }, left = false, app = { prefs.appNameSwipeRight.takeIf { _ -> prefs.appPackageSwipeRight.isNotEmpty() } }),
            Gesture(R.string.gesture_double_tap, { prefs.gestureDoubleTap }, { prefs.gestureDoubleTap = it }),
        )
        gestures.forEach { gesture ->
            row(gesture.label, { gestureValue(context, gesture) }) {
                // An app of its own only exists for the sideways swipes
                val options = if (gesture.left != null) Constants.Gesture.ALL else Constants.Gesture.ALL - Constants.Gesture.APP
                OptionChooser.show(
                    context, gesture.label, options.map { OptionChooser.Option(context.getString(gestureLabel(it))) },
                    options.indexOf(gesture.get()), again = options.indexOf(Constants.Gesture.APP),
                ) { i ->
                    val action = options[i]
                    // With no gesture left for it, the app list could not be reached any more
                    val losesDrawer = gesture.get() == Constants.Gesture.DRAWER && action != Constants.Gesture.DRAWER &&
                            gestures.none { it !== gesture && it.get() == Constants.Gesture.DRAWER }
                    when {
                        losesDrawer -> context.showToast(R.string.gesture_keep_drawer, android.widget.Toast.LENGTH_LONG)
                        // The gesture changes once an app is chosen, so going back leaves it as it was
                        action == Constants.Gesture.APP -> leaveFor { onSwipeApp(gesture.left == true) }
                        else -> {
                            gesture.set(action)
                            onChanged()
                            refreshAll()
                            if (action == Constants.Gesture.LOCK) onLockChosen()
                        }
                    }
                }
            }
        }

        section(R.string.control_title)
        row(R.string.control_row, { controlLabel(context) }) {
            ControlDialog.show(context) {
                onChanged()
                refreshAll()
            }
        }

        section(R.string.general_section)
        row(R.string.haptics, { onOff(context, prefs.haptics) }) {
            prefs.haptics = !prefs.haptics
        }
        row(R.string.animations, { onOff(context, prefs.animations) }) {
            prefs.animations = !prefs.animations
        }
        row(R.string.backup_export, { "" }, arrow = true) {
            dialog.dismiss()
            onExport()
        }
        row(R.string.backup_import, { "" }, arrow = true) {
            dialog.dismiss()
            onImport()
        }
        // What belongs to the phone rather than to how home looks: default launcher, theme,
        // status bar, keyboard
        row(R.string.system_settings, { "" }, arrow = true) { leaveFor(onSystem) }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(context, R.style.TextLarge, context.getString(R.string.home_menu_settings)).apply {
                setPadding(24.dpToPx(), 22.dpToPx(), 20.dpToPx(), 0)
            })
            addView(index.view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val footer = LinearLayout(context).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(24.dpToPx(), 2.dpToPx(), 16.dpToPx(), 8.dpToPx())
            addView(text(context, R.style.TextSmallBold, context.getString(R.string.close)).apply {
                gravity = Gravity.CENTER
                minHeight = 48.dpToPx()
                setPadding(12.dpToPx(), 0, 12.dpToPx(), 0)
                setOnClickListener { dialog.dismiss() }
            })
        }
        dialog.setView(pinnedSheet(context, header, scroll, footer, MAX_HEIGHT_FRACTION))
        dialog.setOnDismissListener {
            if (open !== dialog) return@setOnDismissListener
            open = null
            refreshOpen = null
        }
        scroll.doOnLayout {
            if (startAt > 0) scroll.scrollTo(0, startAt)
            index.follow()
        }
        dialog.showRespectingStatusBar()
        open = dialog
        refreshOpen = {
            refreshAll()
            readCalendars()
        }
        readCalendars()
    }

    /** One of the five gestures of home: [left] tells the two sideways ones apart, [app] names the app one opens. */
    private class Gesture(
        @StringRes val label: Int,
        val get: () -> Int,
        val set: (Int) -> Unit,
        val left: Boolean? = null,
        val app: () -> String? = { null },
    )

    private fun gestureValue(context: Context, gesture: Gesture): String {
        if (gesture.get() != Constants.Gesture.APP) return context.getString(gestureLabel(gesture.get()))
        val app = gesture.app() ?: return context.getString(R.string.gesture_app_unset)
        return context.getString(R.string.gesture_app_named, if (app.length > APP_PREVIEW) app.take(APP_PREVIEW - 1).trimEnd() + "…" else app)
    }

    /** The names of the sections in a row on top: a tap goes to one, and the one in view is lit. */
    private class SectionIndex(private val context: Context, private val scroll: MaxHeightScrollView, private var accent: Int) {

        private class Entry(val header: View, val chip: TextView)

        private val entries = mutableListOf<Entry>()
        private val plain by lazy { entries.first().chip.textColors }
        private var lit = -1

        /** The section asked for with a tap: it stays lit even when it is too near the end to reach the top. */
        private var asked = -1

        private val strip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(14.dpToPx(), 0, 14.dpToPx(), 0)
        }
        val view = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(20.dpToPx())
            addView(strip)
        }

        init {
            scroll.onFingerDown = { asked = -1 }
            scroll.setOnScrollChangeListener { _, _, _, _, _ -> follow() }
        }

        fun add(name: String, header: View) {
            val i = entries.size
            val chip = text(context, R.style.TextSmallBold, name).apply {
                textSize = 14f
                gravity = Gravity.CENTER
                minHeight = 48.dpToPx()
                setPadding(10.dpToPx(), 0, 10.dpToPx(), 0)
                val outValue = TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true)
                setBackgroundResource(outValue.resourceId)
                alpha = DIMMED
                setOnClickListener {
                    it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                    asked = i
                    light(i)
                    if (context.isSystemAnimationsDisabled()) scroll.scrollTo(0, header.top)
                    else scroll.smoothScrollTo(0, header.top)
                }
            }
            entries.add(Entry(header, chip))
            strip.addView(chip)
        }

        fun setAccent(color: Int) {
            accent = color
            entries.getOrNull(lit)?.chip?.setTextColor(color)
        }

        fun follow() {
            if (asked >= 0 || entries.isEmpty()) return
            val from = scroll.scrollY + 24.dpToPx()
            light(if (!scroll.canScrollVertically(1) && scroll.scrollY > 0) entries.lastIndex
            else entries.indexOfLast { it.header.top <= from }.coerceAtLeast(0))
        }

        private fun light(i: Int) {
            if (i == lit) return
            val colors = plain
            entries.getOrNull(lit)?.chip?.apply {
                setTextColor(colors)
                alpha = DIMMED
                isSelected = false
            }
            lit = i
            entries[i].chip.apply {
                setTextColor(accent)
                alpha = 1f
                isSelected = true
                view.smoothScrollTo(left - 40.dpToPx(), 0)
            }
        }

        private companion object {
            const val DIMMED = 0.65f
        }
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
        val rules = control.rules()
        // A limit without usage access never triggers: say so here, not only inside
        if (rules.values.any { it.limit > 0 } && !AppGuard.hasUsageAccess(context)) return context.getString(R.string.control_limits_off_sub)
        val count = rules.size
        return if (count == 0 && control.schedules().isEmpty()) context.getString(R.string.off)
        else context.resources.getQuantityString(R.plurals.control_apps_count, count, count)
    }

    private fun onOff(context: Context, on: Boolean) =
        context.getString(if (on) R.string.on else R.string.off)

    private fun text(context: Context, style: Int, value: String) = TextView(context).apply {
        TextViewCompat.setTextAppearance(this, style)
        text = value
    }
}
