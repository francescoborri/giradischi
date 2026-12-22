package io.github.francescoborri.giradischi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import io.github.francescoborri.giradischi.DevTools.Forced
import io.github.francescoborri.giradischi.Settings.Font
import io.github.francescoborri.giradischi.Settings.Layout
import io.github.francescoborri.giradischi.Settings.TextSize
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Dev build only: a layout report, so the widget can be checked without screenshots.
 *
 * Draws the widget off screen, at the real widget's size, for every style, font, text size and test
 * state, and writes to logcat (tag GiradischiReport) how many lines title and artist take, whether
 * they are cut, and whether any view overlaps another, leaves the widget or has its text clipped.
 * Started from adb only (it needs the DUMP permission, which the shell has): see tools/layout-report.sh.
 *
 * Extras, all optional, comma-separated: layout, font, size (S/M/L), state (sample, long_title,
 * long_video, resume, empty, no_access; or real, what really plays, only when named), w/h (dp, default the real widget's size), small (true: the
 * small widget), all (true: every combination, not only those with problems), detail (one
 * combination, e.g. "big_play/poster/L/long_title": every view with its bounds), png (true: also
 * save each combination as an image in the app's cache, report/<name>.png, to pull with adb).
 */
class DevReport : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        val pending = goAsync()
        // On the main thread, like a real widget host; in steps, so the app stays responsive.
        Handler(Looper.getMainLooper()).post {
            try {
                run(ctx, intent)
            } catch (e: Exception) {
                Log.e(TAG, "Report failed", e)
                Log.i(TAG, "REPORT FAILED")
            } finally {
                pending.finish()
            }
        }
    }

    private class Combo(val layout: Layout, val font: Font, val size: TextSize, val state: String, val large: Boolean) {
        val name get() = if (large) "${layout.key}/${font.key}/${size.short()}/$state" else "small/$state"
    }

    private fun run(ctx: Context, intent: Intent) {
        fun list(key: String) = intent.getStringExtra(key)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
        val real = WidgetUpdater.previewSize(ctx)
        val small = intent.getStringExtra("small") == "true"
        val wDp = intent.getStringExtra("w")?.toFloatOrNull() ?: real.width
        val hDp = intent.getStringExtra("h")?.toFloatOrNull() ?: if (small) SMALL_H else real.height
        val showAll = intent.getStringExtra("all") == "true"
        val detail = intent.getStringExtra("detail")
        val png = intent.getStringExtra("png") == "true"
        val dir = java.io.File(ctx.cacheDir, "report").apply { deleteRecursively(); if (png) mkdirs() }

        val layouts = list("layout")?.mapNotNull { k -> Layout.entries.firstOrNull { it.key == k } } ?: Layout.entries
        val fonts = list("font")?.mapNotNull { k -> Font.entries.firstOrNull { it.key == k } } ?: Font.entries
        val sizes = list("size")?.mapNotNull { k -> TextSize.entries.firstOrNull { it.short() == k.uppercase() } } ?: TextSize.entries
        val states = list("state") ?: STATES.keys.toList()

        val combos = (if (small) states.map { Combo(Layout.BIG_PLAY, Font.NORMAL, TextSize.MEDIUM, it, false) }
        else layouts.flatMap { l -> fonts.flatMap { f -> sizes.flatMap { z -> states.map { Combo(l, f, z, it, true) } } } })
            .filter { detail == null || it.name == detail }

        Log.i(TAG, "REPORT start: ${combos.size} combinations at ${wDp.fmt()}×${hDp.fmt()} dp")
        var bad = 0
        for (c in combos) {
            // null is the screenshot sample, so look the name up rather than the value
            val s = when {
                c.state == "real" -> WidgetUpdater.realState(ctx)
                c.state in STATES -> DevTools.testState(ctx, STATES[c.state]) ?: continue
                else -> continue
            }
            val theme = Settings.Theme(Settings.DEFAULT, null, c.layout, Settings.Background.FILM, c.font, c.size)
            val root = render(ctx, WidgetUpdater.views(ctx, s, theme, c.large), wDp, hDp)
            val r = check(ctx, root, c)
            if (r.problems.isNotEmpty()) bad++
            if (detail != null) dump(ctx, root)
            if (png) save(root, java.io.File(dir, c.name.replace('/', '_') + ".png"))
            if (showAll || detail != null || r.problems.isNotEmpty()) {
                Log.i(TAG, "${c.name}  ${r.texts}  margins=${r.margins}  " + (if (r.problems.isEmpty()) "OK" else "PROBLEMS: " + r.problems.joinToString("; ")))
            }
        }
        Log.i(TAG, "REPORT done: ${combos.size} combinations, $bad with problems")
    }

    /** Lays the widget out off screen at [wDp]×[hDp], as the launcher would. */
    private fun render(ctx: Context, rv: android.widget.RemoteViews, wDp: Float, hDp: Float): View {
        val d = ctx.resources.displayMetrics.density
        val w = (wDp * d).roundToInt(); val h = (hDp * d).roundToInt()
        val host = FrameLayout(ctx)
        val v = rv.apply(ctx, host)
        host.addView(v, FrameLayout.LayoutParams(w, h))
        host.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        host.layout(0, 0, w, h)
        return v
    }

    private class Result(val texts: String, val margins: String, val problems: List<String>)

    private fun check(ctx: Context, root: View, c: Combo): Result {
        val d = ctx.resources.displayMetrics.density
        val bounds = Rect(0, 0, root.width, root.height)
        val leaves = leaves(root).filter { it.id != View.NO_ID && it.id != R.id.bg_image }
        val problems = mutableListOf<String>()
        fun name(v: View) = runCatching { ctx.resources.getResourceEntryName(v.id) }.getOrDefault("?")
        fun rect(v: View) = Rect().also { v.getDrawingRect(it); (root as ViewGroup).offsetDescendantRectToMyCoords(v, it) }

        // Disc: the record leaves the right edge on purpose, and the controls sit on it.
        val content = leaves.filter { it.id != R.id.cover }
        for (v in leaves) {
            if (v.id == R.id.cover && c.layout == Layout.DISC) continue
            val r = rect(v)
            if (!bounds.contains(r)) problems += "outside(${name(v)} by ${outside(bounds, r, d)})"
        }
        for (i in content.indices) for (j in i + 1 until content.size) {
            val a = rect(content[i]); val b = rect(content[j])
            val x = Rect()
            if (x.setIntersect(a, b) && x.width() > d && x.height() > d) {
                problems += "overlap(${name(content[i])}×${name(content[j])} ${(x.width() / d).fmt()}×${(x.height() / d).fmt()}dp)"
            }
        }
        // Text: lines taken, cut with an ellipsis, or clipped because the view is too short.
        val texts = mutableListOf<String>()
        for (v in content.filterIsInstance<TextView>()) {
            val lay = v.layout ?: continue
            val lines = v.lineCount
            val cut = lines > 0 && lay.getEllipsisCount(lines - 1) > 0
            val need = lay.height + v.compoundPaddingTop + v.compoundPaddingBottom
            if (need > v.height + 1) problems += "clipped(${name(v)} needs ${(need / d).fmt()}dp, has ${(v.height / d).fmt()}dp)"
            val n = name(v)
            if (n.startsWith("title") || n.startsWith("artist")) {
                texts += "$n=${lines}L${if (cut) "…" else ""}"
                // The sample's short texts must never be cut.
                if (cut && c.state == "sample") problems += "cut($n)"
            }
        }
        // Distance of the content from each edge, in dp (left, top, right, bottom).
        val all = content.map { rect(it) }
        val m = if (all.isEmpty()) "-" else listOf(
            all.minOf { it.left }, all.minOf { it.top }, bounds.right - all.maxOf { it.right }, bounds.bottom - all.maxOf { it.bottom },
        ).joinToString(",") { (it / d).fmt() }
        return Result(texts.joinToString(" "), m, problems)
    }

    /** The widget as drawn, for looking at it rather than measuring it. */
    private fun save(root: View, file: java.io.File) {
        val b = android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(b))
        file.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    /** Every view of one combination with its bounds in dp, for measuring. */
    private fun dump(ctx: Context, root: View) {
        val d = ctx.resources.displayMetrics.density
        for (v in leaves(root)) {
            val name = if (v.id == View.NO_ID) "(no id)" else runCatching { ctx.resources.getResourceEntryName(v.id) }.getOrDefault("?")
            val r = Rect().also { v.getDrawingRect(it); (root as ViewGroup).offsetDescendantRectToMyCoords(v, it) }
            val extra = if (v is TextView) "  \"${v.text}\" ${(v.textSize / ctx.resources.displayMetrics.scaledDensity).fmt()}sp ${v.lineCount}L" else ""
            Log.i(TAG, "  $name  x=${(r.left / d).fmt()} y=${(r.top / d).fmt()} w=${(r.width() / d).fmt()} h=${(r.height() / d).fmt()}$extra")
        }
    }

    /** Views without children that are shown, i.e. not gone or invisible along the way. */
    private fun leaves(v: View): List<View> {
        if (v.visibility != View.VISIBLE || v.width == 0 || v.height == 0) return emptyList()
        if (v is ViewGroup && v.childCount > 0) return (0 until v.childCount).flatMap { leaves(v.getChildAt(it)) }
        return listOf(v)
    }

    private fun outside(b: Rect, r: Rect, d: Float): String {
        val o = max(max(b.left - r.left, r.right - b.right), max(b.top - r.top, r.bottom - b.bottom))
        return "${(o / d).fmt()}dp"
    }

    private fun Float.fmt(): String = if (this == this.roundToInt().toFloat()) roundToInt().toString() else "%.1f".format(java.util.Locale.ROOT, this)

    companion object {
        const val TAG = "GiradischiReport"
        /** A typical one-row widget on the Home screen, for the small layout. */
        private const val SMALL_H = 90f
        private val STATES = linkedMapOf(
            "sample" to null as Forced?,
            "long_title" to Forced.LONG_TITLE,
            "long_video" to Forced.LONG_VIDEO,
            "resume" to Forced.RESUME,
            "empty" to Forced.EMPTY,
            "no_access" to Forced.NO_ACCESS,
        )
    }
}

/** S, M or L, as the report names the text sizes. */
private fun TextSize.short() = when (this) { TextSize.SMALL -> "S"; TextSize.MEDIUM -> "M"; TextSize.LARGE -> "L" }
