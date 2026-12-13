package app.olauncher.helper

import android.content.Context
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.annotation.StringRes
import androidx.core.content.res.ResourcesCompat
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs

/** Weights the app draws text in. */
object FontWeight {
    const val LIGHT = 300
    const val REGULAR = 400
    const val MEDIUM = 500
    const val SEMIBOLD = 600
}

/**
 * The typeface the person chose in Personalize, at [weight]. Manrope, Outfit, Nunito, Lora and
 * Space Grotesk ship with the app; the others are the phone's own. The system sans if a font
 * cannot load.
 */
fun Context.appTypeface(weight: Int = FontWeight.REGULAR, font: Int = Prefs(this).appFont): Typeface {
    bundledFont(font, weight)?.let { res ->
        val loaded = try {
            ResourcesCompat.getFont(this, res)
        } catch (e: Exception) {
            null
        }
        if (loaded != null) return loaded
    }
    val family = when (font) {
        Constants.AppFont.MONO -> "monospace"
        Constants.AppFont.CONDENSED -> when {
            weight >= FontWeight.MEDIUM -> "sans-serif-condensed-medium"
            weight <= FontWeight.LIGHT -> "sans-serif-condensed-light"
            else -> "sans-serif-condensed"
        }
        else -> when {
            weight >= FontWeight.MEDIUM -> "sans-serif-medium"
            weight <= FontWeight.LIGHT -> "sans-serif-light"
            else -> "sans-serif"
        }
    }
    val style = if (font == Constants.AppFont.MONO && weight >= FontWeight.SEMIBOLD) Typeface.BOLD else Typeface.NORMAL
    return Typeface.create(family, style) ?: Typeface.DEFAULT
}

@FontRes
private fun bundledFont(font: Int, weight: Int): Int? {
    val light = weight <= FontWeight.LIGHT
    val medium = weight in (FontWeight.MEDIUM until FontWeight.SEMIBOLD)
    val semibold = weight >= FontWeight.SEMIBOLD
    return when (font) {
        Constants.AppFont.MANROPE -> when {
            semibold -> R.font.manrope_semibold
            medium -> R.font.manrope_medium
            light -> R.font.manrope_light
            else -> R.font.manrope_regular
        }
        Constants.AppFont.OUTFIT -> when {
            semibold -> R.font.outfit_semibold
            medium -> R.font.outfit_medium
            light -> R.font.outfit_light
            else -> R.font.outfit_regular
        }
        Constants.AppFont.NUNITO -> when {
            semibold -> R.font.nunito_semibold
            medium -> R.font.nunito_medium
            light -> R.font.nunito_light
            else -> R.font.nunito_regular
        }
        Constants.AppFont.LORA -> when {
            semibold -> R.font.lora_semibold
            medium -> R.font.lora_medium
            else -> R.font.lora_regular
        }
        Constants.AppFont.SPACE_GROTESK -> when {
            semibold -> R.font.spacegrotesk_semibold
            medium -> R.font.spacegrotesk_medium
            light -> R.font.spacegrotesk_light
            else -> R.font.spacegrotesk_regular
        }
        else -> null
    }
}

/** The name of a typeface, as Personalize lists it. */
@StringRes
fun fontName(font: Int): Int = when (font) {
    Constants.AppFont.OUTFIT -> R.string.font_outfit
    Constants.AppFont.NUNITO -> R.string.font_nunito
    Constants.AppFont.LORA -> R.string.font_lora
    Constants.AppFont.SPACE_GROTESK -> R.string.font_space_grotesk
    Constants.AppFont.SYSTEM -> R.string.font_system
    Constants.AppFont.MONO -> R.string.font_mono
    Constants.AppFont.CONDENSED -> R.string.font_condensed
    else -> R.string.font_manrope
}

/** Kept for the places that asked for a Manrope weight: now the chosen typeface at that weight. */
fun Context.manrope(@FontRes font: Int = R.font.manrope_regular): Typeface = appTypeface(
    when (font) {
        R.font.manrope_light -> FontWeight.LIGHT
        R.font.manrope_medium -> FontWeight.MEDIUM
        R.font.manrope_semibold -> FontWeight.SEMIBOLD
        else -> FontWeight.REGULAR
    }
)

/** App names on home and in the list: medium, or semibold with "bold font" on. */
fun Context.nameTypeface(): Typeface =
    appTypeface(if (Prefs(this).boldFont) FontWeight.SEMIBOLD else FontWeight.MEDIUM)
