package app.olauncher.helper

import android.Manifest
import android.app.WallpaperManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import app.olauncher.R
import java.util.Calendar
import java.util.TimeZone

/** Sets the picked photo as the home-screen wallpaper, off the main thread (photos are big). */
fun Context.setWallpaperFromPhoto(uri: Uri) {
    val appContext = applicationContext
    Thread {
        val done = try {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                WallpaperManager.getInstance(appContext)
                    .setStream(stream, null, true, WallpaperManager.FLAG_SYSTEM)
            } != null
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
        Handler(Looper.getMainLooper()).post {
            appContext.showToast(if (done) R.string.wallpaper_set else R.string.wallpaper_failed)
        }
    }.start()
}

/**
 * One occurrence of a calendar event, from the calendars shown in the Calendar app.
 * [startDay] and [endDay] are Julian day numbers in local time (all-day events too).
 */
data class AgendaEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val startDay: Int,
    val endDay: Int,
    /** The event's colour as the Calendar app shows it (its own or its calendar's); 0 if none. */
    val color: Int = 0,
)

fun Context.hasCalendarPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

/** Julian day number of [millis] in the phone's time zone, as the calendar provider counts days. */
fun julianDay(millis: Long): Int {
    val local = millis + TimeZone.getDefault().getOffset(millis)
    return Math.floorDiv(local, DAY_MS).toInt() + JULIAN_EPOCH_DAY
}

/** Local midnight that starts the Julian [day]. */
fun dayStartMillis(day: Int): Long = Calendar.getInstance().apply {
    timeInMillis = System.currentTimeMillis()
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    add(Calendar.DAY_OF_YEAR, day - julianDay(System.currentTimeMillis()))
}.timeInMillis

/**
 * Events from today through the next [days] − 1 days, earliest first, declined ones left
 * out. Empty without calendar access.
 */
fun Context.upcomingEvents(days: Int = 7): List<AgendaEvent> {
    if (!hasCalendarPermission()) return emptyList()
    val today = julianDay(System.currentTimeMillis())
    val lastDay = today + days - 1
    // A day of margin on both sides: all-day events are stored in UTC
    val from = dayStartMillis(today) - DAY_MS
    val to = dayStartMillis(lastDay) + 2 * DAY_MS
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, from)
        ContentUris.appendId(it, to)
    }.build()
    val projection = arrayOf(
        CalendarContract.Instances.EVENT_ID,
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.SELF_ATTENDEE_STATUS,
        CalendarContract.Instances.START_DAY,
        CalendarContract.Instances.END_DAY,
        CalendarContract.Instances.DISPLAY_COLOR,
    )
    val events = mutableListOf<AgendaEvent>()
    try {
        contentResolver.query(
            uri, projection,
            "${CalendarContract.Instances.VISIBLE} = 1", null,
            "${CalendarContract.Instances.BEGIN} ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(5) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                val allDay = c.getInt(4) == 1
                val begin = c.getLong(2)
                val end = c.getLong(3)
                var startDay = c.getInt(6)
                var endDay = c.getInt(7)
                if (!allDay) {
                    startDay = julianDay(begin)
                    endDay = julianDay(maxOf(begin, end - 1))
                }
                if (endDay < today || startDay > lastDay) continue
                val color = if (c.isNull(8)) 0 else c.getInt(8) or 0xFF000000.toInt()
                events.add(AgendaEvent(c.getLong(0), c.getString(1).orEmpty(), begin, end, allDay, startDay, endDay, color))
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    // All-day ones first within their day, then by time
    return events.sortedWith(compareBy<AgendaEvent>({ it.startDay }, { !it.allDay }, { it.begin }))
}

private const val DAY_MS = 24 * 60 * 60 * 1000L
/** Julian day number of 1 January 1970 */
private const val JULIAN_EPOCH_DAY = 2440588
