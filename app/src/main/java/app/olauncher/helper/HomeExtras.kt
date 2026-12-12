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

/** A timed event of today, from the calendars shown in the Calendar app. */
data class DayEvent(val title: String, val begin: Long, val end: Long, val minuteOfDay: Int)

fun Context.hasCalendarPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

/** Today's timed events (all-day ones left out), earliest first. Empty without calendar access. */
fun Context.todayEvents(): List<DayEvent> {
    if (!hasCalendarPermission()) return emptyList()
    val start = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val dayStart = start.timeInMillis
    val dayEnd = dayStart + 24 * 60 * 60 * 1000L
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, dayStart)
        ContentUris.appendId(it, dayEnd)
    }.build()
    val projection = arrayOf(
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.SELF_ATTENDEE_STATUS,
    )
    val events = mutableListOf<DayEvent>()
    try {
        contentResolver.query(
            uri, projection,
            "${CalendarContract.Instances.VISIBLE} = 1", null,
            "${CalendarContract.Instances.BEGIN} ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(3) == 1) continue
                if (c.getInt(4) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                val begin = c.getLong(1)
                if (begin < dayStart || begin >= dayEnd) continue
                val minute = ((begin - dayStart) / 60_000L).toInt()
                events.add(DayEvent(c.getString(0).orEmpty(), begin, c.getLong(2), minute))
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return events
}
