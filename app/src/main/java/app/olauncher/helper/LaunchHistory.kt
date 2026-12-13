package app.olauncher.helper

import android.content.Context
import app.olauncher.data.AppModel
import app.olauncher.data.Prefs
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the launcher has opened and how often, kept in its own settings on the phone (no usage
 * access needed): the recent apps above the list, and the list sorted by most opened.
 */
object LaunchHistory {

    private const val KEEP = 60

    data class Entry(val pkg: String, val activity: String?, val user: String, val count: Int, val last: Long) {
        val key: String get() = "$pkg/${activity.orEmpty()}/$user"
    }

    fun record(context: Context, pkg: String, activity: String?, user: String) {
        val prefs = Prefs(context)
        val entries = load(prefs).toMutableList()
        val index = entries.indexOfFirst { it.pkg == pkg && it.user == user }
        val now = System.currentTimeMillis()
        if (index >= 0) {
            val old = entries.removeAt(index)
            entries.add(0, old.copy(activity = activity ?: old.activity, count = old.count + 1, last = now))
        } else {
            entries.add(0, Entry(pkg, activity, user, 1, now))
        }
        save(prefs, entries.take(KEEP))
    }

    /** Most recent first. */
    fun load(prefs: Prefs): List<Entry> = try {
        val array = JSONArray(prefs.launchStats.ifBlank { "[]" })
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Entry(
                o.getString("p"),
                o.optString("a").ifBlank { null },
                o.optString("u"),
                o.optInt("n", 1),
                o.optLong("t", 0L),
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** How many times each app (package and profile) was opened. */
    fun counts(prefs: Prefs): Map<String, Int> =
        load(prefs).associate { "${it.pkg}|${it.user}" to it.count }

    fun countOf(counts: Map<String, Int>, app: AppModel): Int = counts["${app.appPackage}|${app.user}"] ?: 0

    private fun save(prefs: Prefs, entries: List<Entry>) {
        val array = JSONArray()
        entries.forEach {
            array.put(JSONObject().apply {
                put("p", it.pkg)
                put("a", it.activity.orEmpty())
                put("u", it.user)
                put("n", it.count)
                put("t", it.last)
            })
        }
        prefs.launchStats = array.toString()
    }
}
