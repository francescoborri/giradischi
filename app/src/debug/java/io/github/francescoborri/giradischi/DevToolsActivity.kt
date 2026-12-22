package io.github.francescoborri.giradischi

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

/** Dev build only: live state of sessions and widgets, test states and screenshot mode. */
class DevToolsActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var live: LinearLayout
    private lateinit var chips: FlowLayout
    private lateinit var forcedCard: View

    private val tick = object : Runnable {
        override fun run() {
            fillLive()
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    private fun buildUi(): View {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            addView(content)
        }
        scroll.setOnApplyWindowInsetsListener { _, insets ->
            val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            content.setPadding(b.left, b.top, b.right, b.bottom + dp(24))
            insets
        }

        // Top bar: back, title, "Dev only".
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(20), dp(4))
            addView(ImageView(this@DevToolsActivity).apply {
                setImageResource(R.drawable.ic_arrow_back)
                imageTintList = ColorStateList.valueOf(getColor(R.color.text_primary))
                setPadding(dp(10), dp(10), dp(10), dp(10))
                contentDescription = getString(android.R.string.cancel)
                setOnClickListener { finish() }
            }, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(text(getString(R.string.dev_tools), 22f, primary = true, bold = true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6) })
            addView(pill(getString(R.string.dev_only), accent(), (accent() and 0x00FFFFFF) or 0x2E000000))
        })

        content.addView(section(R.string.dev_live))
        live = card()
        content.addView(live, cardLp())

        content.addView(section(R.string.dev_forced))
        chips = FlowLayout(this, dp(6))
        forcedCard = card().apply {
            addView(chips)
            addView(text(getString(R.string.dev_forced_note), 12.5f), lp(top = 10))
        }
        content.addView(forcedCard, cardLp())
        fillChips()

        content.addView(section(R.string.dev_screenshot))
        content.addView(card().apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(this@DevToolsActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(getString(R.string.dev_screenshot_title), 15f, primary = true))
                addView(text(getString(R.string.dev_screenshot_body), 12.5f), lp(top = 2))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Switch(this@DevToolsActivity).apply {
                isChecked = DevTools.screenshot(this@DevToolsActivity)
                setOnCheckedChangeListener { _, on ->
                    DevTools.setScreenshot(this@DevToolsActivity, on)
                    fillChips()
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(12)
            })
        }, cardLp())

        return FrameLayout(this).apply { addView(scroll) }
    }

    // --- live state ---

    private fun fillLive() {
        live.removeAllViews()

        live.addView(label(R.string.dev_sessions))
        val sessions = SessionHub.sessions(this)
        when {
            sessions == null -> live.addView(row(getString(R.string.dev_no_access), null))
            sessions.isEmpty() -> live.addView(row(getString(R.string.dev_no_sessions), null))
            else -> {
                val chosen = SessionHub.select(this, sessions)
                val allowed = Settings.allowed(this)
                for (c in sessions) {
                    val excluded = c.packageName !in allowed
                    val shown = chosen != null && c.sessionToken == chosen.sessionToken
                    val state = if (excluded) getString(R.string.dev_excluded) else stateName(c)
                    live.addView(row(
                        AppInfo.label(this, c.packageName),
                        if (shown) "$state · ${getString(R.string.dev_chosen)}" else state,
                        dim = excluded, strong = shown,
                    ))
                }
            }
        }

        live.addView(label(R.string.dev_widgets), lp(top = 12))
        val mgr = AppWidgetManager.getInstance(this)
        val ids = mgr.getAppWidgetIds(ComponentName(this, MediaWidgetProvider::class.java))
        if (ids.isEmpty()) live.addView(row(getString(R.string.dev_no_widgets), null))
        for (id in ids) {
            val size = WidgetUpdater.sizeOf(this, id)
            // One UI lays the widget out larger, then shrinks it by this ratio.
            val ratio = mgr.getAppWidgetOptions(id).getFloat("hsResizeRatio", 0f)
            val kind = getString(if (WidgetUpdater.isLarge(size)) R.string.dev_large else R.string.dev_small)
            val dims = size?.let { "%d×%d dp".format(it.width.toInt(), it.height.toInt()) } ?: "?"
            val scale = if (ratio > 0f && ratio != 1f) " · ×" + String.format(Locale.getDefault(), "%.2f", ratio) else ""
            live.addView(row("#$id · $kind", dims + scale))
        }

        live.addView(label(R.string.dev_updates), lp(top = 12))
        live.addView(row(getString(R.string.dev_full), ago(DevTools.lastFull)))
        live.addView(row(getString(R.string.dev_progress), ago(DevTools.lastProgress)))
        live.addView(text(
            getString(if (DevTools.isForcing(this)) R.string.dev_frozen else R.string.dev_progress_note), 12f,
        ), lp(top = 4))
    }

    private fun stateName(c: MediaController): String = when (c.playbackState?.state ?: PlaybackState.STATE_NONE) {
        PlaybackState.STATE_PLAYING -> "playing"
        PlaybackState.STATE_PAUSED -> "paused"
        PlaybackState.STATE_STOPPED -> "stopped"
        PlaybackState.STATE_BUFFERING -> "buffering"
        PlaybackState.STATE_CONNECTING -> "connecting"
        PlaybackState.STATE_ERROR -> "error"
        PlaybackState.STATE_NONE -> "none"
        else -> "state ${c.playbackState?.state}"
    }

    private fun ago(t: Long): String =
        if (t == 0L) getString(R.string.dev_never)
        else getString(R.string.dev_ago, ((SystemClock.elapsedRealtime() - t) / 1000).toInt())

    // --- forced state ---

    private fun fillChips() {
        chips.removeAllViews()
        val current = DevTools.forced(this)
        for (f in DevTools.Forced.entries) {
            val on = f == current
            chips.addView(TextView(this).apply {
                text = getString(f.label)
                textSize = 13f
                setPadding(dp(12), dp(7), dp(12), dp(7))
                setTextColor(if (on) onAccent() else getColor(R.color.text_primary))
                if (on) setTypeface(typeface, Typeface.BOLD)
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(if (on) accent() else getColor(R.color.inset_bg))
                }
                setOnClickListener {
                    DevTools.setForced(this@DevToolsActivity, f)
                    fillChips()
                }
            })
        }
        // Screenshot mode takes the place of the forced state.
        forcedCard.alpha = if (DevTools.screenshot(this)) 0.45f else 1f
    }

    // --- small views, in the style of the main screen ---

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun accent(): Int {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.colorAccent, tv, true)
        return tv.data
    }

    private fun onAccent(): Int =
        if (android.graphics.Color.luminance(accent()) > 0.4f) 0xFF0B1E2B.toInt() else 0xFFFFFFFF.toInt()

    private fun text(s: String, sp: Float, primary: Boolean = false, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(getColor(if (primary) R.color.text_primary else R.color.text_secondary))
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.15f)
    }

    private fun label(res: Int) = text(getString(res), 12.5f)

    private fun row(left: String, right: String?, dim: Boolean = false, strong: Boolean = false) =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
            addView(text(left, 14f, primary = !dim, bold = strong),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (right != null) addView(text(right, 13f, primary = !dim).apply {
                if (strong) setTextColor(accent())
            })
        }

    private fun pill(s: String, fg: Int, bg: Int) = text(s, 11.5f, bold = true).apply {
        setTextColor(fg)
        setPadding(dp(9), dp(3), dp(9), dp(3))
        background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(bg) }
    }

    private fun section(title: Int) = text(getString(title), 13f, bold = true).apply {
        setTextColor(accent())
        layoutParams = lp(top = 20, start = 30, end = 30, bottom = 8)
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(getColor(R.color.card_bg))
        }
        setPadding(dp(18), dp(14), dp(18), dp(14))
    }

    private fun cardLp() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        marginStart = dp(14); marginEnd = dp(14); bottomMargin = dp(6)
    }

    private fun lp(top: Int = 0, start: Int = 0, end: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(top); marginStart = dp(start); marginEnd = dp(end); bottomMargin = dp(bottom)
        }
}

/** Lays its children out in rows, wrapping to the next row when one is full. */
private class FlowLayout(ctx: Context, private val gap: Int) : ViewGroup(ctx) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxW = MeasureSpec.getSize(widthMeasureSpec)
        var x = 0; var y = 0; var rowH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            c.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
            if (x > 0 && x + c.measuredWidth > maxW) { x = 0; y += rowH + gap; rowH = 0 }
            x += c.measuredWidth + gap
            rowH = maxOf(rowH, c.measuredHeight)
        }
        setMeasuredDimension(maxW, y + rowH)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l
        var x = 0; var y = 0; var rowH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (x > 0 && x + c.measuredWidth > maxW) { x = 0; y += rowH + gap; rowH = 0 }
            c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
            x += c.measuredWidth + gap
            rowH = maxOf(rowH, c.measuredHeight)
        }
    }
}
