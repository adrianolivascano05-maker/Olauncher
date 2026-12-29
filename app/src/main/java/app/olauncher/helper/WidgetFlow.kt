package app.olauncher.helper

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.Prefs

/**
 * Adding a widget to the home screen without the system widget picker (some phones
 * do not have one a launcher may open): our own list of every widget installed, then
 * the bind permission prompt if Android asks for it, then the widget's own set-up
 * screen started by the widget host, which also works when that screen is not exported
 * (Google Calendar's). MainActivity forwards its activity results to [onActivityResult].
 */
object WidgetFlow {

    const val REQUEST_BIND = 1201
    const val REQUEST_CONFIGURE = 1202
    const val REQUEST_PICK = 1203

    /** Apps whose widgets go to the top of the list. */
    private val PREFERRED = listOf("com.google.android.calendar", "com.google.android.deskclock", "com.google.android.apps.weather")

    private var pendingId = HomeWidgetHost.NO_WIDGET
    private var pendingInfo: AppWidgetProviderInfo? = null

    fun showPicker(activity: Activity) {
        val manager = AppWidgetManager.getInstance(activity)
        val pm = activity.packageManager
        val providers = try {
            manager.installedProviders.orEmpty()
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
        if (providers.isEmpty()) {
            activity.showToast(activity.getString(R.string.no_widgets_found))
            return
        }
        val appLabel = { info: AppWidgetProviderInfo ->
            try {
                pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
            } catch (e: Exception) {
                info.provider.packageName
            }
        }
        val sorted = providers
            .map { it to appLabel(it) }
            .sortedWith(
                compareBy<Pair<AppWidgetProviderInfo, String>>(
                    { PREFERRED.indexOf(it.first.provider.packageName).let { i -> if (i < 0) PREFERRED.size else i } },
                    { it.second.lowercase() },
                    { it.first.loadLabel(pm).lowercase() },
                )
            )

        val dialog = OlDialog(activity)
        val list = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dpToPx(), 22.dpToPx(), 20.dpToPx(), 14.dpToPx())
        }
        list.addView(TextView(activity).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextLarge)
            text = activity.getString(R.string.add_widget)
            setPadding(4.dpToPx(), 0, 0, 12.dpToPx())
        })

        val images = mutableListOf<Pair<ImageView, AppWidgetProviderInfo>>()
        var lastApp: String? = null
        sorted.forEach { (info, app) ->
            if (app != lastApp) {
                lastApp = app
                list.addView(TextView(activity).apply {
                    TextViewCompat.setTextAppearance(this, R.style.TextSmall)
                    text = app
                    alpha = 0.6f
                    textSize = 12f
                    setPadding(4.dpToPx(), 14.dpToPx(), 0, 4.dpToPx())
                })
            }
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = 64.dpToPx()
                setPadding(4.dpToPx(), 6.dpToPx(), 4.dpToPx(), 6.dpToPx())
                val outValue = TypedValue()
                activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                setBackgroundResource(outValue.resourceId)
                setOnClickListener {
                    it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                    dialog.dismiss()
                    add(activity, info)
                }
            }
            val image = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = false
            }
            row.addView(image, LinearLayout.LayoutParams(76.dpToPx(), 56.dpToPx()).apply { marginEnd = 14.dpToPx() })
            row.addView(TextView(activity).apply {
                TextViewCompat.setTextAppearance(this, R.style.TextMedium)
                text = info.loadLabel(pm)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            list.addView(row)
            images.add(image to info)
        }

        dialog.setView(ScrollView(activity).apply {
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        dialog.showRespectingStatusBar()
        loadPreviews(activity, images)
    }

    /** Previews can be big images, so they load off the main thread and appear as they come. */
    private fun loadPreviews(context: Context, images: List<Pair<ImageView, AppWidgetProviderInfo>>) {
        val density = context.resources.displayMetrics.densityDpi
        val main = Handler(Looper.getMainLooper())
        Thread {
            images.forEach { (view, info) ->
                val drawable: Drawable? = try {
                    info.loadPreviewImage(context, density) ?: info.loadIcon(context, density)
                } catch (e: Throwable) {
                    null
                }
                if (drawable != null) main.post { view.setImageDrawable(drawable) }
            }
        }.start()
    }

    private fun add(activity: Activity, info: AppWidgetProviderInfo) {
        val host = HomeWidgetHost.get(activity)
        val id = try {
            host.allocateAppWidgetId()
        } catch (e: Exception) {
            e.printStackTrace()
            fail(activity, "id · ${e.javaClass.simpleName}")
            return
        }
        pendingId = id
        pendingInfo = info
        val bound = try {
            AppWidgetManager.getInstance(activity).bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
        if (bound) {
            configureOrFinish(activity, id, info)
            return
        }
        // Android asks the user once whether this launcher may add widgets
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        try {
            @Suppress("DEPRECATION")
            activity.startActivityForResult(intent, REQUEST_BIND)
        } catch (e: Exception) {
            // This phone has no bind screen a launcher may open: let its own widget picker do the binding
            e.printStackTrace()
            pickWithSystem(activity, id, e)
        }
    }

    private fun pickWithSystem(activity: Activity, id: Int, cause: Exception) {
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        try {
            @Suppress("DEPRECATION")
            activity.startActivityForResult(intent, REQUEST_PICK)
        } catch (e: Exception) {
            e.printStackTrace()
            discard(activity)
            fail(activity, "bind · ${cause.javaClass.simpleName} · ${e.javaClass.simpleName}")
        }
    }

    private fun configureOrFinish(activity: Activity, id: Int, info: AppWidgetProviderInfo) {
        val optional = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
        if (info.configure == null || optional) {
            finish(activity, id)
            return
        }
        try {
            // Android 14 and later block the set-up screen as a "background start" unless we say it is
            // wanted; blocked, it came back as cancelled and the widget was never added
            val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
            else null
            HomeWidgetHost.get(activity).startAppWidgetConfigureActivityForResult(activity, id, 0, REQUEST_CONFIGURE, options)
        } catch (e: Exception) {
            // No reachable set-up screen: show the widget as it comes
            e.printStackTrace()
            finish(activity, id)
        }
    }

    /** True when the result belonged to the widget flow. */
    fun onActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        when (requestCode) {
            REQUEST_BIND -> {
                val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId) ?: pendingId
                // Some phones answer "cancelled" although the widget got bound: trust the binding
                val bound = HomeWidgetHost.providerInfo(activity, id)
                val info = bound ?: pendingInfo
                if ((resultCode == Activity.RESULT_OK || bound != null) && info != null) configureOrFinish(activity, id, info)
                else {
                    discard(activity)
                    activity.showToast(activity.getString(R.string.widget_bind_denied), android.widget.Toast.LENGTH_LONG)
                }
            }

            REQUEST_PICK -> {
                val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId) ?: pendingId
                val info = HomeWidgetHost.providerInfo(activity, id)
                if (info != null) configureOrFinish(activity, id, info) else discard(activity)
            }

            REQUEST_CONFIGURE -> {
                val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId) ?: pendingId
                if (resultCode == Activity.RESULT_OK) finish(activity, id)
                else {
                    discard(activity)
                    activity.showToast(activity.getString(R.string.widget_config_cancelled), android.widget.Toast.LENGTH_LONG)
                }
            }

            else -> return false
        }
        return true
    }

    private fun finish(activity: Activity, id: Int) {
        if (id == HomeWidgetHost.NO_WIDGET) return
        val prefs = Prefs(activity)
        if (id !in prefs.homeWidgetIds) prefs.homeWidgetIds = prefs.homeWidgetIds + id
        pendingId = HomeWidgetHost.NO_WIDGET
        pendingInfo = null
        refreshHome(activity)
        HomeWidgetHost.wakeNewWidget(activity, id)
        activity.showToast(activity.getString(R.string.widget_added))
    }

    /** The reason goes in the message, so a failure on the phone says which step broke. */
    private fun fail(activity: Activity, reason: String) {
        activity.showToast(activity.getString(R.string.widget_failed_reason, reason), android.widget.Toast.LENGTH_LONG)
    }

    private fun discard(activity: Activity) {
        HomeWidgetHost.delete(activity, pendingId)
        pendingId = HomeWidgetHost.NO_WIDGET
        pendingInfo = null
    }

    /** Takes the widget off the home screen and frees its id. */
    fun remove(context: Context, id: Int) {
        val prefs = Prefs(context)
        prefs.homeWidgetIds = prefs.homeWidgetIds - id
        prefs.forgetWidget(id)
        HomeWidgetHost.delete(context, id)
    }

    /** Takes the widget off home but keeps it, size and all, until [settleTrash]. Returns where it was. */
    fun takeOff(context: Context, id: Int): Int {
        val prefs = Prefs(context)
        val ids = prefs.homeWidgetIds
        // One undone at a time: the one before goes for good
        prefs.trashedWidget.takeIf { it != HomeWidgetHost.NO_WIDGET && it != id }?.let { settleTrash(context, it) }
        prefs.trashedWidget = id
        prefs.homeWidgetIds = ids - id
        return ids.indexOf(id)
    }

    fun putBack(context: Context, id: Int, index: Int) {
        val prefs = Prefs(context)
        val ids = prefs.homeWidgetIds.toMutableList()
        if (id !in ids) ids.add(index.coerceIn(0, ids.size), id)
        prefs.homeWidgetIds = ids
        if (prefs.trashedWidget == id) prefs.trashedWidget = HomeWidgetHost.NO_WIDGET
    }

    /** Deletes a widget taken off home: [id], or whichever was left when the launcher last closed. */
    fun settleTrash(context: Context, id: Int = Prefs(context).trashedWidget) {
        val prefs = Prefs(context)
        if (id == HomeWidgetHost.NO_WIDGET || prefs.trashedWidget != id) return
        prefs.trashedWidget = HomeWidgetHost.NO_WIDGET
        if (id in prefs.homeWidgetIds) return
        prefs.forgetWidget(id)
        HomeWidgetHost.delete(context, id)
    }

    fun move(context: Context, id: Int, by: Int) {
        val prefs = Prefs(context)
        val ids = prefs.homeWidgetIds.toMutableList()
        val index = ids.indexOf(id)
        val target = index + by
        if (index < 0 || target !in ids.indices) return
        ids.removeAt(index)
        ids.add(target, id)
        prefs.homeWidgetIds = ids
    }

    private fun refreshHome(activity: Activity) {
        (activity as? ViewModelStoreOwner)?.let {
            ViewModelProvider(it)[MainViewModel::class.java].refreshHome(false)
        }
    }
}
