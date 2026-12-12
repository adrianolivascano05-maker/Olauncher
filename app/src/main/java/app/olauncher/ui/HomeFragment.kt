package app.olauncher.ui

import android.app.AlarmManager
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.HapticFeedbackConstants
import android.view.animation.DecelerateInterpolator
import android.content.pm.LauncherApps
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.databinding.FragmentHomeBinding
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.dpToPx
import app.olauncher.helper.expandNotificationDrawer
import app.olauncher.helper.getChangedAppTheme
import app.olauncher.helper.getUserHandleFromString
import app.olauncher.helper.isPackageInstalled
import app.olauncher.helper.openAlarmApp
import app.olauncher.helper.openCalendar
import app.olauncher.helper.openCameraApp
import app.olauncher.helper.openDialerApp
import app.olauncher.helper.setPlainWallpaperByTheme
import app.olauncher.helper.showToast
import app.olauncher.helper.HomeWidgetHost
import app.olauncher.helper.isSystemAnimationsDisabled
import app.olauncher.listener.OnSwipeTouchListener
import app.olauncher.listener.ViewSwipeTouchListener
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class HomeFragment : BaseFragment(), View.OnClickListener, View.OnLongClickListener {

    private lateinit var prefs: Prefs
    private lateinit var viewModel: MainViewModel
    private lateinit var deviceManager: DevicePolicyManager

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private var shownWidgetId = HomeWidgetHost.NO_WIDGET
    private var defaultTextColors: ColorStateList? = null
    private var nightShown = false

    private val minuteTicker = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (_binding == null) return
            binding.dayRing.refresh()
            if (isNightNow() != nightShown) populateHomeScreen(true)
        }
    }

    private val homeApps get() = listOf(
        binding.homeApp1, binding.homeApp2, binding.homeApp3, binding.homeApp4,
        binding.homeApp5, binding.homeApp6, binding.homeApp7, binding.homeApp8,
    )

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

        defaultTextColors = binding.homeApp1.textColors
        initObservers()
        setHomeAlignment(prefs.homeAlignment)
        initSwipeTouchListener()
        initClickListeners()
    }

    override fun onResume() {
        super.onResume()
        populateHomeScreen(false)
        populateWidget()
        applyWallpaperDim()
        playHomeIntro()
        ContextCompat.registerReceiver(
            requireContext(), minuteTicker, IntentFilter(Intent.ACTION_TIME_TICK), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        viewModel.isOlauncherDefault()
        if (prefs.showStatusBar) showStatusBar()
        else hideStatusBar()
    }

    override fun onPause() {
        try {
            requireContext().unregisterReceiver(minuteTicker)
        } catch (e: IllegalArgumentException) {
            e.printStackTrace()
        }
        super.onPause()
    }

    /** The day ring draws itself and the apps rise in one after another. */
    private fun playHomeIntro() {
        val animate = !requireContext().isSystemAnimationsDisabled()
        binding.dayRing.playIntro(animate)
        if (!animate) return
        val rise = 14.dpToPx().toFloat()
        homeApps.filter { it.isVisible }.forEachIndexed { index, view ->
            view.animate().cancel()
            view.alpha = 0f
            view.translationY = rise
            view.animate()
                .alpha(1f)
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
        homeApps.forEach { it.setTextColor(colors) }
        binding.clock.setTextColor(colors)
        binding.date.setTextColor(colors)
        binding.homeInfo.setTextColor(colors)
        binding.tvScreenTime.setTextColor(colors)
        binding.dayRing.setColor(colors.defaultColor)
        binding.homeCamera.imageTintList = colors
    }

    /** Small press-in pulse and a light tick, so every tap feels answered. */
    private fun pressFeedback(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        if (requireContext().isSystemAnimationsDisabled()) return
        view.animate().cancel()
        view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(70).withEndAction {
            view.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
        }.start()
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.lock -> {}
            // Home button for recents feature disabled
            // R.id.recents -> {}
            R.id.clock -> openClockApp()
            R.id.date -> openCalendarApp()
            R.id.homeWidgetHeader -> toggleWidgetFold()
            R.id.homeCamera -> {
                pressFeedback(view)
                openCameraApp(requireContext())
            }
            R.id.setDefaultLauncher -> viewModel.resetLauncherLiveData.call()
            R.id.tvScreenTime -> openScreenTimeDigitalWellbeing()

            else -> {
                try { // Launch app
                    val appLocation = view.tag.toString().toInt()
                    homeAppClicked(appLocation)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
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
            R.id.homeApp1 -> showHomeAppMenu(view, 1, Constants.FLAG_SET_HOME_APP_1)
            R.id.homeApp2 -> showHomeAppMenu(view, 2, Constants.FLAG_SET_HOME_APP_2)
            R.id.homeApp3 -> showHomeAppMenu(view, 3, Constants.FLAG_SET_HOME_APP_3)
            R.id.homeApp4 -> showHomeAppMenu(view, 4, Constants.FLAG_SET_HOME_APP_4)
            R.id.homeApp5 -> showHomeAppMenu(view, 5, Constants.FLAG_SET_HOME_APP_5)
            R.id.homeApp6 -> showHomeAppMenu(view, 6, Constants.FLAG_SET_HOME_APP_6)
            R.id.homeApp7 -> showHomeAppMenu(view, 7, Constants.FLAG_SET_HOME_APP_7)
            R.id.homeApp8 -> showHomeAppMenu(view, 8, Constants.FLAG_SET_HOME_APP_8)
            R.id.clock -> {
                showAppList(Constants.FLAG_SET_CLOCK_APP)
                prefs.clockAppPackage = ""
                prefs.clockAppClassName = ""
                prefs.clockAppUser = ""
            }

            R.id.date -> {
                showAppList(Constants.FLAG_SET_CALENDAR_APP)
                prefs.calendarAppPackage = ""
                prefs.calendarAppClassName = ""
                prefs.calendarAppUser = ""
            }

            R.id.tvScreenTime -> {
                showAppList(Constants.FLAG_SET_SCREEN_TIME_APP)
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
        }
        return true
    }

    private fun initObservers() {
        if (prefs.firstSettingsOpen) {
            binding.firstRunTips.visibility = View.VISIBLE
            binding.setDefaultLauncher.visibility = View.GONE
        } else binding.firstRunTips.visibility = View.GONE

        viewModel.refreshHome.observe(viewLifecycleOwner) {
            populateHomeScreen(it)
            populateWidget()
        }
        viewModel.isOlauncherDefault.observe(viewLifecycleOwner, Observer {
            if (it != true) {
                if (prefs.dailyWallpaper && prefs.appTheme == AppCompatDelegate.MODE_NIGHT_YES) {
                    prefs.dailyWallpaper = false
                }
                prefs.homeBottomAlignment = false
                setHomeAlignment()
            }
            if (binding.firstRunTips.isVisible) return@Observer
            binding.setDefaultLauncher.isVisible = it.not() && prefs.hideSetDefaultLauncher.not()
        })
        viewModel.homeAppAlignment.observe(viewLifecycleOwner) {
            setHomeAlignment(it)
        }
        viewModel.toggleDateTime.observe(viewLifecycleOwner) {
            populateDateTime()
        }
        viewModel.screenTimeValue.observe(viewLifecycleOwner) {
            it?.let { binding.tvScreenTime.text = it }
        }
        // Home button for recents feature disabled
        // viewModel.showRecentApps.observe(viewLifecycleOwner) {
        //     binding.recents.performClick()
        // }
    }

    private fun initSwipeTouchListener() {
        val context = requireContext()
        binding.mainLayout.setOnTouchListener(getSwipeGestureListener(context))
        binding.homeApp1.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp1))
        binding.homeApp2.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp2))
        binding.homeApp3.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp3))
        binding.homeApp4.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp4))
        binding.homeApp5.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp5))
        binding.homeApp6.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp6))
        binding.homeApp7.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp7))
        binding.homeApp8.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp8))
    }

    private fun initClickListeners() {
        binding.lock.setOnClickListener(this)
        // Home button for recents feature disabled
        // binding.recents.setOnClickListener(this)
        binding.clock.setOnClickListener(this)
        binding.date.setOnClickListener(this)
        binding.clock.setOnLongClickListener(this)
        binding.date.setOnLongClickListener(this)
        binding.setDefaultLauncher.setOnClickListener(this)
        binding.setDefaultLauncher.setOnLongClickListener(this)
        binding.tvScreenTime.setOnClickListener(this)
        binding.tvScreenTime.setOnLongClickListener(this)
        binding.homeWidgetHeader.setOnClickListener(this)
        binding.homeCamera.setOnClickListener(this)

        // These fire only on d-pad/keyboard events; touch is consumed by ViewSwipeTouchListener
        binding.homeApp1.setOnClickListener(this)
        binding.homeApp2.setOnClickListener(this)
        binding.homeApp3.setOnClickListener(this)
        binding.homeApp4.setOnClickListener(this)
        binding.homeApp5.setOnClickListener(this)
        binding.homeApp6.setOnClickListener(this)
        binding.homeApp7.setOnClickListener(this)
        binding.homeApp8.setOnClickListener(this)
        binding.homeApp1.setOnLongClickListener(this)
        binding.homeApp2.setOnLongClickListener(this)
        binding.homeApp3.setOnLongClickListener(this)
        binding.homeApp4.setOnLongClickListener(this)
        binding.homeApp5.setOnLongClickListener(this)
        binding.homeApp6.setOnLongClickListener(this)
        binding.homeApp7.setOnLongClickListener(this)
        binding.homeApp8.setOnLongClickListener(this)
    }

    private fun setHomeAlignment(horizontalGravity: Int = prefs.homeAlignment) {
        // With a widget above them the apps sit at the bottom so the two never overlap
        val verticalGravity =
            if (prefs.homeBottomAlignment || binding.homeWidgetCard.isVisible) Gravity.BOTTOM
            else Gravity.CENTER_VERTICAL
        binding.homeAppsLayout.gravity = horizontalGravity or verticalGravity
        binding.dateTimeLayout.gravity = horizontalGravity
        binding.homeApp1.gravity = horizontalGravity
        binding.homeApp2.gravity = horizontalGravity
        binding.homeApp3.gravity = horizontalGravity
        binding.homeApp4.gravity = horizontalGravity
        binding.homeApp5.gravity = horizontalGravity
        binding.homeApp6.gravity = horizontalGravity
        binding.homeApp7.gravity = horizontalGravity
        binding.homeApp8.gravity = horizontalGravity
    }

    private fun populateWidget() {
        val context = context ?: return
        val widgetId = prefs.homeWidgetId
        if (widgetId == HomeWidgetHost.NO_WIDGET || isNightNow()) {
            clearWidget()
            return
        }
        if (widgetId == shownWidgetId && binding.homeWidgetContainer.childCount > 0) {
            showWidgetFold(prefs.homeWidgetFolded, animate = false)
            return
        }

        val hostView = HomeWidgetHost.createView(context, widgetId)
        if (hostView == null) {
            // The widget's app was uninstalled or the id was never bound: forget it
            HomeWidgetHost.delete(context, widgetId)
            prefs.homeWidgetId = HomeWidgetHost.NO_WIDGET
            clearWidget()
            return
        }

        binding.homeWidgetContainer.removeAllViews()
        binding.homeWidgetContainer.addView(
            hostView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        binding.homeWidgetCard.isVisible = true
        shownWidgetId = widgetId
        val label = HomeWidgetHost.providerInfo(context, widgetId)
            ?.loadLabel(context.packageManager)
            ?: getString(R.string.calendar_widget)
        binding.homeWidgetHeader.tag = label
        showWidgetFold(prefs.homeWidgetFolded, animate = false)

        // Tell the provider the size it is drawn at, so widgets like Calendar pick the right layout
        val density = resources.displayMetrics.density
        val card = binding.homeWidgetCard.layoutParams as ViewGroup.MarginLayoutParams
        val container = binding.homeWidgetContainer
        val widthPx = resources.displayMetrics.widthPixels - card.leftMargin - card.rightMargin -
                container.paddingLeft - container.paddingRight
        val heightPx = container.layoutParams.height - container.paddingTop - container.paddingBottom
        val widthDp = (widthPx / density).toInt()
        val heightDp = (heightPx / density).toInt()
        hostView.updateAppWidgetSize(null, widthDp, heightDp, widthDp, heightDp)

        setHomeAlignment()
    }

    private fun clearWidget() {
        if (binding.homeWidgetContainer.childCount == 0 && !binding.homeWidgetCard.isVisible) return
        binding.homeWidgetContainer.removeAllViews()
        binding.homeWidgetContainer.isVisible = false
        binding.homeWidgetCard.isVisible = false
        shownWidgetId = HomeWidgetHost.NO_WIDGET
        setHomeAlignment()
    }

    private fun toggleWidgetFold() {
        binding.homeWidgetHeader.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        prefs.homeWidgetFolded = !prefs.homeWidgetFolded
        showWidgetFold(prefs.homeWidgetFolded, animate = true)
    }

    private fun showWidgetFold(folded: Boolean, animate: Boolean) {
        if (animate && !requireContext().isSystemAnimationsDisabled())
            TransitionManager.beginDelayedTransition(binding.homeColumn, AutoTransition().setDuration(320))
        binding.homeWidgetContainer.isVisible = !folded
        val label = binding.homeWidgetHeader.tag ?: getString(R.string.calendar_widget)
        binding.homeWidgetHeader.text = "$label  ${if (folded) "▾" else "▴"}"
        binding.homeWidgetHeader.contentDescription = getString(R.string.home_widget_fold)
    }

    private fun populateDateTime() {
        binding.dateTimeLayout.isVisible = prefs.dateTimeVisibility != Constants.DateTime.OFF
        binding.clock.isVisible = Constants.DateTime.isTimeVisible(prefs.dateTimeVisibility)
        binding.date.isVisible = Constants.DateTime.isDateVisible(prefs.dateTimeVisibility)

        val dateFormat = SimpleDateFormat("EEEE d MMM", Locale.getDefault())
        binding.date.text = dateFormat.format(Date()).replace(".", "")
        binding.homeInfo.text = homeInfoText()
        binding.dayRing.refresh()
    }

    /** Battery and the next alarm if it rings within a day, or the night-mode notice. */
    private fun homeInfoText(): String {
        val context = requireContext()
        if (isNightNow()) return getString(R.string.home_info_night)
        val battery = (context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val next = (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextAlarmClock
        val inADay = next != null && next.triggerTime - System.currentTimeMillis() < 24 * 60 * 60 * 1000L
        return when {
            battery <= 0 -> ""
            inADay -> getString(
                R.string.home_info_battery_alarm,
                battery,
                android.text.format.DateFormat.getTimeFormat(context).format(Date(next!!.triggerTime))
            )
            else -> getString(R.string.home_info_battery, battery)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun populateScreenTime() {
        if (requireContext().appUsagePermissionGranted().not()) return
        viewModel.getTodaysScreenTime()
        binding.tvScreenTime.visibility = View.VISIBLE
    }

    private fun populateHomeScreen(appCountUpdated: Boolean) {
        val night = isNightNow()
        if (appCountUpdated || night || night != nightShown) hideHomeApps()
        if (night != nightShown) {
            nightShown = night
            populateWidget()
        }
        applyNightColors(night)
        populateDateTime()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            populateScreenTime()

        // At night only the first four apps stay on the home screen
        val homeAppsNum = if (night) minOf(prefs.homeAppsNum, NIGHT_APPS) else prefs.homeAppsNum
        if (homeAppsNum == 0) return

        binding.homeApp1.visibility = View.VISIBLE
        if (!setHomeAppText(binding.homeApp1, prefs.appName1, prefs.appPackage1, prefs.appUser1, prefs.isShortcut1, prefs.shortcutId1)) {
            prefs.appName1 = ""
            prefs.appPackage1 = ""
        }
        if (homeAppsNum == 1) return

        binding.homeApp2.visibility = View.VISIBLE
        if (!setHomeAppText(binding.homeApp2, prefs.appName2, prefs.appPackage2, prefs.appUser2, prefs.isShortcut2, prefs.shortcutId2)) {
            prefs.appName2 = ""
            prefs.appPackage2 = ""
        }
        if (homeAppsNum == 2) return

        binding.homeApp3.visibility = View.VISIBLE
        if (!setHomeAppText(binding.homeApp3, prefs.appName3, prefs.appPackage3, prefs.appUser3, prefs.isShortcut3, prefs.shortcutId3)) {
            prefs.appName3 = ""
            prefs.appPackage3 = ""
        }
        if (homeAppsNum == 3) return

        binding.homeApp4.visibility = View.VISIBLE
        if (!setHomeAppText(binding.homeApp4, prefs.appName4, prefs.appPackage4, prefs.appUser4, prefs.isShortcut4, prefs.shortcutId4)) {
            prefs.appName4 = ""
            prefs.appPackage4 = ""
        }
        if (homeAppsNum == 4) return

        binding.homeApp5.visibility = View.VISIBLE
        if (!setHomeAppText(binding.homeApp5, prefs.appName5, prefs.appPackage5, prefs.appUser5, prefs.isShortcut5, prefs.shortcutId5)) {
            prefs.appName5 = ""
            prefs.appPackage5 = ""
        }
        if (homeAppsNum == 5) return

        binding.homeApp6.visibility = View.VISIBLE
        if (!setHomeAppText(binding.homeApp6, prefs.appName6, prefs.appPackage6, prefs.appUser6, prefs.isShortcut6, prefs.shortcutId6)) {
            prefs.appName6 = ""
            prefs.appPackage6 = ""
        }
        if (homeAppsNum == 6) return

        binding.homeApp7.visibility = View.VISIBLE
        if (!setHomeAppText(binding.homeApp7, prefs.appName7, prefs.appPackage7, prefs.appUser7, prefs.isShortcut7, prefs.shortcutId7)) {
            prefs.appName7 = ""
            prefs.appPackage7 = ""
        }
        if (homeAppsNum == 7) return

        binding.homeApp8.visibility = View.VISIBLE
        if (!setHomeAppText(binding.homeApp8, prefs.appName8, prefs.appPackage8, prefs.appUser8, prefs.isShortcut8, prefs.shortcutId8)) {
            prefs.appName8 = ""
            prefs.appPackage8 = ""
        }
    }

    private fun setHomeAppText(
        textView: TextView,
        appName: String,
        packageName: String,
        userString: String,
        isShortcut: Boolean,
        shortcutId: String?,
    ): Boolean {
        // Get user handle for the app/shortcut
        val userHandle = getUserHandleFromString(requireContext(), userString)

        // If it's a shortcut, verify it still exists
        if (isShortcut) {
            val launcherApps = requireContext().getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

            // Query for the specific shortcut
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            }

            try {
                val shortcuts = launcherApps.getShortcuts(query, userHandle)
                // Check if our shortcut still exists
                if (shortcuts?.any { it.id == shortcutId } == true) {
                    textView.text = appName
                    return true
                }
                textView.text = ""
                return false
            } catch (e: Exception) {
                e.printStackTrace()
                textView.text = ""
                return false
            }
        }

        // Regular app check
        if (isPackageInstalled(requireContext(), packageName, userString)) {
            textView.text = appName
            return true
        }
        textView.text = ""
        return false
    }

    private fun hideHomeApps() {
        binding.homeApp1.visibility = View.GONE
        binding.homeApp2.visibility = View.GONE
        binding.homeApp3.visibility = View.GONE
        binding.homeApp4.visibility = View.GONE
        binding.homeApp5.visibility = View.GONE
        binding.homeApp6.visibility = View.GONE
        binding.homeApp7.visibility = View.GONE
        binding.homeApp8.visibility = View.GONE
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
        if (appName.isEmpty()) {
            showLongPressToast()
            return
        }
        if (isShortcut && !shortcutId.isNullOrEmpty()) {
            launchShortcut(
                packageName = packageName,
                shortcutId = shortcutId,
                shortcutLabel = appName,
                userString = userString
            )
        } else if (packageName.isNotEmpty()) {
            launchApp(
                appName = appName,
                packageName = packageName,
                activityClassName = activityClassName,
                userString = userString
            )
        } else {
            fallback?.invoke()
        }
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

    private fun homeAppClicked(location: Int) {
        launchAppOrShortcut(
            appName = prefs.getAppName(location),
            packageName = prefs.getAppPackage(location),
            activityClassName = prefs.getAppActivityClassName(location),
            shortcutId = prefs.getShortcutId(location),
            isShortcut = prefs.getIsShortcut(location),
            userString = prefs.getAppUser(location)
        )
    }

    private fun runGesture(action: Int, side: Int = 0, doubleTap: Boolean = false) {
        when (action) {
            Constants.Gesture.DRAWER -> showAppList(Constants.FLAG_LAUNCH_APP)
            Constants.Gesture.GOOGLE -> openGoogleSearch()
            Constants.Gesture.NOTIFICATIONS -> expandNotificationDrawer(requireContext())
            Constants.Gesture.CAMERA -> openCameraApp(requireContext())
            Constants.Gesture.CALENDAR -> openCalendarApp()
            Constants.Gesture.LOCK -> {
                if (prefs.lockModeOn) lockPhone()
                else if (!doubleTap)
                    requireContext().showToast(getString(R.string.please_turn_on_double_tap_to_unlock))
            }
            Constants.Gesture.APP -> when {
                side < 0 -> openSwipeLeftApp()
                side > 0 -> openSwipeRightApp()
            }
        }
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

    private fun showHomeAppMenu(view: View, location: Int, changeFlag: Int) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val appName = prefs.getAppName(location)
        if (appName.isEmpty()) {
            showAppList(changeFlag, false, true)
            return
        }
        HomeAppMenu.show(
            context = requireContext(),
            title = appName,
            packageName = prefs.getAppPackage(location),
            userString = prefs.getAppUser(location),
            isShortcut = prefs.getIsShortcut(location),
            onChange = { showAppList(changeFlag, true, true) },
        )
    }

    private fun openSwipeRightApp() {
        if (!prefs.swipeRightEnabled) return
        launchAppOrShortcut(
            appName = prefs.appNameSwipeRight,
            packageName = prefs.appPackageSwipeRight,
            activityClassName = prefs.appActivityClassNameRight,
            shortcutId = prefs.shortcutIdSwipeRight,
            isShortcut = prefs.isShortcutSwipeRight,
            userString = prefs.appUserSwipeRight,
            fallback = { openDialerApp(requireContext()) }
        )
    }

    private fun openSwipeLeftApp() {
        if (!prefs.swipeLeftEnabled) return
        launchAppOrShortcut(
            appName = prefs.appNameSwipeLeft,
            packageName = prefs.appPackageSwipeLeft,
            activityClassName = prefs.appActivityClassNameSwipeLeft,
            shortcutId = prefs.shortcutIdSwipeLeft,
            isShortcut = prefs.isShortcutSwipeLeft,
            userString = prefs.appUserSwipeLeft,
            fallback = { openCameraApp(requireContext()) }
        )
    }

    private fun showAppList(flag: Int, rename: Boolean = false, includeHiddenApps: Boolean = false) {
        viewModel.getAppList(includeHiddenApps)
        try {
            findNavController().navigate(
                R.id.action_mainFragment_to_appListFragment,
                bundleOf(
                    Constants.Key.FLAG to flag,
                    Constants.Key.RENAME to rename
                )
            )
        } catch (e: Exception) {
            findNavController().navigate(
                R.id.appListFragment,
                bundleOf(
                    Constants.Key.FLAG to flag,
                    Constants.Key.RENAME to rename
                )
            )
            e.printStackTrace()
        }
    }

    private fun lockPhone() {
        requireActivity().runOnUiThread {
            try {
                deviceManager.lockNow()
            } catch (e: SecurityException) {
                requireContext().showToast(getString(R.string.please_turn_on_double_tap_to_unlock), Toast.LENGTH_LONG)
                findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
            } catch (e: Exception) {
                requireContext().showToast(getString(R.string.launcher_failed_to_lock_device), Toast.LENGTH_LONG)
                prefs.lockModeOn = false
            }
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

    private fun changeAppTheme() {
        if (prefs.dailyWallpaper.not()) return
        val changedAppTheme = getChangedAppTheme(requireContext(), prefs.appTheme)
        prefs.appTheme = changedAppTheme
        if (prefs.dailyWallpaper) {
            setPlainWallpaperByTheme(requireContext(), changedAppTheme)
        }
        requireActivity().recreate()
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

    private fun showLongPressToast() = requireContext().showToast(getString(R.string.long_press_to_select_app))

    private fun textOnClick(view: View) {
        if (view.tag?.toString()?.toIntOrNull() != null) pressFeedback(view)
        onClick(view)
    }

    private fun textOnLongClick(view: View) = onLongClick(view)

    private fun getSwipeGestureListener(context: Context): View.OnTouchListener {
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
                runGesture(prefs.gestureUp)
            }

            override fun onSwipeDown() {
                super.onSwipeDown()
                runGesture(prefs.gestureDown)
            }

            override fun onLongClick() {
                super.onLongClick()
                try {
                    findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
                    viewModel.firstOpen(false)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            override fun onDoubleClick() {
                super.onDoubleClick()
                // Device admin lock on every version: no accessibility service in this build
                runGesture(prefs.gestureDoubleTap, doubleTap = true)
            }

            override fun onClick() {
                super.onClick()
                viewModel.checkForMessages.call()
            }
        }
    }

    private fun getViewSwipeTouchListener(context: Context, view: View): View.OnTouchListener {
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
                textOnLongClick(view)
            }

            override fun onClick(view: View) {
                super.onClick(view)
                textOnClick(view)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        /** Warm amber for night mode, easy on the eyes in the dark */
        val NIGHT_COLOR = Color.rgb(0xD9, 0xB0, 0x86)
        const val NIGHT_APPS = 4
        const val GOOGLE_PACKAGE = "com.google.android.googlequicksearchbox"
    }
}