package app.olauncher.ui

import app.olauncher.helper.haptic
import app.olauncher.helper.Backup
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.TypedValue
import app.olauncher.helper.FontWeight
import app.olauncher.helper.appTypeface
import app.olauncher.helper.formatHomeDate
import android.Manifest
import android.app.AlarmManager
import android.app.admin.DevicePolicyManager
import android.appwidget.AppWidgetHostView
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.widget.AdapterView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.activity.OnBackPressedCallback
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppControl
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Favorite
import app.olauncher.data.Favorites
import app.olauncher.data.Prefs
import app.olauncher.databinding.FragmentHomeBinding
import app.olauncher.helper.AgendaEvent
import app.olauncher.helper.CalendarInfo
import app.olauncher.helper.DeviceAuth
import app.olauncher.helper.HomeWidgetHost
import app.olauncher.helper.WidgetFlow
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.dpToPx
import app.olauncher.helper.expandNotificationDrawer
import app.olauncher.helper.getUserHandleFromString
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import app.olauncher.helper.AppIcons
import app.olauncher.helper.createDialog
import app.olauncher.helper.hasCalendarPermission
import app.olauncher.helper.isPackageInstalled
import app.olauncher.helper.isSystemAnimationsDisabled
import app.olauncher.helper.openAlarmApp
import app.olauncher.helper.openCalendar
import app.olauncher.helper.openCameraApp
import app.olauncher.helper.setWallpaperFromPhoto
import app.olauncher.helper.showToast
import app.olauncher.helper.visibleCalendars
import app.olauncher.helper.upcomingEvents
import app.olauncher.helper.julianDay
import app.olauncher.helper.nameTypeface
import app.olauncher.listener.DeviceAdmin
import app.olauncher.listener.OnSwipeTouchListener
import app.olauncher.listener.ViewSwipeTouchListener
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import android.content.ContentUris
import android.provider.CalendarContract

class HomeFragment : BaseFragment(), View.OnClickListener, View.OnLongClickListener {

    private lateinit var prefs: Prefs
    private lateinit var viewModel: MainViewModel
    private lateinit var deviceManager: DevicePolicyManager

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private var defaultTextColors: ColorStateList? = null
    private var nightShown = false

    /** Favourite app labels on screen; each one's tag is its index in the favourites list. */
    private val homeAppViews = mutableListOf<TextView>()

    /** The ones whose app is no longer there, drawn dimmed. */
    private val ghostViews = HashSet<View>()
    private var favorites: List<Favorite> = emptyList()

    private var shownWidgetIds: List<Int> = emptyList()

    /**
     * The widget cards by id, in the order shown. They outlive the home view (the app list
     * replaces it and it is built again on the way back), so a widget is fetched from its app
     * and inflated once, not on every return.
     */
    private val widgetCards = LinkedHashMap<Int, FrameLayout>()

    /** What the favourites on screen were built from; null when there are none built yet. */
    private var favouritesShown: String? = null
    /** Last level from the battery broadcast, so the ring and the text always agree. */
    private var batteryPercent = -1
    private var batteryCharging = false
    private var events: List<AgendaEvent> = emptyList()
    /** Index into [FITS] the favourites are laid out with, and event rows on the agenda (-1: hidden). */
    private var favFit = 0
    private var agendaRows = -1
    /** Measures a favourite's row at a given size, styled like the real ones. */
    private val scratchText by lazy {
        TextView(requireContext()).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextLarge)
            typeface = requireContext().nameTypeface()
            maxLines = 1
            text = "Ág"
        }
    }
    private var eventsLoadedAt = 0L

    private val minuteTicker = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (_binding == null) return
            if (isNightNow() != nightShown) populateHomeScreen(true)
            else showNextEvent()
            binding.homeAgenda.refresh()
            updateHomeInfo()
            showFocusStatus()
            if (System.currentTimeMillis() - eventsLoadedAt > EVENTS_REFRESH_MS) loadEvents()
        }
    }

    /** The ring around the clock is the battery: it follows every change of level or charger. */
    private val batteryWatcher = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (_binding == null || intent == null) return
            showBattery(intent)
            updateHomeInfo()
        }
    }

    private val pickWallpaper = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) context?.setWallpaperFromPhoto(uri)
    }

    /** Settings to a JSON file the person picks, and back. */
    private val exportBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val context = context ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        try {
            // No stream means nothing was written: a failure too, not a silent success
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("no stream")
            out.use { it.write(Backup.toJson(prefs).toByteArray()) }
            context.showToast(getString(R.string.backup_saved))
        } catch (e: Exception) {
            context.showToast(getString(R.string.backup_save_failed), Toast.LENGTH_LONG)
        }
    }

    private val importBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val context = context ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        val text = try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        } catch (e: Exception) {
            null
        }
        val values = text?.let { Backup.read(prefs, it) }
        if (values == null) {
            context.showToast(getString(R.string.backup_failed))
            return@registerForActivityResult
        }
        val restore = {
            Backup.restore(prefs, values)
            context.showToast(getString(R.string.backup_restored))
            recreateSoon()
        }
        val control = AppControl(context)
        // A backup is no way around the pauses and limits: changing them waits like anywhere else
        if (control.hasAnything && Backup.changesRestrictions(prefs, values)) binding.root.post {
            val activity = activity ?: return@post
            val wait = { ProtectWait.confirm(activity, getString(R.string.protect_what_import), restore) }
            if (control.rules().values.any { it.lock })
                DeviceAuth.authenticate(activity, getString(R.string.backup_import)) { wait() }
            else wait()
        } else restore()
    }

    /** After the dialogs have gone: the font and the text size need the screens built again. */
    private fun recreateSoon() {
        val activity = activity ?: return
        binding.root.postDelayed({ if (!activity.isFinishing) activity.recreate() }, RECREATE_DELAY_MS)
    }

    private val askCalendar = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val context = context ?: return@registerForActivityResult
        if (granted) {
            prefs.ringEvents = true
            loadEvents()
        } else {
            prefs.ringEvents = false
            context.showToast(R.string.calendar_permission_denied, Toast.LENGTH_LONG)
        }
        // The settings sheet is still open under the question: its rows say what was answered
        PersonalizeDialog.refresh()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        viewModel = activity?.run {
            ViewModelProvider(this)[MainViewModel::class.java]
        } ?: throw Exception("Invalid Activity")

        deviceManager = context?.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

        defaultTextColors = binding.date.textColors
        fitSystemBars()
        binding.root.viewTreeObserver.addOnGlobalLayoutListener(homeFitter)
        initAgenda()
        initObservers()
        setHomeAlignment(prefs.homeAlignment)
        initSwipeTouchListener()
        initClickListeners()
    }

    override fun onResume() {
        super.onResume()
        populateHomeScreen(false)
        populateWidgets()
        applyWallpaperDim()
        loadEvents()
        // The entrance is for arriving (the phone was unlocked, the launcher just started), not
        // for every return from an app or from the list: then home is simply there
        playHomeIntro(HomeIntro.due)
        HomeIntro.due = false
        recheckFavourites()
        ContextCompat.registerReceiver(
            requireContext(), minuteTicker, IntentFilter(Intent.ACTION_TIME_TICK), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        // The battery broadcast is sticky: registering hands back the current level at once.
        ContextCompat.registerReceiver(
            requireContext(), batteryWatcher, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
        )?.let { showBattery(it) }
        viewModel.isOlauncherDefault()
        (requireContext().getSystemService(Context.CAMERA_SERVICE) as? CameraManager)?.let { manager ->
            if (prefs.cornerAction == Constants.CornerAction.TORCH) {
                torchCameraId = torchCamera(manager)
                try {
                    manager.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
        if (prefs.showStatusBar) showStatusBar()
        else hideStatusBar()
        // Back from a screen opened from the settings sheet: the sheet again, where it was
        val place = PersonalizeDialog.takePlace()
        if (place != null) binding.root.post { if (_binding != null && isResumed) openPersonalize(place) }
        else PersonalizeDialog.refresh()
    }

    override fun onPause() {
        _binding?.homeAgenda?.fold()
        try {
            (requireContext().getSystemService(Context.CAMERA_SERVICE) as? CameraManager)?.unregisterTorchCallback(torchCallback)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        try {
            requireContext().unregisterReceiver(minuteTicker)
        } catch (e: IllegalArgumentException) {
            e.printStackTrace()
        }
        try {
            requireContext().unregisterReceiver(batteryWatcher)
        } catch (e: IllegalArgumentException) {
            e.printStackTrace()
        }
        super.onPause()
    }

    private val homeFitter = android.view.ViewTreeObserver.OnGlobalLayoutListener { fitHome() }

    /** Back folds the agenda while a day is unfolded. */
    private val agendaBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            _binding?.homeAgenda?.fold()
        }
    }

    /**
     * Shares the column out, favourites first: every favourite stays in view, at a smaller
     * size or in two columns when there are many. The agenda gets the room left (up to three
     * events, then just the week strip, then nothing), and widgets never squeeze the
     * favourites out. Runs on every layout; it only changes something when the room or
     * the content changed, so it settles at once.
     */
    private fun fitHome() {
        val binding = _binding ?: return
        val column = binding.homeColumn
        val inner = column.height - column.paddingTop - column.paddingBottom
        if (inner <= 0) return
        val dateTime = if (binding.dateTimeLayout.isVisible) binding.dateTimeLayout.height else 0
        val notice = if (binding.setDefaultLauncher.isVisible) binding.setDefaultLauncher.height else 0
        val count = homeAppViews.size

        val agendaCard = binding.homeAgenda
        if (agendaCard.unfolded) {
            if (!agendaWanted() || !agendaCard.isVisible) {
                agendaCard.fold()
                return
            }
            // Unfolded, the day takes what the favourites leave it; they stay, smaller if need be
            val room = inner - dateTime - notice - binding.homeWidgetsScroll.height
            val fixed = agendaCard.heightFor(0) + 12.dpToPx()
            val fit = FITS.indices.firstOrNull { room - fixed - favouritesHeight(count, it) >= UNFOLDED_MIN_DP.dpToPx() }
                ?: FITS.lastIndex
            if (fit != favFit) {
                favFit = fit
                arrangeFavourites()
            }
            agendaCard.setUnfoldedRoom(room - fixed - favouritesHeight(count, fit))
            return
        }

        binding.homeWidgetsScroll.maxHeight = maxOf(0, inner - dateTime - notice - favouritesHeight(count, FITS.lastIndex))
        val room = inner - dateTime - notice - binding.homeWidgetsScroll.height

        val agendaWanted = agendaWanted()
        val options = sequence {
            // Written bigger on purpose, the favourites keep that size: the agenda gives way first,
            // or one more step of the slider could make them smaller
            if (agendaWanted && favScale() > 1f) for (rows in AgendaCardView.MAX_ROWS downTo 0) yield(rows to 0)
            if (agendaWanted) {
                for (rows in AgendaCardView.MAX_ROWS downTo 1) for (fit in 0..1) yield(rows to fit)
                for (rows in AgendaCardView.MAX_ROWS downTo 1) yield(rows to 2)
                for (fit in FITS.indices) yield(0 to fit)
            }
            for (fit in FITS.indices) yield(-1 to fit)
        }
        val (rows, fit) = options.firstOrNull { (rows, fit) ->
            val agenda = if (rows < 0) 0 else binding.homeAgenda.heightFor(rows)
            agenda + favouritesHeight(count, fit) <= room
        } ?: (-1 to FITS.lastIndex)

        if (rows != agendaRows) {
            agendaRows = rows
            // Rows first: the card builds itself once, as it comes into view
            if (rows >= 0) binding.homeAgenda.setMaxRows(rows)
            binding.homeAgenda.isVisible = rows >= 0
            showNextEvent()
        }
        if (fit != favFit) {
            favFit = fit
            arrangeFavourites()
        }
    }

    private fun agendaWanted(): Boolean =
        prefs.ringEvents && requireContext().hasCalendarPermission()

    /** Favourite names smaller or larger than the design, as chosen in Text size. */
    private fun favScale() = prefs.favScale

    /** Height of the favourites list laid out with [FITS] entry [fit]. */
    private fun favouritesHeight(count: Int, fit: Int): Int {
        val apps = binding.homeAppsLayout
        val frame = apps.paddingTop + apps.paddingBottom
        if (count == 0) {
            var content = 0
            for (i in 0 until apps.childCount) content += apps.getChildAt(i).height
            return frame + content
        }
        val option = FITS[fit]
        val rows = (count + option.columns - 1) / option.columns
        return frame + rows * favouriteRowHeight(option)
    }

    private fun favouriteRowHeight(option: FavouriteFit): Int {
        scratchText.textSize = option.sp * favScale()
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        scratchText.measure(unspecified, unspecified)
        return scratchText.measuredHeight + 2 * favouritePadding(option)
    }

    private fun favouritePadding(option: FavouriteFit) =
        (resources.getDimensionPixelSize(R.dimen.home_app_padding_vertical) * option.padding).toInt()

    /** Lays the favourite labels out with the current fit: one column, or two side by side. */
    private fun arrangeFavourites() {
        val layout = binding.homeAppsLayout
        if (homeAppViews.isEmpty()) return
        val option = FITS[favFit]
        val padding = favouritePadding(option)
        homeAppViews.forEach { view ->
            (view.parent as? ViewGroup)?.removeView(view)
            view.textSize = option.sp * favScale()
            view.setPadding(0, padding, 0, padding)
            favouriteIcon(view)?.let { putFavouriteIcon(view, it) }
        }
        layout.removeAllViews()
        if (option.columns == 1) {
            // A name answers past its last letter, well into the middle of the screen, so it is
            // easy to hit; the right side stays free for the long press and the swipes of home
            val reach = (resources.displayMetrics.widthPixels * FAVOURITE_REACH).toInt()
            homeAppViews.forEach {
                it.minWidth = reach
                layout.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            return
        }
        homeAppViews.forEach { it.minWidth = 0 }
        // Two columns, read down the first and then the second
        val perColumn = (homeAppViews.size + 1) / 2
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
        }
        homeAppViews.chunked(perColumn).forEach { chunk ->
            val col = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                clipChildren = false
                gravity = Gravity.TOP or prefs.homeAlignment
            }
            chunk.forEach {
                col.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 12.dpToPx() })
        }
        layout.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    // ---------------------------------------------------------------- Agenda

    private fun initAgenda() {
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, agendaBack)
        binding.homeAgenda.onOpen = { openCalendarApp() }
        binding.homeAgenda.onNewEvent = { dayStart -> openInCalendar(newEventIntent(dayStart)) }
        binding.homeAgenda.onUnfoldChanged = { unfolded -> showAgendaUnfolded(unfolded) }
        binding.homeAgenda.onDay = { millis ->
            val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").also { ContentUris.appendId(it, millis) }.build()
            openInCalendar(Intent(Intent.ACTION_VIEW, uri))
        }
        binding.homeAgenda.onEvent = { event -> openEvent(event) }
        binding.homeAgenda.onEventHold = { event -> showEventMenu(event) }
        // Back from the app list the events read before are shown at once, not a moment later
        binding.homeAgenda.setEvents(events)
    }

    private fun openEvent(event: AgendaEvent) = openInCalendar(
        Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end)
    )

    /**
     * Long press on an event of the agenda: hide it from home (this day, or every time it
     * repeats), or hide its whole calendar. Nothing changes in Calendar itself; hidden events
     * come back from Personalize › Agenda › Hidden events.
     */
    private fun showEventMenu(event: AgendaEvent) {
        val context = requireContext()
        val title = event.title.ifBlank { getString(R.string.agenda_untitled) }
        val hide = { key: String ->
            prefs.agendaHiddenEvents = prefs.agendaHiddenEvents.filterNot { it.substringBefore('|') == key }.toSet() +
                    "$key|$title"
            context.showToast(getString(R.string.agenda_event_hidden), Toast.LENGTH_LONG)
            loadEvents()
        }
        val actions = mutableListOf<MenuAction>()
        if (event.recurring) {
            actions.add(MenuAction(getString(R.string.agenda_hide_day)) { hide(event.dayKey) })
            actions.add(MenuAction(getString(R.string.agenda_hide_series)) { hide(event.seriesKey) })
        } else {
            actions.add(MenuAction(getString(R.string.agenda_hide_event)) { hide(event.seriesKey) })
        }
        // Which calendar it is on is read in the background; the menu opens with the answer
        val appContext = context.applicationContext
        background.execute {
            val calendar = appContext.visibleCalendars().firstOrNull { it.id == event.calendarId }
            mainHandler.post { if (_binding != null && isResumed) showEventMenu(event, title, actions, calendar) }
        }
    }

    private fun showEventMenu(event: AgendaEvent, title: String, actions: MutableList<MenuAction>, calendar: CalendarInfo?) {
        val context = requireContext()
        if (calendar != null) {
            actions.add(MenuAction(getString(R.string.agenda_hide_calendar, calendar.name.ifBlank { calendar.account })) {
                prefs.agendaHiddenCalendars = prefs.agendaHiddenCalendars + calendar.id.toString()
                context.showToast(getString(R.string.agenda_calendar_hidden), Toast.LENGTH_LONG)
                loadEvents()
            })
        }
        actions.add(MenuAction(getString(R.string.agenda_open_event)) { openEvent(event) })
        HomeAppMenu.showActions(context, title, actions)
    }

    /** A day unfolds in place: the favourites stay, at a smaller size if the day needs the room. */
    private fun showAgendaUnfolded(unfolded: Boolean) {
        val binding = _binding ?: return
        agendaBack.isEnabled = unfolded
        if (isResumed) {
            // The card grows and shrinks as a whole; its rows are rebuilt and would only flicker
            TransitionManager.beginDelayedTransition(
                binding.homeColumn, homeTransition(280).apply { excludeChildren(binding.homeAgenda, true) }
            )
        }
        if (unfolded) fitHome()
    }

    /** A new event on [dayStart]: at the next full hour today, at 9:00 on other days, an hour long. */
    private fun newEventIntent(dayStart: Long): Intent {
        val now = Calendar.getInstance()
        val begin = Calendar.getInstance().apply { timeInMillis = dayStart }
        if (julianDay(dayStart) == julianDay(now.timeInMillis)) {
            begin.timeInMillis = now.timeInMillis
            begin.add(Calendar.HOUR_OF_DAY, 1)
            begin.set(Calendar.MINUTE, 0)
        } else {
            begin.set(Calendar.HOUR_OF_DAY, 9)
            begin.set(Calendar.MINUTE, 0)
        }
        begin.set(Calendar.SECOND, 0)
        begin.set(Calendar.MILLISECOND, 0)
        val start = begin.timeInMillis
        return Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + HOUR_MS)
    }

    /** Opens [intent] in the calendar app chosen in settings if there is one, else any; the app itself as a last resort. */
    private fun openInCalendar(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val chosen = prefs.calendarAppPackage
        val tries = if (chosen.isBlank()) listOf(intent) else listOf(Intent(intent).setPackage(chosen), intent)
        for (attempt in tries) {
            try {
                startActivity(attempt)
                return
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        openCalendarApp()
    }

    /** The window is edge to edge: keep the home content clear of the navigation and status bars. */
    private fun fitSystemBars() {
        val column = binding.homeColumn
        val baseTop = column.paddingTop
        val baseBottom = column.paddingBottom
        val camera = binding.homeCamera
        val cameraBottom = (camera.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainLayout) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            column.updatePadding(
                top = maxOf(baseTop, bars.top + 12.dpToPx()),
                bottom = baseBottom + bars.bottom,
                left = bars.left,
                right = bars.right,
            )
            camera.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = cameraBottom + bars.bottom }
            insets
        }
        ViewCompat.requestApplyInsets(binding.mainLayout)
    }

    /** The battery ring draws itself and the apps rise in one after another. */
    private fun playHomeIntro(arriving: Boolean) {
        if (!arriving) return
        val animate = !requireContext().isSystemAnimationsDisabled()
        binding.dayRing.playIntro(animate)
        if (!animate) return
        val rise = 14.dpToPx().toFloat()
        homeAppViews.forEachIndexed { index, view ->
            view.animate().cancel()
            view.alpha = 0f
            view.translationY = rise
            view.animate()
                .alpha(restAlpha(view))
                .translationY(0f)
                .setStartDelay(index * 45L)
                .setDuration(420)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        }
    }

    private fun applyWallpaperDim() {
        val alpha = (prefs.wallpaperDim.coerceIn(0, 90) * 255) / 100
        binding.mainLayout.setBackgroundColor(Color.argb(alpha, 0, 0, 0))
    }

    private fun isNightNow(): Boolean {
        if (!prefs.nightMode) return false
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour >= 23 || hour < 7
    }

    private fun applyNightColors(night: Boolean) {
        val colors = if (night) ColorStateList.valueOf(NIGHT_COLOR) else defaultTextColors ?: return
        homeAppViews.forEach { it.setTextColor(colors) }
        binding.clock.setTextColor(colors)
        binding.date.setTextColor(colors)
        binding.homePhrase.setTextColor(colors)
        binding.homeInfo.setTextColor(colors)
        binding.tvScreenTime.setTextColor(colors)
        val accent = if (night) NIGHT_COLOR else Constants.Accent.color(prefs.accent)
        binding.homeNext.setTextColor(accent)
        binding.homeFocus.setTextColor(accent)
        binding.homeAgenda.setColors(accent, colors.defaultColor)
        binding.dayRing.setColor(accent, colors.defaultColor)
        binding.setDefaultLauncher.setTextColor(Constants.Accent.color(prefs.accent))
        binding.homeCamera.imageTintList = colors
        if (_binding != null) applyCornerAction()
    }

    /** Small press-in pulse and a light tick, so every tap feels answered. */
    private fun pressFeedback(view: View) {
        view.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
        if (requireContext().isSystemAnimationsDisabled()) return
        view.animate().cancel()
        view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(70).withEndAction {
            view.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
        }.start()
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.clock -> openClockApp()
            R.id.date, R.id.homeNext -> openCalendarApp()
            R.id.homeFocus -> openControl()
            R.id.homeCamera -> cornerTapped(view)

            R.id.setDefaultLauncher -> viewModel.resetLauncherLiveData.call()
            R.id.tvScreenTime -> openScreenTimeDigitalWellbeing()

            else -> (view.tag as? Int)?.let { launchFavorite(it) }
        }
    }

    private fun openClockApp() {
        if (prefs.clockAppPackage.isBlank())
            openAlarmApp(requireContext())
        else
            launchApp(
                "Clock",
                prefs.clockAppPackage,
                prefs.clockAppClassName,
                prefs.clockAppUser
            )
    }

    private fun openCalendarApp() {
        if (prefs.calendarAppPackage.isBlank())
            openCalendar(requireContext())
        else
            launchApp(
                "Calendar",
                prefs.calendarAppPackage,
                prefs.calendarAppClassName,
                prefs.calendarAppUser
            )
    }

    override fun onLongClick(view: View): Boolean {
        when (view.id) {
            R.id.clock -> chooseAppFor(Constants.FLAG_SET_CLOCK_APP, R.string.clock_opens, prefs.clockAppPackage) {
                prefs.clockAppPackage = ""
                prefs.clockAppClassName = ""
                prefs.clockAppUser = ""
            }

            R.id.date -> chooseAppFor(Constants.FLAG_SET_CALENDAR_APP, R.string.date_opens, prefs.calendarAppPackage) {
                prefs.calendarAppPackage = ""
                prefs.calendarAppClassName = ""
                prefs.calendarAppUser = ""
            }

            R.id.tvScreenTime -> chooseAppFor(Constants.FLAG_SET_SCREEN_TIME_APP, R.string.screen_time_opens, prefs.screenTimeAppPackage) {
                prefs.screenTimeAppPackage = ""
                prefs.screenTimeAppClassName = ""
                prefs.screenTimeAppUser = ""
            }

            R.id.setDefaultLauncher -> {
                prefs.hideSetDefaultLauncher = true
                binding.setDefaultLauncher.visibility = View.GONE
                if (viewModel.isOlauncherDefault.value != true) {
                    requireContext().showToast(R.string.set_as_default_launcher)
                    findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
                }
            }

            else -> (view.tag as? Int)?.let { showFavoriteMenu(view, it) }
        }
        return true
    }

    /**
     * The app the clock, the date or the screen time opens. The one there is stays until another
     * is picked; going back to the phone's own ([forget]) is a choice of its own.
     */
    private fun chooseAppFor(flag: Int, @StringRes title: Int, current: String, forget: () -> Unit) {
        if (current.isBlank()) {
            showAppList(flag)
            return
        }
        val context = requireContext()
        HomeAppMenu.showActions(
            context, getString(title, ControlUi.appLabel(context, current)), listOf(
                MenuAction(getString(R.string.choose_an_app)) { showAppList(flag) },
                MenuAction(getString(R.string.use_usual_app)) { forget() },
            )
        )
    }

    private fun initObservers() {
        // The empty favourites list explains itself; no floating tips over the home screen
        binding.firstRunTips.visibility = View.GONE

        viewModel.refreshHome.observe(viewLifecycleOwner) {
            populateHomeScreen(it)
            populateWidgets()
        }
        viewModel.isOlauncherDefault.observe(viewLifecycleOwner, Observer {
            if (it != true) {
                if (prefs.dailyWallpaper && prefs.appTheme == AppCompatDelegate.MODE_NIGHT_YES) {
                    prefs.dailyWallpaper = false
                }
                prefs.homeBottomAlignment = false
                setHomeAlignment()
            }
            binding.setDefaultLauncher.isVisible = it.not() && prefs.hideSetDefaultLauncher.not()
            // Calendar access is only asked for once this is the launcher in use, not while trying it out
            if (it == true) askCalendarOnce()
        })
        viewModel.homeAppAlignment.observe(viewLifecycleOwner) {
            setHomeAlignment(it)
            applyClockStyle()
        }
        viewModel.toggleDateTime.observe(viewLifecycleOwner) {
            populateDateTime()
        }
        viewModel.screenTimeValue.observe(viewLifecycleOwner) {
            it?.let { binding.tvScreenTime.text = it }
        }
    }

    private fun initSwipeTouchListener() {
        val context = requireContext()
        binding.mainLayout.setOnTouchListener(getSwipeGestureListener(context, vertical = true))
        // Sideways swipes count wherever they start: over a widget, the clock or the favourites
        binding.homeColumn.onSideSwipe = { toLeft ->
            if (toLeft) runGesture(prefs.gestureLeft, side = -1)
            else runGesture(prefs.gestureRight, side = 1)
        }
        // While the favourites scroll, up and down belong to the list
        binding.homeAppsScroll.gestureListener = getSwipeGestureListener(context, vertical = false)
    }

    private fun initClickListeners() {
        binding.clock.setOnClickListener(this)
        binding.date.setOnClickListener(this)
        binding.homeNext.setOnClickListener(this)
        binding.homeFocus.setOnClickListener(this)
        binding.clock.setOnLongClickListener(this)
        binding.date.setOnLongClickListener(this)
        binding.setDefaultLauncher.setOnClickListener(this)
        binding.setDefaultLauncher.setOnLongClickListener(this)
        binding.tvScreenTime.setOnClickListener(this)
        binding.tvScreenTime.setOnLongClickListener(this)
        binding.homeCamera.setOnClickListener(this)
    }

    private fun setHomeAlignment(horizontalGravity: Int = prefs.homeAlignment) {
        // Favourites sit at the bottom, under the thumb, as in the design
        binding.homeAppsLayout.gravity = horizontalGravity or Gravity.BOTTOM
        binding.dateTimeLayout.gravity = horizontalGravity or Gravity.CENTER_VERTICAL
        homeAppViews.forEach { it.gravity = horizontalGravity }
    }

    // ---------------------------------------------------------------- Widgets

    private fun populateWidgets() {
        val context = context ?: return
        val ids = prefs.homeWidgetIds
        val container = binding.homeWidgets
        if (ids.isEmpty()) {
            container.removeAllViews()
            container.isVisible = false
            shownWidgetIds = emptyList()
            widgetCards.clear()
            return
        }
        container.isVisible = true
        if (ids == shownWidgetIds && container.childCount == ids.size) return

        container.removeAllViews()
        // The same widgets in the same order as before the view was built again: the same cards
        if (widgetCards.keys.toList() == ids && ids.all { HomeWidgetHost.providerInfo(context, it) != null } &&
            widgetCards.values.all { detached(it) }
        ) {
            widgetCards.values.forEach { container.addView(it) }
            shownWidgetIds = ids
            return
        }
        widgetCards.clear()
        val shown = mutableListOf<Int>()
        ids.forEach { id ->
            val hostView = HomeWidgetHost.createView(context, id)
            if (hostView == null) {
                // The widget's app was uninstalled or the id was never bound: forget it
                WidgetFlow.remove(context, id)
                return@forEach
            }
            val card = buildWidgetCard(id, hostView, shown.size)
            container.addView(card)
            widgetCards[id] = card
            shown.add(id)
        }
        shownWidgetIds = shown
        container.isVisible = shown.isNotEmpty()
    }

    /** Takes [card] out of the view it was in; false if that view would not let it go. */
    private fun detached(card: View): Boolean {
        (card.parent as? ViewGroup)?.removeView(card)
        return card.parent == null
    }

    /**
     * The widget as its app draws it (Google Calendar with its own colours and corners), with
     * nothing of ours around it. A long press on it opens its menu: size, order, remove.
     */
    private fun buildWidgetCard(id: Int, hostView: AppWidgetHostView, index: Int): FrameLayout {
        val context = requireContext()
        val label = HomeWidgetHost.providerInfo(context, id)?.loadLabel(context.packageManager)
            ?: getString(R.string.calendar_widget)
        val heightDp = widgetHeightDp(id, index)
        val card = FrameLayout(context).apply {
            tag = id
            contentDescription = getString(R.string.home_widget_desc, label)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, heightDp.dpToPx()).apply {
                marginStart = WIDGET_SIDE_DP.dpToPx()
                marginEnd = WIDGET_SIDE_DP.dpToPx()
                topMargin = if (index == 0) 16.dpToPx() else 12.dpToPx()
            }
        }
        hostView.setOnLongClickListener {
            showWidgetMenu(id, label)
            true
        }
        card.addView(hostView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        tellWidgetSize(hostView, heightDp)
        return card
    }

    private fun widgetHeightDp(id: Int, index: Int): Int {
        val saved = prefs.getWidgetHeight(id)
        if (saved > 0) return saved
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val res = if (landscape) R.dimen.home_widget_height_land else R.dimen.home_widget_height
        val first = (resources.getDimension(res) / resources.displayMetrics.density).toInt()
        return if (index == 0) first else if (landscape) 150 else 200
    }

    /** Tell the provider the size it is drawn at, so widgets like Calendar pick the right layout. */
    private fun tellWidgetSize(hostView: AppWidgetHostView, heightDp: Int) {
        val density = resources.displayMetrics.density
        val widthDp = ((resources.displayMetrics.widthPixels - 2 * WIDGET_SIDE_DP.dpToPx()) / density).toInt()
        try {
            hostView.updateAppWidgetSize(null, widthDp, heightDp, widthDp, heightDp)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * The animation for changes on home. Widget contents stay out of it: a widget's own
     * lists (an AdapterView inside its host view) cannot hand their rows to a transition,
     * and trying crashed the launcher when widgets were moved.
     */
    private fun homeTransition(duration: Long) = AutoTransition().apply {
        this.duration = duration
        excludeTarget(AppWidgetHostView::class.java, true)
        excludeChildren(AppWidgetHostView::class.java, true)
        excludeChildren(AdapterView::class.java, true)
    }

    private fun resizeWidget(id: Int, byDp: Int) {
        val card = binding.homeWidgets.findViewWithTag<FrameLayout>(id) ?: return
        val index = binding.homeWidgets.indexOfChild(card)
        val newHeight = (widgetHeightDp(id, index) + byDp).coerceIn(WIDGET_MIN_DP, WIDGET_MAX_DP)
        prefs.setWidgetHeight(id, newHeight)
        if (!requireContext().isSystemAnimationsDisabled())
            TransitionManager.beginDelayedTransition(binding.homeColumn, homeTransition(260))
        card.layoutParams = card.layoutParams.apply { height = newHeight.dpToPx() }
        (card.getChildAt(0) as? AppWidgetHostView)?.let { tellWidgetSize(it, newHeight) }
    }

    private fun showWidgetMenu(id: Int, label: CharSequence) {
        val ids = prefs.homeWidgetIds
        val index = ids.indexOf(id)
        val actions = mutableListOf(
            MenuAction(getString(R.string.widget_taller), keepOpen = true) { resizeWidget(id, WIDGET_STEP_DP) },
            MenuAction(getString(R.string.widget_shorter), keepOpen = true) { resizeWidget(id, -WIDGET_STEP_DP) },
        )
        if (index > 0) actions.add(MenuAction(getString(R.string.move_up)) { moveWidget(id, -1) })
        if (index in 0 until ids.size - 1) actions.add(MenuAction(getString(R.string.move_down)) { moveWidget(id, 1) })
        actions.add(MenuAction(getString(R.string.add_widget)) { WidgetFlow.showPicker(requireActivity()) })
        actions.add(MenuAction(getString(R.string.remove_widget)) {
            val activity = requireActivity()
            val appContext = activity.applicationContext
            val place = WidgetFlow.takeOff(activity, id)
            populateWidgets()
            UndoBar.show(
                activity, getString(R.string.widget_removed), onGone = { WidgetFlow.settleTrash(appContext, id) }
            ) {
                WidgetFlow.putBack(appContext, id, place)
                if (_binding != null) populateWidgets()
            }
        })
        HomeAppMenu.showActions(requireContext(), label.toString(), actions)
    }

    private fun moveWidget(id: Int, by: Int) {
        WidgetFlow.move(requireContext(), id, by)
        if (!requireContext().isSystemAnimationsDisabled())
            TransitionManager.beginDelayedTransition(binding.homeColumn, homeTransition(300))
        populateWidgets()
    }

    // ---------------------------------------------------------------- Date, ring and events

    private fun populateDateTime() {
        binding.dateTimeLayout.isVisible = prefs.dateTimeVisibility != Constants.DateTime.OFF
        binding.clock.isVisible = Constants.DateTime.isTimeVisible(prefs.dateTimeVisibility)
        binding.date.isVisible = Constants.DateTime.isDateVisible(prefs.dateTimeVisibility)
        // The clock keeps its place without the ring, so nothing around it moves
        binding.dayRing.visibility = if (prefs.clockRing) View.VISIBLE else View.INVISIBLE
        applyClockStyle()
        val day = prefs.dayScale
        binding.date.textSize = DATE_SP * day
        binding.homePhrase.textSize = PHRASE_SP * day
        listOf(binding.homeNext, binding.homeFocus, binding.homeInfo, binding.tvScreenTime).forEach { it.textSize = DAY_SP * day }
        binding.homeAgenda.setTextScale(prefs.agendaScale)

        binding.date.text = formatHomeDate(requireContext(), prefs.dateFormat)
        val phrase = prefs.homePhrase.trim()
        binding.homePhrase.text = phrase
        binding.homePhrase.isVisible = phrase.isNotEmpty()
        updateHomeInfo()
        showFocusStatus()
        showNextEvent()
        applyCornerAction()
    }

    /** The ring's width and the clock's size in pixels, as the layout has them (font scale included). */
    private var ringClockSize = Pair(0, 0f)

    /**
     * "Anillo": the clock inside the day ring, the day's info beside it.
     * "Grande": a big clock with no ring, the day's info under it.
     */
    private fun applyClockStyle() {
        val frame = binding.clockFrame
        val info = binding.dayInfo
        if (ringClockSize.first == 0) ringClockSize = Pair(frame.layoutParams.width, binding.clock.textSize)
        binding.clock.typeface = requireContext().appTypeface(if (prefs.clockStyle == Constants.ClockStyle.LARGE) FontWeight.LIGHT else FontWeight.REGULAR)
        val large = prefs.clockStyle == Constants.ClockStyle.LARGE
        val ring = sizeClock(large)
        binding.dateTimeLayout.orientation = if (large) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        frame.updateLayoutParams<LinearLayout.LayoutParams> {
            width = if (large) ViewGroup.LayoutParams.WRAP_CONTENT else ring
            height = if (large) ViewGroup.LayoutParams.WRAP_CONTENT else ring
        }
        // Left-aligned, the day's info takes the rest of the row; centred or on the right, the ring
        // and the info keep their own width and move together
        val fill = prefs.homeAlignment == Gravity.START
        info.updateLayoutParams<LinearLayout.LayoutParams> {
            width = if (large) ViewGroup.LayoutParams.MATCH_PARENT else if (fill) 0 else ViewGroup.LayoutParams.WRAP_CONTENT
            weight = if (large || !fill) 0f else 1f
            marginStart = if (large) 8.dpToPx() else 16.dpToPx()
        }
        info.gravity = if (large) prefs.homeAlignment else Gravity.START
        if (large) binding.dayRing.visibility = View.GONE
        binding.clock.updateLayoutParams<FrameLayout.LayoutParams> {
            gravity = if (large) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
        }
    }

    /**
     * Writes the clock at the size chosen and returns how wide its ring is. The ring grows with
     * the clock, up to a bit under half the screen, where the clock stops growing with it.
     */
    private fun sizeClock(large: Boolean): Int {
        val clock = binding.clock
        val scale = prefs.clockScale
        val metrics = resources.displayMetrics
        // Pixels for the ring's size: Android scales big text less than small (non-linear font
        // scaling), so turning pixels back into sp would shrink the clock
        if (large) clock.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            scale * if (resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) LARGE_CLOCK_LAND_SP
            else LARGE_CLOCK_SP
        )
        else clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, ringClockSize.second * scale)
        val wide = clock.paint.measureText(WIDEST_TIME)
        val most = if (large) metrics.widthPixels - 72.dpToPx().toFloat()
        else minOf(metrics.widthPixels, metrics.heightPixels) * RING_MOST
        val gap = if (large) 0 else RING_GAP_DP.dpToPx()
        if (wide + gap > most) clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, clock.textSize * (most - gap) / wide)
        if (large) return 0
        val ring = ringClockSize.first * (1f + (scale - 1f) * RING_GROWTH)
        return maxOf(ring, wide + gap).coerceAtMost(most).toInt()
    }

    // ---------------------------------------------------------------- Corner button

    private var torchOn = false
    private var torchCameraId: String? = null
    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId != torchCameraId) return
            torchOn = enabled
            if (_binding != null) applyCornerAction()
        }
    }

    /** Camera, torch, phone or nothing in the bottom corner, as chosen in Personalize. */
    private fun applyCornerAction() {
        val button = binding.homeCamera
        val action = prefs.cornerAction
        button.isVisible = action != Constants.CornerAction.NONE
        val (icon, label) = when (action) {
            Constants.CornerAction.TORCH -> R.drawable.ic_torch to if (torchOn) R.string.corner_torch_off else R.string.corner_torch
            Constants.CornerAction.PHONE -> R.drawable.ic_phone to R.string.corner_phone
            else -> R.drawable.ic_camera_line to R.string.camera
        }
        button.setImageResource(icon)
        button.contentDescription = getString(label)
        val on = action == Constants.CornerAction.TORCH && torchOn
        button.imageTintList = if (on) ColorStateList.valueOf(Constants.Accent.color(prefs.accent))
        else binding.date.textColors
    }

    private fun cornerTapped(view: View) {
        pressFeedback(view)
        val context = requireContext()
        when (prefs.cornerAction) {
            Constants.CornerAction.TORCH -> toggleTorch()
            Constants.CornerAction.PHONE -> try {
                startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                context.showToast(getString(R.string.unable_to_open_app))
            }
            else -> openCameraApp(context)
        }
    }

    private fun torchCamera(manager: CameraManager): String? = try {
        manager.cameraIdList.firstOrNull { id ->
            val c = manager.getCameraCharacteristics(id)
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: manager.cameraIdList.firstOrNull { id ->
            manager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    } catch (e: Exception) {
        null
    }

    private fun toggleTorch() {
        val manager = requireContext().getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val id = manager?.let { torchCamera(it) }
        if (manager == null || id == null) {
            requireContext().showToast(getString(R.string.corner_torch_missing))
            return
        }
        torchCameraId = id
        try {
            manager.setTorchMode(id, !torchOn)
            torchOn = !torchOn
            applyCornerAction()
        } catch (e: Exception) {
            requireContext().showToast(getString(R.string.corner_torch_missing))
        }
    }

    private fun showBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val percent = if (level < 0 || scale <= 0) -1 else (level * 100f / scale).roundToInt()
        // On a charger (cable, USB, wireless) counts as charging, whatever the status says
        val charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        batteryPercent = percent
        batteryCharging = charging
        binding.dayRing.setBattery(percent, charging)
    }

    /**
     * Battery (and, on the charger, how long until it is full), then the next alarm if it rings
     * within a day; or the night-mode notice.
     */
    private fun updateHomeInfo() {
        val view = _binding?.homeInfo ?: return
        // What was last known is there at once; Android is asked in the background
        if (view.text.toString() != lastInfo) view.text = lastInfo
        val context = requireContext()
        val percent = batteryPercent
        val charging = batteryCharging
        background.execute {
            val text = try {
                homeInfoText(context, percent, charging)
            } catch (e: Exception) {
                return@execute
            }
            mainHandler.post {
                lastInfo = text
                _binding?.homeInfo?.let { if (it.text.toString() != text) it.text = text }
            }
        }
    }

    private fun homeInfoText(context: Context, percent: Int, charging: Boolean): String {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val battery = percent.takeIf { it >= 0 }
            ?: manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (battery <= 0) return ""
        val parts = mutableListOf(context.getString(R.string.home_info_battery, battery))
        if (charging) parts.add(chargeText(context, manager, battery))
        val next = (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextAlarmClock
        if (next != null && next.triggerTime - System.currentTimeMillis() < 24 * 60 * 60 * 1000L)
            parts.add(
                context.getString(
                    R.string.home_info_alarm,
                    android.text.format.DateFormat.getTimeFormat(context).format(Date(next.triggerTime))
                )
            )
        return parts.joinToString(" · ")
    }

    /** "llena en 35 min" when Android knows, else "cargando"; "cargada" at 100 %. */
    private fun chargeText(context: Context, manager: BatteryManager, battery: Int): String {
        if (battery >= 100) return context.getString(R.string.home_info_charged)
        val remaining = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) manager.computeChargeTimeRemaining() else -1L
        if (remaining <= 0) return context.getString(R.string.home_info_charging)
        val minutes = ((remaining + 59_999) / 60_000).toInt().coerceAtLeast(1)
        val duration = when {
            minutes < 60 -> context.getString(R.string.duration_minutes, minutes)
            minutes % 60 == 0 -> context.getString(R.string.duration_hours, minutes / 60)
            else -> context.getString(R.string.duration_hours_minutes, minutes / 60, minutes % 60)
        }
        return context.getString(R.string.home_info_full_in, duration)
    }

    /** Asks for calendar access once, so the next event can show under the date. */
    private fun askCalendarOnce() {
        if (!prefs.ringEvents || prefs.ringEventsAsked || requireContext().hasCalendarPermission()) return
        prefs.ringEventsAsked = true
        try {
            askCalendar.launch(Manifest.permission.READ_CALENDAR)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun loadEvents() {
        val context = context?.applicationContext ?: return
        if (!prefs.ringEvents || !context.hasCalendarPermission()) {
            events = emptyList()
            binding.homeAgenda.setEvents(emptyList())
            showNextEvent()
            return
        }
        eventsLoadedAt = System.currentTimeMillis()
        val main = Handler(Looper.getMainLooper())
        Thread {
            forgetPastHiddenDays()
            val loaded = context.upcomingEvents(
                AGENDA_DAYS, prefs.agendaHiddenCalendars, prefs.agendaAllDay,
                prefs.agendaHiddenEventKeys, prefs.agendaPrivate,
            )
            main.post {
                if (_binding == null) return@post
                events = loaded
                binding.homeAgenda.setEvents(loaded)
                showNextEvent()
            }
        }.start()
    }

    /** A day hidden on its own ("o:<id>:<begin>") is forgotten once it is past. */
    private fun forgetPastHiddenDays() {
        val hidden = prefs.agendaHiddenEvents
        val limit = System.currentTimeMillis() - 2 * 24 * HOUR_MS
        val kept = hidden.filterNot { entry ->
            val key = entry.substringBefore('|')
            key.startsWith("o:") && (key.substringAfterLast(':').toLongOrNull() ?: 0L) < limit
        }.toSet()
        if (kept.size != hidden.size) prefs.agendaHiddenEvents = kept
    }

    /** "10:30 · Team meeting" for the next event, or "Now · …" while one is on. */
    private fun showNextEvent() {
        val now = System.currentTimeMillis()
        val today = julianDay(now)
        val next = events.firstOrNull { !it.allDay && it.startDay == today && it.end > now }
        // The agenda lists it already when it shows events
        binding.homeNext.isVisible = next != null && agendaRows <= 0
        if (next == null) return
        val title = next.title.ifBlank { "…" }
        binding.homeNext.text = if (next.begin <= now) getString(R.string.event_now, title)
        else getString(
            R.string.event_at,
            android.text.format.DateFormat.getTimeFormat(requireContext()).format(Date(next.begin)),
            title
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun populateScreenTime() {
        if (requireContext().appUsagePermissionGranted().not()) return
        viewModel.getTodaysScreenTime()
        binding.tvScreenTime.visibility = View.VISIBLE
    }

    // ---------------------------------------------------------------- Favourite apps

    private fun populateHomeScreen(appCountUpdated: Boolean) {
        val night = isNightNow()
        if (night != nightShown) {
            nightShown = night
            populateWidgets()
        }
        populateDateTime()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            populateScreenTime()

        populateFavorites(night)
        applyNightColors(night)
    }

    private fun populateFavorites(night: Boolean) {
        val context = requireContext()
        val layout = binding.homeAppsLayout
        favorites = Favorites.load(prefs)
        // Asking Android whether each favourite is still installed is the slow part of coming
        // home: the answers are kept, and checked again in the background (recheckFavourites)
        // No answer (a shortcut while this is not the default launcher, a locked profile) counts
        // as not there, as it always did, until the background check gets one
        val present = favorites.map { favorite ->
            if (favorite !in available && asked.add(favorite)) isAvailable(context, favorite)?.let { available[favorite] = it }
            when {
                available[favorite] == true -> PRESENT
                isGhost(favorite) -> GHOST
                else -> UNSEEN
            }
        }
        val built = favouritesKey(present)
        if (built == favouritesShown) return
        favouritesShown = built
        layout.removeAllViews()
        homeAppViews.clear()
        ghostViews.clear()

        if (favorites.isEmpty()) {
            layout.addView(TextView(context).apply {
                TextViewCompat.setTextAppearance(this, R.style.TextSmall)
                text = getString(R.string.favorites_empty_hint, getString(drawerGesture() ?: R.string.hold_home))
                alpha = 0.75f
                textSize = 14f
                setShadowLayer(8f, 0f, 1f, SHADOW)
                setPadding(0, 0, 0, 8.dpToPx())
            })
            return
        }

        val padding = resources.getDimensionPixelSize(R.dimen.home_app_padding_vertical)
        favorites.withIndex()
            .filter { present[it.index] != UNSEEN }
            .forEach { (index, favorite) ->
                val view = TextView(context).apply {
                    TextViewCompat.setTextAppearance(this, R.style.TextLarge)
                    text = favorite.label
                    tag = index
                    typeface = requireContext().nameTypeface()
                    textSize = APP_TEXT_SP * favScale()
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = prefs.homeAlignment
                    isFocusable = true
                    setShadowLayer(10f, 0f, 1f, SHADOW)
                    setPadding(0, padding, 0, padding)
                    setOnClickListener(this@HomeFragment)
                    setOnLongClickListener(this@HomeFragment)
                }
                if (present[index] == GHOST) {
                    // Uninstalled or turned off: it stays, dimmed, until its owner takes it away
                    ghostViews.add(view)
                    view.alpha = GHOST_ALPHA
                    view.contentDescription = getString(R.string.favorite_gone_desc, favorite.label)
                }
                view.setOnTouchListener(favouriteTouchListener(context, view))
                if (prefs.homeIcons) showFavouriteIcon(view, favorite)
                layout.addView(
                    view,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                )
                homeAppViews.add(view)
            }
        arrangeFavourites()
        setHomeAlignment()
    }

    /** Everything the favourites are drawn from: while it stays the same they are left as they are. */
    private fun favouritesKey(present: List<Int>): String = listOf(
        favorites, present, if (favorites.isEmpty()) drawerGesture() else 0, prefs.favScale, prefs.homeAlignment, prefs.homeIcons, prefs.monoIcons,
        prefs.appFont, prefs.boldFont,
    ).joinToString("|")

    /**
     * True for a favourite of this profile whose app Android says is not there. One of another
     * profile is only left out: the work apps may be paused, and a private space must not show
     * the names it holds while it is locked.
     */
    private fun isGhost(favorite: Favorite): Boolean =
        available[favorite] == false && favorite.user == android.os.Process.myUserHandle().toString()

    private fun restAlpha(view: View) = if (view in ghostViews) GHOST_ALPHA else 1f

    private fun showGhostMenu(index: Int) {
        val favorite = favorites.getOrNull(index) ?: return
        HomeAppMenu.showActions(
            requireContext(), favorite.label,
            listOf(MenuAction(getString(R.string.remove_from_home)) { removeFavorite(index) }),
            message = getString(R.string.favorite_gone),
        )
    }

    /**
     * Asks again, off the main thread, which favourites are still installed, and builds the
     * list again only if an answer changed (an app was uninstalled or came back).
     */
    private fun recheckFavourites() {
        val appContext = context?.applicationContext ?: return
        val list = favorites
        if (list.isEmpty()) return
        val main = Handler(Looper.getMainLooper())
        Thread {
            val now = list.map { isAvailable(appContext, it) }
            main.post {
                var changed = false
                list.forEachIndexed { i, favorite ->
                    val answer = now[i] ?: return@forEachIndexed
                    if (available.put(favorite, answer) != answer) changed = true
                }
                if (!changed || _binding == null || !isAdded) return@post
                populateFavorites(isNightNow())
                applyNightColors(isNightNow())
            }
        }.start()
    }

    /** The app's icon beside a favourite's name; an empty square holds its place until it loads. */
    private fun showFavouriteIcon(view: TextView, favorite: Favorite) {
        val context = requireContext()
        val key = if (favorite.isShortcut) "${favorite.packageName}//${favorite.user}"
        else "${favorite.packageName}/${favorite.activityClassName}/${favorite.user}"
        val ready = AppIcons.cached(key)
        if (ready != null) {
            putFavouriteIcon(view, ready)
            return
        }
        putFavouriteIcon(view, ColorDrawable(Color.TRANSPARENT))
        val user = try {
            getUserHandleFromString(context, favorite.user)
        } catch (e: Exception) {
            return
        }
        AppIcons.load(context, key, favorite.packageName, favorite.activityClassName, user) { icon ->
            // Only while the view is still on home: a refresh builds new ones
            if (homeAppViews.contains(view)) putFavouriteIcon(view, icon)
        }
    }

    private fun favouriteIcon(view: TextView): Drawable? =
        view.compoundDrawablesRelative[0] ?: view.compoundDrawablesRelative[2]

    /** Sized to the name, at the side the names are aligned to. */
    private fun putFavouriteIcon(view: TextView, icon: Drawable) {
        AppIcons.tint(view.context, icon)
        val size = (view.textSize * 1.1f).toInt()
        icon.setBounds(0, 0, size, size)
        view.compoundDrawablePadding = (view.textSize * 0.6f).toInt()
        val atEnd = (prefs.homeAlignment and Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK).let {
            it == Gravity.END || it == Gravity.RIGHT
        }
        if (atEnd) view.setCompoundDrawablesRelative(null, null, icon, null)
        else view.setCompoundDrawablesRelative(icon, null, null, null)
    }

    /** Whether [favorite] can still be opened; null when Android would not say. */
    private fun isAvailable(context: Context, favorite: Favorite): Boolean? = try {
        if (!favorite.isShortcut) isPackageInstalled(context, favorite.packageName, favorite.user)
        else {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(favorite.packageName)
                setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            }
            launcherApps.getShortcuts(query, getUserHandleFromString(context, favorite.user))
                ?.any { it.id == favorite.shortcutId }
        }
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }

    private fun launchFavorite(index: Int) {
        val favorite = favorites.getOrNull(index) ?: return
        if (isGhost(favorite)) showGhostMenu(index)
        else if (favorite.isShortcut) launchShortcut(favorite.shortcutId!!, favorite.packageName, favorite.label, favorite.user)
        else launchApp(favorite.label, favorite.packageName, favorite.activityClassName, favorite.user)
    }

    private fun showFavoriteMenu(view: View, index: Int, haptic: Boolean = true) {
        val favorite = favorites.getOrNull(index) ?: return
        if (haptic) view.haptic(HapticFeedbackConstants.LONG_PRESS)
        if (isGhost(favorite)) {
            showGhostMenu(index)
            return
        }
        val actions = mutableListOf<MenuAction>()
        // Up and down among the ones on screen: one left out in between is not a step
        val visible = homeAppViews.mapNotNull { it.tag as? Int }
        val at = visible.indexOf(index)
        visible.getOrNull(at - 1)?.let { above -> actions.add(MenuAction(getString(R.string.move_up)) { moveFavorite(index, above) }) }
        if (at >= 0) visible.getOrNull(at + 1)?.let { below -> actions.add(MenuAction(getString(R.string.move_down)) { moveFavorite(index, below) }) }
        actions.add(MenuAction(getString(R.string.rename)) { renameFavorite(index) })
        actions.add(MenuAction(getString(R.string.remove_from_home)) { removeFavorite(index) })
        HomeAppMenu.show(
            context = requireContext(),
            title = favorite.label,
            packageName = favorite.packageName,
            userString = favorite.user,
            isShortcut = favorite.isShortcut,
            actions = actions,
        )
    }

    private fun removeFavorite(index: Int) {
        val favorite = favorites.getOrNull(index) ?: return
        Favorites.remove(prefs, index)
        showFavouritesChange()
        UndoBar.show(requireActivity(), getString(R.string.removed_from_home, favorite.label)) {
            Favorites.insert(prefs, index, favorite)
            if (_binding != null) showFavouritesChange()
        }
    }

    private fun showFavouritesChange() {
        animateFavorites()
        populateFavorites(isNightNow())
        applyNightColors(isNightNow())
    }

    /** A new name for a favourite on home only; the app keeps its name in the list. */
    private fun renameFavorite(index: Int) {
        val favorite = favorites.getOrNull(index) ?: return
        val context = requireContext()
        val field = EditText(context).apply {
            setText(favorite.label)
            setSelection(text.length)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            contentDescription = getString(R.string.rename)
            typeface = context.nameTypeface()
        }
        val save = {
            val name = field.text.toString().trim()
            if (name.isNotEmpty() && name != favorite.label) {
                Favorites.rename(prefs, index, name)
                animateFavorites()
                populateFavorites(isNightNow())
                applyNightColors(isNightNow())
                fitHome()
            }
        }
        val dialog = context.createDialog(
            title = R.string.rename,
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
        dialog.keepAboveKeyboard()
        dialog.setOnShowListener {
            field.requestFocus()
            field.postDelayed({
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
                    ?.showSoftInput(field, 0)
            }, 200)
        }
        dialog.showRespectingStatusBar()
    }

    private fun moveFavorite(from: Int, to: Int) {
        Favorites.moveTo(prefs, from, to)
        showFavouritesChange()
    }

    private fun animateFavorites() {
        if (!requireContext().isSystemAnimationsDisabled())
            TransitionManager.beginDelayedTransition(binding.homeAppsLayout, homeTransition(260))
    }

    private fun launchShortcut(shortcutId: String, packageName: String, shortcutLabel: String, userString: String) {
        viewModel.selectedApp(
            AppModel.PinnedShortcut(
                shortcutId = shortcutId,
                appLabel = shortcutLabel,
                user = getUserHandleFromString(requireContext(), userString),
                key = null,
                appPackage = packageName,
                isNew = false,
            ),
            Constants.FLAG_LAUNCH_APP
        )
    }

    private fun launchApp(appName: String, packageName: String, activityClassName: String?, userString: String) {
        viewModel.selectedApp(
            AppModel.App(
                appLabel = appName,
                key = null,
                appPackage = packageName,
                activityClassName = activityClassName,
                isNew = false,
                user = getUserHandleFromString(requireContext(), userString)
            ),
            Constants.FLAG_LAUNCH_APP
        )
    }

    private fun launchAppOrShortcut(
        appName: String,
        packageName: String,
        activityClassName: String?,
        shortcutId: String?,
        isShortcut: Boolean,
        userString: String,
        fallback: (() -> Unit)? = null,
    ) {
        if (isShortcut && !shortcutId.isNullOrEmpty()) {
            launchShortcut(shortcutId, packageName, appName, userString)
        } else if (packageName.isNotEmpty()) {
            launchApp(appName, packageName, activityClassName, userString)
        } else {
            fallback?.invoke()
        }
    }

    // ---------------------------------------------------------------- Gestures and menus

    private fun runGesture(action: Int, side: Int = 0) {
        when (action) {
            Constants.Gesture.DRAWER -> showAppList(Constants.FLAG_LAUNCH_APP, sideways = side != 0)
            Constants.Gesture.GOOGLE -> openGoogleSearch()
            Constants.Gesture.NOTIFICATIONS -> expandNotificationDrawer(requireContext())
            Constants.Gesture.CAMERA -> openCameraApp(requireContext())
            Constants.Gesture.CALENDAR -> openCalendarApp()
            Constants.Gesture.LOCK -> lockPhone()
            Constants.Gesture.APP -> when {
                side < 0 -> openSwipeLeftApp()
                side > 0 -> openSwipeRightApp()
            }
        }
    }

    /** The name of the gesture that opens the app list; null when none does. */
    @StringRes
    private fun drawerGesture(): Int? = listOf(
        prefs.gestureUp to R.string.gesture_up,
        prefs.gestureLeft to R.string.gesture_left,
        prefs.gestureRight to R.string.gesture_right,
        prefs.gestureDown to R.string.gesture_down,
        prefs.gestureDoubleTap to R.string.gesture_double_tap,
    ).firstOrNull { it.first == Constants.Gesture.DRAWER }?.second

    private val lockAdmin by lazy { ComponentName(requireContext(), DeviceAdmin::class.java) }

    /**
     * Android only lets a device admin lock the screen, and asks the owner first: explain what it
     * is for and open its question, or stop using the gesture.
     */
    private fun askToLock() {
        requireContext().createDialog(
            title = R.string.gesture_lock,
            action = R.string.lock_allow,
            message = R.string.lock_ask_message,
            neutral = R.string.lock_dont_use,
            onNeutral = {
                val none = Constants.Gesture.NONE
                if (prefs.gestureUp == Constants.Gesture.LOCK) prefs.gestureUp = none
                if (prefs.gestureDown == Constants.Gesture.LOCK) prefs.gestureDown = none
                if (prefs.gestureLeft == Constants.Gesture.LOCK) prefs.gestureLeft = none
                if (prefs.gestureRight == Constants.Gesture.LOCK) prefs.gestureRight = none
                if (prefs.gestureDoubleTap == Constants.Gesture.LOCK) prefs.gestureDoubleTap = none
                PersonalizeDialog.refresh()
            },
            onAction = {
                val ask = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, lockAdmin)
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_permission_message))
                try {
                    @Suppress("DEPRECATION")
                    requireActivity().startActivityForResult(ask, Constants.REQUEST_CODE_ENABLE_ADMIN)
                } catch (e: Exception) {
                    requireContext().showToast(getString(R.string.launcher_failed_to_lock_device), Toast.LENGTH_LONG)
                }
            },
        ).showRespectingStatusBar()
    }

    /** Google's own search screen, as when tapping the search bar; plain web search otherwise. */
    private fun openGoogleSearch() {
        val context = requireContext()
        val attempts = listOf(
            { Intent("android.search.action.GLOBAL_SEARCH") },
            { context.packageManager.getLaunchIntentForPackage(GOOGLE_PACKAGE) },
            { Intent(Intent.ACTION_WEB_SEARCH) },
        )
        for (attempt in attempts) {
            val intent = attempt() ?: continue
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    /** The focus session or schedule on now, under the date: what is left of it. */
    private fun showFocusStatus() {
        val b = _binding ?: return
        val context = context ?: return
        val control = AppControl(context)
        val focus = control.focusUntil
        val text = if (focus > 0) {
            val minutes = ((focus - System.currentTimeMillis() + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
            getString(R.string.focus_home_status, ControlUi.minutesLabel(context, minutes))
        } else control.activeSchedule()?.takeIf { s -> control.rules().any { it.value.distracting } }?.let { s ->
            getString(
                R.string.schedule_home_status, s.name.ifBlank { getString(R.string.schedule_default_name) },
                ControlUi.clock(context, s.endsAfter(System.currentTimeMillis())),
            )
        }
        b.homeFocus.text = text
        b.homeFocus.isVisible = text != null
    }

    private fun openControl() {
        ControlDialog.show(requireContext()) { showFocusStatus() }
    }

    /** Long press on empty space: widgets, wallpaper, personalisation and settings. */
    private fun showHomeMenu() {
        val context = context ?: return
        binding.mainLayout.haptic(HapticFeedbackConstants.LONG_PRESS)
        HomeAppMenu.showActions(
            context, getString(R.string.home_menu_title), listOfNotNull(
                // No gesture left for the app list: this is the way in
                if (drawerGesture() == null) MenuAction(getString(R.string.all_apps)) { showAppList(Constants.FLAG_LAUNCH_APP) } else null,
                MenuAction(getString(R.string.add_widget)) { WidgetFlow.showPicker(requireActivity()) },
                MenuAction(getString(R.string.wallpaper)) { chooseWallpaper() },
                if (AppControl(context).focusUntil > 0) MenuAction(getString(R.string.home_menu_control)) { openControl() }
                else MenuAction(getString(R.string.home_menu_focus)) { ControlDialog.startFocus(requireContext()) { showFocusStatus() } },
                MenuAction(getString(R.string.home_menu_settings)) { openPersonalize() },
            )
        )
    }

    /** Eight dark designs or a photo of the user's own; the app never picks one by itself. */
    private fun chooseWallpaper() {
        WallpaperChooser.show(requireContext()) {
            pickWallpaper.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    private fun openPersonalize(startAt: Int = 0) {
        PersonalizeDialog.show(
            requireContext(),
            onPickPhoto = { chooseWallpaper() },
            onChanged = {
                if (_binding == null) return@show
                viewModel.refreshHome(false)
                applyWallpaperDim()
                loadEvents()
            },
            onAddWidget = { WidgetFlow.showPicker(requireActivity()) },
            onRingEventsOn = {
                if (requireContext().hasCalendarPermission()) loadEvents()
                else askCalendar.launch(Manifest.permission.READ_CALENDAR)
            },
            onRecreate = { recreateSoon() },
            onAlignment = { viewModel.updateHomeAlignment(it) },
            onExport = {
                val day = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                try {
                    exportBackup.launch("olauncher-$day.json")
                } catch (e: Exception) {
                    requireContext().showToast(getString(R.string.unable_to_open_app))
                }
            },
            onImport = {
                try {
                    importBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                } catch (e: Exception) {
                    requireContext().showToast(getString(R.string.unable_to_open_app))
                }
            },
            onSystem = { openSettings() },
            onSwipeApp = { left ->
                showAppList(if (left) Constants.FLAG_SET_SWIPE_LEFT_APP else Constants.FLAG_SET_SWIPE_RIGHT_APP)
            },
            onLockChosen = { if (!deviceManager.isAdminActive(lockAdmin)) askToLock() },
            onHiddenApps = {
                viewModel.getHiddenApps()
                showAppList(Constants.FLAG_HIDDEN_APPS)
            },
            sampleApps = homeAppViews.map { it.text.toString() },
            startAt = startAt,
        )
    }

    private fun openSettings() {
        try {
            findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
            viewModel.firstOpen(false)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun openSwipeRightApp() {
        launchAppOrShortcut(
            appName = prefs.appNameSwipeRight,
            packageName = prefs.appPackageSwipeRight,
            activityClassName = prefs.appActivityClassNameRight,
            shortcutId = prefs.shortcutIdSwipeRight,
            isShortcut = prefs.isShortcutSwipeRight,
            userString = prefs.appUserSwipeRight,
            fallback = { showAppList(Constants.FLAG_SET_SWIPE_RIGHT_APP) }
        )
    }

    private fun openSwipeLeftApp() {
        launchAppOrShortcut(
            appName = prefs.appNameSwipeLeft,
            packageName = prefs.appPackageSwipeLeft,
            activityClassName = prefs.appActivityClassNameSwipeLeft,
            shortcutId = prefs.shortcutIdSwipeLeft,
            isShortcut = prefs.isShortcutSwipeLeft,
            userString = prefs.appUserSwipeLeft,
            fallback = { showAppList(Constants.FLAG_SET_SWIPE_LEFT_APP) }
        )
    }

    /** Opens the app list; from a sideways swipe it slides in from the right. */
    private fun showAppList(
        flag: Int,
        rename: Boolean = false,
        includeHiddenApps: Boolean = false,
        sideways: Boolean = false,
    ) {
        val navController = findNavController()
        if (navController.currentDestination?.id != R.id.mainFragment) return
        UndoBar.dismiss(animate = false)
        viewModel.getAppList(includeHiddenApps)
        val args = bundleOf(
            Constants.Key.FLAG to flag,
            Constants.Key.RENAME to rename,
            AppDrawerFragment.KEY_SIDEWAYS to sideways,
        )
        val options = if (sideways) NavOptions.Builder()
            .setEnterAnim(R.anim.drawer_side_enter)
            .setExitAnim(R.anim.home_side_exit)
            .setPopEnterAnim(R.anim.home_side_pop_enter)
            .setPopExitAnim(R.anim.drawer_side_pop_exit)
            .build()
        else null
        try {
            navController.navigate(R.id.action_mainFragment_to_appListFragment, args, options)
        } catch (e: Exception) {
            navController.navigate(R.id.appListFragment, args, options)
            e.printStackTrace()
        }
    }

    private fun lockPhone() {
        if (!deviceManager.isAdminActive(lockAdmin)) {
            askToLock()
            return
        }
        try {
            deviceManager.lockNow()
        } catch (e: SecurityException) {
            askToLock()
        } catch (e: Exception) {
            requireContext().showToast(getString(R.string.launcher_failed_to_lock_device), Toast.LENGTH_LONG)
        }
    }

    private fun showStatusBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            requireActivity().window.insetsController?.show(WindowInsets.Type.statusBars())
        else
            @Suppress("DEPRECATION", "InlinedApi")
            requireActivity().window.decorView.apply {
                systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            }
    }

    private fun hideStatusBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            requireActivity().window.insetsController?.hide(WindowInsets.Type.statusBars())
        else {
            @Suppress("DEPRECATION")
            requireActivity().window.decorView.apply {
                systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE or View.SYSTEM_UI_FLAG_FULLSCREEN
            }
        }
    }

    private fun openScreenTimeDigitalWellbeing() {
        if (prefs.screenTimeAppPackage.isNotBlank()) {
            launchApp(
                "Screen Time",
                prefs.screenTimeAppPackage,
                prefs.screenTimeAppClassName,
                prefs.screenTimeAppUser
            )
            return
        }
        val intent = Intent()
        try {
            intent.setClassName(
                Constants.DIGITAL_WELLBEING_PACKAGE_NAME,
                Constants.DIGITAL_WELLBEING_ACTIVITY
            )
            startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
            try {
                intent.setClassName(
                    Constants.DIGITAL_WELLBEING_SAMSUNG_PACKAGE_NAME,
                    Constants.DIGITAL_WELLBEING_SAMSUNG_ACTIVITY
                )
                startActivity(intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun textOnClick(view: View) {
        if (view.tag is Int) pressFeedback(view)
        onClick(view)
    }

    private fun textOnLongClick(view: View) = onLongClick(view)

    private fun getSwipeGestureListener(context: Context, vertical: Boolean): View.OnTouchListener {
        return object : OnSwipeTouchListener(context) {
            override fun onSwipeLeft() {
                super.onSwipeLeft()
                runGesture(prefs.gestureLeft, side = -1)
            }

            override fun onSwipeRight() {
                super.onSwipeRight()
                runGesture(prefs.gestureRight, side = 1)
            }

            override fun onSwipeUp() {
                super.onSwipeUp()
                if (vertical) runGesture(prefs.gestureUp)
            }

            override fun onSwipeDown() {
                super.onSwipeDown()
                if (vertical) runGesture(prefs.gestureDown)
            }

            override fun onLongClick() {
                super.onLongClick()
                showHomeMenu()
            }

            override fun onDoubleClick() {
                super.onDoubleClick()
                // Device admin lock on every version: no accessibility service in this build
                runGesture(prefs.gestureDoubleTap)
            }

            override fun onClick() {
                super.onClick()
                // A tap on empty home folds the agenda first
                if (_binding?.homeAgenda?.unfolded == true) {
                    binding.homeAgenda.fold()
                    return
                }
                viewModel.checkForMessages.call()
            }
        }
    }

    private fun getViewSwipeTouchListener(
        context: Context,
        view: View,
        onLong: (View) -> Unit = { textOnLongClick(it) },
    ): View.OnTouchListener {
        return object : ViewSwipeTouchListener(context, view) {
            override fun onSwipeLeft() {
                super.onSwipeLeft()
                runGesture(prefs.gestureLeft, side = -1)
            }

            override fun onSwipeRight() {
                super.onSwipeRight()
                runGesture(prefs.gestureRight, side = 1)
            }

            override fun onSwipeUp() {
                super.onSwipeUp()
                runGesture(prefs.gestureUp)
            }

            override fun onSwipeDown() {
                super.onSwipeDown()
                runGesture(prefs.gestureDown)
            }

            override fun onLongClick(view: View) {
                super.onLongClick(view)
                onLong(view)
            }

            override fun onClick(view: View) {
                super.onClick(view)
                textOnClick(view)
            }
        }
    }

    // ---------------------------------------------------------------- Favourites: lift and drag

    private var liftedView: View? = null
    private var favDragging = false
    private var favFingerDown = false
    private var favLastX = 0f
    private var favLastY = 0f
    private var favStartX = 0f
    private var favStartY = 0f
    private var favFrom = 0
    private var favTarget = 0
    private var favTwoColumns = false
    private var favSlots: List<android.graphics.Point> = emptyList()

    /**
     * A favourite answers a long press by lifting under the finger. Let go and its menu opens;
     * move it and it follows the finger while the others make room, and it is dropped where
     * it is let go.
     */
    private fun favouriteTouchListener(context: Context, view: View): View.OnTouchListener {
        val gestures = getViewSwipeTouchListener(context, view) { liftFavourite(it) }
        return View.OnTouchListener { v, e ->
            favLastX = e.rawX
            favLastY = e.rawY
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> favFingerDown = true
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> favFingerDown = false
            }
            if (liftedView !== v) return@OnTouchListener gestures.onTouch(v, e)
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (!favDragging && kotlin.math.hypot(e.rawX - favStartX, e.rawY - favStartY) > favSlop())
                        startFavouriteDrag(v)
                    if (favDragging) moveFavourite(v, e)
                }

                MotionEvent.ACTION_UP -> {
                    // The gesture detector would otherwise still wait for this touch to end
                    val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                    gestures.onTouch(v, cancel)
                    cancel.recycle()
                    if (favDragging) dropFavourite(v, cancel = false)
                    else {
                        settleFavourite(v)
                        (v.tag as? Int)?.let { showFavoriteMenu(v, it, haptic = false) }
                    }
                }

                MotionEvent.ACTION_CANCEL -> {
                    gestures.onTouch(v, e)
                    if (favDragging) dropFavourite(v, cancel = true) else settleFavourite(v)
                }
            }
            true
        }
    }

    private fun favSlop() = ViewConfiguration.get(requireContext()).scaledTouchSlop.toFloat()

    private fun liftFavourite(view: View) {
        val index = view.tag as? Int ?: return
        // Let go before the press counted as long: just the menu
        if (!favFingerDown || _binding == null) {
            showFavoriteMenu(view, index)
            return
        }
        liftedView = view
        favDragging = false
        favStartX = favLastX
        favStartY = favLastY
        view.parent?.requestDisallowInterceptTouchEvent(true)
        view.haptic(HapticFeedbackConstants.LONG_PRESS)
        view.pivotX = when (prefs.homeAlignment and Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) {
            Gravity.END, Gravity.RIGHT -> view.width.toFloat()
            Gravity.CENTER_HORIZONTAL -> view.width / 2f
            else -> 0f
        }
        view.pivotY = view.height / 2f
        view.animate().scaleX(LIFT_SCALE).scaleY(LIFT_SCALE).setDuration(LIFT_MS)
            .setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
    }

    /** Back to its place, full size, and nothing lifted any more. */
    private fun settleFavourite(view: View) {
        liftedView = null
        favDragging = false
        view.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f).translationZ(0f)
            .setDuration(LIFT_MS).setInterpolator(DecelerateInterpolator()).start()
        (view.parent as? View)?.translationZ = 0f
    }

    private fun startFavouriteDrag(view: View) {
        val from = homeAppViews.indexOfFirst { it === view }
        if (from < 0) return
        favDragging = true
        favFrom = from
        favTarget = from
        favTwoColumns = FITS[favFit].columns == 2
        favStartX = favLastX
        favStartY = favLastY
        val location = IntArray(2)
        favSlots = homeAppViews.map { v ->
            (v.parent as View).getLocationOnScreen(location)
            android.graphics.Point(location[0] + v.left, location[1] + v.top)
        }
        view.translationZ = 8f * resources.displayMetrics.density
        // In two columns it may cross into the other column: draw its column on top
        if (favTwoColumns) (view.parent as? View)?.translationZ = 1f
    }

    private fun moveFavourite(view: View, e: MotionEvent) {
        val slots = favSlots
        if (slots.size != homeAppViews.size) return
        val own = slots[favFrom]
        val minY = slots.minOf { it.y } - own.y
        val maxY = slots.maxOf { it.y } - own.y
        val minX = slots.minOf { it.x } - own.x
        val maxX = slots.maxOf { it.x } - own.x
        val dx = if (favTwoColumns) (e.rawX - favStartX).coerceIn(minX.toFloat(), maxX.toFloat()) else 0f
        val dy = (e.rawY - favStartY).coerceIn(minY.toFloat(), maxY.toFloat())
        view.translationX = dx
        view.translationY = dy
        val x = own.x + dx
        val y = own.y + dy
        val target = slots.indices.minByOrNull { i ->
            val sx = if (favTwoColumns) slots[i].x - x else 0f
            val sy = slots[i].y - y
            sx * sx + sy * sy
        } ?: favFrom
        if (target == favTarget) return
        favTarget = target
        view.haptic(HapticFeedbackConstants.CLOCK_TICK)
        homeAppViews.forEachIndexed { i, other ->
            if (i == favFrom) return@forEachIndexed
            val slot = slots[shiftedIndex(i, favFrom, target)]
            other.animate()
                .translationX(if (favTwoColumns) (slot.x - slots[i].x).toFloat() else 0f)
                .translationY((slot.y - slots[i].y).toFloat())
                .setDuration(FAV_SHIFT_MS).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    /** Where favourite [i] ends up when the one at [from] moves to [to]. */
    private fun shiftedIndex(i: Int, from: Int, to: Int) = when {
        from < to && i in (from + 1)..to -> i - 1
        from > to && i in to until from -> i + 1
        else -> i
    }

    private fun dropFavourite(view: View, cancel: Boolean) {
        val from = favFrom
        val to = favTarget
        val slots = favSlots
        liftedView = null
        favDragging = false
        if (cancel || from == to || slots.size != homeAppViews.size) {
            homeAppViews.forEach { it.animate().translationX(0f).translationY(0f).setDuration(FAV_SHIFT_MS).start() }
            settleFavourite(view)
            return
        }
        val fromTag = homeAppViews[from].tag as? Int
        val toTag = homeAppViews[to].tag as? Int
        view.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
        view.animate()
            .translationX(if (favTwoColumns) (slots[to].x - slots[from].x).toFloat() else 0f)
            .translationY((slots[to].y - slots[from].y).toFloat())
            .scaleX(1f).scaleY(1f)
            .setDuration(FAV_SHIFT_MS).setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (_binding == null) return@withEndAction
                if (fromTag != null && toTag != null) Favorites.moveTo(prefs, fromTag, toTag)
                // Built again whatever happened, so no name is left where the drag put it
                favouritesShown = null
                populateFavorites(isNightNow())
                applyNightColors(isNightNow())
            }.start()
    }

    override fun onDestroyView() {
        _binding?.root?.viewTreeObserver?.removeOnGlobalLayoutListener(homeFitter)
        super.onDestroyView()
        homeAppViews.clear()
        favouritesShown = null
        shownWidgetIds = emptyList()
        // The next view starts from its layout file: the agenda hidden, nothing lifted
        agendaRows = -1
        liftedView = null
        favDragging = false
        _binding = null
    }

    override fun onDestroy() {
        widgetCards.clear()
        super.onDestroy()
    }

    private companion object {
        /** Whether each favourite is still installed, as last asked. */
        val available = HashMap<Favorite, Boolean>()

        /** Asked once on the main thread, whatever came back; from then on only in the background. */
        val asked = HashSet<Favorite>()

        const val PRESENT = 0
        const val GHOST = 1
        const val UNSEEN = 2
        const val GHOST_ALPHA = 0.45f

        /** Questions to Android that home does not wait for, one at a time and in order. */
        val background: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor()
        val mainHandler = Handler(Looper.getMainLooper())

        /** The line under the date as last written. */
        var lastInfo = ""

        /** Warm amber for night mode, easy on the eyes in the dark */
        val NIGHT_COLOR = Color.rgb(0xD9, 0xB0, 0x86)
        val SHADOW = Color.argb(0x66, 0, 0, 0)
        const val APP_TEXT_SP = 24f
        /** The clock in the "Grande" style, with no ring around it */
        const val LARGE_CLOCK_SP = 64f
        const val LARGE_CLOCK_LAND_SP = 44f
        const val WIDEST_TIME = "00:00"
        /** The ring: how much of the clock's growth it takes, the air inside it, and its most of the screen */
        const val RING_GROWTH = 0.7f
        const val RING_GAP_DP = 34
        const val RING_MOST = 0.45f
        /** What goes with the clock, as in the layout */
        const val DATE_SP = 17f
        const val PHRASE_SP = 14f
        const val DAY_SP = 13f
        const val RECREATE_DELAY_MS = 350L
        const val AGENDA_DAYS = 7
        const val HOUR_MS = 60 * 60 * 1000L
        /** Least room an unfolded day gets: one event and the row of actions */
        const val UNFOLDED_MIN_DP = 96
        const val LIFT_SCALE = 1.08f
        const val LIFT_MS = 160L
        const val FAV_SHIFT_MS = 150L

        /** How the favourites can be laid out, from roomiest to most compact. */
        data class FavouriteFit(val sp: Float, val padding: Float, val columns: Int)

        val FITS = listOf(
            FavouriteFit(APP_TEXT_SP, 1f, 1),
            FavouriteFit(21f, 0.7f, 1),
            FavouriteFit(19f, 0.5f, 1),
            FavouriteFit(21f, 0.5f, 2),
            FavouriteFit(18f, 0.4f, 2),
        )
        const val WIDGET_STEP_DP = 40
        const val WIDGET_MIN_DP = 80
        const val WIDGET_SIDE_DP = 12
        /** How far across the screen a favourite answers a tap (its name may be shorter). */
        const val FAVOURITE_REACH = 0.66f
        const val WIDGET_MAX_DP = 640
        const val EVENTS_REFRESH_MS = 5 * 60 * 1000L
        const val GOOGLE_PACKAGE = "com.google.android.googlequicksearchbox"
    }
}

/**
 * Whether home plays its entrance the next time it shows: on the first show, and again after
 * the screen has been off (MainActivity notes that). Not on a return from an app or the list.
 */
internal object HomeIntro {
    var due = true
}
