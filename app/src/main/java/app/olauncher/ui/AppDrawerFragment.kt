package app.olauncher.ui

import app.olauncher.helper.haptic
import android.view.Gravity
import android.widget.LinearLayout
import androidx.core.widget.TextViewCompat
import app.olauncher.helper.AppIcons
import app.olauncher.helper.LaunchHistory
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
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppControl
import app.olauncher.helper.AppGuard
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
import app.olauncher.helper.manrope
import app.olauncher.helper.openAppInfo
import app.olauncher.helper.openSearch
import app.olauncher.helper.openUrl
import app.olauncher.helper.showKeyboard
import app.olauncher.helper.showToast
import app.olauncher.helper.uninstall
import androidx.core.view.isVisible
import java.text.Normalizer
import kotlin.math.abs
import android.content.res.Configuration
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import android.view.VelocityTracker
import android.view.animation.OvershootInterpolator
import androidx.recyclerview.widget.DefaultItemAnimator

class AppDrawerFragment : BaseFragment() {

    private lateinit var prefs: Prefs
    private lateinit var adapter: AppDrawerAdapter
    private lateinit var linearLayoutManager: LinearLayoutManager
    private var searchTextView: TextView? = null
    private var cachedIsCjkKeyboard: Boolean? = null
    private var blurAnimator: ValueAnimator? = null

    /** The background, and where the panel starts: it follows the finger when pulled down. */
    private var sheetBackground: SheetBackground? = null
    private var sheetTop = 0
    private var dragStartY = 0f
    private var dragging = false
    private var velocity: VelocityTracker? = null
    private var settle: ValueAnimator? = null
    private var leaving = false

    private var flag = Constants.FLAG_LAUNCH_APP
    private var canRename = false
    private var openedSideways = false
    private var currentAppList: List<AppModel>? = null
    private var currentPrivateSpaceApps: List<AppModel>? = null
    private var currentPrivateSpaceLocked: Boolean = true
    private var currentPrivateSpaceAvailable: Boolean = false

    /** What the list on screen was built from: the same again changes nothing. */
    private var combinedFrom: List<Any?>? = null
    private var shownRecents: List<AppModel>? = null

    /** Read once when the list opens; neither changes while it is open. */
    private var launchCounts: Map<String, Int> = emptyMap()
    private var lettersOn = false
    private val indexLetters = HashMap<String, String>()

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
        applyDrawerStyle()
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
        else if (flag != Constants.FLAG_LAUNCH_APP)
            binding.search.queryHint = getString(R.string.choose_an_app)
        try {
            searchTextView = binding.search.findViewById(R.id.search_src_text)
            searchTextView?.gravity = prefs.appLabelAlignment
            // Smaller and lighter than the app names, as in the design: it is a field, not an app
            searchTextView?.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f)
            searchTextView?.typeface = requireContext().manrope()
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
                    showRecents()
                    binding.recyclerView.invalidateItemDecorations()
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
        launchCounts = LaunchHistory.counts(prefs)
        lettersOn = prefs.drawerLetters && !byUsage() && flag == Constants.FLAG_LAUNCH_APP
        adapter = AppDrawerAdapter(
            flag,
            prefs.appLabelAlignment,
            appClickListener = { appModel ->
                // Opening an app ends the visit to the settings the hidden list was opened from
                if (flag == Constants.FLAG_HIDDEN_APPS) PersonalizeDialog.forgetPlace()
                viewModel.selectedApp(appModel, flag)
                if (flag == Constants.FLAG_LAUNCH_APP || flag == Constants.FLAG_HIDDEN_APPS)
                    findNavController().popBackStack(R.id.mainFragment, false)
                else
                    closeDrawer()
            },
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
            appLongClickListener = { showAppMenu(it) },
            nameScale = prefs.listScale,
            showIcons = prefs.drawerIcons,
            accentColor = Constants.Accent.color(prefs.accent),
            usageCount = { LaunchHistory.countOf(launchCounts, it) },
            flatText = prefs.drawerBackground != Constants.DrawerBackground.GLASS &&
                    prefs.drawerBackground != Constants.DrawerBackground.CLEAR,
        )

        linearLayoutManager = LinearLayoutManager(requireContext())

        binding.recyclerView.layoutManager = linearLayoutManager
        // Pulling down at the top of the list takes the panel down with the finger
        binding.recyclerView.addOnItemTouchListener(pullDownToClose())
        binding.recyclerView.addOnItemTouchListener(swipeRightToClose())
        binding.recyclerView.adapter = adapter
        binding.recyclerView.addItemDecoration(
            LetterHeaders(
                letterAt = { position ->
                    adapter.currentList.getOrNull(position)?.takeIf { it.appPackage.isNotEmpty() }?.let { indexLetter(it.appLabel) }
                },
                shown = { lettersOn && _binding?.search?.query.isNullOrEmpty() },
                color = Constants.Accent.color(prefs.accent),
                typeface = requireContext().manrope(R.font.manrope_semibold),
                density = resources.displayMetrics.density,
                atEnd = (prefs.appLabelAlignment and android.view.Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK).let {
                    it == android.view.Gravity.END || it == android.view.Gravity.RIGHT
                },
            )
        )
        binding.recyclerView.addOnScrollListener(getRecyclerViewOnScrollListener())
        binding.recyclerView.itemAnimator = null
        if (requireContext().isEinkDisplay())
            binding.recyclerView.overScrollMode = View.OVER_SCROLL_NEVER
        else if (requireContext().isSystemAnimationsDisabled().not())
            cascadeIn()
    }

    private fun showAppInfo(appModel: AppModel) {
        openAppInfo(requireContext(), appModel.user, appModel.appPackage)
        findNavController().popBackStack(R.id.mainFragment, false)
    }

    private fun toggleFavorite(appModel: AppModel) {
        val before = Favorites.load(prefs)
        val added = Favorites.toggle(prefs, appModel)
        viewModel.refreshHome(true)
        if (added) {
            requireContext().showToast(getString(R.string.added_to_home, appModel.appLabel))
            return
        }
        val after = Favorites.load(prefs)
        val index = before.indexOfFirst { it !in after }
        UndoBar.show(requireActivity(), getString(R.string.removed_from_home, appModel.appLabel), above = searchRow()) {
            if (index >= 0) Favorites.insert(prefs, index, before[index])
            viewModel.refreshHome(true)
        }
    }

    /** The search field at the bottom: the undo bar sits over it, not on it. */
    private fun searchRow(): View? = _binding?.search?.parent as? View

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
            onControlChanged = { if (_binding != null) loadControl() },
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
            return // Its menu does not offer it
        }
        if (position !in adapter.appFilteredList.indices) return
        adapter.appFilteredList.removeAt(position)
        adapter.notifyItemRemoved(position)
        adapter.appsList.remove(appModel)
        // The list on screen is no longer the one last put together
        combinedFrom = null

        val key = appModel.appPackage + "|" + appModel.user.toString()
        val newSet = mutableSetOf<String>()
        newSet.addAll(prefs.hiddenApps)
        if (flag == Constants.FLAG_HIDDEN_APPS) newSet.remove(key) else newSet.add(key)

        prefs.hiddenApps = newSet
        if (newSet.isEmpty())
            closeDrawer()
        viewModel.getAppList()
        viewModel.getHiddenApps()
        if (flag != Constants.FLAG_HIDDEN_APPS)
            UndoBar.show(requireActivity(), getString(R.string.app_hidden_undo, appModel.appLabel), above = searchRow()) {
                prefs.hiddenApps = (prefs.hiddenApps - key).toMutableSet()
                combinedFrom = null
                viewModel.getAppList()
                viewModel.getHiddenApps()
            }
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

    /**
     * The list arrives in pieces (the apps, three facts about the private space) and again
     * when it is refreshed on opening; it is put together once for each real change.
     */
    private fun updateCombinedAppList() {
        val apps = currentAppList ?: return
        val privateSpace = flag == Constants.FLAG_LAUNCH_APP && currentPrivateSpaceAvailable
        val from = listOf(
            apps, privateSpace, privateSpace && currentPrivateSpaceLocked,
            if (privateSpace && !currentPrivateSpaceLocked) currentPrivateSpaceApps else null,
        )
        if (from == combinedFrom) return
        combinedFrom = from
        val combined = sorted(apps).toMutableList()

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
        showRecents()
    }

    private fun byUsage() = flag == Constants.FLAG_LAUNCH_APP && prefs.drawerSort == Constants.DrawerSort.MOST_USED

    /** A to Z as the list comes, or the most opened apps first (then A to Z). */
    private fun sorted(apps: List<AppModel>): List<AppModel> {
        if (!byUsage()) return apps
        return apps.sortedByDescending { LaunchHistory.countOf(launchCounts, it) }
    }

    /** Up to five apps opened last, each a tap away, above the list. */
    private fun showRecents() {
        val row = _binding?.drawerRecents ?: return
        val searching = !binding.search.query.isNullOrBlank()
        val recents = if (flag == Constants.FLAG_LAUNCH_APP && prefs.drawerRecents && !searching) {
            val byKey = HashMap<String, AppModel>()
            currentAppList.orEmpty().forEach { if (it is AppModel.App) byKey.getOrPut("${it.appPackage}|${it.user}") { it } }
            val found = LinkedHashSet<AppModel>()
            for (entry in LaunchHistory.load(prefs)) {
                byKey["${entry.pkg}|${entry.user}"]?.let { found.add(it) }
                if (found.size == RECENTS) break
            }
            found.toList()
        } else emptyList()
        // Every key press asks again; the row is only built when what it shows changed
        if (recents == shownRecents) return
        shownRecents = recents
        row.isVisible = recents.isNotEmpty()
        row.removeAllViews()
        val context = requireContext()
        val iconSize = 34.dpToPx()
        recents.forEach { app ->
            val name = TextView(context).apply {
                TextViewCompat.setTextAppearance(this, R.style.TextSmall)
                text = app.appLabel
                textSize = 11f * prefs.listScale.coerceAtMost(RECENTS_MOST)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                compoundDrawablePadding = 6.dpToPx()
                setPadding(2.dpToPx(), 8.dpToPx(), 2.dpToPx(), 8.dpToPx())
                contentDescription = getString(R.string.drawer_recent_app, app.appLabel)
                val outValue = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true)
                setBackgroundResource(outValue.resourceId)
                setOnClickListener {
                    it.haptic(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    viewModel.selectedApp(app, flag)
                    findNavController().popBackStack(R.id.mainFragment, false)
                }
            }
            fun put(icon: android.graphics.drawable.Drawable) {
                AppIcons.tint(context, icon)
                icon.setBounds(0, 0, iconSize, iconSize)
                name.setCompoundDrawablesRelative(null, icon, null, null)
            }
            val ready = AppIcons.cached(app)
            if (ready != null) put(ready)
            else {
                put(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                AppIcons.load(context, app) { icon -> if (name.isAttachedToWindow || name.parent != null) put(icon) }
            }
            row.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        // Fewer than five keep their width, from the start
        repeat(RECENTS - recents.size) { if (recents.isNotEmpty()) row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
    }

    /** First letter of an app name as the index shows it: accents dropped, anything else under #. */
    private fun indexLetter(label: String): String? {
        indexLetters[label]?.let { return it.ifEmpty { null } }
        val first = label.trim().firstOrNull()
        val plain = first?.let { Normalizer.normalize(it.toString(), Normalizer.Form.NFD).firstOrNull() }
        val letter = when {
            plain == null -> null
            plain.isLetter() -> plain.uppercaseChar().toString()
            else -> "#"
        }
        // Asked for every row on every frame the list scrolls: worked out once per name
        indexLetters[label] = letter.orEmpty()
        return letter
    }

    /** The index is for browsing the whole list: hidden while searching and for short lists. */
    private fun showLetterIndex() {
        val searching = binding.search.query.isNullOrBlank().not()
        if (searching || byUsage() || adapter.appsList.size <= 12) {
            binding.letterIndex.isVisible = false
            return
        }
        val letters = adapter.appsList
            .filter { it !is AppModel.PrivateSpaceHeader }
            .mapNotNull { indexLetter(it.appLabel) }
            .distinct()
        val show = letters.size > 3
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
            Constants.FLAG_LAUNCH_APP -> getString(R.string.all_apps) + " · " + count
            Constants.FLAG_HIDDEN_APPS -> getString(R.string.hidden_apps)
            else -> getString(R.string.all_apps)
        }
    }

    /**
     * The rows come in one after another as the list opens. The list is filtered off the main
     * thread, so it can arrive after the first frame: the cascade starts with the first rows.
     * After that, searching animates rows in and out instead of swapping them at once.
     */
    private fun cascadeIn() {
        val list = binding.recyclerView
        list.layoutAnimation = AnimationUtils.loadLayoutAnimation(requireContext(), R.anim.layout_anim_from_bottom)
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            private var done = false

            private fun arrived() {
                if (done || adapter.itemCount == 0) return
                done = true
                list.scheduleLayoutAnimation()
                list.postDelayed({
                    if (_binding == null) return@postDelayed
                    list.itemAnimator = DefaultItemAnimator().apply {
                        addDuration = 140
                        removeDuration = 140
                        moveDuration = 160
                        supportsChangeAnimations = false
                    }
                }, CASCADE_SETTLE_MS)
            }

            override fun onChanged() = arrived()
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = arrived()
        })
        if (adapter.itemCount > 0) list.scheduleLayoutAnimation()
    }

    /**
     * At the top of the list, a downward drag is the panel's: it follows the finger, and the
     * list does not scroll or open the row it started on.
     */
    private fun pullDownToClose(): RecyclerView.OnItemTouchListener {
        val slop = ViewConfiguration.get(requireContext()).scaledTouchSlop
        return object : RecyclerView.OnItemTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var atTop = false

            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX
                        downY = e.rawY
                        atTop = !rv.canScrollVertically(-1)
                        if (settle?.isRunning == true) {
                            // Caught mid-way back up: hold it from here
                            beginDrag(e)
                            return true
                        }
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dy = e.rawY - downY
                        if (atTop && !leaving && dy > slop && dy > abs(e.rawX - downX) * 1.2f) {
                            beginDrag(e)
                            return true
                        }
                    }
                }
                return false
            }

            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
                dragTo(e)
            }

            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit
        }
    }

    private fun beginDrag(e: MotionEvent) {
        settle?.cancel()
        dragging = true
        dragStartY = e.rawY - (sheetBackground?.offset ?: 0f)
        velocity?.recycle()
        velocity = VelocityTracker.obtain()
        track(e)
        binding.search.hideKeyboard()
    }

    private fun track(e: MotionEvent) {
        val copy = MotionEvent.obtain(e)
        copy.setLocation(e.rawX, e.rawY)
        velocity?.addMovement(copy)
        copy.recycle()
    }

    /** Moves the panel with the finger; on release it goes away or springs back. */
    private fun dragTo(e: MotionEvent) {
        if (!dragging || _binding == null) return
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                track(e)
                setSheetOffset((e.rawY - dragStartY).coerceAtLeast(0f))
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                track(e)
                velocity?.computeCurrentVelocity(1000)
                val speed = velocity?.yVelocity ?: 0f
                velocity?.recycle()
                velocity = null
                dragging = false
                val offset = sheetBackground?.offset ?: 0f
                val height = (binding.root.height - sheetTop).coerceAtLeast(1)
                val flungDown = speed > FLING_DP_PER_S * resources.displayMetrics.density
                val flungUp = speed < -FLING_DP_PER_S * resources.displayMetrics.density
                val close = e.actionMasked == MotionEvent.ACTION_UP &&
                    !flungUp && (flungDown || offset > height * CLOSE_FRACTION)
                if (close) slideAway(offset, height) else springBack(offset)
            }
        }
    }

    private fun setSheetOffset(offset: Float) {
        val binding = _binding ?: return
        sheetBackground?.offset = offset
        for (i in 0 until binding.root.childCount) binding.root.getChildAt(i).translationY = offset
    }

    private fun springBack(from: Float) {
        if (from == 0f) return
        settle = ValueAnimator.ofFloat(from, 0f).apply {
            duration = SPRING_MS
            interpolator = OvershootInterpolator(0.8f)
            addUpdateListener { setSheetOffset(it.animatedValue as Float) }
            start()
        }
    }

    private fun slideAway(from: Float, height: Int) {
        leaving = true
        settle = ValueAnimator.ofFloat(from, height.toFloat() + 24.dpToPx()).apply {
            duration = (SLIDE_MS * (1f - from / height).coerceIn(0.4f, 1f)).toLong()
            interpolator = DecelerateInterpolator()
            addUpdateListener { setSheetOffset(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (_binding != null) checkMessageAndExit()
                }
            })
            start()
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
            it.haptic(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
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

    /**
     * The look chosen in Personalize: a panel over the lower three quarters (a tap above it
     * closes the list) or the whole screen, on a dark, frosted-glass or clear background.
     */
    private fun applyDrawerStyle() {
        val context = requireContext()
        val metrics = resources.displayMetrics
        val portrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val sheet = prefs.drawerSheet && portrait
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val base = if (night) Color.rgb(0x0B, 0x0C, 0x0E) else Color.rgb(0xF6, 0xF6, 0xF4)
        val (panelAlpha, veilAlpha) = when (prefs.drawerBackground) {
            Constants.DrawerBackground.GLASS -> 0xB0 to 0x26
            Constants.DrawerBackground.CLEAR -> 0x70 to 0x1A
            else -> 0xFF to 0x59
        }
        val panelColor = ColorUtils.setAlphaComponent(base, panelAlpha)
        val top = if (sheet) (metrics.heightPixels * SHEET_TOP_FRACTION).toInt() else 0
        sheetTop = top
        sheetBackground = SheetBackground(
            top = top,
            radius = 28f * metrics.density,
            panelColor = panelColor,
            veilColor = Color.argb(veilAlpha, 0, 0, 0),
            handleColor = ColorUtils.setAlphaComponent(if (night) Color.WHITE else Color.BLACK, 0x55),
            handleWidth = 36f * metrics.density,
            handleHeight = 4f * metrics.density,
            handleGap = 10f * metrics.density,
        )
        binding.root.background = sheetBackground
        binding.root.updatePadding(top = top)
        // A tap above the panel puts the list away; a drag down from the title or the handle
        // takes the panel down with the finger
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var above = false
        binding.root.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    above = event.y < top + (sheetBackground?.offset ?: 0f)
                    if (!above && settle?.isRunning == true) beginDrag(event)
                }

                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - downY
                    if (!dragging && !above && !leaving && dy > slop && dy > abs(event.rawX - downX) * 1.2f)
                        beginDrag(event)
                    dragTo(event)
                }

                MotionEvent.ACTION_UP -> {
                    if (dragging) dragTo(event)
                    else if (above && abs(event.rawY - downY) < slop * 2) closeDrawer()
                }

                MotionEvent.ACTION_CANCEL -> dragTo(event)
            }
            true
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
        setWallpaperBlur(prefs.drawerBackground == Constants.DrawerBackground.GLASS)
        cachedIsCjkKeyboard = null
        loadControl()
        binding.search.showKeyboard(prefs.autoShowKeyboard)
    }

    /** Minutes left for apps with a daily limit, and which apps focus or a schedule keeps closed. */
    private fun loadControl() {
        val appContext = requireContext().applicationContext
        val control = AppControl(appContext)
        val focus = control.focusUntil > 0
        val rules = control.rules()
        if (!focus && rules.isEmpty()) {
            adapter.setControl(emptyMap(), null)
            return
        }
        Thread {
            val left = AppGuard.minutesLeft(appContext)
            val schedule = control.activeSchedule() != null
            val allowed = if (focus) AppGuard.focusAllowed(appContext, control) else emptySet()
            val blocked: ((String) -> Boolean)? = if (focus || schedule) { pkg ->
                pkg != appContext.packageName &&
                        ((focus && pkg !in allowed) || (schedule && rules[pkg]?.distracting == true))
            } else null
            view?.post { if (_binding != null) adapter.setControl(left, blocked) }
        }.start()
    }

    override fun onStop() {
        setWallpaperBlur(false)
        binding.search.hideKeyboard()
        super.onStop()
    }

    override fun onDestroyView() {
        UndoBar.dismiss(animate = false)
        settle?.cancel()
        velocity?.recycle()
        velocity = null
        sheetBackground = null
        combinedFrom = null
        shownRecents = null
        super.onDestroyView()
        searchTextView = null
        _binding = null
    }

    companion object {
        /** Argument: true when the drawer slid in from the side instead of rising from below. */
        const val KEY_SIDEWAYS = "sideways"
        private const val RENAME_DELAY_MS = 320L
        /** Apps shown in the recents row above the list */
        private const val RECENTS = 5
        /** Five names side by side have less room to grow than the list */
        private const val RECENTS_MOST = 1.25f
        /** Share of the screen left above the panel */
        private const val SHEET_TOP_FRACTION = 0.25f
        /** Pulled down past this share of the panel, it goes away on release */
        private const val CLOSE_FRACTION = 0.28f
        private const val FLING_DP_PER_S = 900
        private const val SPRING_MS = 320L
        private const val SLIDE_MS = 240L
        private const val CASCADE_SETTLE_MS = 380L
    }
}
