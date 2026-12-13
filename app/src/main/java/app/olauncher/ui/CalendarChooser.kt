package app.olauncher.ui

import app.olauncher.helper.haptic
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.TextViewCompat
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.OlDialog
import app.olauncher.helper.dpToPx
import app.olauncher.helper.visibleCalendars

/**
 * The calendars the phone shows, each with its colour and a tick: ticked ones show on the
 * home agenda. Changes apply at once; [onChanged] runs after each one.
 */
object CalendarChooser {

    fun show(context: Context, onChanged: () -> Unit) {
        val prefs = Prefs(context)
        val calendars = context.visibleCalendars()
        val dialog = OlDialog(context)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dpToPx(), 22.dpToPx(), 20.dpToPx(), 14.dpToPx())
        }
        list.addView(text(context, R.style.TextLarge, context.getString(R.string.agenda_calendars)))
        list.addView(text(context, R.style.TextSmall, context.getString(R.string.agenda_calendars_hint)).apply {
            alpha = 0.6f
            textSize = 13f
            setPadding(0, 6.dpToPx(), 0, 10.dpToPx())
        })

        val accent = Constants.Accent.color(prefs.accent)
        var lastAccount: String? = null
        calendars.forEach { calendar ->
            if (calendar.account != lastAccount && calendars.map { it.account }.distinct().size > 1) {
                lastAccount = calendar.account
                list.addView(text(context, R.style.TextSmall, calendar.account).apply {
                    alpha = 0.5f
                    textSize = 12f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, 12.dpToPx(), 0, 2.dpToPx())
                })
            }
            val id = calendar.id.toString()
            val check = CheckBox(context).apply {
                isChecked = id !in prefs.agendaHiddenCalendars
                buttonTintList = ColorStateList.valueOf(accent)
                // The row answers the touch, the box only shows the state
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val dot = View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (calendar.color != 0) calendar.color else accent)
                }
            }
            val name = text(context, R.style.TextSmall, calendar.name.ifBlank { calendar.account }).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            list.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = 48.dpToPx()
                val outValue = TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                setBackgroundResource(outValue.resourceId)
                addView(dot, LinearLayout.LayoutParams(12.dpToPx(), 12.dpToPx()).apply { marginEnd = 14.dpToPx() })
                addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(check, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                isClickable = true
                contentDescription = calendar.name
                setAccessibilityDelegate(object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.isCheckable = true
                        info.isChecked = check.isChecked
                    }
                })
                setOnClickListener {
                    it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                    check.isChecked = !check.isChecked
                    prefs.agendaHiddenCalendars =
                        if (check.isChecked) prefs.agendaHiddenCalendars - id else prefs.agendaHiddenCalendars + id
                    onChanged()
                }
            })
        }

        list.addView(text(context, R.style.TextSmallBold, context.getString(R.string.close)).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            minHeight = 48.dpToPx()
            setPadding(0, 8.dpToPx(), 8.dpToPx(), 0)
            setOnClickListener { dialog.dismiss() }
        })

        dialog.setView(MaxHeightScrollView(context).apply {
            maxHeight = (context.resources.displayMetrics.heightPixels * 0.8f).toInt()
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(24.dpToPx())
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        dialog.showRespectingStatusBar()
    }

    private fun text(context: Context, style: Int, value: String) = TextView(context).apply {
        TextViewCompat.setTextAppearance(this, style)
        text = value
    }
}
