package app.olauncher.helper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import app.olauncher.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Eight dark wallpapers drawn by the app itself (no downloads, no image files): the user
 * picks one in the wallpaper chooser, or a photo of their own. Nothing here is ever
 * applied without the user choosing it.
 */
object Wallpapers {

    class Design(val id: String, @StringRes val title: Int, val draw: (Canvas, Float, Float) -> Unit)

    val ALL = listOf(
        Design("midnight", R.string.wallpaper_midnight, ::midnight),
        Design("aurora", R.string.wallpaper_aurora, ::aurora),
        Design("ember", R.string.wallpaper_ember, ::ember),
        Design("graphite", R.string.wallpaper_graphite, ::graphite),
        Design("orbit", R.string.wallpaper_orbit, ::orbit),
        Design("dune", R.string.wallpaper_dune, ::dune),
        Design("mist", R.string.wallpaper_mist, ::mist),
        Design("cosmos", R.string.wallpaper_cosmos, ::cosmos),
    )

    fun render(design: Design, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        design.draw(Canvas(bitmap), width.toFloat(), height.toFloat())
        return bitmap
    }

    /** Draws the design at screen size and sets it as the home-screen wallpaper, off the main thread. */
    fun apply(context: Context, design: Design, onDone: (Boolean) -> Unit = {}) {
        val appContext = context.applicationContext
        val metrics = appContext.resources.displayMetrics
        val width = minOf(metrics.widthPixels, metrics.heightPixels)
        val height = maxOf(metrics.widthPixels, metrics.heightPixels) + 200
        Thread {
            val done = try {
                val bitmap = render(design, width, height)
                WallpaperManager.getInstance(appContext).setBitmap(bitmap, null, true, WallpaperManager.FLAG_SYSTEM)
                bitmap.recycle()
                true
            } catch (e: Throwable) {
                e.printStackTrace()
                false
            }
            Handler(Looper.getMainLooper()).post {
                appContext.showToast(if (done) R.string.wallpaper_set else R.string.wallpaper_failed)
                onDone(done)
            }
        }.start()
    }

    // ------------------------------------------------------------ drawing helpers

    private fun vertical(canvas: Canvas, w: Float, h: Float, vararg colors: Int) {
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h, colors, null, Shader.TileMode.CLAMP)
            isDither = true
        }
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    /** A soft light: [color] at the centre fading to nothing at [radius]. */
    private fun glow(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, alpha: Int) {
        val inner = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        val mid = Color.argb(alpha / 3, Color.red(color), Color.green(color), Color.blue(color))
        val outer = Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, radius, intArrayOf(inner, mid, outer), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            isDither = true
        }
        canvas.drawCircle(cx, cy, radius, paint)
    }

    /** A glow stretched into a band: wide, flat and tilted. */
    private fun band(canvas: Canvas, cx: Float, cy: Float, radius: Float, flat: Float, tilt: Float, color: Int, alpha: Int) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(tilt)
        canvas.scale(1f, flat)
        glow(canvas, 0f, 0f, radius, color, alpha)
        canvas.restore()
    }

    // ------------------------------------------------------------ the eight designs

    /** Deep navy with a blue light from the top corner. */
    private fun midnight(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0C1230.toInt(), 0xFF070A1C.toInt(), 0xFF04050C.toInt())
        glow(c, w * 0.95f, h * 0.08f, w * 1.1f, 0xFF3D5AFE.toInt(), 120)
        glow(c, w * 0.05f, h * 0.92f, w * 0.9f, 0xFF7C4DFF.toInt(), 70)
        glow(c, w * 0.6f, h * 0.5f, w * 0.7f, 0xFF00B0FF.toInt(), 26)
    }

    /** Green and violet northern lights over black. */
    private fun aurora(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF03100F.toInt(), 0xFF020808.toInt(), 0xFF010304.toInt())
        band(c, w * 0.35f, h * 0.24f, w * 1.3f, 0.22f, -24f, 0xFF1DE9B6.toInt(), 150)
        band(c, w * 0.75f, h * 0.36f, w * 1.2f, 0.18f, -18f, 0xFF69F0AE.toInt(), 90)
        band(c, w * 0.55f, h * 0.50f, w * 1.2f, 0.16f, -28f, 0xFF7C4DFF.toInt(), 95)
        glow(c, w * 0.2f, h * 0.1f, w * 0.7f, 0xFF00BFA5.toInt(), 50)
    }

    /** Black with a low orange and crimson fire glow. */
    private fun ember(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF050303.toInt(), 0xFF0B0504.toInt(), 0xFF170805.toInt())
        glow(c, w * 0.55f, h * 1.02f, w * 1.25f, 0xFFFF6D00.toInt(), 150)
        glow(c, w * 0.05f, h * 0.9f, w * 0.9f, 0xFFD81B60.toInt(), 90)
        glow(c, w * 0.95f, h * 0.72f, w * 0.6f, 0xFFFFAB40.toInt(), 45)
    }

    /** Charcoal with fine diagonal lines, like brushed graphite. */
    private fun graphite(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF1D2024.toInt(), 0xFF121417.toInt(), 0xFF0A0B0D.toInt())
        glow(c, w * 0.5f, h * 0.3f, w * 1.0f, Color.WHITE, 22)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(13, 255, 255, 255)
            strokeWidth = w / 360f
        }
        val gap = w / 14f
        var x = -h
        while (x < w) {
            c.drawLine(x, 0f, x + h, h, line)
            x += gap
        }
    }

    /** Thin blue rings around one point, with a few small planets on them. */
    private fun orbit(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF070910.toInt(), 0xFF05060A.toInt(), 0xFF030305.toInt())
        // Centred low and to the right, clear of the clock, so the rings cross the screen as wide arcs
        val cx = w * 0.82f
        val cy = h * 0.74f
        glow(c, cx, cy, w * 0.9f, 0xFF8AB4F8.toInt(), 40)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w / 360f * 1.1f
        }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        val angles = floatArrayOf(215f, 150f, 262f, 190f, 238f, 172f, 205f, 250f, 226f, 198f)
        for (i in angles.indices) {
            val radius = w * (0.14f + i * 0.15f)
            val alpha = 120 - i * 10
            ring.color = Color.argb(alpha, 0x8A, 0xB4, 0xF8)
            c.drawCircle(cx, cy, radius, ring)
            val a = angles[i] * PI / 180.0
            dot.color = Color.argb(minOf(255, alpha + 110), 0xD2, 0xE3, 0xFC)
            c.drawCircle(cx + radius * cos(a).toFloat(), cy + radius * sin(a).toFloat(), w / 360f * (3.2f - i * 0.2f), dot)
        }
    }

    /** Night dunes: layered violet waves under a small moon. */
    private fun dune(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF171033.toInt(), 0xFF100B26.toInt(), 0xFF0A0719.toInt())
        // The moon sits just above the first dune, below where widgets and the clock go
        glow(c, w * 0.76f, h * 0.47f, w * 0.5f, 0xFFB39DDB.toInt(), 70)
        val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFEDE7F6.toInt() }
        c.drawCircle(w * 0.76f, h * 0.47f, w * 0.04f, moon)
        val colors = intArrayOf(0xFF3B2A70.toInt(), 0xFF2C1F58.toInt(), 0xFF1E1541.toInt(), 0xFF130D2B.toInt(), 0xFF0A0718.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in colors.indices) {
            val base = h * (0.52f + i * 0.105f)
            val amp = h * (0.045f - i * 0.004f)
            val phase = i * 1.7
            val path = Path()
            path.moveTo(0f, h)
            var x = 0f
            while (x <= w) {
                val t = x / w
                val y = base + amp * sin(t * 2.0 * PI * (0.8 + i * 0.25) + phase).toFloat() +
                        amp * 0.4f * sin(t * 2.0 * PI * 2.3 + phase * 2).toFloat()
                path.lineTo(x, y)
                x += w / 90f
            }
            path.lineTo(w, h)
            path.close()
            paint.color = colors[i]
            c.drawPath(path, paint)
        }
    }

    /** Slate blue fog in soft horizontal layers. */
    private fun mist(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF1B2530.toInt(), 0xFF121920.toInt(), 0xFF090C10.toInt())
        band(c, w * 0.2f, h * 0.22f, w * 1.4f, 0.16f, 0f, 0xFF90A4AE.toInt(), 70)
        band(c, w * 0.9f, h * 0.42f, w * 1.3f, 0.14f, 0f, 0xFF78909C.toInt(), 60)
        band(c, w * 0.3f, h * 0.63f, w * 1.5f, 0.12f, 0f, 0xFF607D8B.toInt(), 55)
        band(c, w * 0.8f, h * 0.84f, w * 1.2f, 0.12f, 0f, 0xFF546E7A.toInt(), 45)
    }

    /** A starfield with a faint violet and blue nebula. */
    private fun cosmos(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF04040B.toInt(), 0xFF030308.toInt(), 0xFF010103.toInt())
        band(c, w * 0.3f, h * 0.3f, w * 1.1f, 0.45f, -35f, 0xFF5E35B1.toInt(), 80)
        band(c, w * 0.8f, h * 0.62f, w * 1.0f, 0.4f, -35f, 0xFF1565C0.toInt(), 65)
        glow(c, w * 0.55f, h * 0.45f, w * 0.45f, 0xFFEC407A.toInt(), 28)
        val random = Random(7)
        val star = Paint(Paint.ANTI_ALIAS_FLAG)
        val unit = w / 360f
        repeat(210) {
            val bright = random.nextFloat()
            star.color = Color.argb((50 + bright * bright * 205).toInt(), 255, 255, 255)
            c.drawCircle(random.nextFloat() * w, random.nextFloat() * h, unit * (0.4f + bright * bright * 0.9f), star)
        }
    }
}
