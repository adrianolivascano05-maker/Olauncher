package app.olauncher.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * What the launcher asks before opening an app: a pause, a daily limit, the phone's lock, and
 * whether schedules and focus sessions block it. Kept with the other settings (so a backup
 * carries it), except the counters of the day, which belong to this phone and this day.
 */
class AppControl(context: Context) {

    /** The rules for one app. All off is the same as no rule. */
    data class Rule(
        /** Seconds to wait before it opens; 0 for none. */
        val pause: Int = 0,
        /** Minutes a day; 0 for no limit. */
        val limit: Int = 0,
        /** Fingerprint, face or the phone's PIN before it opens. */
        val lock: Boolean = false,
        /** Blocked while a schedule is on. */
        val distracting: Boolean = false,
    ) {
        val isEmpty: Boolean get() = pause == 0 && limit == 0 && !lock && !distracting

        /** True when [other] asks for less than this rule in any way. */
        fun loosenedBy(other: Rule): Boolean =
            (other.pause < pause) || (limit > 0 && (other.limit == 0 || other.limit > limit)) ||
                    (lock && !other.lock) || (distracting && !other.distracting)
    }

    /**
     * A time when the distracting apps are blocked: [days] is a bit per weekday (bit 0 Monday …
     * bit 6 Sunday), [start] and [end] are minutes after midnight; an end before the start runs
     * past midnight.
     */
    data class Schedule(
        val id: Long,
        val name: String,
        val days: Int,
        val start: Int,
        val end: Int,
        val enabled: Boolean = true,
        /** No "open anyway" while it is on. */
        val strict: Boolean = false,
    ) {
        /** True when [cal] falls inside this schedule. */
        fun covers(cal: Calendar): Boolean {
            if (!enabled || days == 0 || start == end) return false
            val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val today = weekdayBit(cal)
            return if (start < end) {
                (days and today) != 0 && minute in start until end
            } else {
                // Past midnight: the evening part belongs to today, the morning part to yesterday
                val yesterday = weekdayBit((cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) })
                ((days and today) != 0 && minute >= start) || ((days and yesterday) != 0 && minute < end)
            }
        }

        /** When the block that covers [now] ends, in millis. */
        fun endsAfter(now: Long): Long {
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            cal.set(Calendar.HOUR_OF_DAY, end / 60)
            cal.set(Calendar.MINUTE, end % 60)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            if (start > end && minute >= start) cal.add(Calendar.DAY_OF_YEAR, 1)
            if (cal.timeInMillis <= now) cal.add(Calendar.DAY_OF_YEAR, 1)
            return cal.timeInMillis
        }
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_FILENAME, Context.MODE_PRIVATE)
    private val daily: SharedPreferences = context.getSharedPreferences(DAILY_FILENAME, Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- rules

    /** Asked for on every return to home and every minute: read again only when they changed. */
    fun rules(): Map<String, Rule> {
        val raw = prefs.getString(RULES, null) ?: return emptyMap()
        rulesRead?.let { (text, value) -> if (text == raw) return value }
        return parseRules(raw).also { rulesRead = raw to it }
    }

    private fun parseRules(raw: String): Map<String, Rule> = try {
        val o = JSONObject(raw)
        o.keys().asSequence().associateWith { pkg ->
            val r = o.getJSONObject(pkg)
            Rule(r.optInt("p"), r.optInt("l"), r.optBoolean("b"), r.optBoolean("d"))
        }.filterValues { !it.isEmpty }
    } catch (e: Exception) {
        emptyMap()
    }

    fun rule(pkg: String): Rule = rules()[pkg] ?: Rule()

    fun setRule(pkg: String, rule: Rule) {
        val all = rules().toMutableMap()
        if (rule.isEmpty) all.remove(pkg) else all[pkg] = rule
        val o = JSONObject()
        all.forEach { (p, r) ->
            o.put(p, JSONObject().put("p", r.pause).put("l", r.limit).put("b", r.lock).put("d", r.distracting))
        }
        prefs.edit { putString(RULES, o.toString()) }
    }

    // ---------------------------------------------------------------- schedules

    fun schedules(): List<Schedule> {
        val raw = prefs.getString(SCHEDULES, null) ?: return emptyList()
        schedulesRead?.let { (text, value) -> if (text == raw) return value }
        return parseSchedules(raw).also { schedulesRead = raw to it }
    }

    private fun parseSchedules(raw: String): List<Schedule> = try {
        val a = JSONArray(raw)
        (0 until a.length()).map { i ->
            val s = a.getJSONObject(i)
            Schedule(
                s.getLong("id"), s.optString("n"), s.optInt("d"), s.optInt("s"), s.optInt("e"),
                s.optBoolean("on", true), s.optBoolean("x"),
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun saveSchedule(schedule: Schedule) {
        val list = schedules().filterNot { it.id == schedule.id } + schedule
        writeSchedules(list.sortedBy { it.start })
    }

    fun deleteSchedule(id: Long) = writeSchedules(schedules().filterNot { it.id == id })

    private fun writeSchedules(list: List<Schedule>) {
        val a = JSONArray()
        list.forEach {
            a.put(
                JSONObject().put("id", it.id).put("n", it.name).put("d", it.days).put("s", it.start)
                    .put("e", it.end).put("on", it.enabled).put("x", it.strict)
            )
        }
        prefs.edit { putString(SCHEDULES, a.toString()) }
    }

    /** The schedule blocking distracting apps now, if any. */
    fun activeSchedule(now: Long = System.currentTimeMillis()): Schedule? {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        return schedules().firstOrNull { it.covers(cal) }
    }

    // ---------------------------------------------------------------- focus

    /** When the focus session ends, in millis; 0 when there is none. */
    var focusUntil: Long
        get() = prefs.getLong(FOCUS_UNTIL, 0L).takeIf { it > System.currentTimeMillis() } ?: 0L
        set(value) = prefs.edit { putLong(FOCUS_UNTIL, value) }

    /**
     * The only apps that open during a focus session (besides calls, which never go through
     * the launcher's gate). Null until chosen: then [defaultAllowed] is used.
     */
    var focusAllowed: Set<String>?
        get() = prefs.getStringSet(FOCUS_ALLOWED, null)?.toSet()
        set(value) = prefs.edit { if (value == null) remove(FOCUS_ALLOWED) else putStringSet(FOCUS_ALLOWED, value) }

    /** Minutes of the last focus session started, offered first next time. */
    var focusMinutes: Int
        get() = prefs.getInt(FOCUS_MINUTES_KEY, FOCUS_MINUTES.first())
        set(value) = prefs.edit { putInt(FOCUS_MINUTES_KEY, value) }

    // ---------------------------------------------------------------- protection

    /** Loosening a rule (or ending focus early) waits [PROTECT_SECONDS] first. */
    var protection: Boolean
        get() = prefs.getBoolean(PROTECT, true)
        set(value) = prefs.edit { putBoolean(PROTECT, value) }

    val hasAnything: Boolean get() = rules().isNotEmpty() || schedules().isNotEmpty() || focusUntil > 0

    // ---------------------------------------------------------------- today

    private fun dayStamp(): String {
        val c = Calendar.getInstance()
        return "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"
    }

    private fun today(): JSONObject {
        val stamp = dayStamp()
        val o = try {
            JSONObject(daily.getString(DAY, null) ?: "{}")
        } catch (e: Exception) {
            JSONObject()
        }
        return if (o.optString("day") == stamp) o else JSONObject().put("day", stamp)
    }

    private fun bump(field: String, pkg: String, by: Int) {
        val o = today()
        val map = o.optJSONObject(field) ?: JSONObject()
        map.put(pkg, map.optInt(pkg) + by)
        o.put(field, map)
        daily.edit { putString(DAY, o.toString()) }
    }

    private fun read(field: String, pkg: String): Int = today().optJSONObject(field)?.optInt(pkg) ?: 0

    /** Times it was opened from the launcher today. */
    fun opensToday(pkg: String) = read("o", pkg)
    fun countOpen(pkg: String) = bump("o", pkg, 1)

    /** Times "Better not" was chosen for it today. */
    fun skipsToday(pkg: String) = read("k", pkg)
    fun countSkip(pkg: String) = bump("k", pkg, 1)

    /** Extra minutes given today on top of its limit. */
    fun extraMinutes(pkg: String) = read("x", pkg)
    fun addExtraMinutes(pkg: String, minutes: Int) = bump("x", pkg, minutes)

    /** Said today that its limit cannot be counted: once a day is enough. */
    fun limitWarned(pkg: String): Boolean = read("w", pkg) > 0
    fun countLimitWarning(pkg: String) = bump("w", pkg, 1)

    companion object {
        @Volatile
        private var rulesRead: Pair<String, Map<String, Rule>>? = null

        @Volatile
        private var schedulesRead: Pair<String, List<Schedule>>? = null

        /** Every setting of app control starts like this in the settings file. */
        const val KEY_PREFIX = "CONTROL_"

        /** Belongs to this moment on this phone: a backup neither carries nor touches it. */
        const val FOCUS_UNTIL_KEY = "CONTROL_FOCUS_UNTIL"

        /** What a backup could loosen. */
        val RESTRICTION_KEYS = listOf("CONTROL_RULES", "CONTROL_SCHEDULES", "CONTROL_PROTECT", "CONTROL_FOCUS_ALLOWED")

        /** The launcher's own settings file, so a backup includes the rules. */
        private const val PREFS_FILENAME = "app.olauncher"
        private const val DAILY_FILENAME = "app.olauncher.today"
        private const val RULES = "CONTROL_RULES"
        private const val SCHEDULES = "CONTROL_SCHEDULES"
        private const val FOCUS_UNTIL = FOCUS_UNTIL_KEY
        private const val PROTECT = "CONTROL_PROTECT"
        private const val FOCUS_ALLOWED = "CONTROL_FOCUS_ALLOWED"
        private const val FOCUS_MINUTES_KEY = "CONTROL_FOCUS_MINUTES"
        private const val DAY = "DAY"

        const val PROTECT_SECONDS = 60
        const val BLOCK_WAIT_SECONDS = 60
        const val EXTRA_MINUTES = 5
        const val EXTRA_WAIT_SECONDS = 30

        val PAUSES = listOf(0, 10, 30, 60)
        val LIMITS = listOf(0, 15, 30, 60, 90, 120)
        val FOCUS_MINUTES = listOf(25, 50, 90)

        /** Bit for the weekday of [cal]: bit 0 Monday … bit 6 Sunday. */
        fun weekdayBit(cal: Calendar): Int = 1 shl ((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7)

        const val EVERY_DAY = 0b1111111
        const val WEEKDAYS = 0b0011111
    }
}
