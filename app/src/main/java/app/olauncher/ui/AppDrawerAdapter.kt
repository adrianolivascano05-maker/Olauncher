package app.olauncher.ui

import app.olauncher.helper.haptic
import android.content.Context
import android.content.pm.LauncherApps
import android.os.UserHandle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Filter
import android.widget.Filterable
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.databinding.AdapterAppDrawerBinding
import app.olauncher.databinding.AdapterAppDrawerRenameBinding
import app.olauncher.databinding.AdapterPrivateSpaceHeaderBinding
import app.olauncher.helper.AppIcons
import app.olauncher.helper.SearchKey
import app.olauncher.helper.SearchQuery
import app.olauncher.helper.hideKeyboard
import app.olauncher.helper.setFullSp
import app.olauncher.helper.showKeyboard
import java.util.concurrent.ConcurrentHashMap

class AppDrawerAdapter(
    private var flag: Int,
    private val appLabelGravity: Int,
    private val appClickListener: (AppModel) -> Unit,
    private val appRenameListener: (AppModel, String) -> Unit,
    private val privateSpaceToggleListener: () -> Unit = {},
    private val privateSpaceSettingsListener: () -> Unit = {},
    /** Long press on an app: the caller shows its menu and answers true. */
    private val appLongClickListener: (AppModel) -> Boolean = { false },
    /** Each app's icon beside its name (Personalize: "Iconos en la lista"). */
    private val showIcons: Boolean = false,
    /** Colour of the first search result, the one Enter opens. */
    private val accentColor: Int = 0,
    /** How often an app was opened: between equally good search results, the most used comes first. */
    private val usageCount: (AppModel) -> Int = { 0 },
    /** The list has a solid background: the names need no shadow (it is for the wallpaper). */
    private val flatText: Boolean = false,
    /** The names against their design, as chosen in Text size. */
    private val nameScale: Float = 1f,
) : ListAdapter<AppModel, RecyclerView.ViewHolder>(DIFF_CALLBACK), Filterable {

    companion object {
        const val VIEW_TYPE_APP = 0
        private const val ICON_DP = 30
        private const val NAME_SP = 18f
        /** The rename field against the name it covers */
        private const val RENAME_SIZE = 1.2f
        private const val ICON_GAP_DP = 16
        const val VIEW_TYPE_PRIVATE_HEADER = 1
        private const val BLOCKED_ALPHA = 0.45f
        private const val LEFT_SIZE = 0.72f

        /** The name dims and leans in under the finger, so every touch is answered at once. */
        private val PRESS_FEEDBACK = View.OnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate()
                    .alpha(view.alpha * 0.55f)
                    .translationX(view.resources.displayMetrics.density * 6f)
                    .setDuration(90)
                    .start()

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate()
                    .alpha(if (view.getTag(R.id.appTitle) == true) BLOCKED_ALPHA else 1f)
                    .translationX(0f)
                    .setDuration(220)
                    .start()
            }
            false
        }

        val DIFF_CALLBACK = object : DiffUtil.ItemCallback<AppModel>() {
            override fun areItemsTheSame(oldItem: AppModel, newItem: AppModel): Boolean = when {
                oldItem is AppModel.App && newItem is AppModel.App ->
                    oldItem.appPackage == newItem.appPackage && oldItem.user == newItem.user &&
                            oldItem.activityClassName == newItem.activityClassName

                oldItem is AppModel.PinnedShortcut && newItem is AppModel.PinnedShortcut ->
                    oldItem.identity == newItem.identity

                oldItem is AppModel.PrivateSpaceHeader && newItem is AppModel.PrivateSpaceHeader -> true

                else -> false
            }

            override fun areContentsTheSame(oldItem: AppModel, newItem: AppModel): Boolean =
                oldItem == newItem
        }
    }

    private var autoLaunch = true
    private var isBangSearch = false
    private var autoLaunchedQuery: String? = null
    var allowAutoLaunch = true
    private val appFilter = createAppFilter()
    private val myUserHandle = android.os.Process.myUserHandle()

    var appsList: MutableList<AppModel> = mutableListOf()

    /** Minutes left today for apps with a daily limit, shown after their names. */
    private var minutesLeft: Map<String, Int> = emptyMap()

    /** Apps a focus session or schedule keeps closed now, drawn faded. */
    private var blockedNow: (String) -> Boolean = { false }
    private var hasControl = false

    fun setControl(left: Map<String, Int>, blocked: ((String) -> Boolean)?) {
        if (!hasControl && left.isEmpty() && blocked == null) return
        hasControl = left.isNotEmpty() || blocked != null
        minutesLeft = left
        blockedNow = blocked ?: { false }
        notifyItemRangeChanged(0, itemCount)
    }
    var appFilteredList: MutableList<AppModel> = mutableListOf()

    /** The first result while searching, drawn in the accent colour: the one Enter opens. */
    private var topApp: AppModel? = null

    /** Names made ready for the search, kept between key presses. */
    private val searchKeys = ConcurrentHashMap<String, SearchKey>()

    private fun searchKey(app: AppModel): SearchKey {
        val real = (app as? AppModel.App)?.realLabel
        return searchKeys.getOrPut(app.appLabel + '\u0000' + real.orEmpty()) { SearchKey(app.appLabel, real) }
    }

    private class Ranked(val app: AppModel, val score: Int, val used: Int)

    /**
     * The apps that answer [text], best first: a name that starts with it, then a later word
     * that does, then a match anywhere; between equals the most opened, then A to Z as listed.
     */
    private fun ranked(text: CharSequence): MutableList<AppModel> {
        val query = SearchQuery(text)
        return appsList
            .mapNotNull { app ->
                if (app is AppModel.PrivateSpaceHeader) return@mapNotNull null
                val score = searchKey(app).score(query)
                if (score > 0) Ranked(app, score, usageCount(app)) else null
            }
            .sortedWith(compareByDescending<Ranked> { it.score }.thenByDescending { it.used })
            .mapTo(mutableListOf<AppModel>()) { it.app }
    }

    override fun getItemViewType(position: Int): Int {
        return when (if (position in 0 until itemCount) getItem(position) else null) {
            is AppModel.PrivateSpaceHeader -> VIEW_TYPE_PRIVATE_HEADER
            else -> VIEW_TYPE_APP
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            VIEW_TYPE_PRIVATE_HEADER -> PrivateSpaceHeaderViewHolder(
                AdapterPrivateSpaceHeaderBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            else -> ViewHolder(
                AdapterAppDrawerBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                ).also {
                    if (flatText) it.appTitle.setShadowLayer(0f, 0f, 0f, 0)
                    it.appTitle.setFullSp(NAME_SP * nameScale)
                }
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        try {
            if (position == RecyclerView.NO_POSITION || position >= itemCount) return
            // The list the rows are laid out from, not the newest filter result: while a new result
            // is still being compared the two differ, and rows would show the wrong apps
            val appModel = getItem(position)
            when (holder) {
                is PrivateSpaceHeaderViewHolder -> {
                    holder.bind(
                        appLabelGravity,
                        privateSpaceToggleListener,
                        privateSpaceSettingsListener,
                    )
                }

                is ViewHolder -> holder.bind(
                    appLabelGravity,
                    myUserHandle,
                    appModel,
                    appClickListener,
                    appRenameListener,
                    appLongClickListener,
                    showIcons,
                    minutesLeft[appModel.appPackage],
                    appModel.appPackage.isNotEmpty() && blockedNow(appModel.appPackage),
                    if (topApp != null && appModel == topApp) accentColor else 0,
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun getFilter(): Filter = this.appFilter

    private fun createAppFilter(): Filter {
        return object : Filter() {
            override fun performFiltering(charSearch: CharSequence?): FilterResults {
                isBangSearch = charSearch?.startsWith("!") ?: false
                autoLaunch = allowAutoLaunch && (charSearch?.startsWith(" ")?.not() ?: true)

                val appFilteredList = if (charSearch.isNullOrBlank()) appsList else ranked(charSearch)

                val filterResults = FilterResults()
                filterResults.values = appFilteredList
                return filterResults
            }

            @Suppress("UNCHECKED_CAST")
            override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                results?.values?.let {
                    val items = it as MutableList<AppModel>
                    appFilteredList = items
                    val newTop = if (constraint.isNullOrBlank()) null
                    else items.firstOrNull { app -> app !is AppModel.PrivateSpaceHeader && app.appPackage.isNotEmpty() }
                    submitList(appFilteredList) {
                        // Only here, once the list is the one on screen (a list overtaken by the
                        // next key press never gets this far). Rows that merely moved keep the
                        // colour they were drawn with, so the one that had it and the one that
                        // gets it are both drawn again.
                        val was = topApp
                        if (was != newTop) {
                            topApp = newTop
                            val wasAt = if (was != null) currentList.indexOf(was) else -1
                            val nowAt = if (newTop != null) currentList.indexOf(newTop) else -1
                            if (wasAt >= 0) notifyItemChanged(wasAt)
                            if (nowAt >= 0 && nowAt != wasAt) notifyItemChanged(nowAt)
                        }
                        autoLaunch(constraint?.toString())
                    }
                }
            }
        }
    }

    private fun autoLaunch(query: String?) {
        // App list refreshes re-run the current query, and fast typing carries on past the letter
        // that left one app: neither may open it a second time
        val launched = autoLaunchedQuery
        if (launched != null && query?.startsWith(launched) == true) return
        autoLaunchedQuery = null
        try {
            if (itemCount == 1
                && autoLaunch
                && isBangSearch.not()
                && flag == Constants.FLAG_LAUNCH_APP
                && appFilteredList.isNotEmpty()
                && appFilteredList[0] !is AppModel.PrivateSpaceHeader
                // Skip the empty bottom-padding item, left alone when the app list is empty
                && appFilteredList[0].appPackage.isNotEmpty()
            ) {
                autoLaunchedQuery = query
                appClickListener(appFilteredList[0])
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun setAppList(appsList: MutableList<AppModel>) {
        // Add empty app for bottom padding in recyclerview and assign to list
        appsList.add(
            AppModel.App(
                appLabel = "",
                key = null,
                appPackage = "",
                activityClassName = "",
                isNew = false,
                user = android.os.Process.myUserHandle()
            )
        )
        this.appsList = appsList
        this.appFilteredList = appsList
        submitList(appsList)
    }

    fun launchFirstInList() {
        val first = appFilteredList.firstOrNull { it !is AppModel.PrivateSpaceHeader && it.appPackage.isNotEmpty() }
        if (first != null) appClickListener(first)
    }

    class PrivateSpaceHeaderViewHolder(private val binding: AdapterPrivateSpaceHeaderBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(
            appLabelGravity: Int,
            toggleListener: () -> Unit,
            settingsListener: () -> Unit,
        ) = with(binding) {
            privateSpaceTitle.gravity = appLabelGravity
            privateSpaceTitle.setOnClickListener { toggleListener() }
            privateSpaceTitle.setOnLongClickListener {
                settingsListener()
                true
            }
        }
    }

    class ViewHolder(private val binding: AdapterAppDrawerBinding) :
        RecyclerView.ViewHolder(binding.root) {

        private val nameColors = binding.appTitle.textColors
        private var bound: AppModel? = null
        private var renameListener: (AppModel, String) -> Unit = { _, _ -> }

        /** The rename field: built the first time a row is renamed, not for every row of the list. */
        private var rename: AdapterAppDrawerRenameBinding? = null

        /**
         * The app's icon at the side the name is aligned to. Until it loads, an empty square of
         * the same size holds its place, so the name never jumps.
         */
        private fun showIcon(app: AppModel, show: Boolean, gravity: Int) = with(binding) {
            val key = AppIcons.key(app)
            appTitle.tag = key
            if (!show) {
                appTitle.setCompoundDrawablesRelative(null, null, null, null)
                return@with
            }
            val density = root.resources.displayMetrics.density
            val size = (ICON_DP * density).toInt()
            appTitle.compoundDrawablePadding = (ICON_GAP_DP * density).toInt()
            val atEnd = (gravity and android.view.Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK).let {
                it == android.view.Gravity.END || it == android.view.Gravity.RIGHT
            }
            fun put(icon: android.graphics.drawable.Drawable) {
                AppIcons.tint(root.context, icon)
                icon.setBounds(0, 0, size, size)
                if (atEnd) appTitle.setCompoundDrawablesRelative(null, null, icon, null)
                else appTitle.setCompoundDrawablesRelative(icon, null, null, null)
            }
            val ready = AppIcons.cached(app)
            if (ready != null) {
                put(ready)
                return@with
            }
            put(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            AppIcons.load(root.context, app) { icon -> if (appTitle.tag == key) put(icon) }
        }

        fun bind(
            appLabelGravity: Int,
            myUserHandle: UserHandle,
            appModel: AppModel,
            clickListener: (AppModel) -> Unit,
            appRenameListener: (AppModel, String) -> Unit,
            appLongClickListener: (AppModel) -> Boolean,
            showIcons: Boolean,
            minutesLeft: Int? = null,
            blocked: Boolean = false,
            /** The accent colour for the first search result, 0 for every other row. */
            topColor: Int = 0,
        ) = with(binding) {
            bound = appModel
            renameListener = appRenameListener
            rename?.renameLayout?.visibility = View.GONE
            appTitle.visibility = View.VISIBLE
            appTitle.animate().cancel()
            appTitle.alpha = if (blocked) BLOCKED_ALPHA else 1f
            appTitle.setTag(R.id.appTitle, blocked)
            appTitle.translationX = 0f
            appTitle.setOnTouchListener(if (appModel.appPackage.isEmpty()) null else PRESS_FEEDBACK)
            if (topColor != 0) appTitle.setTextColor(topColor) else appTitle.setTextColor(nameColors)

            // Show indicators in title based on app type and state
            appTitle.text = android.text.SpannableStringBuilder().apply {
                append(appModel.appLabel)
                if (appModel.isNew) {
                    // Read as a star, drawn by us: each font has its own idea of the character
                    append(" ✦")
                    setSpan(SparkSpan(), length - 1, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                if (minutesLeft != null) {
                    val start = length
                    val context = root.context
                    append("  ")
                    append(context.getString(R.string.control_left_short, ControlUi.minutesLabel(context, minutesLeft)))
                    setSpan(android.text.style.RelativeSizeSpan(LEFT_SIZE), start, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    setSpan(android.text.style.ForegroundColorSpan(appTitle.currentTextColor and 0x00FFFFFF or 0x99000000.toInt()),
                        start, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            appTitle.gravity = appLabelGravity
            showIcon(appModel, showIcons && appModel.appPackage.isNotEmpty(), appLabelGravity)
            otherProfileIndicator.isVisible = appModel.user != myUserHandle

            appTitle.setOnClickListener { clickListener(appModel) }
            appTitle.setOnLongClickListener {
                if (appModel.appPackage.isNotEmpty() && appLongClickListener(appModel))
                    it.haptic(android.view.HapticFeedbackConstants.LONG_PRESS)
                true
            }
        }

        /** Opens this row's own rename field, with the keyboard. */
        fun startRename() {
            val app = bound?.takeIf { it.appPackage.isNotEmpty() } ?: return
            val field = rename ?: AdapterAppDrawerRenameBinding.bind(binding.renameStub.inflate()).also {
                rename = it
                wireRename(it)
            }
            with(field) {
                etAppRename.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, binding.appTitle.textSize * RENAME_SIZE)
                etAppRename.hint = getAppName(etAppRename.context, app.appPackage, app.user)
                etAppRename.setText(app.appLabel)
                etAppRename.setSelectAllOnFocus(true)
                renameLayout.visibility = View.VISIBLE
                etAppRename.showKeyboard()
                etAppRename.imeOptions = EditorInfo.IME_ACTION_DONE
            }
        }

        private fun wireRename(field: AdapterAppDrawerRenameBinding) = with(field) {
            etAppRename.onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
                binding.appTitle.visibility = if (hasFocus) View.INVISIBLE else View.VISIBLE
            }
            etAppRename.addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    val app = bound ?: return
                    etAppRename.hint = getAppName(etAppRename.context, app.appPackage, app.user)
                }

                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    etAppRename.hint = ""
                }
            })
            etAppRename.setOnEditorActionListener { _, actionCode, _ ->
                if (actionCode == EditorInfo.IME_ACTION_DONE) {
                    val app = bound
                    val renameLabel = etAppRename.text.toString().trim()
                    if (app != null && renameLabel.isNotBlank() && app.appPackage.isNotBlank()) {
                        renameListener(app, renameLabel)
                        renameLayout.visibility = View.GONE
                    }
                }
                false
            }
            tvSaveRename.setOnClickListener {
                etAppRename.hideKeyboard()
                val app = bound ?: return@setOnClickListener
                val renameLabel = etAppRename.text.toString().trim()
                // An empty field gives the app its own name back
                if (renameLabel.isNotBlank() && app.appPackage.isNotBlank()) renameListener(app, renameLabel)
                else renameListener(app, getAppName(etAppRename.context, app.appPackage, app.user))
                renameLayout.visibility = View.GONE
            }
            appRenameClose.setOnClickListener {
                renameLayout.visibility = View.GONE
                binding.appTitle.visibility = View.VISIBLE
            }
        }

        private fun getAppName(context: Context, appPackage: String, user: UserHandle): String {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            return try {
                val activityList = launcherApps.getActivityList(appPackage, user)
                if (activityList.isNotEmpty()) {
                    activityList.first().label.toString()
                } else {
                    val packageManager = context.packageManager
                    packageManager.getApplicationLabel(
                        packageManager.getApplicationInfo(appPackage, 0)
                    ).toString()
                }
            } catch (_: Exception) {
                "" // As a fallback, display an empty string.
            }
        }
    }
}
