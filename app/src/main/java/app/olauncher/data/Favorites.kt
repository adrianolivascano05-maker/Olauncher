package app.olauncher.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * The apps on the home screen. Any app or pinned shortcut from the drawer can be made a
 * favourite; the home screen lists them in the order kept here.
 */
data class Favorite(
    val label: String,
    val packageName: String,
    val activityClassName: String?,
    val user: String,
    val shortcutId: String? = null,
) {
    val isShortcut: Boolean get() = !shortcutId.isNullOrEmpty()

    fun sameAs(other: Favorite): Boolean =
        packageName == other.packageName && user == other.user &&
                (shortcutId ?: "") == (other.shortcutId ?: "") &&
                (isShortcut || activityClassName.isNullOrEmpty() || other.activityClassName.isNullOrEmpty() ||
                        activityClassName == other.activityClassName)

    companion object {
        fun of(app: AppModel): Favorite? = when (app) {
            is AppModel.App -> if (app.appPackage.isEmpty()) null else Favorite(
                label = app.appLabel,
                packageName = app.appPackage,
                activityClassName = app.activityClassName,
                user = app.user.toString(),
            )

            is AppModel.PinnedShortcut -> Favorite(
                label = app.appLabel,
                packageName = app.appPackage,
                activityClassName = null,
                user = app.user.toString(),
                shortcutId = app.shortcutId,
            )

            else -> null
        }
    }
}

object Favorites {

    fun load(prefs: Prefs): MutableList<Favorite> {
        val json = prefs.favoritesJson ?: return migrateHomeSlots(prefs)
        return try {
            val array = JSONArray(json)
            MutableList(array.length()) { i ->
                val o = array.getJSONObject(i)
                Favorite(
                    label = o.optString("label"),
                    packageName = o.optString("package"),
                    activityClassName = o.optString("activity").ifEmpty { null },
                    user = o.optString("user"),
                    shortcutId = o.optString("shortcut").ifEmpty { null },
                )
            }.filter { it.packageName.isNotEmpty() }.toMutableList()
        } catch (e: Exception) {
            e.printStackTrace()
            mutableListOf()
        }
    }

    fun save(prefs: Prefs, list: List<Favorite>) {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject()
                    .put("label", it.label)
                    .put("package", it.packageName)
                    .put("activity", it.activityClassName ?: "")
                    .put("user", it.user)
                    .put("shortcut", it.shortcutId ?: "")
            )
        }
        prefs.favoritesJson = array.toString()
    }

    fun contains(prefs: Prefs, app: AppModel): Boolean {
        val fav = Favorite.of(app) ?: return false
        return load(prefs).any { it.sameAs(fav) }
    }

    /** Adds the app at the end, or takes it off the home screen. True when it is now a favourite. */
    fun toggle(prefs: Prefs, app: AppModel): Boolean {
        val fav = Favorite.of(app) ?: return false
        val list = load(prefs)
        val existing = list.indexOfFirst { it.sameAs(fav) }
        val added = existing < 0
        if (added) list.add(fav) else list.removeAt(existing)
        save(prefs, list)
        return added
    }

    fun remove(prefs: Prefs, index: Int) {
        val list = load(prefs)
        if (index !in list.indices) return
        list.removeAt(index)
        save(prefs, list)
    }

    fun move(prefs: Prefs, index: Int, by: Int) {
        val list = load(prefs)
        val target = index + by
        if (index !in list.indices || target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        save(prefs, list)
    }

    /** Moves the favourite at [from] to [to], the others shifting to make room. */
    fun moveTo(prefs: Prefs, from: Int, to: Int) {
        val list = load(prefs)
        if (from !in list.indices || to !in list.indices || from == to) return
        val item = list.removeAt(from)
        list.add(to, item)
        save(prefs, list)
    }

    fun rename(prefs: Prefs, index: Int, label: String) {
        val list = load(prefs)
        if (index !in list.indices || label.isBlank()) return
        list[index] = list[index].copy(label = label.trim())
        save(prefs, list)
    }

    /** The first time, the apps already set in the old fixed home slots become the favourites. */
    private fun migrateHomeSlots(prefs: Prefs): MutableList<Favorite> {
        val list = mutableListOf<Favorite>()
        for (location in 1..8) {
            val pkg = prefs.getAppPackage(location)
            if (pkg.isEmpty()) continue
            val shortcut = prefs.getShortcutId(location)
            list.add(
                Favorite(
                    label = prefs.getAppName(location),
                    packageName = pkg,
                    activityClassName = prefs.getAppActivityClassName(location).ifEmpty { null },
                    user = prefs.getAppUser(location),
                    shortcutId = if (prefs.getIsShortcut(location) && shortcut.isNotEmpty()) shortcut else null,
                )
            )
        }
        save(prefs, list)
        return list
    }
}
