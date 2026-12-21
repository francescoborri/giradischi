package dev.mediawidget

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import kotlin.random.Random

/**
 * Turns an album cover into the widget background: zoomed in, lightly blurred,
 * darkened (more for bright covers), with a vignette and fine film grain.
 */
object BackgroundRenderer {

    const val WIDTH = 720
    const val HEIGHT = 330
    private const val SMALL_W = 180
    private const val SMALL_H = 82
    private const val ZOOM = 1.12f

    class Result(val bitmap: Bitmap, val accent: Int)

    fun render(cover: Bitmap): Result {
        val src = if (cover.config == Bitmap.Config.HARDWARE) {
            cover.copy(Bitmap.Config.ARGB_8888, false)
        } else cover

        // Center crop to the widget aspect ratio, zoomed in a little, at low resolution:
        // blurring a small image and scaling it up is cheap and looks smooth.
        val aspect = WIDTH.toFloat() / HEIGHT
        var cw = src.width.toFloat()
        var ch = cw / aspect
        if (ch > src.height) {
            ch = src.height.toFloat(); cw = ch * aspect
        }
        cw /= ZOOM; ch /= ZOOM
        val left = ((src.width - cw) / 2).toInt()
        val top = ((src.height - ch) / 2).toInt()
        val small = Bitmap.createBitmap(SMALL_W, SMALL_H, Bitmap.Config.ARGB_8888)
        Canvas(small).drawBitmap(
            src,
            Rect(left, top, left + cw.toInt(), top + ch.toInt()),
            Rect(0, 0, SMALL_W, SMALL_H),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )

        val px = IntArray(SMALL_W * SMALL_H)
        small.getPixels(px, 0, SMALL_W, 0, 0, SMALL_W, SMALL_H)
        val (avgColor, luminance) = averages(px)
        repeat(3) { boxBlur(px, SMALL_W, SMALL_H, 2) }
        small.setPixels(px, 0, SMALL_W, 0, 0, SMALL_W, SMALL_H)

        val out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Brightness adapts to the cover so white text stays readable on light covers.
        val bright = (0.82f - (luminance - 0.45f).coerceAtLeast(0f) * 0.8f).coerceIn(0.45f, 0.85f)
        val cm = ColorMatrix().apply { setSaturation(1.1f) }
        cm.postConcat(ColorMatrix().apply { setScale(bright, bright, bright, 1f) })
        canvas.drawBitmap(small, null, Rect(0, 0, WIDTH, HEIGHT), Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        })

        // Vignette, centred a bit right of the middle: darker on the left where the text is.
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply {
            shader = RadialGradient(
                WIDTH * 0.62f, HEIGHT * 0.4f, WIDTH * 0.62f,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(150, 0, 0, 0)),
                floatArrayOf(0f, 0.3f, 1f),
                Shader.TileMode.CLAMP,
            )
        })

        // Film grain.
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint().apply {
            shader = BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            blendMode = BlendMode.OVERLAY
            alpha = 46
        })

        return Result(out, accentFrom(avgColor))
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

    private fun averages(px: IntArray): Pair<Int, Float> {
        var r = 0L; var g = 0L; var b = 0L; var lum = 0.0
        for (c in px) {
            val cr = Color.red(c); val cg = Color.green(c); val cb = Color.blue(c)
            r += cr; g += cg; b += cb
            lum += (0.2126 * cr + 0.7152 * cg + 0.0722 * cb) / 255.0
        }
        val n = px.size
        return Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt()) to (lum / n).toFloat()
    }

    /** A dark tone of the cover's average colour, for the icon on the white play button. */
    private fun accentFrom(avg: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(avg, hsv)
        hsv[1] = (hsv[1] * 1.2f).coerceAtMost(0.8f)
        hsv[2] = 0.25f
        return Color.HSVToColor(hsv)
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
