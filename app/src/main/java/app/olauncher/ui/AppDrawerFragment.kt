package app.olauncher.ui

import android.animation.ValueAnimator
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import app.olauncher.helper.dpToPx
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.text.Spannable
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.Recycler
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Favorites
import app.olauncher.data.Prefs
import app.olauncher.databinding.FragmentAppDrawerBinding
import app.olauncher.helper.deletePinnedShortcut
import app.olauncher.helper.getColorFromAttr
import app.olauncher.helper.hideKeyboard
import app.olauncher.helper.isEinkDisplay
import app.olauncher.helper.isSystemAnimationsDisabled
import app.olauncher.helper.isSystemApp
import app.olauncher.helper.openAppInfo
import app.olauncher.helper.openSearch
import app.olauncher.helper.openUrl
import app.olauncher.helper.showKeyboard
import app.olauncher.helper.showToast
import app.olauncher.helper.uninstall
import androidx.core.view.isVisible
import java.text.Normalizer
import kotlin.math.abs

class AppDrawerFragment : BaseFragment() {

    private lateinit var prefs: Prefs
    private lateinit var adapter: AppDrawerAdapter
    private lateinit var linearLayoutManager: LinearLayoutManager
    private var searchTextView: TextView? = null
    private var cachedIsCjkKeyboard: Boolean? = null
    private var blurAnimator: ValueAnimator? = null

    private var flag = Constants.FLAG_LAUNCH_APP
    private var canRename = false
    private var openedSideways = false
    private var currentAppList: List<AppModel>? = null
    private var currentPrivateSpaceApps: List<AppModel>? = null
    private var currentPrivateSpaceLocked: Boolean = true
    private var currentPrivateSpaceAvailable: Boolean = false

    private val viewModel: MainViewModel by activityViewModels()
    private var _binding: FragmentAppDrawerBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentAppDrawerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        arguments?.let {
            flag = it.getInt(Constants.Key.FLAG, Constants.FLAG_LAUNCH_APP)
            canRename = it.getBoolean(Constants.Key.RENAME, false)
            openedSideways = it.getBoolean(KEY_SIDEWAYS, false)
        }

        keepSearchAboveKeyboard()
        initViews()
        initSearch()
        initAdapter()
        initLetterIndex()
        initObservers()
        initClickListeners()
    }

    private fun initViews() {
        if (flag != Constants.FLAG_LAUNCH_APP) showTitle(0)
        if (flag == Constants.FLAG_HIDDEN_APPS)
            binding.search.queryHint = getString(R.string.hidden_apps)
        else if (flag in Constants.FLAG_SET_HOME_APP_1..Constants.FLAG_SET_CALENDAR_APP)
            binding.search.queryHint = "Please select an app"
        try {
            searchTextView = binding.search.findViewById(R.id.search_src_text)
            searchTextView?.gravity = prefs.appLabelAlignment
            // Smaller and lighter than the app names, as in the design: it is a field, not an app
            searchTextView?.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f)
            searchTextView?.typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun initSearch() {
        binding.search.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                if (query?.startsWith("!") == true)
                    requireContext().openUrl(Constants.URL_DUCK_SEARCH + query.replace(" ", "%20"))
                else if (adapter.itemCount == 0)
                    requireContext().openSearch(query?.trim())
                else
                    adapter.launchFirstInList()
                return true
            }

            override fun onQueryTextChange(newText: String): Boolean {
                try {
                    adapter.allowAutoLaunch = !isSearchComposing()
                    adapter.filter.filter(newText)
                    showLetterIndex()
                    binding.appRename.visibility =
                        if (canRename && newText.isNotBlank()) View.VISIBLE else View.GONE
                    return true
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                return false
            }
        })
    }

    private fun isSearchComposing(): Boolean {
        val text = searchTextView?.text
        if (text !is Spannable) return false
        val start = BaseInputConnection.getComposingSpanStart(text)
        val end = BaseInputConnection.getComposingSpanEnd(text)
        if (start !in 0 until end) return false
        return isCjkKeyboard()
    }

    private fun isCjkKeyboard(): Boolean {
        cachedIsCjkKeyboard?.let { return it }
        val result = try {
            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            val subtype = imm.currentInputMethodSubtype
            val language = when {
                subtype == null -> ""
                subtype.languageTag.isNotEmpty() -> subtype.languageTag // e.g. "zh-CN", "ja-JP", "en-US"
                else -> subtype.locale // deprecated fallback, e.g. "zh_CN"
            }
            language.startsWith("zh") || language.startsWith("ja") || language.startsWith("ko")
        } catch (e: Exception) {
            false
        }
        cachedIsCjkKeyboard = result
        return result
    }

    private fun initAdapter() {
        adapter = AppDrawerAdapter(
            flag,
            prefs.appLabelAlignment,
            appClickListener = { appModel ->
                viewModel.selectedApp(appModel, flag)
                if (flag == Constants.FLAG_LAUNCH_APP || flag == Constants.FLAG_HIDDEN_APPS)
                    findNavController().popBackStack(R.id.mainFragment, false)
                else
                    closeDrawer()
            },
            appInfoListener = { showAppInfo(it) },
            appDeleteListener = { deleteApp(it) },
            appHideListener = { appModel, position -> hideApp(appModel, position) },
            appRenameListener = { appModel, renameLabel ->
                val identifier = when (appModel) {
                    is AppModel.PinnedShortcut -> appModel.identity
                    is AppModel.App -> appModel.appPackage
                    else -> return@AppDrawerAdapter
                }
                prefs.setAppRenameLabel(identifier, renameLabel)
                viewModel.getAppList()
            },
            privateSpaceToggleListener = {
                viewModel.togglePrivateSpaceLock()
            },
            privateSpaceSettingsListener = {
                viewModel.openPrivateSpaceSettings()
                findNavController().popBackStack(R.id.mainFragment, false)
            },
            isFavorite = { Favorites.contains(prefs, it) },
            appFavoriteListener = { toggleFavorite(it) },
            appLongClickListener = { showAppMenu(it) },
        )

        linearLayoutManager = object : LinearLayoutManager(requireContext()) {
            override fun scrollVerticallyBy(
                dx: Int,
                recycler: Recycler,
                state: RecyclerView.State,
            ): Int {
                val scrollRange = super.scrollVerticallyBy(dx, recycler, state)
                val overScroll = dx - scrollRange
                // Pulling down at the top closes a drawer that came up from below; one that slid in
                // from the side leaves the way it came, with a swipe to the right
                if (!openedSideways && overScroll < -10 && binding.recyclerView.scrollState == RecyclerView.SCROLL_STATE_DRAGGING)
                    checkMessageAndExit()
                return scrollRange
            }
        }

        binding.recyclerView.layoutManager = linearLayoutManager
        binding.recyclerView.addOnItemTouchListener(swipeRightToClose())
        binding.recyclerView.adapter = adapter
        binding.recyclerView.addOnScrollListener(getRecyclerViewOnScrollListener())
        binding.recyclerView.itemAnimator = null
        if (requireContext().isEinkDisplay())
            binding.recyclerView.overScrollMode = View.OVER_SCROLL_NEVER
        else if (requireContext().isSystemAnimationsDisabled().not())
            binding.recyclerView.layoutAnimation =
                AnimationUtils.loadLayoutAnimation(requireContext(), R.anim.layout_anim_from_bottom)
    }

    private fun showAppInfo(appModel: AppModel) {
        openAppInfo(requireContext(), appModel.user, appModel.appPackage)
        findNavController().popBackStack(R.id.mainFragment, false)
    }

    private fun toggleFavorite(appModel: AppModel) {
        val added = Favorites.toggle(prefs, appModel)
        requireContext().showToast(
            getString(if (added) R.string.added_to_home else R.string.removed_from_home, appModel.appLabel)
        )
        viewModel.refreshHome(true)
    }

    /** Long press on an app: the same blurred sheet as on the home screen. */
    private fun showAppMenu(appModel: AppModel): Boolean {
        if (appModel is AppModel.PrivateSpaceHeader || appModel.appPackage.isEmpty()) return false
        binding.search.hideKeyboard()
        val leading = mutableListOf<MenuAction>()
        if (flag == Constants.FLAG_LAUNCH_APP) {
            val isFavorite = Favorites.contains(prefs, appModel)
            leading.add(
                MenuAction(getString(if (isFavorite) R.string.remove_from_home else R.string.add_to_home)) {
                    toggleFavorite(appModel)
                }
            )
        }
        val actions = mutableListOf<MenuAction>()
        if (flag != Constants.FLAG_HIDDEN_APPS)
            actions.add(MenuAction(getString(R.string.rename)) { startRename(appModel) })
        if (appModel !is AppModel.PinnedShortcut)
            actions.add(
                MenuAction(getString(if (flag == Constants.FLAG_HIDDEN_APPS) R.string.adapter_show else R.string.adapter_hide)) {
                    hideApp(appModel, adapter.appFilteredList.indexOf(appModel))
                }
            )
        actions.add(
            MenuAction(getString(if (appModel is AppModel.PinnedShortcut) R.string.remove else R.string.delete)) {
                deleteApp(appModel)
            }
        )
        if (appModel is AppModel.App)
            actions.add(MenuAction(getString(R.string.app_info)) { showAppInfo(appModel) })
        HomeAppMenu.show(
            context = requireContext(),
            title = appModel.appLabel,
            packageName = appModel.appPackage,
            userString = appModel.user.toString(),
            isShortcut = appModel is AppModel.PinnedShortcut,
            actions = actions,
            leading = leading,
            appInfo = false,
        )
        return true
    }

    /** Opens the row's own rename field once the menu has let go of the screen. */
    private fun startRename(appModel: AppModel) {
        val root = _binding?.root ?: return
        root.postDelayed({
            val binding = _binding ?: return@postDelayed
            val position = adapter.appFilteredList.indexOf(appModel)
            if (position < 0) return@postDelayed
            (binding.recyclerView.findViewHolderForAdapterPosition(position) as? AppDrawerAdapter.ViewHolder)
                ?.startRename()
        }, RENAME_DELAY_MS)
    }

    private fun deleteApp(appModel: AppModel) {
        when (appModel) {
            is AppModel.PrivateSpaceHeader -> {}
            is AppModel.PinnedShortcut ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
                    requireContext().deletePinnedShortcut(
                        packageName = appModel.appPackage,
                        shortcutIdToDelete = appModel.shortcutId,
                        user = appModel.user,
                    )
                }

            is AppModel.App -> {
                if (appModel.user != Process.myUserHandle()) {
                    openAppInfo(requireContext(), appModel.user, appModel.appPackage)
                } else if (requireContext().isSystemApp(appModel.appPackage, appModel.user)) {
                    requireContext().showToast(getString(R.string.system_app_cannot_delete))
                    openAppInfo(requireContext(), appModel.user, appModel.appPackage)
                } else {
                    requireContext().uninstall(appModel.appPackage)
                }
            }
        }
        viewModel.getAppList()
    }

    private fun hideApp(appModel: AppModel, position: Int) {
        if (appModel is AppModel.PinnedShortcut) {
            requireContext().showToast("Hiding pinned shortcuts is not supported")
            return
        }
        if (position !in adapter.appFilteredList.indices) return
        adapter.appFilteredList.removeAt(position)
        adapter.notifyItemRemoved(position)
        adapter.appsList.remove(appModel)

        val newSet = mutableSetOf<String>()
        newSet.addAll(prefs.hiddenApps)
        if (flag == Constants.FLAG_HIDDEN_APPS)
            newSet.remove(appModel.appPackage + "|" + appModel.user.toString())
        else
            newSet.add(appModel.appPackage + "|" + appModel.user.toString())

        prefs.hiddenApps = newSet
        if (newSet.isEmpty())
            closeDrawer()
        if (prefs.firstHide) {
            binding.search.hideKeyboard()
            prefs.firstHide = false
            viewModel.showDialog.postValue(Constants.Dialog.HIDDEN)
            findNavController().navigate(R.id.action_appListFragment_to_settingsFragment2)
        }
        viewModel.getAppList()
        viewModel.getHiddenApps()
    }

    private fun initObservers() {
        viewModel.firstOpen.observe(viewLifecycleOwner) {
        }
        if (flag == Constants.FLAG_HIDDEN_APPS) {
            viewModel.hiddenApps.observe(viewLifecycleOwner) {
                it?.let {
                    adapter.setAppList(it.toMutableList())
                }
            }
        } else {
            viewModel.appList.observe(viewLifecycleOwner) {
                currentAppList = it
                updateCombinedAppList()
            }
            if (flag == Constants.FLAG_LAUNCH_APP) {
                viewModel.privateSpaceAvailable.observe(viewLifecycleOwner) {
                    currentPrivateSpaceAvailable = it
                    updateCombinedAppList()
                }
                viewModel.privateSpaceLocked.observe(viewLifecycleOwner) {
                    currentPrivateSpaceLocked = it
                    updateCombinedAppList()
                }
                viewModel.privateSpaceApps.observe(viewLifecycleOwner) {
                    currentPrivateSpaceApps = it
                    updateCombinedAppList()
                }
            }
        }
    }

    private fun updateCombinedAppList() {
        val apps = currentAppList ?: return
        val combined = apps.toMutableList()

        if (flag == Constants.FLAG_LAUNCH_APP && currentPrivateSpaceAvailable) {
            combined.add(AppModel.PrivateSpaceHeader(isLocked = currentPrivateSpaceLocked))
            if (!currentPrivateSpaceLocked) {
                currentPrivateSpaceApps?.let { combined.addAll(it) }
            }
        }

        adapter.setAppList(combined)
        adapter.filter.filter(binding.search.query)
        showTitle(apps.size)
        showLetterIndex()
    }

    /** First letter of an app name as the index shows it: accents dropped, anything else under #. */
    private fun indexLetter(label: String): String? {
        val first = label.trim().firstOrNull() ?: return null
        val plain = Normalizer.normalize(first.toString(), Normalizer.Form.NFD).firstOrNull() ?: return null
        return if (plain.isLetter()) plain.uppercaseChar().toString() else "#"
    }

    /** The index is for browsing the whole list: hidden while searching and for short lists. */
    private fun showLetterIndex() {
        val searching = binding.search.query.isNullOrBlank().not()
        val letters = adapter.appsList
            .filter { it !is AppModel.PrivateSpaceHeader }
            .mapNotNull { indexLetter(it.appLabel) }
            .distinct()
        val show = !searching && adapter.appsList.size > 12 && letters.size > 3
        binding.letterIndex.isVisible = show
        if (show) binding.letterIndex.setLetters(letters)
    }

    private fun initLetterIndex() {
        binding.letterIndex.setColor(requireContext().getColorFromAttr(R.attr.primaryColor))
        binding.letterIndex.onTouching = { touching -> if (touching) binding.search.hideKeyboard() }
        binding.letterIndex.onLetter = { letter ->
            val position = adapter.appFilteredList.indexOfFirst {
                it !is AppModel.PrivateSpaceHeader && indexLetter(it.appLabel) == letter
            }
            if (position >= 0) {
                binding.recyclerView.stopScroll()
                linearLayoutManager.scrollToPositionWithOffset(position, 0)
            }
        }
    }

    private fun showTitle(count: Int) {
        binding.drawerTitle.text = when (flag) {
            Constants.FLAG_LAUNCH_APP -> getString(R.string.all_apps) + "  ·  " + getString(R.string.apps_count, count)
            Constants.FLAG_HIDDEN_APPS -> getString(R.string.hidden_apps)
            else -> getString(R.string.all_apps)
        }
    }

    /**
     * A swipe to the right anywhere on the list closes the drawer, the way it came in. A sideways
     * drag is taken away from the row under the finger, so it never also opens that app.
     */
    private fun swipeRightToClose(): RecyclerView.OnItemTouchListener {
        val slop = ViewConfiguration.get(requireContext()).scaledTouchSlop
        return object : RecyclerView.OnItemTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var sideways = false

            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.x
                        downY = e.y
                        sideways = false
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = abs(e.x - downX)
                        val dy = abs(e.y - downY)
                        if (!sideways && dx > slop * 2 && dx > dy * 2) sideways = true
                    }
                }
                return sideways
            }

            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
                when (e.actionMasked) {
                    MotionEvent.ACTION_UP -> {
                        val dx = e.x - downX
                        val close = sideways && dx > 64.dpToPx() && dx > abs(e.y - downY) * 1.5f
                        sideways = false
                        if (close && _binding != null) {
                            binding.search.hideKeyboard()
                            closeDrawer()
                        }
                    }

                    MotionEvent.ACTION_CANCEL -> sideways = false
                }
            }

            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit
        }
    }

    private fun initClickListeners() {
        binding.drawerGoogle.isVisible = flag == Constants.FLAG_LAUNCH_APP
        binding.drawerGoogle.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            val query = binding.search.query?.toString()?.trim().orEmpty()
            binding.search.hideKeyboard()
            try {
                requireContext().openSearch(query)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        binding.appRename.setOnClickListener {
            val name = binding.search.query.toString().trim()
            if (name.isEmpty()) {
                requireContext().showToast(getString(R.string.type_a_new_app_name_first))
                binding.search.showKeyboard()
                return@setOnClickListener
            }

            when (flag) {
                Constants.FLAG_SET_HOME_APP_1 -> prefs.appName1 = name
                Constants.FLAG_SET_HOME_APP_2 -> prefs.appName2 = name
                Constants.FLAG_SET_HOME_APP_3 -> prefs.appName3 = name
                Constants.FLAG_SET_HOME_APP_4 -> prefs.appName4 = name
                Constants.FLAG_SET_HOME_APP_5 -> prefs.appName5 = name
                Constants.FLAG_SET_HOME_APP_6 -> prefs.appName6 = name
                Constants.FLAG_SET_HOME_APP_7 -> prefs.appName7 = name
                Constants.FLAG_SET_HOME_APP_8 -> prefs.appName8 = name
            }
            closeDrawer()
        }
    }

    private fun getRecyclerViewOnScrollListener(): RecyclerView.OnScrollListener {
        return object : RecyclerView.OnScrollListener() {

            var onTop = false

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)
                when (newState) {

                    RecyclerView.SCROLL_STATE_DRAGGING -> {
                        onTop = !recyclerView.canScrollVertically(-1)
                        if (onTop)
                            binding.search.hideKeyboard()
                    }

                    RecyclerView.SCROLL_STATE_IDLE -> {
                        if (!recyclerView.canScrollVertically(1))
                            binding.search.hideKeyboard()
                        else if (!recyclerView.canScrollVertically(-1))
                            if (!onTop && isRemoving.not())
                                binding.search.showKeyboard(prefs.autoShowKeyboard)
                    }
                }
            }
        }
    }

    private fun checkMessageAndExit() {
        if (!closeDrawer()) return
        if (flag == Constants.FLAG_LAUNCH_APP)
            viewModel.checkForMessages.call()
    }

    // Pops only the drawer. A plain popBackStack() from a late overscroll frame could pop the
    // home screen too, leaving a drawer that auto-launch and back can't close (#766)
    private fun closeDrawer() = findNavController().popBackStack(R.id.appListFragment, true)

    /** The window is edge to edge, so the keyboard does not resize it: pad the bottom search ourselves. */
    private fun keepSearchAboveKeyboard() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val bars = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            view.updatePadding(bottom = maxOf(ime, bars))
            insets
        }
    }

    /** Blur the wallpaper behind the drawer on Android 12+, ramping it in; off again when leaving. */
    private fun setWallpaperBlur(on: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val window = activity?.window ?: return
        blurAnimator?.cancel()
        if (!on || requireContext().isEinkDisplay()) {
            window.attributes = window.attributes.apply { blurBehindRadius = 0 }
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        val radius = 36.dpToPx()
        blurAnimator = ValueAnimator.ofInt(0, radius).apply {
            duration = 320
            interpolator = DecelerateInterpolator()
            // Each change is a round trip to the window manager: a dozen steps look the same as sixty
            var applied = -1
            addUpdateListener { animator ->
                val value = animator.animatedValue as Int
                if (value != radius && value - applied < radius / 12) return@addUpdateListener
                applied = value
                window.attributes = window.attributes.apply { blurBehindRadius = value }
            }
            start()
        }
    }

    override fun onStart() {
        super.onStart()
        setWallpaperBlur(true)
        cachedIsCjkKeyboard = null
        binding.search.showKeyboard(prefs.autoShowKeyboard)
    }

    override fun onStop() {
        setWallpaperBlur(false)
        binding.search.hideKeyboard()
        super.onStop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        searchTextView = null
        _binding = null
    }

    companion object {
        /** Argument: true when the drawer slid in from the side instead of rising from below. */
        const val KEY_SIDEWAYS = "sideways"
        private const val RENAME_DELAY_MS = 320L
    }
}
