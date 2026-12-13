package app.olauncher.helper

import android.content.Context
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import app.olauncher.R
import app.olauncher.data.Prefs

/** The app's typeface, Manrope, at a given weight; the system sans if it cannot load. */
fun Context.manrope(@FontRes font: Int = R.font.manrope_regular): Typeface =
    try {
        ResourcesCompat.getFont(this, font)
    } catch (e: Exception) {
        null
    } ?: Typeface.DEFAULT

/** App names on home and in the list: Manrope medium, or semibold with "bold font" on. */
fun Context.nameTypeface(): Typeface =
    manrope(if (Prefs(this).boldFont) R.font.manrope_semibold else R.font.manrope_medium)
