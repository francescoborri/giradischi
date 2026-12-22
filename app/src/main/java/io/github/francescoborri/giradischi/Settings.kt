package io.github.francescoborri.giradischi

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * User choices: themes (widget style, background, font and text size), the theme each app uses,
 * and which apps the widget may show.
 */
object Settings {

    /**
     * A named set of looks. The Default theme always exists, can't be deleted and is used by every
     * app without a theme of its own; it is kept in the same keys as before themes existed.
     */
    data class Theme(
        val id: String,
        /** Null for the Default theme, whose name is translated. */
        val name: String?,
        val layout: Layout,
        val background: Background,
        val font: Font,
        val textSize: TextSize,
    ) {
        val isDefault get() = id == DEFAULT
        fun label(ctx: Context): String = name ?: ctx.getString(R.string.theme_default)
    }

    const val DEFAULT = "default"

    /** [titleSp] and [artistSp]: the style's text sizes with the Normal font at Medium size. */
    enum class Layout(val key: String, val res: Int, val label: Int, val titleSp: Float, val artistSp: Float = 14f) {
        BUTTONS_RIGHT("buttons_right", R.layout.widget_l1, R.string.layout_buttons_right, 20f),
        BIG_PLAY("big_play", R.layout.widget_l3, R.string.layout_big_play, 20f),
        COVER("cover", R.layout.widget_l5, R.string.layout_cover, 20f),
        MINIMAL("minimal", R.layout.widget_l6, R.string.layout_minimal, 23f),
        EDGE_LINE("edge_line", R.layout.widget_l8, R.string.layout_edge_line, 23f, 13f),
        DISC("disc", R.layout.widget_l9, R.string.layout_disc, 20f),
    }

    /**
     * How title and artist are written. Poster: a much heavier, larger title with the artist above it
     * in capitals. Serif: a light, larger serif title with the artist in serif italics.
     */
    enum class Font(val key: String, val label: Int) {
        NORMAL("normal", R.string.font_normal),
        POSTER("poster", R.string.font_poster),
        SERIF("serif", R.string.font_serif),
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
    private const val K_THEMES = "themes"
    private const val K_APP_THEMES = "app_themes"
    private const val K_EDITING = "editing_theme"

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // --- themes ---

    /** The Default theme first, then the others in the order they were made. */
    fun themes(ctx: Context): List<Theme> = listOf(defaultTheme(ctx)) + extraThemes(ctx)

    fun theme(ctx: Context, id: String?): Theme =
        if (id == null || id == DEFAULT) defaultTheme(ctx)
        else extraThemes(ctx).firstOrNull { it.id == id } ?: defaultTheme(ctx)

    /** The theme the widget uses for this app: its own, or the Default one. */
    fun themeFor(ctx: Context, pkg: String?): Theme = theme(ctx, pkg?.let { appThemeId(ctx, it) })

    /** Saves a change to a theme's looks or name. */
    fun saveTheme(ctx: Context, t: Theme) {
        if (t.isDefault) {
            prefs(ctx).edit()
                .putString(K_LAYOUT, t.layout.key).putString(K_BACKGROUND, t.background.key)
                .putString(K_FONT, t.font.key).putString(K_SIZE, t.textSize.key)
                .apply()
            return
        }
        writeThemes(ctx, extraThemes(ctx).map { if (it.id == t.id) t else it })
    }

    /** A new theme named [name], starting from the looks of [from]. */
    fun addTheme(ctx: Context, name: String, from: Theme): Theme {
        val t = from.copy(id = "t" + System.currentTimeMillis().toString(36), name = name)
        writeThemes(ctx, extraThemes(ctx) + t)
        return t
    }

    /** Deletes a theme; the apps that used it go back to the Default one. */
    fun deleteTheme(ctx: Context, id: String) {
        if (id == DEFAULT) return
        writeThemes(ctx, extraThemes(ctx).filter { it.id != id })
        val map = appThemes(ctx)
        map.keys.toList().forEach { if (map[it] == id) map.remove(it) }
        writeAppThemes(ctx, map)
        if (editingId(ctx) == id) setEditing(ctx, DEFAULT)
    }

    /** The theme an app uses, if not the Default one. */
    fun appThemeId(ctx: Context, pkg: String): String? =
        appThemes(ctx)[pkg]?.takeIf { id -> extraThemes(ctx).any { it.id == id } }

    fun setAppTheme(ctx: Context, pkg: String, id: String) {
        val map = appThemes(ctx)
        if (id == DEFAULT) map.remove(pkg) else map[pkg] = id
        writeAppThemes(ctx, map)
    }

    /** The theme open in the app's editor. */
    fun editingId(ctx: Context): String {
        val id = prefs(ctx).getString(K_EDITING, null) ?: return DEFAULT
        return if (extraThemes(ctx).any { it.id == id }) id else DEFAULT
    }

    fun setEditing(ctx: Context, id: String) = prefs(ctx).edit().putString(K_EDITING, id).apply()

    private fun defaultTheme(ctx: Context) = Theme(DEFAULT, null, layout(ctx), background(ctx), font(ctx), textSize(ctx))

    private fun extraThemes(ctx: Context): List<Theme> {
        val raw = prefs(ctx).getString(K_THEMES, null) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Theme(
                id = o.optString("id").takeIf { it.isNotEmpty() && it != DEFAULT } ?: return@mapNotNull null,
                name = o.optString("name"),
                layout = Layout.entries.firstOrNull { it.key == o.optString("layout") } ?: Layout.BIG_PLAY,
                background = Background.entries.firstOrNull { it.key == o.optString("background") } ?: Background.FILM,
                font = Font.entries.firstOrNull { it.key == o.optString("font") } ?: Font.NORMAL,
                textSize = TextSize.entries.firstOrNull { it.key == o.optString("text_size") } ?: TextSize.MEDIUM,
            )
        }
    }

    private fun writeThemes(ctx: Context, list: List<Theme>) {
        val arr = JSONArray()
        for (t in list) arr.put(JSONObject().apply {
            put("id", t.id); put("name", t.name)
            put("layout", t.layout.key); put("background", t.background.key)
            put("font", t.font.key); put("text_size", t.textSize.key)
        })
        prefs(ctx).edit().putString(K_THEMES, arr.toString()).apply()
    }

    private fun appThemes(ctx: Context): MutableMap<String, String> {
        val o = runCatching { JSONObject(prefs(ctx).getString(K_APP_THEMES, null) ?: "{}") }.getOrNull() ?: JSONObject()
        return o.keys().asSequence().associateWith { o.getString(it) }.toMutableMap()
    }

    private fun writeAppThemes(ctx: Context, map: Map<String, String>) =
        prefs(ctx).edit().putString(K_APP_THEMES, JSONObject(map).toString()).apply()

    // --- the Default theme's looks, in the keys they had before themes ---

    private fun layout(ctx: Context): Layout {
        val p = prefs(ctx)
        val k = p.getString(K_LAYOUT, null)
        if (k == OLD_POSTER) {
            // Whoever used the Poster style keeps its look as closely as possible.
            p.edit().putString(K_LAYOUT, Layout.BIG_PLAY.key).putString(K_FONT, Font.POSTER.key).apply()
            return Layout.BIG_PLAY
        }
        return Layout.entries.firstOrNull { it.key == k } ?: Layout.BIG_PLAY
    }

    private fun font(ctx: Context): Font {
        layout(ctx) // moves an old Poster style over first
        val k = prefs(ctx).getString(K_FONT, null)
        return Font.entries.firstOrNull { it.key == k } ?: Font.NORMAL
    }

    private fun textSize(ctx: Context): TextSize {
        val k = prefs(ctx).getString(K_SIZE, null)
        return TextSize.entries.firstOrNull { it.key == k } ?: TextSize.MEDIUM
    }

    private fun background(ctx: Context): Background {
        val k = prefs(ctx).getString(K_BACKGROUND, null)
        return Background.entries.firstOrNull { it.key == k } ?: Background.FILM
    }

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
