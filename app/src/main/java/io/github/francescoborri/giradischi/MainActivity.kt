package io.github.francescoborri.giradischi

import android.app.Activity
import android.app.AlertDialog
import android.app.LocaleManager
import android.net.Uri
import android.os.LocaleList
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.util.concurrent.Executors
import android.provider.Settings as SystemSettings

/**
 * One scrolling screen: a live preview of the widget, notification access,
 * widget and background styles, the apps the widget may show, and some information.
 */
class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private lateinit var addWidget: TextView
    private lateinit var preview: PreviewHost
    private lateinit var previewCaption: TextView
    private lateinit var textCard: LinearLayout
    private lateinit var themeCard: LinearLayout
    private lateinit var themeTabs: LinearLayout
    private lateinit var accessCard: LinearLayout
    private lateinit var settingsArea: Blocker
    private lateinit var appsCard: LinearLayout
    private val layoutThumbs = mutableMapOf<Settings.Layout, Thumb>()
    private val bgThumbs = mutableMapOf<Settings.Background, Thumb>()

    private var lastSignature: String? = null
    private var lastTag: String? = null
    private var lastAccess: Boolean? = null

    private val poll = object : Runnable {
        override fun run() {
            refresh(force = false)
            handler.postDelayed(this, 2_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        refresh(force = true)
        rebuildApps()
        addWidget.visibility = if (hasWidgets()) View.GONE else View.VISIBLE
        handler.postDelayed(poll, 2_000)
        updateWidgets()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(poll)
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdown()
    }

    // --- building the screen ---

    private fun buildUi(): View {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            addView(content)
        }
        // A band behind the status bar, so what scrolls under it doesn't mix with the clock.
        val statusScrim = View(this).apply { setBackgroundColor(getColor(R.color.page_bg)); alpha = 0.94f }
        // The app is drawn edge to edge: keep the content clear of the system bars and cutout.
        scroll.setOnApplyWindowInsetsListener { _, insets ->
            val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            content.setPadding(b.left, b.top, b.right, b.bottom + dp(24))
            statusScrim.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, b.top)
            insets
        }

        // Header: the About button, then logo, name and a line on what the app does, centred.
        content.addView(FrameLayout(this).apply {
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_info)
                imageTintList = ColorStateList.valueOf(getColor(R.color.text_primary))
                contentDescription = getString(R.string.info_open)
                setPadding(dp(9), dp(9), dp(9), dp(9))
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(getColor(R.color.card_bg)) }
                setOnClickListener { showAbout() }
            }, FrameLayout.LayoutParams(dp(42), dp(42), Gravity.END))
            // Dev build only: the tools button, mirroring the About one.
            DevTools.headerButton(this@MainActivity, accent())?.let {
                addView(it, FrameLayout.LayoutParams(dp(42), dp(42), Gravity.START))
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8); marginStart = dp(16); marginEnd = dp(16)
        })
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.logo) }, LinearLayout.LayoutParams(dp(72), dp(72)))
            addView(text(getString(R.string.app_name), 26f, primary = true, bold = true), lp(top = 10))
            addView(text(getString(R.string.header_subtitle), 13.5f).apply { gravity = Gravity.CENTER }, lp(top = 2))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(24); marginEnd = dp(24); bottomMargin = dp(22)
        })

        // Live preview
        preview = PreviewHost(this, dp(360), dp(176))
        previewCaption = text("", 12.5f).apply { gravity = Gravity.CENTER }
        content.addView(card().apply {
            setPadding(dp(14), dp(14), dp(14), dp(12))
            addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(previewCaption, lp(top = 10))
            // Shown only while no widget is on the Home screen.
            addWidget = text(getString(R.string.info_add_widget), 14f, bold = true).apply {
                setTextColor(onAccent())
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(accent()) }
                setPadding(dp(20), dp(11), dp(20), dp(11))
                setOnClickListener { pinWidget() }
            }
            addView(addWidget, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL
            })
        }, cardLp())

        // Notification access
        accessCard = card()
        content.addView(accessCard, cardLp())

        // Everything below needs access
        settingsArea = Blocker(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(settingsArea)

        // The themes as tabs on one card, which holds everything that makes up the chosen theme.
        settingsArea.addView(section(R.string.section_theme))
        themeTabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        settingsArea.addView(themeTabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(14); marginEnd = dp(14)
        })
        themeCard = card().apply { setPadding(0, dp(16), 0, dp(18)) }
        settingsArea.addView(themeCard, cardLp())
        themeCard.addView(text(getString(R.string.theme_body), 12.5f), lp(start = 18, end = 18, bottom = 4))
        themeCard.addView(subsection(R.string.section_layout, first = false))
        themeCard.addView(thumbRow(Settings.Layout.entries, layoutThumbs) { l ->
            editTheme { it.copy(layout = l) }
        })
        themeCard.addView(subsection(R.string.section_background))
        themeCard.addView(thumbRow(Settings.Background.entries, bgThumbs) { b ->
            editTheme { it.copy(background = b) }
        })
        themeCard.addView(subsection(R.string.section_text))
        textCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), 0, dp(18), 0)
        }
        themeCard.addView(textCard)
        fillThemeTabs()
        fillTextCard()

        settingsArea.addView(section(R.string.section_apps))
        appsCard = card().apply { setPadding(dp(18), dp(14), dp(18), dp(8)) }
        settingsArea.addView(appsCard, cardLp())

        // Language works without notification access.
        content.addView(section(R.string.section_language))
        content.addView(languageCard(), cardLp())

        return FrameLayout(this).apply {
            addView(scroll)
            addView(statusScrim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        }
    }

    private fun <T> thumbRow(items: List<T>, into: MutableMap<T, Thumb>, onPick: (T) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (item in items) {
            val t = Thumb(this, labelOf(item))
            t.setOnClickListener { onPick(item) }
            into[item] = t
            row.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(8)
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(10), dp(4), dp(2), dp(2))
            addView(row)
        }
    }

    /** A heading inside the theme card, after a divider. */
    private fun subsection(title: Int, first: Boolean = false) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        if (!first) addView(divider(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
            topMargin = dp(14); bottomMargin = dp(12); marginStart = dp(18); marginEnd = dp(18)
        })
        addView(text(getString(title), 13f, bold = true).apply { setTextColor(accent()) }, lp(start = 18, bottom = 6))
    }

    private fun labelOf(item: Any?): String = when (item) {
        is Settings.Layout -> getString(item.label)
        is Settings.Background -> getString(item.label)
        else -> ""
    }

    // --- refreshing ---

    /** Redraws previews when what is playing changed, or always when [force]. */
    private fun refresh(force: Boolean) {
        val s = WidgetUpdater.stateForPreview(this)
        // Not s.access: without access the preview falls back to the sample, which looks "granted".
        val access = SessionHub.hasAccess(this)
        if (access != lastAccess) {
            lastAccess = access
            buildAccessCard(access)
            settingsArea.blocked = !access
            settingsArea.alpha = if (access) 1f else 0.38f
        }
        // Previews are laid out at the real widget's size, so they look the same.
        val size = WidgetUpdater.previewSize(this)
        val w = dp(size.width); val h = dp(size.height)
        val resized = preview.setWidgetSize(w, h)
        (layoutThumbs.values + bgThumbs.values).forEach { it.host.setWidgetSize(w, h) }
        val tag = DevTools.previewTag(this)
        if (!force && !resized && s.signature == lastSignature && tag == lastTag) return
        lastSignature = s.signature
        lastTag = tag

        val theme = editing()
        // "Widget preview · Night"; a test state takes the place of "Widget preview", in orange,
        // so it isn't mistaken for a bug.
        val head = tag ?: getString(R.string.preview_caption)
        previewCaption.text = android.text.SpannableString("$head · ${theme.label(this)}").apply {
            if (tag != null) setSpan(android.text.style.ForegroundColorSpan(0xFFE5A13A.toInt()), 0, head.length, 0)
        }
        preview.show(WidgetUpdater.preview(this, s, theme))
        for ((l, t) in layoutThumbs) {
            t.host.show(WidgetUpdater.preview(this, s, theme.copy(layout = l)))
            t.chosen = l == theme.layout
        }
        for ((b, t) in bgThumbs) {
            t.host.show(WidgetUpdater.preview(this, s, theme.copy(background = b)))
            t.chosen = b == theme.background
        }
    }

    private fun updateWidgets() {
        val app = applicationContext
        worker.execute { runCatching { WidgetUpdater.updateAll(app) } }
    }

    private fun buildAccessCard(access: Boolean) {
        accessCard.removeAllViews()
        if (access) {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            r.addView(dot(R.drawable.ic_check, getColor(R.color.ok)))
            r.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(getString(R.string.access_ok_title), 15f, primary = true, bold = true))
                addView(text(getString(R.string.access_ok_body), 12.5f))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(14) })
            r.addView(text(getString(R.string.access_manage), 13f, bold = true).apply {
                setTextColor(accent())
                setPadding(dp(10), dp(8), dp(4), dp(8))
                setOnClickListener { openAccessSettings() }
            })
            accessCard.addView(r)
        } else {
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(dot(R.drawable.ic_bell, accent()))
            head.addView(text(getString(R.string.access_missing_title), 15f, primary = true, bold = true), lp(start = 14))
            accessCard.addView(head)
            accessCard.addView(text(getString(R.string.access_missing_body), 13f), lp(top = 10))
            accessCard.addView(text(getString(R.string.access_grant), 14f, bold = true).apply {
                setTextColor(onAccent())
                background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(accent())
                }
                setPadding(dp(20), dp(11), dp(20), dp(11))
                setOnClickListener { openAccessSettings() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(14)
            })
        }
    }

    private fun rebuildApps() {
        appsCard.removeAllViews()
        appsCard.addView(text(getString(R.string.apps_body), 12.5f))
        val all = AppCatalog.candidates(this)
        val allowed = Settings.allowed(this)
        val themes = Settings.themes(this)
        for ((group, entries) in listOf(
            R.string.apps_suggested to all.filter { it.suggested },
            R.string.apps_others to all.filter { !it.suggested },
        )) {
            if (entries.isEmpty()) continue
            appsCard.addView(text(getString(group), 12.5f, bold = true).apply { setTextColor(accent()) }, lp(top = 10))
            entries.forEachIndexed { i, e ->
                if (i > 0) appsCard.addView(divider())
                appsCard.addView(appRow(e, e.pkg in allowed, themes))
            }
        }
        appsCard.addView(divider())
        val add = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(4))
            setOnClickListener { pickOtherApp(all.map { it.pkg }.toSet()) }
        }
        add.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_add)
            imageTintList = ColorStateList.valueOf(accent())
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }, LinearLayout.LayoutParams(dp(32), dp(32)))
        add.addView(text(getString(R.string.apps_add), 14.5f).apply { setTextColor(accent()) }, lp(start = 12))
        appsCard.addView(add)
    }

    private fun appRow(e: AppCatalog.Entry, on: Boolean, themes: List<Settings.Theme>): View {
        // The app's theme, once there is more than one theme to choose from; faded while the app is off.
        val pill = if (themes.size > 1) themePill(e.pkg).apply { setOn(on) } else null
        val sw = Switch(this).apply {
            // The default minimum height (48dp) would make every row tall; the whole row is tappable.
            minHeight = 0
            minimumHeight = 0
            isChecked = on
            setOnCheckedChangeListener { _, checked ->
                Settings.setAllowed(this@MainActivity, e.pkg, checked)
                pill?.setOn(checked)
                refresh(force = true)
                updateWidgets()
            }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            addView(ImageView(this@MainActivity).apply { setImageDrawable(e.icon) }, LinearLayout.LayoutParams(dp(32), dp(32)))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(e.label, 14.5f, primary = true))
                addView(text(getString(e.reason), 12f))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
            pill?.let { addView(it, lp(start = 8, end = 10)) }
            addView(sw)
            setOnClickListener { sw.toggle() }
        }
    }

    /** A small button with the app's theme; a tap opens [pickAppTheme]. */
    private fun themePill(pkg: String): View {
        val current = Settings.themeFor(this, pkg)
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(6), dp(5))
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(getColor(R.color.inset_bg)) }
            contentDescription = getString(R.string.theme_of_app, current.label(this@MainActivity))
            addView(text(current.label(this@MainActivity), 12f, primary = true).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                maxWidth = dp(96)
            })
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_expand)
                imageTintList = ColorStateList.valueOf(getColor(R.color.text_secondary))
            }, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(2) })
            setOnClickListener { pickAppTheme(pkg) }
        }
    }

    /** Off: faded, and a tap on it does nothing (it would otherwise reach the row and switch the app on). */
    private fun View.setOn(on: Boolean) {
        isEnabled = on
        alpha = if (on) 1f else 0.38f
    }

    /** A panel from the bottom with every theme, drawn as the widget would look. */
    private fun pickAppTheme(pkg: String) {
        val body = sheetBody()
        body.addView(text(getString(R.string.theme_for_app, AppInfo.label(this, pkg)), 18f, primary = true, bold = true), lp(bottom = 10))
        val s = WidgetUpdater.stateForPreview(this)
        val size = WidgetUpdater.previewSize(this)
        val current = Settings.themeFor(this, pkg).id
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var dialog: android.app.Dialog? = null
        for (t in Settings.themes(this)) {
            val on = t.id == current
            list.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(10), dp(14), dp(10))
                if (on) background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(getColor(R.color.inset_bg)) }
                addView(PreviewHost(this@MainActivity, dp(size.width), dp(size.height)).apply {
                    show(WidgetUpdater.preview(this@MainActivity, s, t))
                }, LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(text(t.label(this@MainActivity), 15f, primary = !on, bold = on).apply {
                    if (on) setTextColor(accent())
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(16) })
                if (on) addView(ImageView(this@MainActivity).apply {
                    setImageResource(R.drawable.ic_check)
                    imageTintList = ColorStateList.valueOf(accent())
                }, LinearLayout.LayoutParams(dp(22), dp(22)))
                setOnClickListener {
                    Settings.setAppTheme(this@MainActivity, pkg, t.id)
                    dialog?.dismiss()
                    rebuildApps()
                    updateWidgets()
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) })
        }
        body.addView(ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(list)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        dialog = showSheet(body)
    }

    // --- themes ---

    private fun editing(): Settings.Theme = Settings.theme(this, Settings.editingId(this))

    /** Changes the theme being edited; the previews and the widgets follow. */
    private fun editTheme(change: (Settings.Theme) -> Settings.Theme) {
        Settings.saveTheme(this, change(editing()))
        refresh(force = true)
        updateWidgets()
    }

    private fun selectTheme(id: String) {
        Settings.setEditing(this, id)
        fillThemeTabs()
        fillTextCard()
        refresh(force = true)
    }

    /**
     * The themes as tabs on top of the theme card: the chosen one shares the card's colour and joins
     * it. Then "+", and rename and delete for every theme but Default.
     */
    private fun fillThemeTabs() {
        // Rebuilt on every change: keep where the row was scrolled to.
        val oldScroll = (themeTabs.getChildAt(0) as? HorizontalScrollView)?.scrollX ?: 0
        themeTabs.removeAllViews()
        val themes = Settings.themes(this)
        val current = editing()
        val r = dp(18).toFloat()
        val foot = dp(10)
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            // The chosen tab's curves reach past it, into its neighbours' padding and, for the
            // last tab, into this end padding.
            clipChildren = false
            setPadding(0, 0, foot, 0)
        }
        var chosen: View? = null
        for ((i, t) in themes.withIndex()) {
            val on = t.id == current.id
            // The first tab sits flush with the card's (then square) corner: no curve on its left.
            val left = i > 0
            tabs.addView(text(t.label(this), 14f, primary = !on, bold = on).apply {
                gravity = Gravity.CENTER
                // 20 dp each side: room inside the chosen tab, and 40 dp between two names.
                setPadding(dp(20), dp(12), dp(20), dp(12))
                if (on) chosen = this
                if (on) {
                    setTextColor(accent())
                    background = TabShape(getColor(R.color.card_bg), r, foot.toFloat(), left)
                }
                isSelected = on
                setOnClickListener { if (!on) selectTheme(t.id) }
            })
        }
        // Room for + and, on a theme of its own, rename and delete: the tabs get the rest at most.
        val reserved = dp(46) + if (current.isDefault) 0 else dp(84)
        val scroll = object : HorizontalScrollView(this) {
            override fun onMeasure(widthSpec: Int, heightSpec: Int) {
                val max = (themeTabs.width - reserved).coerceAtLeast(0)
                val spec = if (max > 0) MeasureSpec.makeMeasureSpec(minOf(MeasureSpec.getSize(widthSpec), max), MeasureSpec.AT_MOST) else widthSpec
                super.onMeasure(spec, heightSpec)
            }
        }.apply {
            isHorizontalScrollBarEnabled = false
            // Faded edges where more tabs are out of sight, so the row reads as one to scroll.
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(36))
            addView(tabs)
        }
        // The row takes only what it needs, so with few themes + sits right after the tabs.
        themeTabs.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        scroll.post {
            // On the first build the row had no width yet to cap the tabs with: lay it out again,
            // then bring the chosen tab into view.
            scroll.requestLayout()
            scroll.post {
                scroll.scrollTo(oldScroll, 0)
                chosen?.let { v ->
                    val pad = dp(24)
                    when {
                        v.left - pad < scroll.scrollX -> scroll.smoothScrollTo(v.left - pad, 0)
                        v.right + pad > scroll.scrollX + scroll.width -> scroll.smoothScrollTo(v.right + pad - scroll.width, 0)
                    }
                }
            }
        }
        // Outside the scrolling row, so it never ends up out of sight.
        themeTabs.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_add)
            imageTintList = ColorStateList.valueOf(getColor(R.color.text_secondary))
            contentDescription = getString(R.string.theme_add)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { addTheme() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(2); bottomMargin = dp(1) })
        // Rename and delete stay on the right edge.
        themeTabs.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        if (!current.isDefault) {
            for ((icon, desc, action) in listOf(
                Triple(R.drawable.ic_edit, R.string.theme_rename, { renameTheme(current) }),
                Triple(R.drawable.ic_delete, R.string.theme_delete, { deleteTheme(current) }),
            )) {
                themeTabs.addView(ImageView(this).apply {
                    setImageResource(icon)
                    imageTintList = ColorStateList.valueOf(getColor(R.color.text_secondary))
                    contentDescription = getString(desc)
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    setOnClickListener { action() }
                }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { bottomMargin = dp(2) })
            }
        }
        // The card's corner under the first tab is square, so that tab joins it.
        val first = themes.first().id == current.id
        themeCard.background = GradientDrawable().apply {
            val c = dp(24).toFloat()
            cornerRadii = floatArrayOf(if (first) 0f else c, if (first) 0f else c, c, c, c, c, c, c)
            setColor(getColor(R.color.card_bg))
        }
    }

    /** Asks for a theme's name; an empty one keeps [suggested]. */
    private fun askName(title: Int, initial: String, suggested: String, onOk: (String) -> Unit) {
        val field = EditText(this).apply {
            setText(initial)
            hint = suggested
            setSingleLine()
            selectAll()
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(22), dp(8), dp(22), 0)
            addView(field)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ -> onOk(field.text.toString().trim().ifEmpty { suggested }) }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        // Open with the keyboard up, ready to type.
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        field.requestFocus()
        dialog.show()
    }

    /** A new theme starts as a copy of the one being edited. */
    private fun addTheme() {
        val names = Settings.themes(this).map { it.label(this) }.toSet()
        val suggested = generateSequence(2) { it + 1 }.map { getString(R.string.theme_n, it) }.first { it !in names }
        askName(R.string.theme_new, "", suggested) { name ->
            val t = Settings.addTheme(this, name, editing())
            selectTheme(t.id)
            rebuildApps()
        }
    }

    private fun renameTheme(t: Settings.Theme) {
        askName(R.string.theme_rename, t.label(this), t.label(this)) { name ->
            Settings.saveTheme(this, t.copy(name = name))
            fillThemeTabs()
            rebuildApps()
            refresh(force = true)
        }
    }

    private fun deleteTheme(t: Settings.Theme) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.theme_delete_title, t.label(this)))
            .setMessage(R.string.theme_delete_body)
            .setPositiveButton(R.string.theme_delete) { _, _ ->
                Settings.deleteTheme(this, t.id)
                selectTheme(Settings.DEFAULT)
                rebuildApps()
                updateWidgets()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun pickOtherApp(exclude: Set<String>) {
        val others = AppCatalog.others(this, exclude)
        AlertDialog.Builder(this)
            .setTitle(R.string.apps_add_title)
            .setItems(others.map { it.second }.toTypedArray()) { _, i ->
                Settings.addManual(this, others[i].first)
                rebuildApps()
                refresh(force = true)
                updateWidgets()
            }
            .show()
    }

    // --- actions ---

    private fun openAccessSettings() {
        val cn = SessionHub.listenerComponent(this)
        val detail = Intent(SystemSettings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(SystemSettings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, cn.flattenToString())
        runCatching { startActivity(detail) }
            .onFailure { runCatching { startActivity(Intent(SystemSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
    }

    /**
     * System language, Italian or English, as three segments. Uses Android's per-app language,
     * so the choice also shows in the system settings; without a choice Android picks Italian
     * when the phone is in Italian, English otherwise.
     */
    /** A row of equal segments, the chosen one filled with the accent; [style] can restyle a segment. */
    private fun segmented(
        labels: List<String>,
        selected: Int,
        style: (Int, TextView) -> Unit = { _, _ -> },
        onPick: (Int) -> Unit,
    ) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(4), dp(4), dp(4), dp(4))
        background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(getColor(R.color.inset_bg)) }
        labels.forEachIndexed { i, label ->
            val on = i == selected
            addView(text(label, 13.5f, primary = !on, bold = on).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(10))
                if (on) {
                    setTextColor(onAccent())
                    background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(accent()) }
                }
                isSelected = on
                style(i, this)
                setOnClickListener { if (!on) onPick(i) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun languageCard(): View {
        val lm = getSystemService(LocaleManager::class.java)
        val current = lm.applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language
        val options = listOf(null to getString(R.string.lang_system), "it" to "Italiano", "en" to "English")
        val segments = segmented(options.map { it.second }, options.indexOfFirst { it.first == current }) { i ->
            // Android recreates the activity in the new language.
            val tag = options[i].first
            lm.applicationLocales = if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        }
        return card().apply {
            setPadding(dp(10), dp(10), dp(10), dp(10))
            addView(segments)
        }
    }

    /** Font and text size, two segmented rows; the previews follow at once. */
    private fun fillTextCard() {
        textCard.removeAllViews()
        val fonts = Settings.Font.entries
        val sizes = Settings.TextSize.entries
        textCard.addView(text(getString(R.string.font_title), 13f), lp(start = 4, bottom = 6))
        textCard.addView(segmented(
            fonts.map { getString(it.label) }, fonts.indexOf(editing().font),
            // The Poster and Serif segments are written in their own font.
            style = { i, t ->
                when (fonts[i]) {
                    Settings.Font.POSTER -> t.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
                    Settings.Font.SERIF -> t.typeface = Typeface.create(Typeface.SERIF, if (t.isSelected) Typeface.BOLD else Typeface.NORMAL)
                    Settings.Font.NORMAL -> {}
                }
            },
        ) { i -> editTheme { it.copy(font = fonts[i]) }; fillTextCard() })
        textCard.addView(text(getString(R.string.size_title), 13f), lp(top = 14, start = 4, bottom = 6))
        textCard.addView(segmented(
            sizes.map { getString(it.label) }, sizes.indexOf(editing().textSize),
            // Each label a little larger than the one before, like what it does.
            style = { i, t -> t.textSize = 12f + 1.5f * i },
        ) { i -> editTheme { it.copy(textSize = sizes[i]) }; fillTextCard() })
    }

    /** A panel from the bottom: logo, version, links and what the app does not do. */
    private fun showAbout() {
        val body = sheetBody()
        body.addView(ImageView(this).apply { setImageResource(R.drawable.logo) }, LinearLayout.LayoutParams(dp(64), dp(64)))
        body.addView(text(getString(R.string.app_name), 22f, primary = true, bold = true), lp(top = 10))
        body.addView(text(getString(R.string.info_version, versionName()), 12.5f), lp(top = 2))

        val repo = getString(R.string.repo_url)
        val tiles = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((i, t) in listOf(
            Triple(R.drawable.ic_github, R.string.info_code, repo),
            Triple(R.drawable.ic_bug, R.string.info_issue, "$repo/issues"),
            Triple(R.drawable.ic_license, R.string.info_license, "$repo/blob/main/LICENSE"),
        ).withIndex()) {
            tiles.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(14), dp(6), dp(12))
                background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(getColor(R.color.inset_bg)) }
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(t.first)
                    imageTintList = ColorStateList.valueOf(getColor(R.color.text_primary))
                }, LinearLayout.LayoutParams(dp(24), dp(24)))
                addView(text(getString(t.second), 12.5f, primary = true).apply { gravity = Gravity.CENTER }, lp(top = 6))
                setOnClickListener { openUrl(t.third) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                if (i > 0) marginStart = dp(8)
            })
        }
        body.addView(tiles, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(18)
        })

        val promises = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(4))
            background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(getColor(R.color.inset_bg)) }
        }
        listOf(
            Triple(R.drawable.ic_no_internet, R.string.privacy_net_title, R.string.privacy_net_body),
            Triple(R.drawable.ic_eye_off, R.string.privacy_notif_title, R.string.privacy_notif_body),
        ).forEachIndexed { i, (icon, title, sub) ->
            if (i > 0) promises.addView(divider().apply { setBackgroundColor(getColor(R.color.sheet_bg)) })
            promises.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(icon)
                    imageTintList = ColorStateList.valueOf(accent())
                }, LinearLayout.LayoutParams(dp(22), dp(22)))
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text(getString(title), 14f, primary = true))
                    addView(text(getString(sub), 12f))
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(14) })
            })
        }
        body.addView(promises, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(10)
        })

        showSheet(body)
    }

    /** The content of a panel from the bottom: rounded top corners and a handle. */
    private fun sheetBody() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(20), dp(10), dp(20), dp(20))
        background = GradientDrawable().apply {
            val r = dp(28).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setColor(getColor(R.color.sheet_bg))
        }
        addView(View(this@MainActivity).apply {
            background = GradientDrawable().apply { cornerRadius = dp(2).toFloat(); setColor(getColor(R.color.text_secondary)) }
            alpha = 0.5f
        }, LinearLayout.LayoutParams(dp(36), dp(4)).apply { bottomMargin = dp(16) })
    }

    /** Shows [body] as a panel from the bottom edge, closed by a tap outside it. */
    private fun showSheet(body: LinearLayout): android.app.Dialog {
        val dialog = android.app.Dialog(this)
        dialog.setContentView(body)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            // Draw under the navigation bar, so the panel reaches the bottom edge.
            setDecorFitsSystemWindows(false)
            attributes = attributes.apply { fitInsetsTypes = 0 }
            isNavigationBarContrastEnforced = false
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0))
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setWindowAnimations(android.R.style.Animation_InputMethod)
            // Keep the panel's content above the navigation bar.
            decorView.setOnApplyWindowInsetsListener { v, insets ->
                val nav = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                body.setPadding(dp(20), dp(10), dp(20), dp(20) + nav)
                v.onApplyWindowInsets(insets)
            }
        }
        dialog.show()
        return dialog
    }

    private fun hasWidgets(): Boolean {
        val mgr = getSystemService(AppWidgetManager::class.java)
        return mgr.getAppWidgetIds(ComponentName(this, MediaWidgetProvider::class.java)).isNotEmpty()
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    private fun pinWidget() {
        val mgr = getSystemService(AppWidgetManager::class.java)
        if (mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(ComponentName(this, MediaWidgetProvider::class.java), null, null)
        }
    }

    private fun versionName(): String =
        runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()

    // --- small view helpers ---

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()

    /** Black or white, whichever reads better on the accent colour. */
    private fun onAccent(): Int =
        if (android.graphics.Color.luminance(accent()) > 0.4f) 0xFF0B1E2B.toInt() else 0xFFFFFFFF.toInt()

    private fun accent(): Int {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.colorAccent, tv, true)
        return tv.data
    }

    private fun text(s: String, sp: Float, primary: Boolean = false, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(getColor(if (primary) R.color.text_primary else R.color.text_secondary))
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.15f)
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
        setPadding(dp(18), dp(16), dp(18), dp(16))
    }

    private fun cardLp() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        marginStart = dp(14); marginEnd = dp(14); bottomMargin = dp(14)
    }

    private fun lp(top: Int = 0, start: Int = 0, end: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(top); marginStart = dp(start); marginEnd = dp(end); bottomMargin = dp(bottom)
        }

    private fun divider() = View(this).apply {
        setBackgroundColor(getColor(R.color.divider))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
    }

    private fun dot(icon: Int, color: Int) = FrameLayout(this).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        addView(ImageView(this@MainActivity).apply { setImageResource(icon) },
            FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
    }

    /** A thumbnail of the widget with its label; outlined when selected. */
    private inner class Thumb(ctx: Context, label: String) : LinearLayout(ctx) {
        val host = PreviewHost(ctx, dp(360), dp(176))
        private val gap = dp(4) // stroke (2dp) plus a 2dp gap around the thumbnail
        private val frame = FrameLayout(ctx).apply { setPadding(gap, gap, gap, gap) }
        private val caption = TextView(ctx).apply {
            text = label
            textSize = 11.5f
            gravity = Gravity.CENTER
        }

        var chosen: Boolean = false
            set(v) {
                field = v
                frame.background = if (v) GradientDrawable().apply {
                    // Concentric with the thumbnail: the widget's own corner, scaled down, plus the gap.
                    val widgetRadius = resources.getDimension(android.R.dimen.system_app_widget_background_radius)
                    cornerRadius = widgetRadius * dp(132) / host.widgetW + gap
                    setStroke(dp(2), accent())
                } else null
                caption.setTextColor(if (v) accent() else getColor(R.color.text_secondary))
                caption.setTypeface(null, if (v) Typeface.BOLD else Typeface.NORMAL)
            }

        init {
            orientation = VERTICAL
            frame.addView(host, FrameLayout.LayoutParams(dp(132), ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(frame)
            addView(caption, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4)
            })
            chosen = false
        }

        override fun onInterceptTouchEvent(ev: MotionEvent) = true
    }

    /** Area that ignores touches while notification access is missing. */
    private class Blocker(ctx: Context) : LinearLayout(ctx) {
        var blocked = false
        override fun onInterceptTouchEvent(ev: MotionEvent) = blocked || super.onInterceptTouchEvent(ev)
        override fun onTouchEvent(ev: MotionEvent) = blocked || super.onTouchEvent(ev)
    }
}

/**
 * Shows a widget's RemoteViews at its real size, scaled down to fit the width it is given.
 * Touches never reach the widget: its buttons would control the music.
 */
class PreviewHost(ctx: Context, widgetW: Int, private var widgetH: Int) : FrameLayout(ctx) {

    /** Width (px) the widget is laid out at, before scaling it to fit. */
    var widgetW = widgetW
        private set

    /** Lays the widget out at this size (px) from now on; true if it changed. */
    fun setWidgetSize(w: Int, h: Int): Boolean {
        if (w == widgetW && h == widgetH) return false
        widgetW = w; widgetH = h
        for (i in 0 until childCount) getChildAt(i).layoutParams = LayoutParams(w, h)
        requestLayout()
        return true
    }

    fun show(rv: android.widget.RemoteViews) {
        try {
            val v = rv.apply(context, this)
            removeAllViews()
            addView(v, LayoutParams(widgetW, widgetH))
        } catch (e: Exception) {
            Log.e("Giradischi", "Preview failed", e)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val scale = w.toFloat() / widgetW
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            c.measure(
                MeasureSpec.makeMeasureSpec(widgetW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(widgetH, MeasureSpec.EXACTLY),
            )
            c.pivotX = 0f; c.pivotY = 0f
            c.scaleX = scale; c.scaleY = scale
        }
        setMeasuredDimension(w, (widgetH * scale).toInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) getChildAt(i).layout(0, 0, widgetW, widgetH)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent) = true
    override fun onTouchEvent(ev: MotionEvent) = false
}

/**
 * The chosen theme tab: rounded on top, and flaring out at the bottom into concave curves of
 * radius [foot] that join it to the card below. [leftFoot] false: no curve on the left, for the
 * first tab, which meets the card's square corner.
 */
private class TabShape(color: Int, private val radius: Float, private val foot: Float, private val leftFoot: Boolean) :
    android.graphics.drawable.Drawable() {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val path = android.graphics.Path()

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
        // The tab fills its bounds; the curves that join it to the card reach out past them,
        // into the gap next to it (the row doesn't clip its tabs).
        val x0 = 0f
        val x1 = w
        val r = radius; val f = foot
        path.reset()
        path.moveTo(if (leftFoot) -f else 0f, h)
        if (leftFoot) path.arcTo(android.graphics.RectF(x0 - 2 * f, h - 2 * f, x0, h), 90f, -90f)
        path.lineTo(x0, r)
        path.arcTo(android.graphics.RectF(x0, 0f, x0 + 2 * r, 2 * r), 180f, 90f)
        path.lineTo(x1 - r, 0f)
        path.arcTo(android.graphics.RectF(x1 - 2 * r, 0f, x1, 2 * r), 270f, 90f)
        path.lineTo(x1, h - f)
        path.arcTo(android.graphics.RectF(x1, h - 2 * f, x1 + 2 * f, h), 180f, -90f)
        path.close()
        path.offset(bounds.left.toFloat(), bounds.top.toFloat())
    }

    override fun draw(canvas: android.graphics.Canvas) = canvas.drawPath(path, paint)
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: android.graphics.ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
