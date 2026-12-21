package io.github.francescoborri.giradischi

import android.content.Context
import android.content.SharedPreferences

/** User choices: widget style, background style and which apps the widget may show. */
object Settings {

    enum class Layout(val key: String, val res: Int, val label: Int) {
        BUTTONS_RIGHT("buttons_right", R.layout.widget_l1, R.string.layout_buttons_right),
        BIG_PLAY("big_play", R.layout.widget_l3, R.string.layout_big_play),
        COVER("cover", R.layout.widget_l5, R.string.layout_cover),
        MINIMAL("minimal", R.layout.widget_l6, R.string.layout_minimal),
        EDGE_LINE("edge_line", R.layout.widget_l8, R.string.layout_edge_line),
        DISC("disc", R.layout.widget_l9, R.string.layout_disc),
        POSTER("poster", R.layout.widget_l10, R.string.layout_poster),
    }

    enum class Background(val key: String, val label: Int) {
        BLURRED("blurred", R.string.bg_blurred),
        SIDE_FADE("side_fade", R.string.bg_side_fade),
        FILM("film", R.string.bg_film),
        SOLID("solid", R.string.bg_solid),
        SYSTEM("system", R.string.bg_system),
    }

    private const val PREFS = "settings"
    private const val K_LAYOUT = "layout"
    private const val K_BACKGROUND = "background"
    private const val K_ALLOWED = "allowed_apps"
    private const val K_MANUAL = "manual_apps"
    private const val K_SEEN = "seen_apps"

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun layout(ctx: Context): Layout {
        val k = prefs(ctx).getString(K_LAYOUT, null)
        return Layout.entries.firstOrNull { it.key == k } ?: Layout.BIG_PLAY
    }

    fun setLayout(ctx: Context, l: Layout) = prefs(ctx).edit().putString(K_LAYOUT, l.key).apply()

    fun background(ctx: Context): Background {
        val k = prefs(ctx).getString(K_BACKGROUND, null)
        return Background.entries.firstOrNull { it.key == k } ?: Background.FILM
    }

    fun setBackground(ctx: Context, b: Background) = prefs(ctx).edit().putString(K_BACKGROUND, b.key).apply()

    /** Apps the widget may show. Filled with the suggested media apps the first time. */
    fun allowed(ctx: Context): Set<String> {
        val p = prefs(ctx)
        p.getStringSet(K_ALLOWED, null)?.let { return it.toSet() }
        val initial = AppCatalog.suggested(ctx)
        p.edit().putStringSet(K_ALLOWED, initial).apply()
        return initial
    }

    fun isAllowed(ctx: Context, pkg: String) = pkg in allowed(ctx)

    fun setAllowed(ctx: Context, pkg: String, on: Boolean) {
        val s = allowed(ctx).toMutableSet()
        if (on) s += pkg else s -= pkg
        prefs(ctx).edit().putStringSet(K_ALLOWED, s).apply()
    }

    /** Apps added by hand from the full list. */
    fun manual(ctx: Context): Set<String> = prefs(ctx).getStringSet(K_MANUAL, emptySet())!!.toSet()

    fun addManual(ctx: Context, pkg: String) {
        prefs(ctx).edit().putStringSet(K_MANUAL, manual(ctx) + pkg).apply()
        setAllowed(ctx, pkg, true)
    }

    /** Apps that have had a media session at least once. */
    fun seen(ctx: Context): Set<String> = prefs(ctx).getStringSet(K_SEEN, emptySet())!!.toSet()

    fun markSeen(ctx: Context, pkgs: Collection<String>) {
        val old = seen(ctx)
        if (old.containsAll(pkgs)) return
        prefs(ctx).edit().putStringSet(K_SEEN, old + pkgs).apply()
    }
}
