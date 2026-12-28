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
 * Forty-three dark wallpapers drawn by the app itself (the second set is in WallpapersMore) (no downloads, no image files): the user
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
        Design("abyss", R.string.wallpaper_abyss, ::abyss),
        Design("peaks", R.string.wallpaper_peaks, ::peaks),
        Design("eclipse", R.string.wallpaper_eclipse, ::eclipse),
        Design("wine", R.string.wallpaper_wine, ::wine),
        Design("neon", R.string.wallpaper_neon, ::neon),
        Design("tide", R.string.wallpaper_tide, ::tide),
        Design("rain", R.string.wallpaper_rain, ::rain),
        Design("prism", R.string.wallpaper_prism, ::prism),
        Design("dots", R.string.wallpaper_dots, ::dots),
        Design("city", R.string.wallpaper_city, ::city),
        Design("moonsea", R.string.wallpaper_moonsea, WallpapersMore::moonSea),
        Design("milkyway", R.string.wallpaper_milkyway, WallpapersMore::milkyWay),
        Design("range", R.string.wallpaper_range, WallpapersMore::mountainRange),
        Design("planet", R.string.wallpaper_planet, WallpapersMore::planet),
        Design("rainglass", R.string.wallpaper_rainglass, WallpapersMore::rainOnGlass),
        Design("northern", R.string.wallpaper_northern, WallpapersMore::northernLights),
        Design("sparks", R.string.wallpaper_sparks, WallpapersMore::sparks),
        Design("scorched", R.string.wallpaper_scorched, WallpapersMore::scorched),
        Design("ash", R.string.wallpaper_ash, WallpapersMore::ash),
        Design("copper", R.string.wallpaper_copper, WallpapersMore::copper),
        Design("smoke", R.string.wallpaper_smoke, WallpapersMore::smoke),
        Design("amber", R.string.wallpaper_amber, WallpapersMore::amber),
        Design("storm", R.string.wallpaper_storm, WallpapersMore::storm),
        Design("forest", R.string.wallpaper_forest, WallpapersMore::forest),
        Design("contour", R.string.wallpaper_contour, WallpapersMore::contour),
        Design("moon", R.string.wallpaper_moon, WallpapersMore::moon),
        Design("sunset", R.string.wallpaper_sunset, WallpapersMore::sunset),
        Design("honeycomb", R.string.wallpaper_honeycomb, WallpapersMore::honeycomb),
        Design("lights", R.string.wallpaper_lights, WallpapersMore::lights),
        Design("galaxy", R.string.wallpaper_galaxy, WallpapersMore::galaxy),
        Design("emerald", R.string.wallpaper_emerald, WallpapersMore::emerald),
        Design("wave", R.string.wallpaper_wave, WallpapersMore::wave),
        Design("meteors", R.string.wallpaper_meteors, WallpapersMore::meteors),
        Design("rosette", R.string.wallpaper_rosette, WallpapersMore::rosette),
        Design("silk", R.string.wallpaper_silk, WallpapersMore::silk),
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

    internal fun vertical(canvas: Canvas, w: Float, h: Float, vararg colors: Int) {
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h, colors, null, Shader.TileMode.CLAMP)
            isDither = true
        }
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    /** A soft light: [color] at the centre fading to nothing at [radius]. */
    internal fun glow(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, alpha: Int) {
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
    internal fun band(canvas: Canvas, cx: Float, cy: Float, radius: Float, flat: Float, tilt: Float, color: Int, alpha: Int) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(tilt)
        canvas.scale(1f, flat)
        glow(canvas, 0f, 0f, radius, color, alpha)
        canvas.restore()
    }

    // ------------------------------------------------------------ the designs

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

    /** Deep sea: teal light falling from the surface into black. */
    private fun abyss(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF06262B.toInt(), 0xFF03141A.toInt(), 0xFF01070A.toInt())
        val ray = Paint(Paint.ANTI_ALIAS_FLAG)
        val random = Random(11)
        repeat(7) {
            val x = w * (0.1f + random.nextFloat() * 0.8f)
            val spread = w * (0.05f + random.nextFloat() * 0.08f)
            ray.shader = LinearGradient(0f, 0f, 0f, h * 0.75f,
                Color.argb(34 + random.nextInt(20), 0x80, 0xDE, 0xEA), Color.argb(0, 0x80, 0xDE, 0xEA), Shader.TileMode.CLAMP)
            val path = Path().apply {
                moveTo(x - spread * 0.4f, 0f)
                lineTo(x + spread * 0.4f, 0f)
                lineTo(x + spread * 2.2f + w * 0.1f, h * 0.75f)
                lineTo(x - spread * 2.2f + w * 0.1f, h * 0.75f)
                close()
            }
            c.drawPath(path, ray)
        }
        glow(c, w * 0.5f, -h * 0.05f, w * 0.9f, 0xFF26C6DA.toInt(), 70)
        val bubble = Paint(Paint.ANTI_ALIAS_FLAG)
        val unit = w / 360f
        repeat(40) {
            val b = random.nextFloat()
            bubble.color = Color.argb((20 + b * 60).toInt(), 0xB2, 0xEB, 0xF2)
            c.drawCircle(random.nextFloat() * w, h * (0.35f + random.nextFloat() * 0.6f), unit * (0.6f + b * 1.6f), bubble)
        }
    }

    /** Mountain ridges fading into a night sky with a few stars. */
    private fun peaks(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0B1426.toInt(), 0xFF101C33.toInt(), 0xFF070B14.toInt())
        glow(c, w * 0.3f, h * 0.55f, w * 0.9f, 0xFF5C6BC0.toInt(), 40)
        val random = Random(5)
        val star = Paint(Paint.ANTI_ALIAS_FLAG)
        val unit = w / 360f
        repeat(90) {
            val b = random.nextFloat()
            star.color = Color.argb((40 + b * b * 180).toInt(), 255, 255, 255)
            c.drawCircle(random.nextFloat() * w, random.nextFloat() * h * 0.5f, unit * (0.3f + b * 0.8f), star)
        }
        val colors = intArrayOf(0xFF1A2540.toInt(), 0xFF141D33.toInt(), 0xFF0E1526.toInt(), 0xFF080C17.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in colors.indices) {
            val base = h * (0.56f + i * 0.1f)
            val path = Path()
            path.moveTo(0f, h)
            path.lineTo(0f, base)
            val peaks = 4 + i
            for (k in 0..peaks * 2) {
                val x = w * k / (peaks * 2f)
                val up = if (k % 2 == 1) h * (0.06f + random.nextFloat() * 0.07f) else h * random.nextFloat() * 0.02f
                path.lineTo(x, base - up)
            }
            path.lineTo(w, h)
            path.close()
            paint.color = colors[i]
            c.drawPath(path, paint)
        }
    }

    /** A black sun with a thin bright corona, low on the screen. */
    private fun eclipse(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF050507.toInt(), 0xFF07070B.toInt(), 0xFF030304.toInt())
        val cx = w * 0.5f
        val cy = h * 0.68f
        val r = w * 0.22f
        glow(c, cx, cy, r * 3.2f, 0xFFFFB74D.toInt(), 70)
        glow(c, cx, cy, r * 1.6f, 0xFFFFE0B2.toInt(), 120)
        val corona = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w / 360f * 2.2f
            color = 0xFFFFF3E0.toInt()
        }
        c.drawCircle(cx, cy, r * 1.01f, corona)
        c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF020203.toInt() })
    }

    /** Deep burgundy, like red wine held to a low light. */
    private fun wine(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF1E0610.toInt(), 0xFF14040A.toInt(), 0xFF080205.toInt())
        glow(c, w * 0.1f, h * 0.15f, w * 1.1f, 0xFFAD1457.toInt(), 90)
        glow(c, w * 0.9f, h * 0.7f, w * 1.0f, 0xFF6A1B9A.toInt(), 70)
        glow(c, w * 0.5f, h * 1.0f, w * 0.8f, 0xFFC62828.toInt(), 60)
    }

    /** Black with thin pink and cyan neon lines crossing at an angle. */
    private fun neon(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF06050C.toInt(), 0xFF040309.toInt(), 0xFF020205.toInt())
        val unit = w / 360f
        val lines = listOf(
            Triple(0.15f, 0xFFFF4081.toInt(), 28f), Triple(0.42f, 0xFF18FFFF.toInt(), 28f),
            Triple(0.68f, 0xFFFF4081.toInt(), -32f), Triple(0.88f, 0xFF7C4DFF.toInt(), -32f),
        )
        val line = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((y, color, tilt) in lines) {
            c.save()
            c.rotate(tilt, w / 2f, h * y)
            glow(c, w / 2f, h * y, w * 0.9f, color, 22)
            line.strokeWidth = unit * 6f
            line.color = Color.argb(50, Color.red(color), Color.green(color), Color.blue(color))
            c.drawLine(-w, h * y, w * 2f, h * y, line)
            line.strokeWidth = unit * 1.3f
            line.color = Color.argb(220, Color.red(color), Color.green(color), Color.blue(color))
            c.drawLine(-w, h * y, w * 2f, h * y, line)
            c.restore()
        }
    }

    /** Navy sea in thin flowing lines, like a tide seen from above. */
    private fun tide(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF071426.toInt(), 0xFF050E1C.toInt(), 0xFF02060D.toInt())
        glow(c, w * 0.8f, h * 0.2f, w * 0.9f, 0xFF29B6F6.toInt(), 50)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w / 360f * 1.1f
        }
        for (i in 0 until 26) {
            val base = h * (0.32f + i * 0.026f)
            val path = Path()
            var x = 0f
            path.moveTo(0f, base)
            while (x <= w) {
                val t = x / w
                path.lineTo(x, base + h * 0.018f * sin(t * 2.0 * PI * 1.4 + i * 0.35).toFloat())
                x += w / 90f
            }
            line.color = Color.argb(30 + (i % 5) * 14, 0x81, 0xD4, 0xFA)
            c.drawPath(path, line)
        }
    }

    /** Slate night with fine slanted rain. */
    private fun rain(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF141A22.toInt(), 0xFF0D1117.toInt(), 0xFF06080B.toInt())
        glow(c, w * 0.2f, h * 0.9f, w * 0.9f, 0xFF4FC3F7.toInt(), 30)
        val random = Random(3)
        val drop = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = w / 360f * 0.8f }
        repeat(260) {
            val x = random.nextFloat() * w * 1.2f
            val y = random.nextFloat() * h
            val len = h * (0.015f + random.nextFloat() * 0.03f)
            drop.color = Color.argb(25 + random.nextInt(55), 0xCF, 0xD8, 0xDC)
            c.drawLine(x, y, x - len * 0.18f, y + len, drop)
        }
    }

    /** Low-poly shards in deep indigo and violet. */
    private fun prism(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0E0B24.toInt(), 0xFF0A0819.toInt(), 0xFF05040D.toInt())
        val random = Random(17)
        val cols = 5
        val rows = 10
        val cw = w / cols
        val rh = h / rows
        val points = Array(rows + 1) { r ->
            Array(cols + 1) { k ->
                val jx = if (k in 1 until cols) (random.nextFloat() - 0.5f) * cw * 0.6f else 0f
                val jy = if (r in 1 until rows) (random.nextFloat() - 0.5f) * rh * 0.6f else 0f
                floatArrayOf(k * cw + jx, r * rh + jy)
            }
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun tri(a: FloatArray, b: FloatArray, d: FloatArray) {
            val cy = (a[1] + b[1] + d[1]) / 3f / h
            val light = random.nextFloat()
            // Brighter shards towards the bottom right, all of them dark
            val v = (0.04f + light * 0.06f + cy * 0.06f).coerceAtMost(0.2f)
            paint.color = Color.rgb((60 * v / 0.2f).toInt(), (45 * v / 0.2f).toInt(), (140 * v / 0.2f).toInt())
            c.drawPath(Path().apply { moveTo(a[0], a[1]); lineTo(b[0], b[1]); lineTo(d[0], d[1]); close() }, paint)
        }
        for (r in 0 until rows) for (k in 0 until cols) {
            val p00 = points[r][k]; val p01 = points[r][k + 1]; val p10 = points[r + 1][k]; val p11 = points[r + 1][k + 1]
            tri(p00, p01, p11)
            tri(p00, p11, p10)
        }
        glow(c, w * 0.85f, h * 0.85f, w * 0.8f, 0xFF7C4DFF.toInt(), 40)
    }

    /** A fine grid of dots on charcoal, fading in from one corner. */
    private fun dots(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF101114.toInt(), 0xFF0B0C0E.toInt(), 0xFF060607.toInt())
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        val gap = w / 22f
        val unit = w / 360f
        var y = gap / 2f
        while (y < h) {
            var x = gap / 2f
            while (x < w) {
                val d = kotlin.math.hypot((x - w).toDouble(), (y - h).toDouble()).toFloat() / kotlin.math.hypot(w, h)
                dot.color = Color.argb((130 * (1f - d) * (1f - d)).toInt().coerceAtLeast(28), 255, 255, 255)
                c.drawCircle(x, y, unit * 1.3f, dot)
                x += gap
            }
            y += gap
        }
    }

    /** A city skyline at night with a few lit windows. */
    private fun city(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0A0E1F.toInt(), 0xFF141530.toInt(), 0xFF1E1530.toInt())
        glow(c, w * 0.5f, h * 0.8f, w * 1.1f, 0xFFFF8A65.toInt(), 45)
        val random = Random(21)
        val building = Paint(Paint.ANTI_ALIAS_FLAG)
        val window = Paint()
        val unit = w / 360f
        for (layer in 0..1) {
            var x = -unit * 10
            val baseTop = h * (if (layer == 0) 0.66f else 0.74f)
            building.color = if (layer == 0) 0xFF0D0F1E.toInt() else 0xFF06070E.toInt()
            while (x < w) {
                val bw = unit * (26 + random.nextInt(34))
                val top = baseTop - h * random.nextFloat() * (if (layer == 0) 0.16f else 0.1f)
                c.drawRect(x, top, x + bw, h, building)
                if (layer == 1) {
                    var wy = top + unit * 8
                    while (wy < h - unit * 8) {
                        var wx = x + unit * 5
                        while (wx < x + bw - unit * 6) {
                            if (random.nextFloat() < 0.18f) {
                                window.color = Color.argb(140 + random.nextInt(90), 0xFF, 0xCC, 0x80)
                                c.drawRect(wx, wy, wx + unit * 3, wy + unit * 4, window)
                            }
                            wx += unit * 7
                        }
                        wy += unit * 9
                    }
                }
                x += bw + unit * (2 + random.nextInt(4))
            }
        }
    }
}
