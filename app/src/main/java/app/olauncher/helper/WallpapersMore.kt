package app.olauncher.helper

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import app.olauncher.helper.Wallpapers.band
import app.olauncher.helper.Wallpapers.glow
import app.olauncher.helper.Wallpapers.vertical
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The second set of wallpapers: realistic night scenes, washes with a scorched grainy edge, and
 * more simple designs. Like the first set, drawn in code at the screen's own size.
 */
internal object WallpapersMore {

    // ------------------------------------------------------------ small helpers

    private fun argb(alpha: Int, rgb: Int) = (alpha.coerceIn(0, 255) shl 24) or (rgb and 0xFFFFFF)

    private fun fill(rgb: Int, alpha: Int = 255) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(alpha, rgb) }

    private fun stroke(rgb: Int, alpha: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        color = argb(alpha, rgb)
    }

    private fun verticalAt(c: Canvas, w: Float, h: Float, colors: IntArray, stops: FloatArray) {
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h, colors, stops, Shader.TileMode.CLAMP)
            isDither = true
        }
        c.drawRect(0f, 0f, w, h, paint)
    }

    private fun Random.gauss(): Float {
        val u1 = nextFloat().coerceAtLeast(1e-6f)
        return sqrt(-2f * ln(u1)) * cos(2f * PI.toFloat() * nextFloat())
    }

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    private fun pack(a: Float, r: Float, g: Float, b: Float): Int =
        (a.toInt().coerceIn(0, 255) shl 24) or (r.toInt().coerceIn(0, 255) shl 16) or
                (g.toInt().coerceIn(0, 255) shl 8) or b.toInt().coerceIn(0, 255)

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** Stars all over a band of the screen, bigger ones rarer. */
    private fun softStars(c: Canvas, w: Float, h: Float, rnd: Random, n: Int, top: Float, bottom: Float, unit: Float) {
        val star = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(n) {
            val b = rnd.nextFloat()
            star.color = argb((40 + b * b * 200).toInt(), 0xFFFFFF)
            c.drawCircle(rnd.nextFloat() * w, h * (top + rnd.nextFloat() * (bottom - top)), unit * (0.3f + b * b * 0.9f), star)
        }
    }

    /** Fine stars; [accept] gives the chance of keeping one at a spot, for thicker and thinner patches. */
    private fun fineStars(
        c: Canvas, w: Float, h: Float, rnd: Random, n: Int, top: Float, bottom: Float, unit: Float,
        accept: ((Float, Float) -> Float)? = null,
    ) {
        val star = Paint(Paint.ANTI_ALIAS_FLAG)
        var placed = 0
        var tries = 0
        while (placed < n && tries < n * 20) {
            tries++
            val x = rnd.nextFloat() * w
            val y = h * (top + rnd.nextFloat() * (bottom - top))
            if (accept != null && rnd.nextFloat() > accept(x, y)) continue
            val b = rnd.nextFloat()
            star.color = argb((30 + b * b * 210).toInt(), 0xFFFFFF)
            c.drawCircle(x, y, unit * (0.25f + b * b * b), star)
            placed++
        }
    }

    // ------------------------------------------------------------ noise, for clouds, dust and smoke

    private fun hash01(ix: Int, iy: Int, seed: Int): Float {
        var h = ix * 374761393 + iy * 668265263 + seed * 144665
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0x7FFFFFFF) / 2147483648f
    }

    private fun valueNoise(x: Float, y: Float, seed: Int): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val sx = fx * fx * (3 - 2 * fx)
        val sy = fy * fy * (3 - 2 * fy)
        val a = hash01(ix, iy, seed)
        val b = hash01(ix + 1, iy, seed)
        val c = hash01(ix, iy + 1, seed)
        val d = hash01(ix + 1, iy + 1, seed)
        return (a + (b - a) * sx) * (1 - sy) + (c + (d - c) * sx) * sy
    }

    private fun fbm(x0: Float, y0: Float, seed: Int, octaves: Int = 5): Float {
        var x = x0
        var y = y0
        var total = 0f
        var amp = 0.5f
        var norm = 0f
        for (o in 0 until octaves) {
            total += amp * valueNoise(x, y, seed + o * 31)
            norm += amp
            x *= 2.03f
            y *= 2.03f
            amp *= 0.5f
        }
        return total / norm
    }

    /**
     * A coarse layer, one colour every [cell] pixels, drawn smoothed over the rectangle: clouds, dust
     * and haze have no sharp detail, and this keeps the work small at full screen size.
     */
    private fun layer(c: Canvas, left: Float, top: Float, right: Float, bottom: Float, cell: Float, pixel: (Float, Float) -> Int) {
        val gw = max(2, ((right - left) / cell).toInt())
        val gh = max(2, ((bottom - top) / cell).toInt())
        val colors = IntArray(gw * gh)
        for (j in 0 until gh) {
            val y = top + (j + 0.5f) * (bottom - top) / gh
            for (i in 0 until gw) colors[j * gw + i] = pixel(left + (i + 0.5f) * (right - left) / gw, y)
        }
        val bitmap = Bitmap.createBitmap(colors, gw, gh, Bitmap.Config.ARGB_8888)
        c.drawBitmap(bitmap, null, RectF(left, top, right, bottom), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        bitmap.recycle()
    }

    /** Midpoint displacement: a natural skyline, values about -1..1, [n] = 2^k + 1 points. */
    private fun ridge(rnd: Random, n: Int, rough: Float): FloatArray {
        val pts = FloatArray(n)
        pts[0] = rnd.nextFloat() - 0.5f
        pts[n - 1] = rnd.nextFloat() - 0.5f
        var step = n - 1
        var scale = 1f
        while (step > 1) {
            val half = step / 2
            var i = half
            while (i < n) {
                pts[i] = (pts[i - half] + pts[i + half]) / 2 + (rnd.nextFloat() - 0.5f) * scale
                i += step
            }
            step = half
            scale *= rough
        }
        return pts
    }

    private fun ridgePath(pts: FloatArray, w: Float, h: Float, base: Float, amp: Float) = Path().apply {
        moveTo(0f, h)
        for (i in pts.indices) lineTo(w * i / (pts.size - 1), base - pts[i] * amp)
        lineTo(w, h)
        close()
    }

    // ------------------------------------------------------------ scorched edge

    /**
     * A wash of colour with a scorched, grainy edge. The light side is above a ragged line, in a frame
     * turned by [angle] about the centre; char darkens the edge and specks spray both ways across it.
     */
    private fun burn(
        c: Canvas, w: Float, h: Float, rnd: Random, angle: Float, pos: Float,
        far: Int, near: Int, char: Int, spray: Int, ember: Int? = null, amp: Float = 0.06f,
    ) {
        val l = hypot(w, h)
        val unit = w / 360f
        val y0 = (pos - 0.5f) * l
        val f = FloatArray(5) { rnd.nextFloat() * 6.28f }
        val knots = FloatArray(97) { rnd.nextFloat() - 0.5f }
        fun noise(t: Float): Float {
            val u = (t + 0.5f) * 96
            val i = u.toInt().coerceIn(0, 95)
            val k = (1 - cos((u - i) * PI.toFloat())) / 2
            return knots[i] * (1 - k) + knots[i + 1] * k
        }
        fun edge(x: Float): Float {
            val t = x / l
            return y0 + l * amp * (sin(t * 5.1f + f[0]) * 0.55f + sin(t * 11.3f + f[1]) * 0.22f +
                    sin(t * 23f + f[2]) * 0.1f + sin(t * 57f + f[3]) * 0.05f + noise(t) * 0.16f)
        }

        c.save()
        c.translate(w / 2, h / 2)
        c.rotate(angle)
        val region = Path().apply { moveTo(-l / 2, -l / 2) }
        val line = Path()
        for (i in 0..240) {
            val x = -l / 2 + l * i / 240
            region.lineTo(x, edge(x))
            if (i == 0) line.moveTo(x, edge(x)) else line.lineTo(x, edge(x))
        }
        region.lineTo(l / 2, -l / 2)
        region.close()
        c.drawPath(region, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, -l / 2, 0f, y0 + l * amp, far, near, Shader.TileMode.CLAMP)
            isDither = true
        })
        // The charred rim, soft on both sides
        c.drawPath(line, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = unit * 18
            color = char
            maskFilter = BlurMaskFilter(unit * 9, BlurMaskFilter.Blur.NORMAL)
        })
        if (ember != null) c.drawPath(line, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = unit * 16
            color = argb(45, ember)
            maskFilter = BlurMaskFilter(unit * 10, BlurMaskFilter.Blur.NORMAL)
        })

        // Grain: specks fall off with distance from the edge, char ones into the light, light ones into the dark.
        // Kept in one array with a bucket per colour and strength, then drawn bucket by bucket.
        val n = (w * h / 18).toInt()
        val extra = if (ember != null) n / 5 else 0
        val xs = FloatArray(n + extra)
        val ys = FloatArray(n + extra)
        val bucket = ByteArray(n + extra)
        for (k in 0 until n) {
            val x = -l / 2 + rnd.nextFloat() * l
            val d = -ln(1 - rnd.nextFloat()) * unit * (if (rnd.nextFloat() < 0.6f) 10 else 34)
            val intoDark = rnd.nextFloat() < 0.55f
            xs[k] = x
            ys[k] = edge(x) + if (intoDark) d else -d
            val level = min(3, (max(0f, 1 - d / (unit * 120)) * 4).toInt())
            bucket[k] = ((if (intoDark) 4 else 0) + level).toByte()
        }
        for (k in n until n + extra) { // glowing specks hugging the edge
            val x = -l / 2 + rnd.nextFloat() * l
            val d = -ln(1 - rnd.nextFloat()) * unit * 3.5f
            xs[k] = x
            ys[k] = edge(x) + if (rnd.nextFloat() < 0.5f) d else -d
            bucket[k] = (8 + min(3, (max(0f, 1 - d / (unit * 14)) * 4).toInt())).toByte()
        }
        val counts = IntArray(12)
        for (b in bucket) counts[b.toInt()]++
        val speck = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = unit * 0.7f
            strokeCap = Paint.Cap.ROUND
        }
        for (b in 0 until 12) {
            if (counts[b] == 0) continue
            val pts = FloatArray(counts[b] * 2)
            var j = 0
            for (k in bucket.indices) if (bucket[k].toInt() == b) {
                pts[j++] = xs[k]
                pts[j++] = ys[k]
            }
            val col = when (b / 4) { 0 -> char; 1 -> spray; else -> ember ?: spray }
            speck.color = argb(((b % 4 + 1) / 4f * Color.alpha(col)).toInt(), col)
            c.drawPoints(pts, speck)
        }
        c.restore()
    }

    /** Faint thin strands, like fibres in handmade paper. */
    private fun fibers(c: Canvas, w: Float, h: Float, rnd: Random, n: Int, top: Float, rgb: Int, alpha: Int) {
        val unit = w / 360f
        repeat(n) {
            val x = rnd.nextFloat() * w
            val y = h * (top + rnd.nextFloat() * (1 - top))
            val len = w * (0.08f + rnd.nextFloat() * 0.25f)
            val a = rnd.nextFloat() * 6.28f
            val path = Path().apply {
                moveTo(x, y)
                cubicTo(
                    x + cos(a) * len * 0.4f + (rnd.nextFloat() - .5f) * len * .6f, y + sin(a) * len * 0.4f,
                    x + cos(a) * len * 0.7f, y + sin(a) * len * 0.7f + (rnd.nextFloat() - .5f) * len * .6f,
                    x + cos(a) * len, y + sin(a) * len,
                )
            }
            c.drawPath(path, stroke(rgb, (alpha * (0.4f + rnd.nextFloat() * 0.6f)).toInt(), unit * (0.5f + rnd.nextFloat() * 0.7f)))
        }
    }

    // ------------------------------------------------------------ realistic scenes

    /** The moon over a calm sea, its light broken into glints on the water. */
    fun moonSea(c: Canvas, w: Float, h: Float) {
        val unit = w / 360f
        val horizon = h * 0.64f
        verticalAt(c, w, h, intArrayOf(0xFF060A16.toInt(), 0xFF0F1830.toInt(), 0xFF1C2742.toInt(), 0xFF0A1122.toInt(), 0xFF03060C.toInt()),
            floatArrayOf(0f, 0.4f, 0.64f, 0.66f, 1f))
        val mx = w * 0.68f
        val my = h * 0.44f
        val mr = w * 0.045f
        glow(c, mx, my, w * 0.9f, 0x9FB4E8, 55)
        glow(c, mx, my, w * 0.25f, 0xDDE6FF, 70)
        val rnd = Random(101)
        fineStars(c, w, h, rnd, 120, 0f, 0.6f, unit) { x, y -> min(1f, hypot(x - mx, y - my) / (w * 0.4f)) }
        // Thin clouds, lit where they pass the moon
        layer(c, 0f, h * 0.18f, w, horizon, w / 90f) { x, y ->
            val v = fbm(x / w * 3, y / h * 14, 7)
            val a = smooth(0.52f, 0.78f, v) * 120 * smooth(0.18f, 0.32f, y / h)
            val lit = exp(-((x - mx) * (x - mx) + (y - my) * (y - my)) / ((w * 0.3f) * (w * 0.3f)))
            pack(a, lerp(64f, 200f, lit), lerp(76f, 212f, lit), lerp(106f, 240f, lit))
        }
        c.drawCircle(mx, my, mr, fill(0xF4F6FF))
        // Darker seas on the moon's face
        for ((dx, dy, r, a) in listOf(Quad(-0.3f, -0.2f, 0.35f, 30), Quad(0.25f, 0.1f, 0.3f, 26), Quad(-0.05f, 0.35f, 0.25f, 22)))
            c.drawCircle(mx + dx * mr, my + dy * mr, r * mr, fill(0x8A94B0, a))
        c.drawRect(0f, horizon, w, horizon + unit * 0.8f, fill(0x8A9CC8, 60))
        // Glints on the water, wider and longer nearer the shore
        val glint = stroke(0xDDE6FF, 255, unit)
        repeat(1600) {
            val p = rnd.nextFloat().pow(1.7f)
            val y = horizon + (h - horizon) * p
            val spread = w * 0.03f + w * 0.22f * p
            val dx = rnd.gauss() * spread
            val x = mx + dx
            val len = unit * (2 + 14 * p) * (0.4f + rnd.nextFloat())
            val a = exp(-(dx / spread) * (dx / spread)) * 230
            if (a >= 8) {
                glint.color = argb(a.toInt(), 0xDDE6FF)
                glint.strokeWidth = unit * (0.4f + 1.2f * p)
                c.drawLine(x - len / 2, y, x + len / 2, y, glint)
            }
        }
        val ripple = stroke(0x6A7CA8, 255, unit)
        repeat(260) { // faint ripples elsewhere
            val p = rnd.nextFloat().pow(1.5f)
            val y = horizon + (h - horizon) * p
            val x = rnd.nextFloat() * w
            ripple.color = argb((14 + rnd.nextFloat() * 18).toInt(), 0x6A7CA8)
            ripple.strokeWidth = unit * (0.4f + p)
            c.drawLine(x, y, x + unit * (4 + 20 * p), y, ripple)
        }
    }

    private data class Quad(val a: Float, val b: Float, val c: Float, val d: Int)

    /** The Milky Way rising over a dark hill, with a town glowing far off. */
    fun milkyWay(c: Canvas, w: Float, h: Float) {
        val unit = w / 360f
        verticalAt(c, w, h, intArrayOf(0xFF03040A.toInt(), 0xFF05070F.toInt(), 0xFF0B0F18.toInt(), 0xFF141A20.toInt()),
            floatArrayOf(0f, 0.5f, 0.82f, 1f))
        val ang = (-62 * PI / 180).toFloat()
        val cx = w * 0.5f
        val cy = h * 0.52f
        val ca = cos(ang)
        val sa = sin(ang)
        val width = w * 0.22f
        fun core(v: Float) = exp(-(v / width) * (v / width))
        layer(c, 0f, 0f, w, h, w / 120f) { x, y ->
            val dx = x - cx
            val dy = y - cy
            val u = dx * ca + dy * sa
            val v = -dx * sa + dy * ca
            val base = core(v)
            if (base < 0.01f) 0 else {
                val n1 = fbm(u / w * 3, v / w * 6, 11)
                val lane = smooth(0.55f, 0.72f, fbm(u / w * 1.6f, v / w * 12, 23)) * exp(-(v / (width * 0.35f)) * (v / (width * 0.35f)))
                val inten = base * (0.45f + 0.9f * n1) * (1 - 0.6f * lane)
                val warm = smooth(0.3f, 0.7f, fbm(u / w * 1.5f, v / w * 1.5f, 41))
                pack(min(160f, inten * 150), lerp(140f, 232f, warm), lerp(166f, 210f, warm), lerp(216f, 180f, warm))
            }
        }
        val rnd = Random(103)
        fineStars(c, w, h, rnd, 2600, 0f, 0.9f, unit * 0.8f) { x, y ->
            val dx = x - cx
            val dy = y - cy
            0.15f + 0.85f * core(-dx * sa + dy * ca)
        }
        repeat(14) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h * 0.8f
            glow(c, x, y, unit * 7, Color.WHITE, 110)
            c.drawCircle(x, y, unit * 1.1f, fill(0xFFFFFF, 240))
        }
        glow(c, w * 0.85f, h * 0.92f, w * 0.7f, 0xFF8A50, 40) // a town far away
        band(c, w * 0.5f, h * 0.86f, w * 1.2f, 0.08f, 0f, 0x5A8A60, 40) // airglow
        val pts = ridge(rnd, 257, 0.55f)
        val ground = fill(0x020304)
        c.drawPath(ridgePath(pts, w, h, h * 0.88f, h * 0.035f), ground)
        repeat(9) { // a few pines on the hill
            val x = rnd.nextFloat() * w
            val i = (x / w * 256).toInt()
            val base = h * 0.88f - pts[i] * h * 0.035f + unit
            val th = h * (0.025f + rnd.nextFloat() * 0.03f)
            c.drawPath(Path().apply {
                moveTo(x, base - th)
                lineTo(x + th * 0.2f, base)
                lineTo(x - th * 0.2f, base)
                close()
            }, ground)
        }
    }

    /** Ridge after ridge fading into the haze of dusk, mist in the valleys. */
    fun mountainRange(c: Canvas, w: Float, h: Float) {
        val unit = w / 360f
        verticalAt(c, w, h, intArrayOf(0xFF070C1C.toInt(), 0xFF121C36.toInt(), 0xFF2A2E4A.toInt(), 0xFF4D4458.toInt()),
            floatArrayOf(0f, 0.35f, 0.55f, 0.66f))
        val rnd = Random(107)
        fineStars(c, w, h, rnd, 110, 0f, 0.4f, unit)
        glow(c, w * 0.3f, h * 0.64f, w * 0.9f, 0xC98A7A, 45)
        val layers = 6
        for (i in 0 until layers) {
            val t = (i / (layers - 1f)).pow(0.8f)
            val rgb = (lerp(58f, 5f, t).toInt() shl 16) or (lerp(58f, 6f, t).toInt() shl 8) or lerp(82f, 11f, t).toInt()
            val base = h * (0.56f + i * 0.075f)
            val amp = h * (0.16f - i * 0.017f)
            val pts = ridge(rnd, 257, 0.58f + i * 0.015f)
            c.drawPath(ridgePath(pts, w, h, base, amp), fill(rgb))
            if (i < layers - 1) { // mist settling in the valley in front of this ridge
                val top = base + h * 0.01f
                c.drawRect(0f, top - h * 0.03f, w, top + h * 0.09f, Paint().apply {
                    shader = LinearGradient(0f, top - h * 0.03f, 0f, top + h * 0.09f,
                        intArrayOf(argb(0, 0x6A6070), argb(60 - i * 8, 0x6A6070), argb(0, 0x6A6070)),
                        floatArrayOf(0f, 0.67f, 1f), Shader.TileMode.CLAMP)
                })
            }
        }
    }

    /** A planet seen from orbit: oceans, land, clouds, a thin blue sky at its edge and the night side. */
    fun planet(c: Canvas, w: Float, h: Float) {
        val unit = w / 360f
        c.drawColor(0xFF020205.toInt())
        val rnd = Random(109)
        fineStars(c, w, h, rnd, 260, 0f, 0.8f, unit)
        val r = w * 1.25f
        val cx = w * 0.62f
        val cy = h + w * 0.72f
        val lx = -0.85f
        val ly = -0.3f
        val lz = 0.43f
        val top = cy - r
        layer(c, 0f, top, w, h, w / 220f) { x, y ->
            val nx = (x - cx) / r
            val ny = (y - cy) / r
            val d = nx * nx + ny * ny
            if (d >= 1) 0 else {
                val nz = sqrt(1 - d)
                val shade = max(0f, nx * lx + ny * ly + nz * lz)
                // the texture stretches towards the limb, as on a sphere
                val u = nx / (nz + 0.35f)
                val v = ny / (nz + 0.35f)
                val land = smooth(0.5f, 0.56f, fbm(u * 3 + 4, v * 3, 51))
                val cloud = smooth(0.52f, 0.72f, fbm(u * 5, v * 11, 61))
                var cr = lerp(11f, 74f, land)
                var cg = lerp(36f, 85f, land)
                var cb = lerp(68f, 54f, land)
                cr = lerp(cr, 230f, cloud * 0.85f)
                cg = lerp(cg, 236f, cloud * 0.85f)
                cb = lerp(cb, 244f, cloud * 0.85f)
                val light = 0.03f + 0.75f * shade
                if (shade < 0.03f && land > 0.5f && cloud < 0.3f && hash01((x / unit).toInt(), (y / unit).toInt(), 7) < 0.06f)
                    pack(255f, 255f, 176f, 96f) // city lights on the night side
                else pack(255f, cr * light, cg * light, cb * light)
            }
        }
        // Atmosphere: a thin blue rim, then the night side swallows it
        c.drawCircle(cx, cy, r * 1.05f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, r * 1.05f,
                intArrayOf(argb(0, 0x4FC3F7), argb(0, 0x4FC3F7), argb(150, 0x81D4FA), argb(0, 0x4FC3F7)),
                floatArrayOf(0f, 0.935f, 0.952f, 1f), Shader.TileMode.CLAMP)
        })
        c.save()
        c.clipPath(Path().apply { addCircle(cx, cy, r * 1.05f, Path.Direction.CW) })
        c.drawRect(0f, cy - r * 1.05f, w, h, Paint().apply {
            shader = LinearGradient(cx + lx * r * 0.2f, cy + ly * r * 0.2f, cx - lx * r * 0.9f, cy - ly * r * 0.9f,
                argb(0, 0x020205), argb(240, 0x020205), Shader.TileMode.CLAMP)
        })
        c.restore()
        glow(c, w * 0.1f, top + h * 0.05f, w * 0.8f, 0x81D4FA, 40)
        glow(c, -w * 0.3f, h * 0.2f, w * 0.9f, 0xFFF3E0, 30) // the sun, out of frame
    }

    /** Raindrops on a window at night, the city's lights out of focus behind. */
    fun rainOnGlass(c: Canvas, w: Float, h: Float) {
        val unit = w / 360f
        vertical(c, w, h, 0xFF0B0C12.toInt(), 0xFF0C0D14.toInt(), 0xFF090A0F.toInt())
        val rnd = Random(113)
        val colors = intArrayOf(0xFFB74D, 0xFF8A65, 0xFFF3E0, 0x4DD0E1, 0xE57373, 0xFFD54F)
        repeat(70) {
            val x = rnd.nextFloat() * w
            val y = h * (0.3f + rnd.nextFloat() * 0.7f)
            glow(c, x, y, unit * (16 + rnd.nextFloat() * 50), colors[rnd.nextInt(colors.size)], 50 + rnd.nextInt(60))
        }
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(argb(200, 0x08090D), argb(90, 0x08090D), argb(40, 0x08090D)),
                null, Shader.TileMode.CLAMP)
        })
        val bent = stroke(0xDDE4F0, 70, unit)
        val shine = fill(0xFFFFFF, 200)
        val oval = RectF()
        fun drop(x: Float, y: Float, rr: Float) {
            c.drawCircle(x, y, rr, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(x - rr * 0.2f, y - rr * 0.25f, rr * 1.1f, argb(10, 0xBFC8DA), argb(45, 0x05060A), Shader.TileMode.CLAMP)
            })
            bent.strokeWidth = max(unit * 0.4f, rr * 0.18f)
            oval.set(x - rr * 0.8f, y - rr * 0.8f, x + rr * 0.8f, y + rr * 0.8f)
            c.drawArc(oval, 20f, 140f, false, bent) // light bent through the drop
            c.drawCircle(x - rr * 0.35f, y - rr * 0.4f, max(unit * 0.3f, rr * 0.18f), shine)
        }
        repeat(12) { // drops that ran down, leaving a line of tiny ones
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h * 0.7f
            val len = h * (0.05f + rnd.nextFloat() * 0.15f)
            var k = 0f
            while (k < len) {
                drop(x + sin(k / (unit * 14)) * unit * 2, y + k, unit * (0.5f + rnd.nextFloat() * 0.9f))
                k += unit * (2.5f + rnd.nextFloat() * 4)
            }
            drop(x, y + len, unit * (5 + rnd.nextFloat() * 4))
        }
        repeat(380) { drop(rnd.nextFloat() * w, rnd.nextFloat() * h, unit * (0.7f + rnd.nextFloat().pow(3) * 9)) }
    }

    /** Northern lights in curtains of rays over dark hills, mirrored faintly in a lake. */
    fun northernLights(c: Canvas, w: Float, h: Float) {
        val unit = w / 360f
        verticalAt(c, w, h, intArrayOf(0xFF02060C.toInt(), 0xFF041016.toInt(), 0xFF08161A.toInt()), floatArrayOf(0f, 0.5f, 0.72f))
        val rnd = Random(127)
        fineStars(c, w, h, rnd, 260, 0f, 0.7f, unit)
        val horizon = h * 0.70f
        val shore = h * 0.74f
        val ray = Paint(Paint.ANTI_ALIAS_FLAG)
        fun curtain(base: Float, height: Float, phase: Float, alpha: Float, mirror: Boolean = false) {
            val step = unit * 0.9f
            ray.strokeWidth = step * 1.3f
            var x = 0f
            while (x < w) {
                val t = x / w
                var yb = base + h * 0.025f * sin(t * 2.1f + phase) + h * 0.008f * sin(t * 9 + phase * 2)
                val inten = smooth(0.35f, 0.8f, fbm(t * 6, phase, phase.toInt(), 4))
                if (inten > 0.02f) {
                    var top = yb - height * (0.6f + 0.9f * fbm(t * 14, phase + 3, (phase + 5).toInt(), 3))
                    val a = alpha * inten
                    if (mirror) { // in the lake: the higher in the sky, the further down the water
                        yb = shore + (horizon - yb) * 0.45f
                        top = shore + (horizon - top) * 0.45f
                    }
                    ray.shader = LinearGradient(x, yb, x, top,
                        intArrayOf(argb(a.toInt(), 0xB9F6CA), argb((a * 0.7f).toInt(), 0x00E676), argb((a * 0.25f).toInt(), 0x1DE9B6), argb(0, 0x7C4DFF)),
                        floatArrayOf(0f, 0.12f, 0.55f, 1f), Shader.TileMode.CLAMP)
                    c.drawLine(x, yb, x, top, ray)
                }
                x += step
            }
        }
        band(c, w * 0.5f, h * 0.44f, w * 1.2f, 0.12f, -6f, 0x00C853, 30)
        curtain(h * 0.36f, h * 0.16f, 1.7f, 110f)
        curtain(h * 0.46f, h * 0.22f, 4.1f, 170f)
        band(c, w * 0.5f, horizon, w * 1.3f, 0.06f, 0f, 0x1DE9B6, 50)
        c.drawPath(ridgePath(ridge(rnd, 257, 0.55f), w, h, horizon, h * 0.07f), fill(0x020406))
        c.save()
        c.clipRect(0f, shore, w, h)
        c.drawRect(0f, shore, w, h, fill(0x020508))
        curtain(h * 0.46f, h * 0.22f, 4.1f, 70f, mirror = true)
        val ripple = stroke(0x020508, 160, unit)
        repeat(160) {
            val y = shore + (h - shore) * rnd.nextFloat().pow(1.4f)
            val x = rnd.nextFloat() * w
            ripple.strokeWidth = unit * (0.6f + rnd.nextFloat())
            c.drawLine(x, y, x + unit * (6 + rnd.nextFloat() * 30), y, ripple)
        }
        c.restore()
    }

    /** Sparks flying up from a fire, blurred by a long exposure, smoke and embers out of focus. */
    fun sparks(c: Canvas, w: Float, h: Float) {
        val unit = w / 360f
        vertical(c, w, h, 0xFF070404.toInt(), 0xFF0D0605.toInt(), 0xFF1C0904.toInt())
        glow(c, w * 0.5f, h * 1.1f, w * 1.3f, 0xFF5722, 110)
        glow(c, w * 0.2f, h * 1.0f, w * 0.7f, 0xFF9100, 70)
        layer(c, 0f, h * 0.2f, w, h, w / 70f) { x, y ->
            val v = fbm(x / w * 2.5f, y / h * 4, 71)
            pack(smooth(0.45f, 0.8f, v) * 55 * (y / h), 106f, 80f, 72f)
        }
        val rnd = Random(131)
        repeat(26) {
            val x = rnd.nextFloat() * w
            val y = h * (0.35f + rnd.nextFloat() * 0.65f)
            glow(c, x, y, unit * (10 + rnd.nextFloat() * 30), 0xFF8A3D, 40 + rnd.nextInt(50))
        }
        val streak = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        repeat(150) {
            val y = h * (1 - rnd.nextFloat().pow(1.6f) * 0.85f)
            val x = rnd.nextFloat() * w
            val len = unit * (18 + rnd.nextFloat() * 55)
            val bend = (rnd.nextFloat() - 0.3f) * len * 0.25f
            val tx = x + len * 0.18f
            val ty = y + len
            streak.strokeWidth = unit * (0.4f + rnd.nextFloat() * 0.9f)
            streak.shader = LinearGradient(tx, ty, x, y, argb(0, 0xFF6D00), argb((150 + rnd.nextFloat() * 100).toInt(), 0xFFD180), Shader.TileMode.CLAMP)
            c.drawPath(Path().apply {
                moveTo(tx, ty)
                quadTo(x + bend, y + len * 0.5f, x, y)
            }, streak)
            glow(c, x, y, unit * 2.5f, 0xFFE0B2, 110)
        }
    }

    // ------------------------------------------------------------ scorched washes

    fun scorched(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0B0E1E.toInt(), 0xFF090B18.toInt(), 0xFF05060D.toInt())
        val rnd = Random(81)
        fibers(c, w, h, rnd, 26, 0.55f, 0x5C6BC0, 70)
        burn(c, w, h, rnd, -20f, 0.36f, argb(255, 0x7682C6), argb(255, 0x4656B8), argb(190, 0x05060D), argb(150, 0x7986CB))
    }

    fun ash(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0C0A09.toInt(), 0xFF0F0C0B.toInt(), 0xFF14100E.toInt())
        burn(c, w, h, Random(83), 186f, 0.30f, argb(255, 0x5E544D), argb(255, 0x3A302B), argb(210, 0x0A0706),
            argb(120, 0x8D7B70), ember = argb(230, 0xFF8A50))
    }

    fun copper(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF06100F.toInt(), 0xFF050C0C.toInt(), 0xFF030707.toInt())
        val rnd = Random(85)
        fibers(c, w, h, rnd, 20, 0f, 0x26A69A, 50)
        burn(c, w, h, rnd, 145f, 0.40f, argb(255, 0x2C6F69), argb(255, 0x174640), argb(200, 0x020606), argb(140, 0x4DB6AC))
    }

    fun smoke(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0F0810.toInt(), 0xFF0B060C.toInt(), 0xFF060307.toInt())
        val rnd = Random(87)
        burn(c, w, h, rnd, 70f, 0.33f, argb(255, 0xB06A8E), argb(255, 0x5E2F4D), argb(200, 0x060307), argb(140, 0xC48BA8))
        fibers(c, w, h, rnd, 18, 0.5f, 0xF48FB1, 45)
    }

    fun amber(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0E0904.toInt(), 0xFF0A0703.toInt(), 0xFF050302.toInt())
        burn(c, w, h, Random(89), -38f, 0.27f, argb(255, 0x9C6B2E), argb(255, 0x6B3F12), argb(210, 0x050302),
            argb(150, 0xC08A45), ember = argb(200, 0xFFB74D))
    }

    fun storm(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0B0D10.toInt(), 0xFF090B0D.toInt(), 0xFF050607.toInt())
        val rnd = Random(91)
        fibers(c, w, h, rnd, 22, 0f, 0x90A4AE, 45)
        burn(c, w, h, rnd, 208f, 0.34f, argb(255, 0x6E7B87), argb(255, 0x3B4652), argb(210, 0x040506), argb(140, 0x9AA8B4))
    }

    // ------------------------------------------------------------ simple designs

    /** Pine ridges one behind the other, mist between them, under a pale moon. */
    fun forest(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0B1B1F.toInt(), 0xFF081416.toInt(), 0xFF030809.toInt())
        glow(c, w * 0.72f, h * 0.40f, w * 0.75f, 0x80CBC4, 55)
        c.drawCircle(w * 0.72f, h * 0.40f, w * 0.035f, fill(0xE0F2F1, 235))
        val rnd = Random(31)
        val unit = w / 360f
        val layers = intArrayOf(0x16302E, 0x10241F, 0x0A1815, 0x040B0A)
        for (i in layers.indices) {
            val base = h * (0.60f + i * 0.1f)
            band(c, w * 0.5f, base - h * 0.02f, w * 1.3f, 0.08f, 0f, 0x80CBC4, 26)
            val p = fill(layers[i])
            var x = -unit * 10
            while (x < w + unit * 10) {
                val th = h * (0.07f + rnd.nextFloat() * 0.06f) * (1 + i * 0.18f)
                val tw = th * (0.36f + rnd.nextFloat() * 0.08f)
                val top = base - th
                val path = Path()
                for (k in 0..2) { // three tiers of branches
                    val ty = top + th * k * 0.26f
                    val bw = tw * (0.5f + k * 0.25f)
                    path.moveTo(x, ty)
                    path.lineTo(x + bw / 2, ty + th * 0.42f)
                    path.lineTo(x - bw / 2, ty + th * 0.42f)
                    path.close()
                }
                c.drawPath(path, p)
                c.drawRect(x - unit * 1.5f, base - th * 0.2f, x + unit * 1.5f, h, p)
                x += tw * (0.55f + rnd.nextFloat() * 0.5f)
            }
            c.drawRect(0f, base - unit, w, h, p)
        }
    }

    /** Contour lines of a hill, as on a walking map. */
    fun contour(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF10141A.toInt(), 0xFF0B0E13.toInt(), 0xFF06080B.toInt())
        val cx = w * 0.78f
        val cy = h * 0.74f
        glow(c, cx, cy, w * 0.8f, 0x4DB6AC, 30)
        val unit = w / 360f
        for (k in 1 until 30) {
            val r = w * 0.045f * k
            val path = Path()
            for (s in 0..180) {
                val t = 2 * PI.toFloat() * s / 180
                val rr = r * (1 + 0.10f * sin(3 * t + k * 0.21f) + 0.06f * sin(5 * t - k * 0.13f) + 0.03f * sin(9 * t + k * 0.4f))
                val x = cx + rr * cos(t)
                val y = cy + rr * sin(t) * 0.85f
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            val major = k % 5 == 0
            c.drawPath(path, stroke(0x80CBC4, if (major) 70 else 34, unit * if (major) 1.3f else 0.8f))
        }
    }

    /** A large crescent moon among stars and thin cloud. */
    fun moon(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF070A18.toInt(), 0xFF0A0E22.toInt(), 0xFF04050C.toInt())
        val rnd = Random(41)
        val unit = w / 360f
        softStars(c, w, h, rnd, 120, 0f, 1f, unit)
        val cx = w * 0.66f
        val cy = h * 0.62f
        val r = w * 0.2f
        glow(c, cx, cy, r * 3, 0x9FA8DA, 60)
        val crescent = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
        crescent.op(Path().apply { addCircle(cx + r * 0.42f, cy - r * 0.22f, r * 0.9f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
        c.drawPath(crescent, fill(0xE8EAF6, 240))
        band(c, w * 0.35f, h * 0.70f, w * 1.1f, 0.05f, -4f, 0x5C6BC0, 50)
        band(c, w * 0.8f, h * 0.80f, w * 0.9f, 0.05f, -4f, 0x3949AB, 45)
    }

    /** A striped sun setting behind a glowing grid. */
    fun sunset(c: Canvas, w: Float, h: Float) {
        val horizon = h * 0.74f
        vertical(c, w, h, 0xFF0A0614.toInt(), 0xFF150A22.toInt(), 0xFF2A0E26.toInt())
        val cx = w * 0.5f
        val r = w * 0.3f
        glow(c, cx, horizon, w * 0.95f, 0xFF6E40, 70)
        val sun = Path().apply { addCircle(cx, horizon, r, Path.Direction.CW) }
        sun.op(Path().apply { addRect(0f, 0f, w, horizon, Path.Direction.CW) }, Path.Op.INTERSECT)
        val cuts = Path()
        for (i in 0 until 6) { // ever wider gaps towards the horizon
            val y = horizon - r * (0.62f - i * 0.12f)
            cuts.addRect(cx - r, y, cx + r, y + r * (0.025f + i * 0.012f), Path.Direction.CW)
        }
        sun.op(cuts, Path.Op.DIFFERENCE)
        c.drawPath(sun, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, horizon - r, 0f, horizon, argb(235, 0xFFB74D), argb(235, 0xD81B60), Shader.TileMode.CLAMP)
        })
        c.drawRect(0f, horizon, w, h, fill(0x08040E))
        val unit = w / 360f
        val line = stroke(0xFF4081, 70, unit * 0.9f)
        for (i in 1 until 12) { // receding rows
            val y = horizon + (h - horizon) * (i / 11f).pow(1.9f)
            c.drawLine(0f, y, w, y, line)
        }
        for (i in -10..10) c.drawLine(cx, horizon, cx + i * w * 0.16f, h, line) // rays to the vanishing point
        glow(c, cx, horizon, w * 0.6f, 0xFF4081, 40)
    }

    /** Honeycomb outlines in amber, brighter towards one corner. */
    fun honeycomb(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF121110.toInt(), 0xFF0C0B0A.toInt(), 0xFF070606.toInt())
        val size = w / 13
        val unit = w / 360f
        val dx = size * sqrt(3f)
        val outline = stroke(0xFFB300, 255, unit)
        var row = 0
        var y = 0f
        while (y < h + size) {
            var x = if (row % 2 == 1) dx / 2 else 0f
            while (x < w + size) {
                val d = hypot(x - w * 0.1f, y - h) / hypot(w, h)
                outline.color = argb(max(18, (120 * (1 - d).pow(2.2f)).toInt()), 0xFFB300)
                val path = Path()
                for (k in 0 until 6) {
                    val ang = PI.toFloat() / 3 * k + PI.toFloat() / 6
                    val px = x + size * 0.92f * cos(ang)
                    val py = y + size * 0.92f * sin(ang)
                    if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                c.drawPath(path, outline)
                x += dx
            }
            y += size * 1.5f
            row++
        }
        glow(c, w * 0.1f, h * 0.98f, w * 0.9f, 0xFF8F00, 45)
    }

    /** Soft round lights out of focus. */
    fun lights(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF09090F.toInt(), 0xFF0B0A12.toInt(), 0xFF07060B.toInt())
        val rnd = Random(53)
        val colors = intArrayOf(0xFFB74D, 0xF06292, 0x4DD0E1, 0x7986CB, 0xFF8A65)
        val unit = w / 360f
        repeat(34) {
            val x = rnd.nextFloat() * w
            val y = h * (0.45f + rnd.nextFloat() * 0.55f)
            val r = unit * (14 + rnd.nextFloat() * 46)
            val col = colors[rnd.nextInt(colors.size)]
            if (rnd.nextFloat() < 0.55f) glow(c, x, y, r * 1.6f, col, 60 + rnd.nextInt(50))
            else {
                c.drawCircle(x, y, r, fill(col, 22 + rnd.nextInt(26)))
                c.drawCircle(x, y, r, stroke(col, 40 + rnd.nextInt(30), unit * 0.8f))
            }
        }
    }

    /** A spiral galaxy, tilted, its core warm and its arms blue. */
    fun galaxy(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF040409.toInt(), 0xFF050510.toInt(), 0xFF020206.toInt())
        val rnd = Random(61)
        val unit = w / 360f
        softStars(c, w, h, rnd, 90, 0f, 1f, unit)
        val cx = w * 0.58f
        val cy = h * 0.68f
        glow(c, cx, cy, w * 0.9f, 0x5C6BC0, 55)
        c.save()
        c.translate(cx, cy)
        c.rotate(-24f)
        c.scale(1f, 0.5f)
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        for (arm in 0..1) repeat(700) {
            val t = rnd.nextFloat().pow(0.8f)
            val ang = arm * PI.toFloat() + t * 3.4f * PI.toFloat()
            val rad = w * 0.05f + t * w * 0.55f
            val jitter = w * 0.06f * (1 - t * 0.5f)
            val x = rad * cos(ang) + (rnd.nextFloat() - 0.5f) * jitter
            val y = rad * sin(ang) + (rnd.nextFloat() - 0.5f) * jitter
            val col = if (rnd.nextFloat() < (1 - t) * 0.8f) 0xFFE0B2 else 0x90CAF9
            dot.color = argb((60 + rnd.nextFloat() * 150).toInt(), col)
            c.drawCircle(x, y, unit * (0.5f + rnd.nextFloat() * 1.1f), dot)
        }
        glow(c, 0f, 0f, w * 0.22f, 0xFFE0B2, 150)
        c.restore()
    }

    /** Deep green with soft emerald light. */
    fun emerald(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF03130F.toInt(), 0xFF020C0A.toInt(), 0xFF010605.toInt())
        glow(c, w * 0.92f, h * 0.12f, w * 1.1f, 0x00897B, 100)
        glow(c, w * 0.05f, h * 0.75f, w * 1.0f, 0x2E7D32, 80)
        glow(c, w * 0.6f, h * 1.0f, w * 0.8f, 0x00BFA5, 60)
    }

    /** A sound wave in bars, violet to cyan. */
    fun wave(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0A0A10.toInt(), 0xFF09090F.toInt(), 0xFF050508.toInt())
        val cy = h * 0.72f
        val unit = w / 360f
        glow(c, w * 0.5f, cy, w * 0.8f, 0x7C4DFF, 45)
        val n = 46
        val gap = w / n
        val bar = stroke(0xFFFFFF, 190, gap * 0.42f)
        for (i in 0 until n) {
            val t = (i + 0.5f) / n
            val env = exp(-((t - 0.5f) * (t - 0.5f)) / 0.06f)
            val amp = max(h * 0.11f * env * (0.35f + 0.65f * abs(sin(t * 19 + 1.3f) * cos(t * 7))), unit * 2)
            val rgb = (lerp(124f, 24f, t).toInt() shl 16) or (lerp(77f, 255f, t).toInt() shl 8) or 0xFF
            bar.color = argb(190, rgb)
            val x = gap * (i + 0.5f)
            c.drawLine(x, cy - amp, x, cy + amp, bar)
        }
    }

    /** Shooting stars across a deep blue sky. */
    fun meteors(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF050816.toInt(), 0xFF070B1E.toInt(), 0xFF03040B.toInt())
        val rnd = Random(71)
        val unit = w / 360f
        softStars(c, w, h, rnd, 160, 0f, 1f, unit)
        val ang = (124 * PI / 180).toFloat()
        val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        repeat(9) {
            val x = w * (0.1f + rnd.nextFloat())
            val y = h * (0.3f + rnd.nextFloat() * 0.6f)
            val len = w * (0.18f + rnd.nextFloat() * 0.3f)
            val tx = x - cos(ang) * len
            val ty = y - sin(ang) * len
            trail.strokeWidth = unit * (0.8f + rnd.nextFloat())
            trail.shader = LinearGradient(tx, ty, x, y, argb(0, 0xB3E5FC), argb(220, 0xE1F5FE), Shader.TileMode.CLAMP)
            c.drawLine(tx, ty, x, y, trail)
            glow(c, x, y, unit * 6, 0xE1F5FE, 120)
        }
    }

    /** Two fine looping curves, like a spirograph drawing. */
    fun rosette(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0D0A14.toInt(), 0xFF0A0810.toInt(), 0xFF050408.toInt())
        val cx = w * 0.5f
        val cy = h * 0.7f
        glow(c, cx, cy, w * 0.7f, 0xAB47BC, 40)
        val unit = w / 360f
        for (spec in listOf(floatArrayOf(7f, 3f, 4.2f, 0.064f), floatArrayOf(11f, 4f, 3.0f, 0.04f))) {
            val bigR = spec[0]
            val r = spec[1]
            val d = spec[2]
            val scale = spec[3]
            val first = bigR == 7f
            val path = Path()
            val steps = 2400
            for (s in 0..steps) {
                val t = 2 * PI.toFloat() * r * s / steps // closes after r turns
                val x = cx + ((bigR - r) * cos(t) + d * cos((bigR - r) / r * t)) * w * scale
                val y = cy + ((bigR - r) * sin(t) - d * sin((bigR - r) / r * t)) * w * scale
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            c.drawPath(path, stroke(if (first) 0xCE93D8 else 0x80DEEA, if (first) 70 else 45, unit * 0.8f))
        }
    }

    /** Silk: many fine curves together, like a fold of fabric catching the light. */
    fun silk(c: Canvas, w: Float, h: Float) {
        vertical(c, w, h, 0xFF0C0812.toInt(), 0xFF0A0710.toInt(), 0xFF050308.toInt())
        val unit = w / 360f
        glow(c, w * 0.3f, h * 0.75f, w * 0.9f, 0xEC407A, 40)
        val n = 70
        for (i in 0 until n) {
            val t = i / (n - 1f)
            val path = Path().apply {
                moveTo(-w * 0.1f, h * (0.55f + t * 0.12f))
                cubicTo(w * 0.3f, h * (0.35f + t * 0.30f), w * 0.65f, h * (0.95f - t * 0.25f), w * 1.1f, h * (0.62f + t * 0.2f))
            }
            c.drawPath(path, stroke(if (t < 0.5f) 0xF48FB1 else 0xB39DDB, (18 + 40 * sin(t * PI.toFloat())).toInt(), unit * 0.9f))
        }
    }
}
