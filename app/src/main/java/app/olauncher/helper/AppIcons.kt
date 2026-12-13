package app.olauncher.helper

import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.util.LruCache
import app.olauncher.data.AppModel
import java.util.concurrent.Executors

/**
 * App icons for the app list, loaded off the main thread and kept in memory: the icon the
 * system shows for the app (with the work badge for work apps). A pinned shortcut shows the
 * icon of the app it belongs to.
 */
object AppIcons {

    private val cache = object : LruCache<String, Drawable>(160) {}
    private val loader = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun key(app: AppModel): String = when (app) {
        is AppModel.App -> "${app.appPackage}/${app.activityClassName}/${app.user}"
        else -> "${app.appPackage}//${app.user}"
    }

    fun cached(app: AppModel): Drawable? = cache.get(key(app))?.constantState?.newDrawable()?.mutate()

    /** Hands the icon to [onLoaded] on the main thread; nothing if the app has none to show. */
    fun load(context: Context, app: AppModel, onLoaded: (Drawable) -> Unit) {
        val key = key(app)
        cache.get(key)?.let { icon ->
            onLoaded(icon.constantState?.newDrawable()?.mutate() ?: icon)
            return
        }
        val appContext = context.applicationContext
        loader.execute {
            val icon = try {
                resolve(appContext, app.appPackage, (app as? AppModel.App)?.activityClassName, app.user)
            } catch (e: Exception) {
                null
            } ?: return@execute
            cache.put(key, icon)
            main.post { onLoaded(icon.constantState?.newDrawable()?.mutate() ?: icon) }
        }
    }

    fun clear() = cache.evictAll()

    private fun resolve(context: Context, pkg: String, activity: String?, user: UserHandle): Drawable? {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        val density = context.resources.displayMetrics.densityDpi
        val activities = launcherApps.getActivityList(pkg, user)
        val info = activities.firstOrNull { it.componentName.className == activity } ?: activities.firstOrNull()
        return info?.getBadgedIcon(density)
            ?: context.packageManager.getApplicationIcon(pkg)
    }
}
