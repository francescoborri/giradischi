package io.github.francescoborri.giradischi

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import io.github.francescoborri.giradischi.Settings.Background
import kotlin.random.Random

/** Draws the widget background, the cover tile and the disc from an album cover. */
object BackgroundRenderer {

    const val WIDTH = 720
    const val HEIGHT = 330

    /** Background for a style; null for [Background.SYSTEM], which uses system colours. */
    fun render(cover: Bitmap, style: Background): Bitmap? = when (style) {
        Background.BLURRED -> blurred(soft(cover))
        Background.SIDE_FADE -> sideFade(soft(cover))
        Background.FILM -> film(soft(cover))
        Background.SOLID -> solid(soft(cover))
        Background.SYSTEM -> null
    }

    /** Dark tone of the cover's average colour, for the icon on the white play button. */
    fun accent(cover: Bitmap): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(stats(soft(cover)).avg, hsv)
        hsv[1] = (hsv[1] * 1.2f).coerceAtMost(0.8f)
        hsv[2] = 0.25f
        return Color.HSVToColor(hsv)
    }

    /** Black-and-white, darker copy: "nothing is playing". */
    fun dim(src: Bitmap, brightness: Float = 0.62f): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val cm = ColorMatrix().apply { setSaturation(0f) }
        cm.postConcat(ColorMatrix().apply { setScale(brightness, brightness, brightness, 1f) })
        Canvas(out).drawBitmap(soft(src), 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        })
        return out
    }

    /** Square, sharp cover for the "Cover" style; corners are rounded by the layout. */
    fun tile(cover: Bitmap): Bitmap = crop(soft(cover), 360, 360, 1f)

    /**
     * The "Disc" style: a round cover with a spindle hole, bleeding off the right edge,
     * drawn on a transparent canvas the size of the widget.
     */
    fun disc(cover: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val r = HEIGHT * 0.6f
        val cx = WIDTH * 0.845f
        val cy = HEIGHT / 2f
        c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            setShadowLayer(34f, 0f, 8f, Color.argb(120, 0, 0, 0))
        })
        val art = crop(soft(cover), (2 * r).toInt(), (2 * r).toInt(), 1f)
        c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setTranslate(cx - r, cy - r) })
            }
        })
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        ring.strokeWidth = 2f; ring.color = Color.argb(40, 255, 255, 255)
        c.drawCircle(cx, cy, r - 1f, ring)
        ring.strokeWidth = 7f; ring.color = Color.argb(64, 255, 255, 255)
        c.drawCircle(cx, cy, 21f, ring)
        c.drawCircle(cx, cy, 17f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1B1B1B.toInt() })
        return out
    }

    // --- styles ---

    /** A: strong blur, dark, darker at the bottom. The cover is not recognisable. */
    private fun blurred(src: Bitmap): Bitmap {
        val st = stats(src)
        val small = crop(src, 120, 55, 1.3f)
        blur(small, 3)
        val bright = (0.6f - (st.luminance - 0.45f).coerceAtLeast(0f) * 0.6f).coerceIn(0.35f, 0.6f)
        val out = upscale(small, bright, 1.2f)
        Canvas(out).drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply {
            shader = LinearGradient(
                0f, HEIGHT * 0.35f, 0f, HEIGHT.toFloat(),
                Color.TRANSPARENT, Color.argb(115, 0, 0, 0), Shader.TileMode.CLAMP,
            )
        })
        return out
    }

    /** B: sharp cover on the right fading into its dominant colour on the left, under the text. */
    private fun sideFade(src: Bitmap): Bitmap {
        val st = stats(src)
        val base = tone(st.avg, value = 0.24f, minSat = 0.15f, maxSat = 0.7f)
        val out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(base)

        val rw = (WIDTH * 0.64f).toInt()
        val art = crop(src, rw, HEIGHT, 1f)
        Canvas(art).drawRect(0f, 0f, rw.toFloat(), HEIGHT.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, rw * 0.6f, 0f, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        })
        val bright = (0.9f - (st.luminance - 0.5f).coerceAtLeast(0f) * 0.5f).coerceIn(0.6f, 0.9f)
        c.drawBitmap(art, (WIDTH - rw).toFloat(), 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(bright, bright, bright, 1f) })
        })
        c.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply {
            shader = LinearGradient(
                0f, 0f, WIDTH * 0.6f, 0f,
                Color.argb(140, Color.red(base), Color.green(base), Color.blue(base)), Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        })
        return out
    }

    /** D: light blur, vignette and film grain. The cover shows, like a photo. */
    private fun film(src: Bitmap): Bitmap {
        val st = stats(src)
        val small = crop(src, 180, 82, 1.12f)
        blur(small, 2)
        // Brightness adapts to the cover so white text stays readable on light covers.
        val bright = (0.82f - (st.luminance - 0.45f).coerceAtLeast(0f) * 0.8f).coerceIn(0.45f, 0.85f)
        val out = upscale(small, bright, 1.1f)
        val canvas = Canvas(out)
        // Vignette, centred a bit right of the middle: darker on the left where the text is.
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply {
            shader = RadialGradient(
                WIDTH * 0.62f, HEIGHT * 0.4f, WIDTH * 0.62f,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(150, 0, 0, 0)),
                floatArrayOf(0f, 0.3f, 1f),
                Shader.TileMode.CLAMP,
            )
        })
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply {
            shader = BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            blendMode = BlendMode.OVERLAY
            alpha = 46
        })
        return out
    }

    /** E: the cover's dominant colour, nothing else. */
    private fun solid(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        out.eraseColor(tone(stats(src).avg, value = 0.3f, minSat = 0.2f, maxSat = 0.6f))
        return out
    }

    // --- helpers ---

    private class Stats(val avg: Int, val luminance: Float)

    private fun soft(b: Bitmap): Bitmap =
        if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b

    private fun stats(src: Bitmap): Stats {
        val s = Bitmap.createScaledBitmap(src, 24, 24, true)
        val px = IntArray(24 * 24)
        s.getPixels(px, 0, 24, 0, 0, 24, 24)
        var r = 0L; var g = 0L; var b = 0L; var lum = 0.0
        for (c in px) {
            val cr = Color.red(c); val cg = Color.green(c); val cb = Color.blue(c)
            r += cr; g += cg; b += cb
            lum += (0.2126 * cr + 0.7152 * cg + 0.0722 * cb) / 255.0
        }
        val n = px.size
        return Stats(Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt()), (lum / n).toFloat())
    }

    private fun tone(color: Int, value: Float, minSat: Float, maxSat: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[1] = (hsv[1] * 1.1f).coerceIn(minSat, maxSat)
        hsv[2] = value
        return Color.HSVToColor(hsv)
    }

    /** Centre crop of [src] to w×h, zoomed in by [zoom], into a new mutable bitmap. */
    private fun crop(src: Bitmap, w: Int, h: Int, zoom: Float): Bitmap {
        val aspect = w.toFloat() / h
        var cw = src.width.toFloat()
        var ch = cw / aspect
        if (ch > src.height) {
            ch = src.height.toFloat(); cw = ch * aspect
        }
        cw /= zoom; ch /= zoom
        val left = ((src.width - cw) / 2).toInt()
        val top = ((src.height - ch) / 2).toInt()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(
            src,
            Rect(left, top, left + cw.toInt(), top + ch.toInt()),
            Rect(0, 0, w, h),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        return out
    }

    private fun upscale(small: Bitmap, brightness: Float, saturation: Float): Bitmap {
        val out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val cm = ColorMatrix().apply { setSaturation(saturation) }
        cm.postConcat(ColorMatrix().apply { setScale(brightness, brightness, brightness, 1f) })
        Canvas(out).drawBitmap(small, null, Rect(0, 0, WIDTH, HEIGHT), Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        })
        return out
    }

    private val grain: Bitmap by lazy {
        val size = 96
        val rnd = Random(7)
        val p = IntArray(size * size) {
            val v = rnd.nextInt(256)
            Color.rgb(v, v, v)
        }
        Bitmap.createBitmap(p, size, size, Bitmap.Config.ARGB_8888)
    }

    /** Three box-blur passes of radius [r], in place. Blurring a small image and scaling it up is cheap. */
    private fun blur(b: Bitmap, r: Int) {
        val w = b.width; val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        repeat(3) { boxBlur(px, w, h, r) }
        b.setPixels(px, 0, w, 0, 0, w, h)
    }

    /** One separable box-blur pass, edges clamped. */
    private fun boxBlur(px: IntArray, w: Int, h: Int, r: Int) {
        val tmp = IntArray(px.size)
        val div = 2 * r + 1
        for (y in 0 until h) {
            for (x in 0 until w) {
                var a = 0; var rr = 0; var gg = 0; var bb = 0
                for (k in -r..r) {
                    val c = px[y * w + (x + k).coerceIn(0, w - 1)]
                    a += c ushr 24; rr += (c shr 16) and 0xff; gg += (c shr 8) and 0xff; bb += c and 0xff
                }
                tmp[y * w + x] = ((a / div) shl 24) or ((rr / div) shl 16) or ((gg / div) shl 8) or (bb / div)
            }
        }
        for (y in 0 until h) {
            for (x in 0 until w) {
                var a = 0; var rr = 0; var gg = 0; var bb = 0
                for (k in -r..r) {
                    val c = tmp[(y + k).coerceIn(0, h - 1) * w + x]
                    a += c ushr 24; rr += (c shr 16) and 0xff; gg += (c shr 8) and 0xff; bb += c and 0xff
                }
                px[y * w + x] = ((a / div) shl 24) or ((rr / div) shl 16) or ((gg / div) shl 8) or (bb / div)
            }
        }
    }
}
