package app.olauncher.helper

import android.content.res.Resources
import android.util.TypedValue
import android.widget.TextView

/**
 * [sp] in pixels, growing as much as the size chosen for everything says. Android holds back
 * text that is already big (30 sp stay 30 at 150 %): right for reading, but then the slider
 * did nothing to the clock and little to the names on home and in the app list.
 */
fun Resources.fullSp(sp: Float): Float = sp * displayMetrics.density * configuration.fontScale

fun TextView.setFullSp(sp: Float) = setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.fullSp(sp))
