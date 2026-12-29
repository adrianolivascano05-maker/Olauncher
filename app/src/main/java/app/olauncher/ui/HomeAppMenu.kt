package app.olauncher.ui

import android.app.Activity
import app.olauncher.helper.AppGuard
import app.olauncher.helper.haptic
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.TextViewCompat
import app.olauncher.R
import app.olauncher.helper.OlDialog
import app.olauncher.helper.dpToPx
import app.olauncher.helper.getUserHandleFromString
import app.olauncher.helper.showToast

/** One choice in a [HomeAppMenu] sheet. */
class MenuAction(val label: String, val keepOpen: Boolean = false, val onClick: () -> Unit)

/**
 * Long-press menu for a home app, on the blurred app dialog: the app's own shortcuts
 * (New chat, Navigate home…) when this launcher is allowed to read them, then
 * the caller's actions and App info. [leading] actions go above the shortcuts.
 */
object HomeAppMenu {

    private const val MAX_SHORTCUTS = 4

    fun show(
        context: Context,
        title: String,
        packageName: String,
        userString: String,
        isShortcut: Boolean,
        actions: List<MenuAction>,
        leading: List<MenuAction> = emptyList(),
        appInfo: Boolean = true,
        onControlChanged: () -> Unit = {},
    ) {
        val dialog = OlDialog(context)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 22.dpToPx(), 24.dpToPx(), 18.dpToPx())
        }

        list.addView(TextView(context).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextLarge)
            text = title
            setPadding(0, 0, 0, 10.dpToPx())
        })

        leading.forEach { action ->
            list.addView(row(context, action.label, primary = true) {
                dialog.dismiss()
                action.onClick()
            })
        }

        if (!isShortcut && packageName.isNotEmpty()) {
            appShortcuts(context, packageName, userString).forEach { shortcut ->
                val label = shortcut.shortLabel ?: shortcut.longLabel ?: return@forEach
                list.addView(row(context, label.toString(), primary = true) {
                    dialog.dismiss()
                    // An app's own shortcuts pass the same pause, limit and lock as the app
                    if (context is Activity && AppGuard.needsGate(context, packageName))
                        GateScreen.show(context, title, packageName) { startShortcut(context, shortcut) }
                    else startShortcut(context, shortcut)
                })
            }
        }

        actions.forEach { action ->
            list.addView(row(context, action.label, primary = false) {
                dialog.dismiss()
                action.onClick()
            })
        }
        if (packageName.isNotEmpty() && packageName != context.packageName) {
            list.addView(row(context, context.getString(R.string.control_menu), primary = false) {
                dialog.dismiss()
                AppRulesDialog.show(context, if (isShortcut) ControlUi.appLabel(context, packageName) else title, packageName, onControlChanged)
            })
        }
        if (appInfo && packageName.isNotEmpty()) {
            list.addView(row(context, context.getString(R.string.app_info), primary = false) {
                dialog.dismiss()
                openAppInfo(context, packageName)
            })
        }

        dialog.setView(scrolling(context, list))
        dialog.showRespectingStatusBar()
    }

    /** A blurred sheet with a title and plain choices, for the home and widget menus. */
    fun showActions(context: Context, title: String, actions: List<MenuAction>, message: String? = null) {
        val dialog = OlDialog(context)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 22.dpToPx(), 24.dpToPx(), 18.dpToPx())
        }
        list.addView(TextView(context).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextLarge)
            text = title
            setPadding(0, 0, 0, 10.dpToPx())
        })
        if (message != null) list.addView(TextView(context).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextSmall)
            text = message
            alpha = 0.75f
            setPadding(0, 0, 0, 10.dpToPx())
        })
        actions.forEach { action ->
            list.addView(row(context, action.label, primary = true) {
                if (!action.keepOpen) dialog.dismiss()
                action.onClick()
            })
        }
        dialog.setView(scrolling(context, list))
        dialog.showRespectingStatusBar()
    }

    /** Long menus scroll instead of running off a short or sideways screen. */
    private fun scrolling(context: Context, list: LinearLayout): View =
        ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

    private fun row(context: Context, label: String, primary: Boolean, onClick: () -> Unit): View =
        TextView(context).apply {
            TextViewCompat.setTextAppearance(this, if (primary) R.style.TextMedium else R.style.TextSmall)
            text = label
            gravity = Gravity.CENTER_VERTICAL
            minHeight = 48.dpToPx()
            alpha = if (primary) 1f else 0.75f
            val outValue = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            setBackgroundResource(outValue.resourceId)
            setOnClickListener {
                it.haptic(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                onClick()
            }
        }

    /** Dynamic and manifest shortcuts, best ranked first. Empty when we may not read them. */
    private fun appShortcuts(context: Context, packageName: String, userString: String): List<ShortcutInfo> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return emptyList()
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        return try {
            if (!launcherApps.hasShortcutHostPermission()) return emptyList()
            val query = LauncherApps.ShortcutQuery()
                .setPackage(packageName)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                            LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                )
            val user = getUserHandleFromString(context, userString)
            launcherApps.getShortcuts(query, user).orEmpty()
                .filter { it.isEnabled }
                .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))
                .take(MAX_SHORTCUTS)
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    private fun startShortcut(context: Context, shortcut: ShortcutInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        try {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            launcherApps.startShortcut(shortcut, null, null)
        } catch (e: Exception) {
            e.printStackTrace()
            context.showToast(context.getString(R.string.unable_to_open_shortcut))
        }
    }

    private fun openAppInfo(context: Context, packageName: String) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            e.printStackTrace()
            context.showToast(context.getString(R.string.unable_to_open_app_info))
        }
    }
}
