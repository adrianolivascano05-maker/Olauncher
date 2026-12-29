package app.olauncher.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.widget.TextViewCompat
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.OlDialog
import app.olauncher.helper.dpToPx
import app.olauncher.helper.haptic

/**
 * A short list to pick one value from, the current one ticked in the accent colour. Each option
 * can be drawn in its own typeface (the font chooser shows every font in itself).
 */
object OptionChooser {

    class Option(val label: String, val typeface: Typeface? = null)

    fun show(
        context: Context,
        @StringRes title: Int,
        options: List<Option>,
        selected: Int,
        /** An option that can be picked again while it is the current one (it asks for more). */
        again: Int = -1,
        onPick: (Int) -> Unit,
    ) {
        val dialog = OlDialog(context)
        val accent = Constants.Accent.color(Prefs(context).accent)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 0, 20.dpToPx(), 0)
        }
        val header = text(context, R.style.TextLarge, context.getString(title)).apply {
            setPadding(24.dpToPx(), 22.dpToPx(), 20.dpToPx(), 10.dpToPx())
        }
        options.forEachIndexed { index, option ->
            val chosen = index == selected
            val name = text(context, R.style.TextSmall, option.label).apply {
                textSize = 18f
                option.typeface?.let { typeface = it }
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val tick = text(context, R.style.TextSmallBold, "").apply {
                if (chosen) setIcons(end = Glyphs.icon(context, R.drawable.ic_check, accent, 22), gapDp = 0)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            list.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = 52.dpToPx()
                val outValue = TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                setBackgroundResource(outValue.resourceId)
                addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(tick, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                contentDescription = option.label
                isSelected = chosen
                setAccessibilityDelegate(object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.isCheckable = true
                        info.isChecked = chosen
                    }
                })
                setOnClickListener {
                    it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                    dialog.dismiss()
                    if (!chosen || index == again) onPick(index)
                }
            })
        }
        val footer = LinearLayout(context).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(24.dpToPx(), 2.dpToPx(), 16.dpToPx(), 8.dpToPx())
            addView(text(context, R.style.TextSmallBold, context.getString(R.string.close)).apply {
                gravity = Gravity.CENTER
                minHeight = 48.dpToPx()
                setPadding(12.dpToPx(), 0, 12.dpToPx(), 0)
                setOnClickListener { dialog.dismiss() }
            })
        }
        val scroll = MaxHeightScrollView(context).apply {
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        dialog.setView(pinnedSheet(context, header, scroll, footer))
        dialog.showRespectingStatusBar()
    }

    private fun text(context: Context, style: Int, value: String) = TextView(context).apply {
        TextViewCompat.setTextAppearance(this, style)
        text = value
    }
}
