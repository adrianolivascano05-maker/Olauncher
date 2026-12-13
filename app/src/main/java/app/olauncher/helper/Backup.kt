package app.olauncher.helper

import app.olauncher.data.Prefs
import org.json.JSONArray
import org.json.JSONObject

/**
 * Every setting in one small JSON file the person saves where they like (no internet involved),
 * and back again. Widgets belong to this phone and stay as they are.
 */
object Backup {

    private const val APP = "olauncher-personal"
    private const val VERSION = 1
    private val DEVICE_KEYS = listOf("HOME_WIDGET", "WIDGET_")

    private fun isDeviceKey(key: String) = DEVICE_KEYS.any { key.startsWith(it) }

    fun toJson(prefs: Prefs): String {
        val values = JSONObject()
        prefs.all().forEach { (key, value) ->
            if (isDeviceKey(key) || value == null) return@forEach
            val (type, json) = when (value) {
                is Boolean -> "b" to value
                is Int -> "i" to value
                is Long -> "l" to value
                is Float -> "f" to value.toDouble()
                is String -> "s" to value
                is Set<*> -> "set" to JSONArray(value.filterIsInstance<String>().sorted())
                else -> return@forEach
            }
            values.put(key, JSONObject().put("t", type).put("v", json))
        }
        return JSONObject()
            .put("app", APP)
            .put("version", VERSION)
            .put("prefs", values)
            .toString(2)
    }

    /** False, changing nothing, when [text] is not a backup made by [toJson]. */
    fun restore(prefs: Prefs, text: String): Boolean {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            return false
        }
        if (root.optString("app") != APP) return false
        val saved = root.optJSONObject("prefs") ?: return false
        val values = mutableMapOf<String, Any?>()
        saved.keys().forEach { key ->
            if (isDeviceKey(key)) return@forEach
            val entry = saved.optJSONObject(key) ?: return@forEach
            val value: Any? = try {
                when (entry.optString("t")) {
                    "b" -> entry.getBoolean("v")
                    "i" -> entry.getInt("v")
                    "l" -> entry.getLong("v")
                    "f" -> entry.getDouble("v").toFloat()
                    "s" -> entry.getString("v")
                    "set" -> entry.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                    else -> null
                }
            } catch (e: Exception) {
                null
            }
            if (value != null) values[key] = value
        }
        if (values.isEmpty()) return false
        prefs.all().forEach { (key, value) -> if (isDeviceKey(key)) values[key] = value }
        prefs.restore(values)
        return true
    }
}
