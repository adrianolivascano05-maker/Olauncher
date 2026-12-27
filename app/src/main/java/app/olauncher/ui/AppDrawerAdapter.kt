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
import app.olauncher.databinding.AdapterPrivateSpaceHeaderBinding
import app.olauncher.helper.AppIcons
import app.olauncher.helper.appLabelMatches
import app.olauncher.helper.hideKeyboard
import app.olauncher.helper.isSystemApp
import app.olauncher.helper.showKeyboard

class AppDrawerAdapter(
    private var flag: Int,
    private val appLabelGravity: Int,
    private val appClickListener: (AppModel) -> Unit,
    private val appInfoListener: (AppModel) -> Unit,
    private val appDeleteListener: (AppModel) -> Unit,
    private val appHideListener: (AppModel, Int) -> Unit,
    private val appRenameListener: (AppModel, String) -> Unit,
    private val privateSpaceToggleListener: () -> Unit = {},
    private val privateSpaceSettingsListener: () -> Unit = {},
    private val isFavorite: (AppModel) -> Boolean = { false },
    private val appFavoriteListener: (AppModel) -> Unit = {},
    /** Long press on an app. True when the caller showed its own menu, so the inline bar stays away. */
    private val appLongClickListener: (AppModel) -> Boolean = { false },
    /** Each app's icon beside its name (Personalize: "Iconos en la lista"). */
    private val showIcons: Boolean = false,
) : ListAdapter<AppModel, RecyclerView.ViewHolder>(DIFF_CALLBACK), Filterable {

    companion object {
        const val VIEW_TYPE_APP = 0
        private const val ICON_DP = 30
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
                )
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
                    flag,
                    appLabelGravity,
                    myUserHandle,
                    appModel,
                    appClickListener,
                    appDeleteListener,
                    appInfoListener,
                    appHideListener,
                    appRenameListener,
                    isFavorite,
                    appFavoriteListener,
                    appLongClickListener,
                    showIcons,
                    minutesLeft[appModel.appPackage],
                    appModel.appPackage.isNotEmpty() && blockedNow(appModel.appPackage),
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

                val appFilteredList = (if (charSearch.isNullOrBlank()) appsList
                else appsList.filter { app ->
                    app !is AppModel.PrivateSpaceHeader && appLabelMatches(app.appLabel, charSearch)
                } as MutableList<AppModel>)

                val filterResults = FilterResults()
                filterResults.values = appFilteredList
                return filterResults
            }

            @Suppress("UNCHECKED_CAST")
            override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                results?.values?.let {
                    val items = it as MutableList<AppModel>
                    appFilteredList = items
                    submitList(appFilteredList) {
                        autoLaunch(constraint?.toString())
                    }
                }
            }
        }
    }

    private fun autoLaunch(query: String?) {
        // App list refreshes re-run the current query, so launch only once until it changes
        if (query == autoLaunchedQuery) return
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
            put(AppIcons.cached(app) ?: android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            AppIcons.load(root.context, app) { icon -> if (appTitle.tag == key) put(icon) }
        }

        fun bind(
            flag: Int,
            appLabelGravity: Int,
            myUserHandle: UserHandle,
            appModel: AppModel,
            clickListener: (AppModel) -> Unit,
            appDeleteListener: (AppModel) -> Unit,
            appInfoListener: (AppModel) -> Unit,
            appHideListener: (AppModel, Int) -> Unit,
            appRenameListener: (AppModel, String) -> Unit,
            isFavorite: (AppModel) -> Boolean,
            appFavoriteListener: (AppModel) -> Unit,
            appLongClickListener: (AppModel) -> Boolean,
            showIcons: Boolean,
            minutesLeft: Int? = null,
            blocked: Boolean = false,
        ) = with(binding) {
            appHideLayout.visibility = View.GONE
            renameLayout.visibility = View.GONE
            appTitle.visibility = View.VISIBLE
            appTitle.animate().cancel()
            appTitle.animate().cancel()
            appTitle.alpha = if (blocked) BLOCKED_ALPHA else 1f
            appTitle.setTag(R.id.appTitle, blocked)
            appTitle.translationX = 0f
            appTitle.setOnTouchListener(if (appModel.appPackage.isEmpty()) null else PRESS_FEEDBACK)

            // Show indicators in title based on app type and state
            appTitle.text = android.text.SpannableStringBuilder().apply {
                append(appModel.appLabel)
                if (appModel.isNew) append(" ✦")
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
                if (appModel.appPackage.isNotEmpty() && appLongClickListener(appModel)) {
                    it.haptic(android.view.HapticFeedbackConstants.LONG_PRESS)
                } else if (appModel.appPackage.isNotEmpty()) {
                    appDelete.alpha = when (
                        appModel is AppModel.PinnedShortcut || !root.context.isSystemApp(appModel.appPackage, appModel.user)
                    ) {
                        true -> 1.0f
                        false -> 0.5f
                    }
                    appDelete.text = if (appModel is AppModel.PinnedShortcut)
                        root.context.getString(R.string.remove)
                    else
                        root.context.getString(R.string.delete)
                    appHide.text = if (flag == Constants.FLAG_HIDDEN_APPS)
                        root.context.getString(R.string.adapter_show)
                    else
                        root.context.getString(R.string.adapter_hide)
                    appTitle.visibility = View.INVISIBLE
                    appHide.alpha = when (appModel is AppModel.PinnedShortcut) {
                        true -> 0.5f
                        false -> 1.0f
                    }
                    appHideLayout.visibility = View.VISIBLE
                    // Only allow renaming non hidden apps
                    appRename.isVisible = flag != Constants.FLAG_HIDDEN_APPS
                    // Favourites are the apps on the home screen
                    appFavorite.isVisible = flag == Constants.FLAG_LAUNCH_APP
                    appFavorite.text = root.context.getString(
                        if (isFavorite(appModel)) R.string.favorite_remove else R.string.favorite_add
                    )
                }
                true
            }

            // Configure rename behavior
            appRename.setOnClickListener {
                if (appModel.appPackage.isNotEmpty()) {
                    etAppRename.hint = getAppName(etAppRename.context, appModel.appPackage, appModel.user)
                    etAppRename.setText(appModel.appLabel)
                    etAppRename.setSelectAllOnFocus(true)
                    renameLayout.visibility = View.VISIBLE
                    appHideLayout.visibility = View.GONE
                    etAppRename.showKeyboard()
                    etAppRename.imeOptions = EditorInfo.IME_ACTION_DONE
                }
            }
            etAppRename.onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
                appTitle.visibility = if (hasFocus) View.INVISIBLE else View.VISIBLE
            }
            etAppRename.addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    etAppRename.hint = getAppName(etAppRename.context, appModel.appPackage, appModel.user)
                }

                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int,
                ) {
                }

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    etAppRename.hint = ""
                }
            })
            etAppRename.setOnEditorActionListener { _, actionCode, _ ->
                if (actionCode == EditorInfo.IME_ACTION_DONE) {
                    val renameLabel = etAppRename.text.toString().trim()
                    if (renameLabel.isNotBlank() && appModel.appPackage.isNotBlank()) {
                        appRenameListener(appModel, renameLabel)
                        renameLayout.visibility = View.GONE
                    }
                    true
                }
                false
            }
            tvSaveRename.setOnClickListener {
                etAppRename.hideKeyboard()
                val renameLabel = etAppRename.text.toString().trim()
                if (renameLabel.isNotBlank() && appModel.appPackage.isNotBlank()) {
                    appRenameListener(appModel, renameLabel)
                    renameLayout.visibility = View.GONE
                } else {
                    appRenameListener(
                        appModel,
                        getAppName(etAppRename.context, appModel.appPackage, appModel.user)
                    )
                    renameLayout.visibility = View.GONE
                }
            }
            appInfo.setOnClickListener { appInfoListener(appModel) }
            appDelete.setOnClickListener { appDeleteListener(appModel) }
            appMenuClose.setOnClickListener {
                appHideLayout.visibility = View.GONE
                appTitle.visibility = View.VISIBLE
            }
            appRenameClose.setOnClickListener {
                renameLayout.visibility = View.GONE
                appTitle.visibility = View.VISIBLE
            }
            appHide.setOnClickListener { appHideListener(appModel, bindingAdapterPosition) }
            appFavorite.setOnClickListener {
                it.haptic(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                appFavoriteListener(appModel)
                appHideLayout.visibility = View.GONE
                appTitle.visibility = View.VISIBLE
            }
        }

        /** Opens the inline rename field of this row, as its Rename button does. */
        fun startRename() {
            binding.appRename.performClick()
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
