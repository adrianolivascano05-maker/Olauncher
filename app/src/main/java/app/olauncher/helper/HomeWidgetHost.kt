package app.olauncher.helper

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import app.olauncher.data.Prefs
import app.olauncher.ui.HomeWidgetView

/**
 * The one AppWidgetHost behind the home screen widget (for example Google Calendar's day view).
 * It lives as long as the process does: MainActivity starts and stops listening, the
 * HomeFragment builds the view, SettingsFragment picks and removes the widget.
 */
object HomeWidgetHost {

    const val HOST_ID = 1024
    const val NO_WIDGET = -1

    /** When a new widget is asked to draw itself again. */
    private val WAKE_AFTER_MS = longArrayOf(3_000, 12_000, 40_000)

    @Volatile
    private var host: AppWidgetHost? = null

    fun get(context: Context): AppWidgetHost =
        host ?: synchronized(this) {
            host ?: Host(context.applicationContext).also { host = it }
        }

    /** Widgets are drawn in [HomeWidgetView], which opens our menu on a long press. */
    private class Host(context: Context) : AppWidgetHost(context, HOST_ID) {
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
            HomeWidgetView(context)
    }

    fun providerInfo(context: Context, appWidgetId: Int): AppWidgetProviderInfo? {
        if (appWidgetId == NO_WIDGET) return null
        return try {
            AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)
        } catch (e: Exception) {
            null
        }
    }

    /** Null when the widget's app is gone or the id was never bound; the caller then forgets the id. */
    fun createView(context: Context, appWidgetId: Int): AppWidgetHostView? {
        val info = providerInfo(context, appWidgetId) ?: return null
        return try {
            get(context).createView(WidgetContext(context), appWidgetId, info)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * The context a widget is drawn in. Android builds a widget from its app's layout with the
     * LayoutInflater of the context it is given; an AppCompat activity's inflater turns every
     * ImageView, TextView and Button into AppCompat versions, and Android then refuses the
     * widget's own calls on them (setImageResource, setBackgroundResource...), showing
     * "Couldn't add widget" instead (Google Calendar once signed in). This inflater is
     * Android's plain one, so the widget gets the views its app was written for.
     */
    private class WidgetContext(base: Context) : ContextWrapper(base) {
        private var inflater: LayoutInflater? = null

        override fun getSystemService(name: String): Any? {
            if (name != LAYOUT_INFLATER_SERVICE) return super.getSystemService(name)
            return inflater ?: LayoutInflater.from(baseContext.applicationContext).cloneInContext(this)
                .also { inflater = it }
        }
    }

    /**
     * Asks a widget just added to draw itself again, a few times over its first minute. An app
     * that was not running answers the first request with a "loading" card and goes on in the
     * background, where Android may freeze it before it is done: the card then stayed on home
     * (Google Calendar never opened before). Telling it its size again wakes it up to finish.
     */
    fun wakeNewWidget(context: Context, appWidgetId: Int) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        WAKE_AFTER_MS.forEach { delay ->
            main.postDelayed({
                if (appWidgetId in Prefs(app).homeWidgetIds) Thread {
                    try {
                        val manager = AppWidgetManager.getInstance(app)
                        manager.updateAppWidgetOptions(appWidgetId, manager.getAppWidgetOptions(appWidgetId))
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }.start()
            }, delay)
        }
    }

    fun delete(context: Context, appWidgetId: Int) {
        if (appWidgetId == NO_WIDGET) return
        try {
            get(context).deleteAppWidgetId(appWidgetId)
        } catch (_: Exception) {
        }
    }
}
