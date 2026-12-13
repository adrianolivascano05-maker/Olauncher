package app.olauncher.helper

import android.content.Context
import app.olauncher.data.Constants
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Today's date on the home screen in the chosen style, in the phone's language:
 * "viernes 12 dic", "vie, 12 dic", "viernes, 12 de diciembre" or "12/12/2026".
 */
fun formatHomeDate(context: Context, style: Int, date: Date = Date()): String {
    val locale = Locale.getDefault()
    val format = when (style) {
        Constants.DateFormat.SHORT ->
            SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale)
        Constants.DateFormat.DAY_MONTH ->
            SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale)
        Constants.DateFormat.NUMERIC -> android.text.format.DateFormat.getDateFormat(context)
        else -> SimpleDateFormat("EEEE d MMM", locale)
    }
    val text = format.format(date)
    return if (style == Constants.DateFormat.NUMERIC) text else text.replace(".", "")
}
