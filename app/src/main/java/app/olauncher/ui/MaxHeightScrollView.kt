package app.olauncher.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.ScrollView
import kotlin.math.min

/**
 * Holds the home screen's widget cards. It is as tall as the cards until they reach
 * [maxHeight]; past that the cards scroll, so the favourite apps below always keep their room.
 */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ScrollView(context, attrs) {

    var maxHeight = NO_LIMIT
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (maxHeight == NO_LIMIT) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val given = MeasureSpec.getSize(heightMeasureSpec)
        val limit = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) maxHeight
        else min(given, maxHeight)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST))
    }

    companion object {
        const val NO_LIMIT = Int.MAX_VALUE
    }
}
