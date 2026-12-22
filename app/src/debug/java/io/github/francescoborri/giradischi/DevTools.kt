package io.github.francescoborri.giradischi

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.View
import android.widget.ImageView
import io.github.francescoborri.giradischi.WidgetUpdater.Source

/**
 * Dev build only ("Giradischi Dev"): test states for the widget, screenshot mode and the
 * numbers shown on the tools screen. The release build has an empty twin in src/release.
 */
object DevTools {

    /** A state to show instead of what really plays. */
    enum class Forced(val label: Int) {
        REAL(R.string.dev_f_real),
        NO_ACCESS(R.string.dev_f_no_access),
        EMPTY(R.string.dev_f_empty),
        RESUME(R.string.dev_f_resume),
        NO_COVER(R.string.dev_f_no_cover),
        LONG_TITLE(R.string.dev_f_long_title),
        LONG_VIDEO(R.string.dev_f_long_video),
    }

    private const val KEY_FORCED = "forced"
    private const val KEY_SCREENSHOT = "screenshot"

    /** When the widgets were last redrawn in full, and their progress bar alone (elapsedRealtime). */
    @Volatile var lastFull = 0L
        private set
    @Volatile var lastProgress = 0L
        private set

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("dev", Context.MODE_PRIVATE)

    fun forced(ctx: Context): Forced =
        runCatching { Forced.valueOf(prefs(ctx).getString(KEY_FORCED, null) ?: "") }.getOrDefault(Forced.REAL)

    fun screenshot(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_SCREENSHOT, false)

    fun setForced(ctx: Context, f: Forced) {
        prefs(ctx).edit().putString(KEY_FORCED, f.name).apply()
        WidgetUpdater.updateAll(ctx)
    }

    fun setScreenshot(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_SCREENSHOT, on).apply()
        WidgetUpdater.updateAll(ctx)
    }

    fun isForcing(ctx: Context): Boolean = screenshot(ctx) || forced(ctx) != Forced.REAL

    fun noteUpdate(full: Boolean) {
        if (full) lastFull = SystemClock.elapsedRealtime() else lastProgress = SystemClock.elapsedRealtime()
    }

    fun state(ctx: Context): WidgetUpdater.State? {
        if (!isForcing(ctx)) return null
        return testState(ctx, if (screenshot(ctx)) null else forced(ctx))
    }

    /** The widget's state for a test state; null [f]: the fixed sample of screenshot mode. */
    fun testState(ctx: Context, f: Forced?): WidgetUpdater.State? {
        // Made-up data, so never the name of the user's own headphones.
        val device = OutputDevice.Info(ctx.getString(R.string.output_wired), R.drawable.ic_headphones)
        val sample = WidgetUpdater.sampleState(ctx, device)
        // Fixed at 1:00: speed 0 stops the time, which is then written as text.
        if (f == null) return sample.copy(positionMs = 60_000, speed = 0f)
        val testApp = ctx.getString(R.string.dev_test_app, ctx.getString(f.label))
        return when (f) {
            Forced.REAL -> null
            Forced.NO_ACCESS -> WidgetUpdater.emptyState(ctx, Source.NO_ACCESS, device)
            Forced.EMPTY -> WidgetUpdater.emptyState(ctx, Source.EMPTY, device)
            // The resume row already names the app: no "Test ·" there.
            Forced.RESUME -> sample.copy(source = Source.LAST, playing = false, positionMs = 0, durationMs = 0)
            Forced.NO_COVER -> {
                // What really plays, with its cover taken away; the sample if nothing plays.
                val real = WidgetUpdater.realState(ctx)
                val base = if (real.source == Source.LIVE || real.source == Source.LAST) real else sample
                val cover = DefaultArt.cover(ctx)
                base.copy(cover = cover, key = DefaultArt.KEY, accent = Art.accent(DefaultArt.KEY, cover), appName = testApp)
            }
            Forced.LONG_TITLE -> sample.copy(
                title = ctx.getString(R.string.dev_long_title),
                artist = ctx.getString(R.string.dev_long_artist),
                appName = testApp,
            )
            Forced.LONG_VIDEO -> sample.copy(
                title = ctx.getString(R.string.dev_long_video_title),
                positionMs = 1 * 3_600_000L + 23 * 60_000L + 45_000L,
                durationMs = 3 * 3_600_000L + 2 * 60_000L,
                appName = testApp,
            )
        }
    }

    /** Label under the preview while a test state is on (none in screenshot mode, to keep shots clean). */
    fun previewTag(ctx: Context): String? {
        if (screenshot(ctx)) return null
        val f = forced(ctx)
        return if (f == Forced.REAL) null else ctx.getString(R.string.dev_forced_tag, ctx.getString(f.label))
    }

    fun headerButton(activity: Activity, accent: Int): View = ImageView(activity).apply {
        val pad = (9 * resources.displayMetrics.density).toInt()
        setImageResource(R.drawable.ic_tool)
        imageTintList = ColorStateList.valueOf(accent)
        contentDescription = activity.getString(R.string.dev_tools)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor((accent and 0x00FFFFFF) or 0x2E000000)
        }
        setOnClickListener { activity.startActivity(Intent(activity, DevToolsActivity::class.java)) }
    }
}
