package io.github.francescoborri.giradischi

import android.content.Context
import android.content.SharedPreferences

/** User choices: widget style, background style, font and text size, and which apps the widget may show. */
object Settings {

    /** [titleSp] and [artistSp]: the style's text sizes with the Normal font at Medium size. */
    enum class Layout(val key: String, val res: Int, val label: Int, val titleSp: Float, val artistSp: Float = 14f) {
        BUTTONS_RIGHT("buttons_right", R.layout.widget_l1, R.string.layout_buttons_right, 20f),
        BIG_PLAY("big_play", R.layout.widget_l3, R.string.layout_big_play, 20f),
        COVER("cover", R.layout.widget_l5, R.string.layout_cover, 20f),
        MINIMAL("minimal", R.layout.widget_l6, R.string.layout_minimal, 23f),
        EDGE_LINE("edge_line", R.layout.widget_l8, R.string.layout_edge_line, 23f, 13f),
        DISC("disc", R.layout.widget_l9, R.string.layout_disc, 20f),
    }

    /** How title and artist are written. Poster: a much heavier, larger title with the artist above it in capitals. */
    enum class Font(val key: String, val label: Int) {
        NORMAL("normal", R.string.font_normal),
        POSTER("poster", R.string.font_poster),
    }

    /** Scales the text of every style. */
    enum class TextSize(val key: String, val label: Int, val scale: Float) {
        SMALL("small", R.string.size_small, 0.85f),
        MEDIUM("medium", R.string.size_medium, 1f),
        LARGE("large", R.string.size_large, 1.2f),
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
    private const val K_FONT = "font"
    private const val K_SIZE = "text_size"
    /** The Poster style, removed in 0.2: it became the Poster font on Big play. */
    private const val OLD_POSTER = "poster"
    private const val K_ALLOWED = "allowed_apps"
    private const val K_MANUAL = "manual_apps"
    private const val K_SEEN = "seen_apps"

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun layout(ctx: Context): Layout {
        val p = prefs(ctx)
        val k = p.getString(K_LAYOUT, null)
        if (k == OLD_POSTER) {
            // Whoever used the Poster style keeps its look as closely as possible.
            p.edit().putString(K_LAYOUT, Layout.BIG_PLAY.key).putString(K_FONT, Font.POSTER.key).apply()
            return Layout.BIG_PLAY
        }
        return Layout.entries.firstOrNull { it.key == k } ?: Layout.BIG_PLAY
    }

    fun font(ctx: Context): Font {
        layout(ctx) // moves an old Poster style over first
        val k = prefs(ctx).getString(K_FONT, null)
        return Font.entries.firstOrNull { it.key == k } ?: Font.NORMAL
    }

    fun setFont(ctx: Context, f: Font) = prefs(ctx).edit().putString(K_FONT, f.key).apply()

    fun textSize(ctx: Context): TextSize {
        val k = prefs(ctx).getString(K_SIZE, null)
        return TextSize.entries.firstOrNull { it.key == k } ?: TextSize.MEDIUM
    }

    fun setTextSize(ctx: Context, t: TextSize) = prefs(ctx).edit().putString(K_SIZE, t.key).apply()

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
