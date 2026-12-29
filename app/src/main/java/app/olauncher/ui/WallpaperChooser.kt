package app.olauncher.ui

import app.olauncher.helper.haptic
import android.content.Context
import android.graphics.Outline
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.TextViewCompat
import app.olauncher.R
import app.olauncher.helper.OlDialog
import app.olauncher.helper.Wallpapers
import app.olauncher.helper.dpToPx

/**
 * The wallpaper is always the user's choice: a grid of the eight built-in dark designs,
 * and a row to take a photo from the gallery instead. Tapping a design sets it.
 */
object WallpaperChooser {

    private const val COLUMNS = 3

    fun show(context: Context, onPickPhoto: () -> Unit) {
        val dialog = OlDialog(context)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dpToPx(), 22.dpToPx(), 20.dpToPx(), 14.dpToPx())
        }
        list.addView(TextView(context).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextLarge)
            text = context.getString(R.string.wallpaper_choose_title)
            setPadding(4.dpToPx(), 0, 0, 6.dpToPx())
        })
        list.addView(TextView(context).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextSmall)
            text = context.getString(R.string.wallpaper_choose_hint)
            alpha = 0.7f
            textSize = 13f
            setPadding(4.dpToPx(), 0, 0, 12.dpToPx())
        })

        val metrics = context.resources.displayMetrics
        val portraitWidth = minOf(metrics.widthPixels, metrics.heightPixels)
        val portraitHeight = maxOf(metrics.widthPixels, metrics.heightPixels)
        val thumbWidth = portraitWidth / 4
        val thumbHeight = thumbWidth * portraitHeight / portraitWidth
        val shownHeight = 150.dpToPx()
        val images = mutableListOf<Pair<ImageView, Wallpapers.Design>>()

        // A photo of their own first, then the designs
        list.addView(TextView(context).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextMedium)
            text = context.getString(R.string.wallpaper_from_gallery)
            setIcons(end = Glyphs.icon(context, R.drawable.ic_chevron_right, currentTextColor, 20))
            textSize = 16f
            gravity = Gravity.CENTER_VERTICAL
            minHeight = 52.dpToPx()
            setPadding(4.dpToPx(), 0, 4.dpToPx(), 8.dpToPx())
            val outValue = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            setBackgroundResource(outValue.resourceId)
            setOnClickListener {
                it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                dialog.dismiss()
                onPickPhoto()
            }
        })

        Wallpapers.ALL.chunked(COLUMNS).forEach { pair ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { design ->
                val name = context.getString(design.title)
                val cell = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(4.dpToPx(), 6.dpToPx(), 4.dpToPx(), 6.dpToPx())
                    isClickable = true
                    isFocusable = true
                    contentDescription = context.getString(R.string.wallpaper_design, name)
                    val outValue = TypedValue()
                    context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                    setBackgroundResource(outValue.resourceId)
                    setOnClickListener {
                        it.haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                        dialog.dismiss()
                        Wallpapers.apply(context, design)
                    }
                }
                val image = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundColor(0xFF101014.toInt())
                    clipToOutline = true
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, 16.dpToPx().toFloat())
                        }
                    }
                }
                cell.addView(image, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, shownHeight))
                cell.addView(TextView(context).apply {
                    TextViewCompat.setTextAppearance(this, R.style.TextSmall)
                    text = name
                    textSize = 13f
                    maxLines = 1
                    gravity = Gravity.CENTER
                    setPadding(0, 6.dpToPx(), 0, 2.dpToPx())
                })
                row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                images.add(image to design)
            }
            list.addView(row)
        }

        dialog.setView(ScrollView(context).apply {
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        dialog.showRespectingStatusBar()

        // Thumbnails are drawn off the main thread and appear as they are ready
        val main = Handler(Looper.getMainLooper())
        Thread {
            images.forEach { (view, design) ->
                val bitmap = try {
                    Wallpapers.render(design, thumbWidth, thumbHeight)
                } catch (e: Throwable) {
                    null
                }
                if (bitmap != null) main.post { view.setImageBitmap(bitmap) }
            }
        }.start()
    }
}
