package app.olauncher.helper

import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.util.LruCache
import app.olauncher.data.AppModel
import app.olauncher.data.Prefs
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

    fun cached(app: AppModel): Drawable? = cached(key(app))

    /** Hands the icon to [onLoaded] on the main thread; nothing if the app has none to show. */
    fun load(context: Context, app: AppModel, onLoaded: (Drawable) -> Unit) {
        load(context, key(app), app.appPackage, (app as? AppModel.App)?.activityClassName, app.user, onLoaded)
    }

    /** The same for an app known by package, activity and profile (a favourite on home). */
    fun load(
        context: Context,
        key: String,
        pkg: String,
        activity: String?,
        user: UserHandle,
        onLoaded: (Drawable) -> Unit,
    ) {
        cache.get(key)?.let { icon ->
            onLoaded(icon.constantState?.newDrawable()?.mutate() ?: icon)
            return
        }
        val appContext = context.applicationContext
        loader.execute {
            val icon = try {
                resolve(appContext, pkg, activity, user)
            } catch (e: Exception) {
                null
            } ?: return@execute
            cache.put(key, icon)
            main.post { onLoaded(icon.constantState?.newDrawable()?.mutate() ?: icon) }
        }
    }

    fun cached(key: String): Drawable? = cache.get(key)?.constantState?.newDrawable()?.mutate()

    fun clear() = cache.evictAll()

    private val grey = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })

    /** Black and white when the person chose that in Personalize; the app's colours otherwise. */
    fun tint(context: Context, icon: Drawable): Drawable {
        icon.colorFilter = if (Prefs.shared(context).monoIcons) grey else null
        return icon
    }

    private fun resolve(context: Context, pkg: String, activity: String?, user: UserHandle): Drawable? {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        val density = context.resources.displayMetrics.densityDpi
        val activities = launcherApps.getActivityList(pkg, user)
        val info = activities.firstOrNull { it.componentName.className == activity } ?: activities.firstOrNull()
        return info?.getBadgedIcon(density)
            ?: context.packageManager.getApplicationIcon(pkg)
    }
}
