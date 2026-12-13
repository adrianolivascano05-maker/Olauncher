package app.olauncher.data

object Constants {

    /** Typeface of the whole app, chosen in Personalize; Manrope is the default. */
    object AppFont {
        const val MANROPE = 0
        const val OUTFIT = 1
        const val NUNITO = 2
        const val LORA = 3
        const val SPACE_GROTESK = 4
        const val SYSTEM = 5
        const val MONO = 6
        const val CONDENSED = 7
        val ALL = listOf(MANROPE, OUTFIT, NUNITO, LORA, SPACE_GROTESK, SYSTEM, MONO, CONDENSED)
    }

    object ClockStyle {
        const val RING = 0
        const val LARGE = 1
    }

    object DateFormat {
        const val LONG = 0
        const val SHORT = 1
        const val DAY_MONTH = 2
        const val NUMERIC = 3
        val ALL = listOf(LONG, SHORT, DAY_MONTH, NUMERIC)
    }

    object FavSize {
        const val SMALL = 0
        const val NORMAL = 1
        const val LARGE = 2
        val ALL = listOf(SMALL, NORMAL, LARGE)
        fun scale(size: Int) = when (size) {
            SMALL -> 0.85f
            LARGE -> 1.15f
            else -> 1f
        }
    }

    object CornerAction {
        const val CAMERA = 0
        const val TORCH = 1
        const val PHONE = 2
        const val NONE = 3
        val ALL = listOf(CAMERA, TORCH, PHONE, NONE)
    }

    object DrawerSort {
        const val ALPHABETICAL = 0
        const val MOST_USED = 1
    }

    /** Accent colours for the ring, the agenda and the small highlights on home, with their names. */
    object Accent {
        const val BLUE = 0
        val COLORS = listOf(
            0xFF8AB4F8.toInt(), // blue
            0xFF81C995.toInt(), // green
            0xFFFDD663.toInt(), // amber
            0xFFF28B82.toInt(), // rose
            0xFFC58AF9.toInt(), // lilac
            0xFFE8EAED.toInt(), // white
        )
        val NAMES = listOf(
            app.olauncher.R.string.accent_blue,
            app.olauncher.R.string.accent_green,
            app.olauncher.R.string.accent_amber,
            app.olauncher.R.string.accent_rose,
            app.olauncher.R.string.accent_lilac,
            app.olauncher.R.string.accent_white,
        )

        fun color(index: Int): Int = COLORS[index.coerceIn(0, COLORS.lastIndex)]
    }

    /** Background of the app list */
    object DrawerBackground {
        const val DARK = 0
        const val GLASS = 1
        const val CLEAR = 2
        val ALL = listOf(DARK, GLASS, CLEAR)
    }


    object Key {
        const val FLAG = "flag"
        const val RENAME = "rename"
    }

    object Dialog {
        const val ABOUT = "ABOUT"
        const val WALLPAPER = "WALLPAPER"
        const val REVIEW = "REVIEW"
        const val RATE = "RATE"
        const val SHARE = "SHARE"
        const val HIDDEN = "HIDDEN"
        const val KEYBOARD = "KEYBOARD"
        const val DIGITAL_WELLBEING = "DIGITAL_WELLBEING"
        const val PRO_MESSAGE = "PRO_MESSAGE"
    }

    object UserState {
        const val START = "START"
        const val WALLPAPER = "WALLPAPER"
        const val REVIEW = "REVIEW"
        const val RATE = "RATE"
        const val SHARE = "SHARE"
    }

    /** What a home-screen gesture does. Stored as Int in Prefs, so never renumber. */
    object Gesture {
        const val NONE = 0
        const val DRAWER = 1
        const val GOOGLE = 2
        const val NOTIFICATIONS = 3
        const val LOCK = 4
        const val CAMERA = 5
        const val CALENDAR = 6
        const val APP = 7

        /** Order in which a tap on a setting row cycles through the actions. */
        val ALL = listOf(DRAWER, GOOGLE, NOTIFICATIONS, LOCK, CAMERA, CALENDAR, APP, NONE)
    }

    object DateTime {
        const val OFF = 0
        const val ON = 1
        const val DATE_ONLY = 2

        fun isTimeVisible(dateTimeVisibility: Int): Boolean {
            return dateTimeVisibility == ON
        }

        fun isDateVisible(dateTimeVisibility: Int): Boolean {
            return dateTimeVisibility == ON || dateTimeVisibility == DATE_ONLY
        }
    }

    object CharacterIndicator {
        const val SHOW = 102
        const val HIDE = 101
    }

    val CLOCK_APP_PACKAGES = arrayOf(
        "com.google.android.deskclock", //Google Clock
        "com.sec.android.app.clockpackage", //Samsung Clock
        "com.oneplus.deskclock", //OnePlus Clock
        "com.miui.clock", //Xiaomi Clock
    )

    const val WALL_TYPE_LIGHT = "light"
    const val WALL_TYPE_DARK = "dark"

//    const val THEME_MODE_DARK = 0
//    const val THEME_MODE_LIGHT = 1
//    const val THEME_MODE_SYSTEM = 2

    const val FLAG_LAUNCH_APP = 100
    const val FLAG_HIDDEN_APPS = 101

    const val FLAG_SET_HOME_APP_1 = 1
    const val FLAG_SET_HOME_APP_2 = 2
    const val FLAG_SET_HOME_APP_3 = 3
    const val FLAG_SET_HOME_APP_4 = 4
    const val FLAG_SET_HOME_APP_5 = 5
    const val FLAG_SET_HOME_APP_6 = 6
    const val FLAG_SET_HOME_APP_7 = 7
    const val FLAG_SET_HOME_APP_8 = 8

    const val FLAG_SET_SWIPE_LEFT_APP = 11
    const val FLAG_SET_SWIPE_RIGHT_APP = 12
    const val FLAG_SET_CLOCK_APP = 13
    const val FLAG_SET_CALENDAR_APP = 14
    const val FLAG_SET_SCREEN_TIME_APP = 15

    const val REQUEST_CODE_ENABLE_ADMIN = 666
    const val REQUEST_CODE_LAUNCHER_SELECTOR = 678

    const val HINT_RATE_US = 15

    const val LONG_PRESS_DELAY_MS = 150L
    const val ONE_DAY_IN_MILLIS = 86400000L
    const val ONE_HOUR_IN_MILLIS = 3600000L
    const val ONE_MINUTE_IN_MILLIS = 60000L

    const val MIN_ANIM_REFRESH_RATE = 30f

    const val URL_ABOUT_OLAUNCHER = "https://tanujnotes.substack.com/p/olauncher-minimal-af-launcher?utm_source=olauncher"
    const val URL_OLAUNCHER_PRIVACY = "https://tanujnotes.notion.site/Olauncher-Privacy-Policy-dd6ac5101ddd4b3da9d27057889d44ab"
    const val URL_DOUBLE_TAP = "https://tanujnotes.notion.site/Double-tap-to-lock-Olauncher-0f7fb103ec1f47d7a90cdfdcd7fb86ef"
    const val URL_OLAUNCHER_GITHUB = "https://www.github.com/tanujnotes/Olauncher"
    const val URL_OLAUNCHER_PLAY_STORE = "https://play.google.com/store/apps/details?id=app.olauncher"
    const val URL_OLAUNCHER_PRO = "https://play.google.com/store/apps/details?id=app.prolauncher"
    const val URL_PLAY_STORE_DEV = "https://play.google.com/store/apps/dev?id=7198807840081074933"
    const val URL_TWITTER_TANUJ = "https://x.com/tanujnotes"
    const val URL_NTS = "https://play.google.com/store/apps/details?id=com.makenotetoself"
    const val URL_PENTASTIC = "https://play.google.com/store/apps/details?id=app.pentastic"
    const val URL_DEFAULT_DARK_WALLPAPER = "https://images.unsplash.com/photo-1512551980832-13df02babc9e"
    const val URL_DEFAULT_LIGHT_WALLPAPER = "https://images.unsplash.com/photo-1515549832467-8783363e19b6"
    const val URL_DUCK_SEARCH = "https://duck.co/?q="
    const val URL_DIGITAL_WELLBEING_LEARN_MORE = "https://tanujnotes.substack.com/p/digital-wellbeing-app-on-android?utm_source=olauncher"

    const val DIGITAL_WELLBEING_PACKAGE_NAME = "com.google.android.apps.wellbeing"
    const val DIGITAL_WELLBEING_ACTIVITY = "com.google.android.apps.wellbeing.settings.TopLevelSettingsActivity"
    const val DIGITAL_WELLBEING_SAMSUNG_PACKAGE_NAME = "com.samsung.android.forest"
    const val DIGITAL_WELLBEING_SAMSUNG_ACTIVITY = "com.samsung.android.forest.launcher.LauncherActivity"
    const val WALLPAPER_WORKER_NAME = "WALLPAPER_WORKER_NAME"
}