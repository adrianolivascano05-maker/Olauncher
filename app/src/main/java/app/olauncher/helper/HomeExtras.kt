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
    val calendarId: Long = 0,
    /** The event every repetition belongs to (the event itself when it does not repeat). */
    val seriesId: Long = id,
    val recurring: Boolean = false,
) {
    /** Key that hides every repetition of this event (or the event, if it does not repeat). */
    val seriesKey: String get() = "e:$seriesId"

    /** Key that hides this one day of it. */
    val dayKey: String get() = "o:$id:$begin"
}

/** A calendar the phone shows (Calendar app's visible ones), for choosing what the agenda lists. */
data class CalendarInfo(val id: Long, val name: String, val account: String, val color: Int)

/** The calendars shown in the Calendar app, grouped by account. Empty without calendar access. */
fun Context.visibleCalendars(): List<CalendarInfo> {
    if (!hasCalendarPermission()) return emptyList()
    val list = mutableListOf<CalendarInfo>()
    try {
        contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.CALENDAR_COLOR,
            ),
            "${CalendarContract.Calendars.VISIBLE} = 1", null,
            "${CalendarContract.Calendars.ACCOUNT_NAME} ASC, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                val color = if (c.isNull(3)) 0 else c.getInt(3) or 0xFF000000.toInt()
                list.add(CalendarInfo(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), color))
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return list
}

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
 * Events from today through the next [days] − 1 days, earliest first. Left out: declined and
 * cancelled ones, the calendars in [hiddenCalendars], the events hidden from home
 * ([hiddenEvents], keys from [AgendaEvent.seriesKey] and [AgendaEvent.dayKey]) and, unless
 * [showPrivate], events marked private. Empty without calendar access.
 */
fun Context.upcomingEvents(
    days: Int = 7,
    hiddenCalendars: Set<String> = emptySet(),
    allDay: Boolean = true,
    hiddenEvents: Set<String> = emptySet(),
    showPrivate: Boolean = true,
): List<AgendaEvent> {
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
        CalendarContract.Instances.CALENDAR_ID,
        CalendarContract.Instances.STATUS,
        CalendarContract.Instances.ORIGINAL_ID,
        CalendarContract.Instances.RRULE,
        CalendarContract.Instances.RDATE,
        CalendarContract.Instances.ACCESS_LEVEL,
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
                if (c.getLong(9).toString() in hiddenCalendars) continue
                if (!c.isNull(10) && c.getInt(10) == CalendarContract.Events.STATUS_CANCELED) continue
                if (!showPrivate && !c.isNull(14) && c.getInt(14) == CalendarContract.Events.ACCESS_PRIVATE) continue
                val id = c.getLong(0)
                val original = if (c.isNull(11)) 0L else c.getLong(11)
                val seriesId = if (original > 0) original else id
                if ("e:$seriesId" in hiddenEvents || "o:$id:${c.getLong(2)}" in hiddenEvents) continue
                val recurring = original > 0 || !c.getString(12).isNullOrEmpty() || !c.getString(13).isNullOrEmpty()
                val isAllDay = c.getInt(4) == 1
                if (isAllDay && !allDay) continue
                val begin = c.getLong(2)
                val end = c.getLong(3)
                var startDay = c.getInt(6)
                var endDay = c.getInt(7)
                if (!isAllDay) {
                    startDay = julianDay(begin)
                    endDay = julianDay(maxOf(begin, end - 1))
                }
                if (endDay < today || startDay > lastDay) continue
                val color = if (c.isNull(8)) 0 else c.getInt(8) or 0xFF000000.toInt()
                events.add(
                    AgendaEvent(
                        id, c.getString(1).orEmpty(), begin, end, isAllDay, startDay, endDay, color,
                        calendarId = c.getLong(9), seriesId = seriesId, recurring = recurring,
                    )
                )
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
