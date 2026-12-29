package app.olauncher.helper

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import app.olauncher.data.AppControl
import app.olauncher.helper.usageStats.EventLogWrapper

/**
 * What stands between a tap and an app: worked out before the launcher opens it, in the order
 * the gate screen shows the steps (a block, the daily limit, the pause, then the lock).
 */
object AppGuard {

    data class Check(
        val pkg: String,
        val rule: AppControl.Rule,
        /** Why it is blocked now (focus or a schedule); null when it is not. */
        val blockedBy: Block?,
        /** Minutes used today, or -1 when usage access is off. */
        val usedMinutes: Int,
        /** Minutes it may be used today (limit plus extras); 0 for no limit. */
        val allowedMinutes: Int,
        val opensToday: Int,
        /** It has a daily limit that nothing is counting, because usage access is off. */
        val limitUncounted: Boolean = false,
    ) {
        val limitReached: Boolean get() = allowedMinutes > 0 && usedMinutes >= allowedMinutes
    }

    sealed class Block(val until: Long, val strict: Boolean) {
        class Focus(until: Long) : Block(until, false)
        class Schedule(val name: String, until: Long, strict: Boolean) : Block(until, strict)
    }

    /** True when opening [pkg] has to go through the gate screen. Cheap: no usage query. */
    fun needsGate(context: Context, pkg: String): Boolean {
        if (pkg.isBlank() || pkg == context.packageName) return false
        val control = AppControl(context)
        val rule = control.rule(pkg)
        if (rule.pause > 0 || rule.limit > 0 || rule.lock) return true
        return blockFor(context, control, pkg) != null
    }

    /** The focus session or schedule that keeps [pkg] closed now, if any. */
    fun blockFor(context: Context, control: AppControl, pkg: String, now: Long = System.currentTimeMillis()): Block? {
        val focus = control.focusUntil
        if (focus > now && pkg !in focusAllowed(context, control)) return Block.Focus(focus)
        if (!control.rule(pkg).distracting) return null
        val schedule = control.activeSchedule(now) ?: return null
        return Block.Schedule(schedule.name, schedule.endsAfter(now), schedule.strict)
    }

    /**
     * The full picture for the gate screen. With [withUsage] it asks Android for today's usage,
     * which can take a moment: call it off the main thread. Without, the minutes used are left
     * out (-1) and the answer is immediate; enough when the app has no daily limit.
     */
    fun check(context: Context, pkg: String, withUsage: Boolean = true): Check {
        val control = AppControl(context)
        val rule = control.rule(pkg)
        val used = if (withUsage) usedMinutesToday(context, pkg) else -1
        val allowed = if (rule.limit > 0) rule.limit + control.extraMinutes(pkg) else 0
        val uncounted = rule.limit > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasUsageAccess(context)
        return Check(pkg, rule, blockFor(context, control, pkg), used, allowed, control.opensToday(pkg), uncounted)
    }

    /** The apps that open during focus: the chosen ones, or phone, messages, clock, camera and maps. */
    fun focusAllowed(context: Context, control: AppControl = AppControl(context)): Set<String> =
        control.focusAllowed ?: defaultAllowed(context)

    private var defaultsRead: Set<String> = emptySet()
    private var defaultsReadAt = 0L

    /** Five questions to Android, asked on every tap while focus is on: one answer serves for a while. */
    @Synchronized
    private fun defaultAllowed(context: Context): Set<String> {
        val now = SystemClock.elapsedRealtime()
        if (defaultsRead.isEmpty() || now - defaultsReadAt > DEFAULTS_FRESH_MS) {
            defaultsRead = readDefaults(context)
            defaultsReadAt = now
        }
        return defaultsRead
    }

    private fun readDefaults(context: Context): Set<String> {
        val pm = context.packageManager
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
            Intent(AlarmClock.ACTION_SHOW_ALARMS),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS),
        )
        return intents.mapNotNull {
            try {
                pm.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
                    ?.takeIf { pkg -> pkg != "android" }
            } catch (e: Exception) {
                null
            }
        }.toSet()
    }

    /** Usage access granted (needed for the daily limit; Android 10 and later). */
    fun hasUsageAccess(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && context.appUsagePermissionGranted()

    /** Minutes [pkg] was on screen today, or -1 without usage access. */
    fun usedMinutesToday(context: Context, pkg: String): Int = usedMinutesToday(context, setOf(pkg))[pkg] ?: -1

    /** Minutes each of [pkgs] was on screen today; empty without usage access. */
    fun usedMinutesToday(context: Context, pkgs: Set<String>): Map<String, Int> {
        if (pkgs.isEmpty() || !hasUsageAccess(context)) return emptyMap()
        return try {
            val today = usageToday(context)
            pkgs.associateWith { pkg -> ((today[pkg] ?: 0L) / 60_000L).toInt() }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyMap()
        }
    }

    private var usageRead: Map<String, Long> = emptyMap()
    private var usageReadAt = 0L

    /**
     * Milliseconds each app was on screen today. Reading the whole day's log is the slow part
     * of opening an app with a limit, and the app list has usually just asked for the same
     * thing: one reading serves for half a minute.
     */
    @Synchronized
    private fun usageToday(context: Context): Map<String, Long> {
        val now = System.currentTimeMillis()
        if (now - usageReadAt in 0 until USAGE_FRESH_MS) return usageRead
        val perApp = HashMap<String, Long>()
        EventLogWrapper(context).getForegroundStatsByRelativeDay(0).forEach {
            perApp[it.packageName] = (perApp[it.packageName] ?: 0L) + (it.endTime - it.beginTime).coerceAtLeast(0)
        }
        usageRead = perApp
        usageReadAt = now
        return perApp
    }

    private const val USAGE_FRESH_MS = 30_000L
    private const val DEFAULTS_FRESH_MS = 5 * 60_000L

    /** Minutes left today for each app with a limit, for the app list; empty without usage access. */
    fun minutesLeft(context: Context): Map<String, Int> {
        val control = AppControl(context)
        val limited = control.rules().filterValues { it.limit > 0 }
        val used = usedMinutesToday(context, limited.keys)
        return limited.mapNotNull { (pkg, rule) ->
            val u = used[pkg] ?: return@mapNotNull null
            pkg to (rule.limit + control.extraMinutes(pkg) - u).coerceAtLeast(0)
        }.toMap()
    }
}
