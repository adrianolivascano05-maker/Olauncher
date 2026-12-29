package app.olauncher.data

import android.content.Context
import android.content.SharedPreferences
import android.view.Gravity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit

class Prefs(context: Context) {
    private val PREFS_FILENAME = "app.olauncher"

    private val FIRST_OPEN = "FIRST_OPEN"
    private val FIRST_OPEN_TIME = "FIRST_OPEN_TIME"
    private val FIRST_SETTINGS_OPEN = "FIRST_SETTINGS_OPEN"
    private val USER_STATE = "USER_STATE"
    private val LOCK_MODE = "LOCK_MODE"
    private val HOME_APPS_NUM = "HOME_APPS_NUM"
    private val AUTO_SHOW_KEYBOARD = "AUTO_SHOW_KEYBOARD"
    private val KEYBOARD_MESSAGE = "KEYBOARD_MESSAGE"
    private val DAILY_WALLPAPER = "DAILY_WALLPAPER"
    private val DAILY_WALLPAPER_URL = "DAILY_WALLPAPER_URL"
    private val HOME_ALIGNMENT = "HOME_ALIGNMENT"
    private val HOME_BOTTOM_ALIGNMENT = "HOME_BOTTOM_ALIGNMENT"
    private val APP_LABEL_ALIGNMENT = "APP_LABEL_ALIGNMENT"
    private val STATUS_BAR = "STATUS_BAR"
    private val HOME_WIDGET_ID = "HOME_WIDGET_ID"
    private val HOME_WIDGET_FOLDED = "HOME_WIDGET_FOLDED"
    private val WALLPAPER_DIM = "WALLPAPER_DIM"
    private val NIGHT_MODE = "NIGHT_MODE"
    private val FAVORITES = "FAVORITES"
    private val HOME_WIDGET_IDS = "HOME_WIDGET_IDS"
    private val WIDGET_TRASHED = "WIDGET_TRASHED"
    private val WIDGET_HEIGHT_PREFIX = "WIDGET_HEIGHT_"
    private val WIDGET_FOLDED_PREFIX = "WIDGET_FOLDED_"
    private val RING_EVENTS = "HOME_AGENDA"
    private val DRAWER_SHEET = "DRAWER_SHEET_V2"
    private val DRAWER_ICONS = "DRAWER_ICONS"
    private val DRAWER_LETTERS = "DRAWER_LETTERS"
    private val APP_FONT = "APP_FONT"
    private val CLOCK_STYLE = "CLOCK_STYLE"
    private val DATE_FORMAT = "DATE_FORMAT"
    private val HOME_PHRASE = "HOME_PHRASE"
    private val FAV_SIZE = "FAV_SIZE"
    private val FAV_SCALE = "FAV_SCALE"
    private val CLOCK_SCALE = "CLOCK_SCALE"
    private val DAY_SCALE = "DAY_SCALE"
    private val AGENDA_SCALE = "AGENDA_SCALE"
    private val LIST_SCALE = "LIST_SCALE"
    private val CORNER_ACTION = "CORNER_ACTION"
    private val MONO_ICONS = "MONO_ICONS"
    private val HAPTICS = "HAPTICS"
    private val ANIMATIONS = "ANIMATIONS"
    private val DRAWER_RECENTS = "DRAWER_RECENTS"
    private val DRAWER_SORT = "DRAWER_SORT"
    private val LAUNCH_STATS = "LAUNCH_STATS"
    private val HOME_ICONS = "HOME_ICONS"
    private val CLOCK_RING = "CLOCK_RING"
    private val AGENDA_ALL_DAY = "AGENDA_ALL_DAY"
    private val AGENDA_HIDDEN_CALENDARS = "AGENDA_HIDDEN_CALENDARS"
    private val AGENDA_HIDDEN_EVENTS = "AGENDA_HIDDEN_EVENTS"
    private val AGENDA_PRIVATE = "AGENDA_PRIVATE"
    private val ACCENT = "ACCENT"
    private val DRAWER_BACKGROUND = "DRAWER_BACKGROUND"
    private val RING_EVENTS_ASKED = "RING_EVENTS_ASKED"
    private val GESTURE_UP = "GESTURE_UP"
    private val GESTURE_DOWN = "GESTURE_DOWN"
    private val GESTURE_LEFT = "GESTURE_LEFT"
    private val GESTURE_RIGHT = "GESTURE_RIGHT"
    private val GESTURE_DOUBLE_TAP = "GESTURE_DOUBLE_TAP"
    private val DATE_TIME_VISIBILITY = "DATE_TIME_VISIBILITY"
    private val SWIPE_LEFT_ENABLED = "SWIPE_LEFT_ENABLED"
    private val SWIPE_RIGHT_ENABLED = "SWIPE_RIGHT_ENABLED"
    private val HIDDEN_APPS = "HIDDEN_APPS"
    private val HIDDEN_APPS_UPDATED = "HIDDEN_APPS_UPDATED"
    private val SHOW_HINT_COUNTER = "SHOW_HINT_COUNTER"
    private val APP_THEME = "APP_THEME"
    private val ABOUT_CLICKED = "ABOUT_CLICKED"
    private val RATE_CLICKED = "RATE_CLICKED"
    private val WALLPAPER_MSG_SHOWN = "WALLPAPER_MSG_SHOWN"
    private val SHARE_SHOWN_TIME = "SHARE_SHOWN_TIME"
    private val TEXT_SIZE_SCALE = "TEXT_SIZE_SCALE"
    private val BOLD_FONT = "BOLD_FONT"
    private val PRO_MESSAGE_SHOWN = "PRO_MESSAGE_SHOWN"
    private val HIDE_SET_DEFAULT_LAUNCHER = "HIDE_SET_DEFAULT_LAUNCHER"
    private val SCREEN_TIME_LAST_UPDATED = "SCREEN_TIME_LAST_UPDATED"
    private val LAUNCHER_RESTART_TIMESTAMP = "LAUNCHER_RECREATE_TIMESTAMP"
    private val SHOWN_ON_DAY_OF_YEAR = "SHOWN_ON_DAY_OF_YEAR"
    // Home button for recents feature disabled
    // private val HOME_BUTTON_SHOW_RECENTS = "HOME_BUTTON_SHOW_RECENTS"

    private val APP_NAME_1 = "APP_NAME_1"
    private val APP_NAME_2 = "APP_NAME_2"
    private val APP_NAME_3 = "APP_NAME_3"
    private val APP_NAME_4 = "APP_NAME_4"
    private val APP_NAME_5 = "APP_NAME_5"
    private val APP_NAME_6 = "APP_NAME_6"
    private val APP_NAME_7 = "APP_NAME_7"
    private val APP_NAME_8 = "APP_NAME_8"
    private val APP_PACKAGE_1 = "APP_PACKAGE_1"
    private val APP_PACKAGE_2 = "APP_PACKAGE_2"
    private val APP_PACKAGE_3 = "APP_PACKAGE_3"
    private val APP_PACKAGE_4 = "APP_PACKAGE_4"
    private val APP_PACKAGE_5 = "APP_PACKAGE_5"
    private val APP_PACKAGE_6 = "APP_PACKAGE_6"
    private val APP_PACKAGE_7 = "APP_PACKAGE_7"
    private val APP_PACKAGE_8 = "APP_PACKAGE_8"
    private val APP_ACTIVITY_CLASS_NAME_1 = "APP_ACTIVITY_CLASS_NAME_1"
    private val APP_ACTIVITY_CLASS_NAME_2 = "APP_ACTIVITY_CLASS_NAME_2"
    private val APP_ACTIVITY_CLASS_NAME_3 = "APP_ACTIVITY_CLASS_NAME_3"
    private val APP_ACTIVITY_CLASS_NAME_4 = "APP_ACTIVITY_CLASS_NAME_4"
    private val APP_ACTIVITY_CLASS_NAME_5 = "APP_ACTIVITY_CLASS_NAME_5"
    private val APP_ACTIVITY_CLASS_NAME_6 = "APP_ACTIVITY_CLASS_NAME_6"
    private val APP_ACTIVITY_CLASS_NAME_7 = "APP_ACTIVITY_CLASS_NAME_7"
    private val APP_ACTIVITY_CLASS_NAME_8 = "APP_ACTIVITY_CLASS_NAME_8"
    private val APP_USER_1 = "APP_USER_1"
    private val APP_USER_2 = "APP_USER_2"
    private val APP_USER_3 = "APP_USER_3"
    private val APP_USER_4 = "APP_USER_4"
    private val APP_USER_5 = "APP_USER_5"
    private val APP_USER_6 = "APP_USER_6"
    private val APP_USER_7 = "APP_USER_7"
    private val APP_USER_8 = "APP_USER_8"

    private val APP_NAME_SWIPE_LEFT = "APP_NAME_SWIPE_LEFT"
    private val APP_NAME_SWIPE_RIGHT = "APP_NAME_SWIPE_RIGHT"
    private val APP_PACKAGE_SWIPE_LEFT = "APP_PACKAGE_SWIPE_LEFT"
    private val APP_PACKAGE_SWIPE_RIGHT = "APP_PACKAGE_SWIPE_RIGHT"
    private val APP_ACTIVITY_CLASS_NAME_SWIPE_LEFT = "APP_ACTIVITY_CLASS_NAME_SWIPE_LEFT"
    private val APP_ACTIVITY_CLASS_NAME_SWIPE_RIGHT = "APP_ACTIVITY_CLASS_NAME_SWIPE_RIGHT"
    private val APP_USER_SWIPE_LEFT = "APP_USER_SWIPE_LEFT"
    private val APP_USER_SWIPE_RIGHT = "APP_USER_SWIPE_RIGHT"
    private val CLOCK_APP_PACKAGE = "CLOCK_APP_PACKAGE"
    private val CLOCK_APP_USER = "CLOCK_APP_USER"
    private val CLOCK_APP_CLASS_NAME = "CLOCK_APP_CLASS_NAME"
    private val CALENDAR_APP_PACKAGE = "CALENDAR_APP_PACKAGE"
    private val CALENDAR_APP_USER = "CALENDAR_APP_USER"
    private val CALENDAR_APP_CLASS_NAME = "CALENDAR_APP_CLASS_NAME"
    private val SCREEN_TIME_APP_PACKAGE = "SCREEN_TIME_APP_PACKAGE"
    private val SCREEN_TIME_APP_USER = "SCREEN_TIME_APP_USER"
    private val SCREEN_TIME_APP_CLASS_NAME = "SCREEN_TIME_APP_CLASS_NAME"

    private val IS_SHORTCUT_1 = "IS_SHORTCUT_1"
    private val SHORTCUT_ID_1 = "SHORTCUT_ID_1"
    private val IS_SHORTCUT_2 = "IS_SHORTCUT_2"
    private val SHORTCUT_ID_2 = "SHORTCUT_ID_2"
    private val IS_SHORTCUT_3 = "IS_SHORTCUT_3"
    private val SHORTCUT_ID_3 = "SHORTCUT_ID_3"
    private val IS_SHORTCUT_4 = "IS_SHORTCUT_4"
    private val SHORTCUT_ID_4 = "SHORTCUT_ID_4"
    private val IS_SHORTCUT_5 = "IS_SHORTCUT_5"
    private val SHORTCUT_ID_5 = "SHORTCUT_ID_5"
    private val IS_SHORTCUT_6 = "IS_SHORTCUT_6"
    private val SHORTCUT_ID_6 = "SHORTCUT_ID_6"
    private val IS_SHORTCUT_7 = "IS_SHORTCUT_7"
    private val SHORTCUT_ID_7 = "SHORTCUT_ID_7"
    private val IS_SHORTCUT_8 = "IS_SHORTCUT_8"
    private val SHORTCUT_ID_8 = "SHORTCUT_ID_8"

    private val SHORTCUT_ID_SWIPE_LEFT = "SHORTCUT_ID_SWIPE_LEFT"
    private val IS_SHORTCUT_SWIPE_LEFT = "IS_SHORTCUT_SWIPE_LEFT"
    private val SHORTCUT_ID_SWIPE_RIGHT = "SHORTCUT_ID_SWIPE_RIGHT"
    private val IS_SHORTCUT_SWIPE_RIGHT = "IS_SHORTCUT_SWIPE_RIGHT"

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_FILENAME, 0)

    var firstOpen: Boolean
        get() = prefs.getBoolean(FIRST_OPEN, true)
        set(value) = prefs.edit { putBoolean(FIRST_OPEN, value).apply() }

    var firstOpenTime: Long
        get() = prefs.getLong(FIRST_OPEN_TIME, 0L)
        set(value) = prefs.edit { putLong(FIRST_OPEN_TIME, value).apply() }

    var firstSettingsOpen: Boolean
        get() = prefs.getBoolean(FIRST_SETTINGS_OPEN, true)
        set(value) = prefs.edit { putBoolean(FIRST_SETTINGS_OPEN, value).apply() }

    var userState: String
        get() = prefs.getString(USER_STATE, Constants.UserState.START).toString()
        set(value) = prefs.edit { putString(USER_STATE, value).apply() }

    var lockModeOn: Boolean
        get() = prefs.getBoolean(LOCK_MODE, false)
        set(value) = prefs.edit { putBoolean(LOCK_MODE, value).apply() }

    /** Off unless asked for: the app list opens whole, and a tap on the search brings the keyboard. */
    var autoShowKeyboard: Boolean
        get() = prefs.getBoolean(AUTO_SHOW_KEYBOARD, false)
        set(value) = prefs.edit { putBoolean(AUTO_SHOW_KEYBOARD, value).apply() }

    var keyboardMessageShown: Boolean
        get() = prefs.getBoolean(KEYBOARD_MESSAGE, false)
        set(value) = prefs.edit { putBoolean(KEYBOARD_MESSAGE, value).apply() }

    /** Daily wallpaper needs the network, which this build does not have: always off. */
    var dailyWallpaper: Boolean
        get() = false
        set(@Suppress("UNUSED_PARAMETER") value) {}

    var dailyWallpaperUrl: String
        get() = prefs.getString(DAILY_WALLPAPER_URL, "").toString()
        set(value) = prefs.edit { putString(DAILY_WALLPAPER_URL, value).apply() }

    var homeAppsNum: Int
        get() = prefs.getInt(HOME_APPS_NUM, 4)
        set(value) = prefs.edit { putInt(HOME_APPS_NUM, value).apply() }

    var homeAlignment: Int
        get() = prefs.getInt(HOME_ALIGNMENT, Gravity.START)
        set(value) = prefs.edit { putInt(HOME_ALIGNMENT, value).apply() }

    var homeBottomAlignment: Boolean
        get() = prefs.getBoolean(HOME_BOTTOM_ALIGNMENT, false)
        set(value) = prefs.edit { putBoolean(HOME_BOTTOM_ALIGNMENT, value).apply() }

    var appLabelAlignment: Int
        get() = prefs.getInt(APP_LABEL_ALIGNMENT, Gravity.START)
        set(value) = prefs.edit { putInt(APP_LABEL_ALIGNMENT, value).apply() }

    var showStatusBar: Boolean
        get() = prefs.getBoolean(STATUS_BAR, false)
        set(value) = prefs.edit { putBoolean(STATUS_BAR, value).apply() }

    /** AppWidget id of the widget shown on the home screen, -1 when there is none. */
    var homeWidgetId: Int
        get() = prefs.getInt(HOME_WIDGET_ID, -1)
        set(value) = prefs.edit { putInt(HOME_WIDGET_ID, value) }

    /** The home widget card shows only its header when folded. */
    var homeWidgetFolded: Boolean
        get() = prefs.getBoolean(HOME_WIDGET_FOLDED, false)
        set(value) = prefs.edit { putBoolean(HOME_WIDGET_FOLDED, value) }

    /** Black veil over the wallpaper on home and in the drawer, in percent (0-60). */
    var wallpaperDim: Int
        get() = prefs.getInt(WALLPAPER_DIM, 0)
        set(value) = prefs.edit { putInt(WALLPAPER_DIM, value) }

    /** From 23:00 to 7:00 the home turns amber, hides the widget and keeps four apps. */
    var nightMode: Boolean
        get() = prefs.getBoolean(NIGHT_MODE, true)
        set(value) = prefs.edit { putBoolean(NIGHT_MODE, value) }

    /** Favourite apps shown on the home screen, as JSON (see Favorites). Null until first saved. */
    var favoritesJson: String?
        get() = prefs.getString(FAVORITES, null)
        set(value) = prefs.edit { putString(FAVORITES, value) }

    /** AppWidget ids shown on home, top to bottom. Takes over the single [homeWidgetId] once. */
    var homeWidgetIds: List<Int>
        get() {
            val stored = prefs.getString(HOME_WIDGET_IDS, null)
            if (stored == null) {
                val single = homeWidgetId
                return if (single == -1) emptyList() else listOf(single)
            }
            return stored.split(',').mapNotNull { it.trim().toIntOrNull() }
        }
        set(value) = prefs.edit {
            putString(HOME_WIDGET_IDS, value.joinToString(","))
            putInt(HOME_WIDGET_ID, value.firstOrNull() ?: -1)
        }

    /** Height of one widget card's content in dp, 0 for the default. */
    fun getWidgetHeight(widgetId: Int): Int = prefs.getInt(WIDGET_HEIGHT_PREFIX + widgetId, 0)
    fun setWidgetHeight(widgetId: Int, heightDp: Int) = prefs.edit { putInt(WIDGET_HEIGHT_PREFIX + widgetId, heightDp) }

    fun isWidgetFolded(widgetId: Int): Boolean = prefs.getBoolean(WIDGET_FOLDED_PREFIX + widgetId, false)
    fun setWidgetFolded(widgetId: Int, folded: Boolean) = prefs.edit { putBoolean(WIDGET_FOLDED_PREFIX + widgetId, folded) }

    /** A widget taken off home that can still be undone; -1 when there is none. */
    var trashedWidget: Int
        get() = prefs.getInt(WIDGET_TRASHED, -1)
        set(value) = prefs.edit { putInt(WIDGET_TRASHED, value) }

    fun forgetWidget(widgetId: Int) = prefs.edit {
        remove(WIDGET_HEIGHT_PREFIX + widgetId)
        remove(WIDGET_FOLDED_PREFIX + widgetId)
    }

    /**
     * The launcher's own agenda card on home (the week ahead and the next events), from the
     * phone's calendars. Off unless chosen in Personalize: the calendar on home is normally the
     * Calendar app's own widget, with its colours and its look.
     */
    var ringEvents: Boolean
        get() = prefs.getBoolean(RING_EVENTS, false)
        set(value) = prefs.edit { putBoolean(RING_EVENTS, value) }

    /** Index into [Constants.Accent] for the ring, the agenda and the highlights. */
    var accent: Int
        get() = prefs.getInt(ACCENT, Constants.Accent.BLUE)
        set(value) = prefs.edit { putInt(ACCENT, value) }

    /** The app list fills the screen (false, the default) or rises as a panel over three quarters of it. */
    var drawerSheet: Boolean
        get() = prefs.getBoolean(DRAWER_SHEET, false)
        set(value) = prefs.edit { putBoolean(DRAWER_SHEET, value) }

    /** Each app's icon beside its name in the app list. */
    var drawerIcons: Boolean
        get() = prefs.getBoolean(DRAWER_ICONS, true)
        set(value) = prefs.edit { putBoolean(DRAWER_ICONS, value) }

    /** [Constants.AppFont] */
    var appFont: Int
        get() = prefs.getInt(APP_FONT, Constants.AppFont.MANROPE)
        set(value) = prefs.edit { putInt(APP_FONT, value) }

    /** [Constants.ClockStyle]: the clock in its ring, or large on its own. */
    var clockStyle: Int
        get() = prefs.getInt(CLOCK_STYLE, Constants.ClockStyle.RING)
        set(value) = prefs.edit { putInt(CLOCK_STYLE, value) }

    /** [Constants.DateFormat] of the date beside the clock. */
    var dateFormat: Int
        get() = prefs.getInt(DATE_FORMAT, Constants.DateFormat.LONG)
        set(value) = prefs.edit { putInt(DATE_FORMAT, value) }

    /** A line of the person's own under the date; empty shows nothing. */
    var homePhrase: String
        get() = prefs.getString(HOME_PHRASE, "").orEmpty()
        set(value) = prefs.edit { putString(HOME_PHRASE, value) }

    /** How big the favourites are written; from before there were sliders, one of three sizes. */
    var favScale: Float
        get() = prefs.getFloat(FAV_SCALE, Constants.FavSize.scale(prefs.getInt(FAV_SIZE, Constants.FavSize.NORMAL)))
        set(value) = prefs.edit { putFloat(FAV_SCALE, value) }

    /** The other parts of the launcher with a text size of their own, on top of [textSizeScale]. */
    var clockScale: Float
        get() = prefs.getFloat(CLOCK_SCALE, 1f)
        set(value) = prefs.edit { putFloat(CLOCK_SCALE, value) }

    /** What goes with the clock: the date, the phrase, the battery line. */
    var dayScale: Float
        get() = prefs.getFloat(DAY_SCALE, 1f)
        set(value) = prefs.edit { putFloat(DAY_SCALE, value) }

    var agendaScale: Float
        get() = prefs.getFloat(AGENDA_SCALE, 1f)
        set(value) = prefs.edit { putFloat(AGENDA_SCALE, value) }

    var listScale: Float
        get() = prefs.getFloat(LIST_SCALE, 1f)
        set(value) = prefs.edit { putFloat(LIST_SCALE, value) }

    /** [Constants.CornerAction]: what the small button at the bottom corner of home does. */
    var cornerAction: Int
        get() = prefs.getInt(CORNER_ACTION, Constants.CornerAction.CAMERA)
        set(value) = prefs.edit { putInt(CORNER_ACTION, value) }

    /** App icons in black and white, in the list and on home. */
    var monoIcons: Boolean
        get() = prefs.getBoolean(MONO_ICONS, false)
        set(value) = prefs.edit { putBoolean(MONO_ICONS, value) }

    /** The small vibration that answers taps and long presses. */
    var haptics: Boolean
        get() = prefs.getBoolean(HAPTICS, true)
        set(value) = prefs.edit { putBoolean(HAPTICS, value) }

    /** The launcher's own animations (the system's setting can turn them off too). */
    var animations: Boolean
        get() = prefs.getBoolean(ANIMATIONS, true)
        set(value) = prefs.edit { putBoolean(ANIMATIONS, value) }

    /** The apps opened last, in a row above the app list. */
    var drawerRecents: Boolean
        get() = prefs.getBoolean(DRAWER_RECENTS, true)
        set(value) = prefs.edit { putBoolean(DRAWER_RECENTS, value) }

    /** [Constants.DrawerSort]: A to Z, or the most opened first. */
    var drawerSort: Int
        get() = prefs.getInt(DRAWER_SORT, Constants.DrawerSort.ALPHABETICAL)
        set(value) = prefs.edit { putInt(DRAWER_SORT, value) }

    /** What the launcher has opened, as JSON kept by LaunchHistory. Never leaves the phone. */
    var launchStats: String
        get() = prefs.getString(LAUNCH_STATS, "").orEmpty()
        set(value) = prefs.edit { putString(LAUNCH_STATS, value) }

    /** Every setting, for the backup file. */
    fun all(): Map<String, *> = prefs.all

    /** Replaces every setting with those from a backup file. */
    fun restore(values: Map<String, Any?>) = prefs.edit(commit = true) {
        clear()
        values.forEach { (key, value) ->
            when (value) {
                is Boolean -> putBoolean(key, value)
                is Int -> putInt(key, value)
                is Long -> putLong(key, value)
                is Float -> putFloat(key, value)
                is String -> putString(key, value)
                is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
    }

    /** Small letters (A, B, C…) over the first app of each letter in the list. */
    var drawerLetters: Boolean
        get() = prefs.getBoolean(DRAWER_LETTERS, true)
        set(value) = prefs.edit { putBoolean(DRAWER_LETTERS, value) }

    /** Each favourite's icon beside its name on home. */
    var homeIcons: Boolean
        get() = prefs.getBoolean(HOME_ICONS, false)
        set(value) = prefs.edit { putBoolean(HOME_ICONS, value) }

    /** The battery ring around the clock. */
    var clockRing: Boolean
        get() = prefs.getBoolean(CLOCK_RING, true)
        set(value) = prefs.edit { putBoolean(CLOCK_RING, value) }

    /** All-day events (birthdays, holidays…) on the home agenda. */
    var agendaAllDay: Boolean
        get() = prefs.getBoolean(AGENDA_ALL_DAY, true)
        set(value) = prefs.edit { putBoolean(AGENDA_ALL_DAY, value) }

    /** Calendar ids (as text) the home agenda leaves out; empty shows every visible calendar. */
    var agendaHiddenCalendars: Set<String>
        get() = prefs.getStringSet(AGENDA_HIDDEN_CALENDARS, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit { putStringSet(AGENDA_HIDDEN_CALENDARS, value.toSet()) }

    /**
     * Events left off the home agenda, each as "key|title": the key is [app.olauncher.helper.AgendaEvent.seriesKey]
     * (every repetition) or [app.olauncher.helper.AgendaEvent.dayKey] (one day); the title is only for the list
     * where they can be shown again.
     */
    var agendaHiddenEvents: Set<String>
        get() = prefs.getStringSet(AGENDA_HIDDEN_EVENTS, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit { putStringSet(AGENDA_HIDDEN_EVENTS, value.toSet()) }

    /** The keys of [agendaHiddenEvents]. */
    val agendaHiddenEventKeys: Set<String>
        get() = agendaHiddenEvents.mapTo(mutableSetOf()) { it.substringBefore('|') }

    /** Events marked private in Calendar on the home agenda. */
    var agendaPrivate: Boolean
        get() = prefs.getBoolean(AGENDA_PRIVATE, true)
        set(value) = prefs.edit { putBoolean(AGENDA_PRIVATE, value) }

    /** Background of the app list: [Constants.DrawerBackground]. */
    var drawerBackground: Int
        get() = prefs.getInt(DRAWER_BACKGROUND, Constants.DrawerBackground.DARK)
        set(value) = prefs.edit { putInt(DRAWER_BACKGROUND, value) }

    /** The calendar permission is asked for once from home; after that only from Personalize. */
    var ringEventsAsked: Boolean
        get() = prefs.getBoolean(RING_EVENTS_ASKED, false)
        set(value) = prefs.edit { putBoolean(RING_EVENTS_ASKED, value) }

    var gestureUp: Int
        get() = prefs.getInt(GESTURE_UP, Constants.Gesture.GOOGLE)
        set(value) = prefs.edit { putInt(GESTURE_UP, value) }

    var gestureDown: Int
        get() = prefs.getInt(GESTURE_DOWN, Constants.Gesture.NOTIFICATIONS)
        set(value) = prefs.edit { putInt(GESTURE_DOWN, value) }

    var gestureLeft: Int
        get() = prefs.getInt(GESTURE_LEFT, Constants.Gesture.DRAWER)
        set(value) = prefs.edit { putInt(GESTURE_LEFT, value) }

    var gestureRight: Int
        get() = prefs.getInt(GESTURE_RIGHT, Constants.Gesture.CALENDAR)
        set(value) = prefs.edit { putInt(GESTURE_RIGHT, value) }

    var gestureDoubleTap: Int
        get() = prefs.getInt(GESTURE_DOUBLE_TAP, Constants.Gesture.LOCK)
        set(value) = prefs.edit { putInt(GESTURE_DOUBLE_TAP, value) }

    var dateTimeVisibility: Int
        get() = prefs.getInt(DATE_TIME_VISIBILITY, Constants.DateTime.ON)
        set(value) = prefs.edit { putInt(DATE_TIME_VISIBILITY, value).apply() }

    var swipeLeftEnabled: Boolean
        get() = prefs.getBoolean(SWIPE_LEFT_ENABLED, true)
        set(value) = prefs.edit { putBoolean(SWIPE_LEFT_ENABLED, value).apply() }

    var swipeRightEnabled: Boolean
        get() = prefs.getBoolean(SWIPE_RIGHT_ENABLED, true)
        set(value) = prefs.edit { putBoolean(SWIPE_RIGHT_ENABLED, value).apply() }

    var appTheme: Int
        get() = prefs.getInt(APP_THEME, AppCompatDelegate.MODE_NIGHT_YES)
        set(value) = prefs.edit { putInt(APP_THEME, value).apply() }

    var textSizeScale: Float
        get() = prefs.getFloat(TEXT_SIZE_SCALE, 1.0f)
        set(value) = prefs.edit { putFloat(TEXT_SIZE_SCALE, value).apply() }

    var boldFont: Boolean
        get() = prefs.getBoolean(BOLD_FONT, false)
        set(value) = prefs.edit { putBoolean(BOLD_FONT, value).apply() }

    var proMessageShown: Boolean
        get() = prefs.getBoolean(PRO_MESSAGE_SHOWN, false)
        set(value) = prefs.edit { putBoolean(PRO_MESSAGE_SHOWN, value).apply() }

    var hideSetDefaultLauncher: Boolean
        get() = prefs.getBoolean(HIDE_SET_DEFAULT_LAUNCHER, false)
        set(value) = prefs.edit { putBoolean(HIDE_SET_DEFAULT_LAUNCHER, value).apply() }

    var screenTimeLastUpdated: Long
        get() = prefs.getLong(SCREEN_TIME_LAST_UPDATED, 0L)
        set(value) = prefs.edit { putLong(SCREEN_TIME_LAST_UPDATED, value).apply() }

    var launcherRestartTimestamp: Long
        get() = prefs.getLong(LAUNCHER_RESTART_TIMESTAMP, 0L)
        set(value) = prefs.edit { putLong(LAUNCHER_RESTART_TIMESTAMP, value).apply() }

    var shownOnDayOfYear: Int
        get() = prefs.getInt(SHOWN_ON_DAY_OF_YEAR, 0)
        set(value) = prefs.edit { putInt(SHOWN_ON_DAY_OF_YEAR, value).apply() }

    // Home button for recents feature disabled
    // var homeButtonShowRecents: Boolean
    //     get() = prefs.getBoolean(HOME_BUTTON_SHOW_RECENTS, false)
    //     set(value) = prefs.edit { putBoolean(HOME_BUTTON_SHOW_RECENTS, value).apply() }

    var hiddenApps: MutableSet<String>
        get() = prefs.getStringSet(HIDDEN_APPS, mutableSetOf()) as MutableSet<String>
        set(value) = prefs.edit { putStringSet(HIDDEN_APPS, value).apply() }

    var hiddenAppsUpdated: Boolean
        get() = prefs.getBoolean(HIDDEN_APPS_UPDATED, false)
        set(value) = prefs.edit { putBoolean(HIDDEN_APPS_UPDATED, value).apply() }

    var toShowHintCounter: Int
        get() = prefs.getInt(SHOW_HINT_COUNTER, 1)
        set(value) = prefs.edit { putInt(SHOW_HINT_COUNTER, value).apply() }

    var aboutClicked: Boolean
        get() = prefs.getBoolean(ABOUT_CLICKED, false)
        set(value) = prefs.edit { putBoolean(ABOUT_CLICKED, value).apply() }

    var rateClicked: Boolean
        get() = prefs.getBoolean(RATE_CLICKED, false)
        set(value) = prefs.edit { putBoolean(RATE_CLICKED, value).apply() }

    var wallpaperMsgShown: Boolean
        get() = prefs.getBoolean(WALLPAPER_MSG_SHOWN, false)
        set(value) = prefs.edit { putBoolean(WALLPAPER_MSG_SHOWN, value).apply() }

    var shareShownTime: Long
        get() = prefs.getLong(SHARE_SHOWN_TIME, 0L)
        set(value) = prefs.edit { putLong(SHARE_SHOWN_TIME, value).apply() }

    var appName1: String
        get() = prefs.getString(APP_NAME_1, "").toString()
        set(value) = prefs.edit { putString(APP_NAME_1, value).apply() }

    var appName2: String
        get() = prefs.getString(APP_NAME_2, "").toString()
        set(value) = prefs.edit { putString(APP_NAME_2, value).apply() }

    var appName3: String
        get() = prefs.getString(APP_NAME_3, "").toString()
        set(value) = prefs.edit { putString(APP_NAME_3, value).apply() }

    var appName4: String
        get() = prefs.getString(APP_NAME_4, "").toString()
        set(value) = prefs.edit { putString(APP_NAME_4, value).apply() }

    var appName5: String
        get() = prefs.getString(APP_NAME_5, "").toString()
        set(value) = prefs.edit { putString(APP_NAME_5, value).apply() }

    var appName6: String
        get() = prefs.getString(APP_NAME_6, "").toString()
        set(value) = prefs.edit { putString(APP_NAME_6, value).apply() }

    var appName7: String
        get() = prefs.getString(APP_NAME_7, "").toString()
        set(value) = prefs.edit { putString(APP_NAME_7, value).apply() }

    var appName8: String
        get() = prefs.getString(APP_NAME_8, "").toString()
        set(value) = prefs.edit { putString(APP_NAME_8, value).apply() }

    var appPackage1: String
        get() = prefs.getString(APP_PACKAGE_1, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_1, value).apply() }

    var appPackage2: String
        get() = prefs.getString(APP_PACKAGE_2, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_2, value).apply() }

    var appPackage3: String
        get() = prefs.getString(APP_PACKAGE_3, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_3, value).apply() }

    var appPackage4: String
        get() = prefs.getString(APP_PACKAGE_4, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_4, value).apply() }

    var appPackage5: String
        get() = prefs.getString(APP_PACKAGE_5, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_5, value).apply() }

    var appPackage6: String
        get() = prefs.getString(APP_PACKAGE_6, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_6, value).apply() }

    var appPackage7: String
        get() = prefs.getString(APP_PACKAGE_7, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_7, value).apply() }

    var appPackage8: String
        get() = prefs.getString(APP_PACKAGE_8, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_8, value).apply() }

    var appActivityClassName1: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_1, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_1, value).apply() }

    var appActivityClassName2: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_2, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_2, value).apply() }

    var appActivityClassName3: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_3, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_3, value).apply() }

    var appActivityClassName4: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_4, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_4, value).apply() }

    var appActivityClassName5: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_5, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_5, value).apply() }

    var appActivityClassName6: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_6, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_6, value).apply() }

    var appActivityClassName7: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_7, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_7, value).apply() }

    var appActivityClassName8: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_8, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_8, value).apply() }

    var appUser1: String
        get() = prefs.getString(APP_USER_1, "").toString()
        set(value) = prefs.edit { putString(APP_USER_1, value).apply() }

    var appUser2: String
        get() = prefs.getString(APP_USER_2, "").toString()
        set(value) = prefs.edit { putString(APP_USER_2, value).apply() }

    var appUser3: String
        get() = prefs.getString(APP_USER_3, "").toString()
        set(value) = prefs.edit { putString(APP_USER_3, value).apply() }

    var appUser4: String
        get() = prefs.getString(APP_USER_4, "").toString()
        set(value) = prefs.edit { putString(APP_USER_4, value).apply() }

    var appUser5: String
        get() = prefs.getString(APP_USER_5, "").toString()
        set(value) = prefs.edit { putString(APP_USER_5, value).apply() }

    var appUser6: String
        get() = prefs.getString(APP_USER_6, "").toString()
        set(value) = prefs.edit { putString(APP_USER_6, value).apply() }

    var appUser7: String
        get() = prefs.getString(APP_USER_7, "").toString()
        set(value) = prefs.edit { putString(APP_USER_7, value).apply() }

    var appUser8: String
        get() = prefs.getString(APP_USER_8, "").toString()
        set(value) = prefs.edit { putString(APP_USER_8, value).apply() }

    var appNameSwipeLeft: String
        get() = prefs.getString(APP_NAME_SWIPE_LEFT, "Camera").toString()
        set(value) = prefs.edit { putString(APP_NAME_SWIPE_LEFT, value).apply() }

    var appNameSwipeRight: String
        get() = prefs.getString(APP_NAME_SWIPE_RIGHT, "Phone").toString()
        set(value) = prefs.edit { putString(APP_NAME_SWIPE_RIGHT, value).apply() }

    var appPackageSwipeLeft: String
        get() = prefs.getString(APP_PACKAGE_SWIPE_LEFT, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_SWIPE_LEFT, value).apply() }

    var appActivityClassNameSwipeLeft: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_SWIPE_LEFT, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_SWIPE_LEFT, value).apply() }

    var appPackageSwipeRight: String
        get() = prefs.getString(APP_PACKAGE_SWIPE_RIGHT, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_SWIPE_RIGHT, value).apply() }

    var appActivityClassNameRight: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_SWIPE_RIGHT, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_SWIPE_RIGHT, value).apply() }

    var appUserSwipeLeft: String
        get() = prefs.getString(APP_USER_SWIPE_LEFT, "").toString()
        set(value) = prefs.edit { putString(APP_USER_SWIPE_LEFT, value).apply() }

    var appUserSwipeRight: String
        get() = prefs.getString(APP_USER_SWIPE_RIGHT, "").toString()
        set(value) = prefs.edit { putString(APP_USER_SWIPE_RIGHT, value).apply() }

    var clockAppPackage: String
        get() = prefs.getString(CLOCK_APP_PACKAGE, "").toString()
        set(value) = prefs.edit { putString(CLOCK_APP_PACKAGE, value).apply() }

    var clockAppUser: String
        get() = prefs.getString(CLOCK_APP_USER, "").toString()
        set(value) = prefs.edit { putString(CLOCK_APP_USER, value).apply() }

    var clockAppClassName: String?
        get() = prefs.getString(CLOCK_APP_CLASS_NAME, "").toString()
        set(value) = prefs.edit { putString(CLOCK_APP_CLASS_NAME, value).apply() }

    var calendarAppPackage: String
        get() = prefs.getString(CALENDAR_APP_PACKAGE, "").toString()
        set(value) = prefs.edit { putString(CALENDAR_APP_PACKAGE, value).apply() }

    var calendarAppUser: String
        get() = prefs.getString(CALENDAR_APP_USER, "").toString()
        set(value) = prefs.edit { putString(CALENDAR_APP_USER, value).apply() }

    var calendarAppClassName: String?
        get() = prefs.getString(CALENDAR_APP_CLASS_NAME, "").toString()
        set(value) = prefs.edit { putString(CALENDAR_APP_CLASS_NAME, value).apply() }

    var screenTimeAppPackage: String
        get() = prefs.getString(SCREEN_TIME_APP_PACKAGE, "").toString()
        set(value) = prefs.edit { putString(SCREEN_TIME_APP_PACKAGE, value).apply() }

    var screenTimeAppUser: String
        get() = prefs.getString(SCREEN_TIME_APP_USER, "").toString()
        set(value) = prefs.edit { putString(SCREEN_TIME_APP_USER, value).apply() }

    var screenTimeAppClassName: String?
        get() = prefs.getString(SCREEN_TIME_APP_CLASS_NAME, "").toString()
        set(value) = prefs.edit { putString(SCREEN_TIME_APP_CLASS_NAME, value).apply() }

    var isShortcut1: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_1, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_1, value) }

    var shortcutId1: String
        get() = prefs.getString(SHORTCUT_ID_1, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_1, value) }

    var isShortcut2: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_2, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_2, value) }

    var shortcutId2: String
        get() = prefs.getString(SHORTCUT_ID_2, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_2, value) }

    var isShortcut3: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_3, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_3, value) }

    var shortcutId3: String
        get() = prefs.getString(SHORTCUT_ID_3, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_3, value) }

    var isShortcut4: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_4, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_4, value) }

    var shortcutId4: String
        get() = prefs.getString(SHORTCUT_ID_4, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_4, value) }

    var isShortcut5: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_5, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_5, value) }

    var shortcutId5: String
        get() = prefs.getString(SHORTCUT_ID_5, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_5, value) }

    var isShortcut6: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_6, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_6, value) }

    var shortcutId6: String
        get() = prefs.getString(SHORTCUT_ID_6, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_6, value) }

    var isShortcut7: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_7, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_7, value) }

    var shortcutId7: String
        get() = prefs.getString(SHORTCUT_ID_7, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_7, value) }

    var isShortcut8: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_8, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_8, value) }

    var shortcutId8: String
        get() = prefs.getString(SHORTCUT_ID_8, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_8, value) }

    var shortcutIdSwipeLeft: String
        get() = prefs.getString(SHORTCUT_ID_SWIPE_LEFT, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_SWIPE_LEFT, value) }

    var isShortcutSwipeLeft: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_SWIPE_LEFT, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_SWIPE_LEFT, value) }

    var shortcutIdSwipeRight: String
        get() = prefs.getString(SHORTCUT_ID_SWIPE_RIGHT, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_SWIPE_RIGHT, value) }

    var isShortcutSwipeRight: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_SWIPE_RIGHT, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_SWIPE_RIGHT, value) }

    fun getAppName(location: Int): String {
        return when (location) {
            1 -> prefs.getString(APP_NAME_1, "").toString()
            2 -> prefs.getString(APP_NAME_2, "").toString()
            3 -> prefs.getString(APP_NAME_3, "").toString()
            4 -> prefs.getString(APP_NAME_4, "").toString()
            5 -> prefs.getString(APP_NAME_5, "").toString()
            6 -> prefs.getString(APP_NAME_6, "").toString()
            7 -> prefs.getString(APP_NAME_7, "").toString()
            8 -> prefs.getString(APP_NAME_8, "").toString()
            else -> ""
        }
    }

    fun getAppPackage(location: Int): String {
        return when (location) {
            1 -> prefs.getString(APP_PACKAGE_1, "").toString()
            2 -> prefs.getString(APP_PACKAGE_2, "").toString()
            3 -> prefs.getString(APP_PACKAGE_3, "").toString()
            4 -> prefs.getString(APP_PACKAGE_4, "").toString()
            5 -> prefs.getString(APP_PACKAGE_5, "").toString()
            6 -> prefs.getString(APP_PACKAGE_6, "").toString()
            7 -> prefs.getString(APP_PACKAGE_7, "").toString()
            8 -> prefs.getString(APP_PACKAGE_8, "").toString()
            else -> ""
        }
    }

    fun getAppActivityClassName(location: Int): String {
        return when (location) {
            1 -> prefs.getString(APP_ACTIVITY_CLASS_NAME_1, "").toString()
            2 -> prefs.getString(APP_ACTIVITY_CLASS_NAME_2, "").toString()
            3 -> prefs.getString(APP_ACTIVITY_CLASS_NAME_3, "").toString()
            4 -> prefs.getString(APP_ACTIVITY_CLASS_NAME_4, "").toString()
            5 -> prefs.getString(APP_ACTIVITY_CLASS_NAME_5, "").toString()
            6 -> prefs.getString(APP_ACTIVITY_CLASS_NAME_6, "").toString()
            7 -> prefs.getString(APP_ACTIVITY_CLASS_NAME_7, "").toString()
            8 -> prefs.getString(APP_ACTIVITY_CLASS_NAME_8, "").toString()
            else -> ""
        }
    }

    fun getAppUser(location: Int): String {
        return when (location) {
            1 -> prefs.getString(APP_USER_1, "").toString()
            2 -> prefs.getString(APP_USER_2, "").toString()
            3 -> prefs.getString(APP_USER_3, "").toString()
            4 -> prefs.getString(APP_USER_4, "").toString()
            5 -> prefs.getString(APP_USER_5, "").toString()
            6 -> prefs.getString(APP_USER_6, "").toString()
            7 -> prefs.getString(APP_USER_7, "").toString()
            8 -> prefs.getString(APP_USER_8, "").toString()
            else -> ""
        }
    }

    fun getShortcutId(location: Int): String {
        return when (location) {
            1 -> shortcutId1
            2 -> shortcutId2
            3 -> shortcutId3
            4 -> shortcutId4
            5 -> shortcutId5
            6 -> shortcutId6
            7 -> shortcutId7
            8 -> shortcutId8
            else -> ""
        }
    }

    fun getIsShortcut(location: Int): Boolean {
        return when (location) {
            1 -> isShortcut1
            2 -> isShortcut2
            3 -> isShortcut3
            4 -> isShortcut4
            5 -> isShortcut5
            6 -> isShortcut6
            7 -> isShortcut7
            8 -> isShortcut8
            else -> false
        }
    }

    fun setAppActivityClassName(location: Int, activityClassName: String) {
        when (location) {
            1 -> appActivityClassName1 = activityClassName
            2 -> appActivityClassName2 = activityClassName
            3 -> appActivityClassName3 = activityClassName
            4 -> appActivityClassName4 = activityClassName
            5 -> appActivityClassName5 = activityClassName
            6 -> appActivityClassName6 = activityClassName
            7 -> appActivityClassName7 = activityClassName
            8 -> appActivityClassName8 = activityClassName
        }
    }

    fun updateAppActivityClassName(packageName: String, activityClassName: String) {
        for (i in 1..8) {
            if (getAppPackage(i) == packageName) setAppActivityClassName(i, activityClassName)
        }
        if (clockAppPackage == packageName) clockAppClassName = activityClassName
        if (calendarAppPackage == packageName) calendarAppClassName = activityClassName
        if (screenTimeAppPackage == packageName) screenTimeAppClassName = activityClassName
        if (appPackageSwipeLeft == packageName) appActivityClassNameSwipeLeft = activityClassName
        if (appPackageSwipeRight == packageName) appActivityClassNameRight = activityClassName
    }

    fun getAppRenameLabel(appPackage: String): String = prefs.getString(appPackage, "").toString()

    fun setAppRenameLabel(appPackage: String, renameLabel: String) = prefs.edit { putString(appPackage, renameLabel) }

    companion object {
        @Volatile
        private var shared: Prefs? = null

        /**
         * One instance for the places that ask on every tap, row or frame (haptics, icon tint,
         * animations on or off), so they do not build a new one each time.
         */
        fun shared(context: Context): Prefs =
            shared ?: Prefs(context.applicationContext).also { shared = it }
    }
}