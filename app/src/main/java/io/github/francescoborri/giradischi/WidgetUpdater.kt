package io.github.francescoborri.giradischi

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaMetadata
import android.media.session.MediaController
import android.os.SystemClock
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import io.github.francescoborri.giradischi.Settings.Background
import io.github.francescoborri.giradischi.Settings.Layout

/** Builds the widget's state from the current session (or the last one) and draws it. */
object WidgetUpdater {

    enum class Source { LIVE, LAST, SAMPLE, EMPTY, NO_ACCESS }

    data class State(
        val source: Source,
        val playing: Boolean,
        val pkg: String?,
        val appName: String,
        val appIcon: Bitmap?,
        val title: String,
        val artist: String,
        /** Identifies the track, for caching what is drawn from its cover. */
        val key: String,
        val cover: Bitmap?,
        val accent: Int,
        val positionMs: Long,
        val durationMs: Long,
        val speed: Float,
        val open: PendingIntent?,
        val device: OutputDevice.Info,
        val extras: List<ExtraButtons.Extra>,
    ) {
        val live get() = source == Source.LIVE || source == Source.SAMPLE
        val access get() = source != Source.NO_ACCESS

        /** Changes whenever the widget would look different (except for the progress). */
        val signature get() = listOf(source, playing, pkg, key, title, device.name).joinToString("|")
    }

    private val SIZE_LARGE = SizeF(250f, 130f)
    /** A typical 4×2 widget, for previews while none is on the Home screen. */
    private val SIZE_PREVIEW = SizeF(360f, 176f)

    /** Poster font: the title this much larger than the style's own, the artist at a fixed size. */
    private const val POSTER_TITLE = 1.55f
    private const val POSTER_ARTIST_SP = 11f
    /** Serif font: the title this much larger than the style's own (it is lighter). */
    private const val SERIF_TITLE = 1.12f

    /** Title and artist for each font, in the order of [Settings.Font]. */
    private val FONT_TEXTS = mapOf(
        Settings.Font.NORMAL to (R.id.title to R.id.artist),
        Settings.Font.POSTER to (R.id.title_p to R.id.artist_p),
        Settings.Font.SERIF to (R.id.title_s to R.id.artist_s),
    )

    private const val OFF_ICON = 0xFF3A3A3A.toInt()

    /**
     * Texts drawn in the theme's font beyond title and artist, with what the layouts write in the
     * separators. RemoteViews can't set a font, but a text can carry it (a typeface span); only the
     * ticking time can't, so it has a serif twin, position_s.
     */
    private val SEPARATORS = mapOf(R.id.sep1 to "·", R.id.sep2 to " / ", R.id.sep3 to " · ")

    /** Dimming of ⏮ and ⏭ while they can't do anything ("Resume on <app>"). */
    private const val OFF_BUTTON_ALPHA = 0.35f

    /** Views shown only while a session is live. */
    private val LIVE_ONLY = intArrayOf(R.id.btn_prev, R.id.btn_next, R.id.progress_row, R.id.progress, R.id.time_row)
    private val SLOTS = intArrayOf(R.id.slot1, R.id.slot2)

    // For the "System colours" background.
    private val TEXTS = intArrayOf(
        R.id.title, R.id.artist, R.id.title_p, R.id.artist_p, R.id.title_s, R.id.artist_s, R.id.app_name, R.id.device_name, R.id.position, R.id.position_s, R.id.duration,
        R.id.resume_text, R.id.sep1, R.id.sep2, R.id.sep3,
    )
    private val ICONS = intArrayOf(
        R.id.device_icon, R.id.btn_prev, R.id.btn_next, R.id.resume_icon, R.id.slot1, R.id.slot2,
    )

    private fun ids(ctx: Context): IntArray = AppWidgetManager.getInstance(ctx)
        .getAppWidgetIds(ComponentName(ctx, MediaWidgetProvider::class.java))

    /**
     * The size, in dp, the launcher lays this widget out at, or null if it hasn't said.
     * Some launchers (One UI) lay it out larger and then shrink the whole widget to fit the cells.
     */
    fun sizeOf(ctx: Context, id: Int): SizeF? {
        val o = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id)
        o.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
            ?.firstOrNull { it.width > 0 && it.height > 0 }
            ?.let { return it }
        val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        return if (w > 0 && h > 0) SizeF(w.toFloat(), h.toFloat()) else null
    }

    /** Large layout unless the widget is too small for it, as the launcher would pick. */
    internal fun isLarge(size: SizeF?) =
        size == null || (size.width >= SIZE_LARGE.width - 1 && size.height >= SIZE_LARGE.height - 1)

    /** Size of the first large widget on the Home screen, for the app's previews. */
    fun previewSize(ctx: Context): SizeF =
        ids(ctx).asSequence().mapNotNull { sizeOf(ctx, it) }.firstOrNull { isLarge(it) } ?: SIZE_PREVIEW

    /** Redraws every widget. Returns true while something is playing. */
    fun updateAll(ctx: Context): Boolean {
        val ids = ids(ctx)
        if (ids.isEmpty()) return false
        val s = buildState(ctx)
        // The theme of the app on show (or last played); the Default one when there is none.
        val theme = Settings.themeFor(ctx, s.pkg)
        // One layout per widget, picked from its size, rather than a size map: the system
        // merges partial updates (the progress) only into a single layout, never into a map.
        val mgr = AppWidgetManager.getInstance(ctx)
        val built = mutableMapOf<Boolean, RemoteViews>()
        for (id in ids) {
            val large = isLarge(sizeOf(ctx, id))
            mgr.updateAppWidget(id, built.getOrPut(large) { views(ctx, s, theme, large) })
        }
        DevTools.noteUpdate(full = true)
        return s.playing
    }

    /** Cheap refresh of the progress bar and elapsed time only. */
    fun updateProgress(ctx: Context) {
        // A test state is fixed: the progress of what really plays must not move it.
        if (DevTools.isForcing(ctx)) return
        val ids = ids(ctx)
        if (ids.isEmpty()) return
        val c = SessionHub.current(ctx) ?: return
        val duration = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
        val pos = SessionHub.positionMs(c)
        val playing = SessionHub.isPlaying(c)
        val speed = c.playbackState?.playbackSpeed ?: 1f
        // Only the large layout has a progress bar.
        val large = ids.filter { isLarge(sizeOf(ctx, it)) }.toIntArray()
        if (large.isEmpty()) return
        // The layout already on the widget: a new app with another theme gets a full update first.
        val rv = RemoteViews(ctx.packageName, Settings.themeFor(ctx, c.packageName).layout.res)
        setProgress(rv, pos, duration, playing, speed)
        AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(large, rv)
        DevTools.noteUpdate(full = false)
    }

    /** The large widget as it would look with this theme, for the app's previews. */
    fun preview(ctx: Context, s: State, theme: Settings.Theme): RemoteViews =
        views(ctx, s, theme, true)

    /** What the widget shows now; an example track when there is nothing to show. */
    fun stateForPreview(ctx: Context): State {
        DevTools.state(ctx)?.let { return it }
        val s = buildState(ctx)
        // The sample is made up, so is its device: never the name of the user's own headphones.
        return if (s.pkg != null) s else sampleState(ctx, OutputDevice.Info(ctx.getString(R.string.output_wired), R.drawable.ic_headphones))
    }

    /** What the widget shows: a test state in the Dev build when one is set, otherwise [realState]. */
    fun buildState(ctx: Context): State = DevTools.state(ctx) ?: realState(ctx)

    /** What is really playing, or the last thing played. */
    internal fun realState(ctx: Context): State {
        val sessions = SessionHub.sessions(ctx)
        val c = sessions?.let { SessionHub.select(ctx, it) }
        val device = OutputDevice.current(ctx, c)
        if (sessions == null) return emptyState(ctx, Source.NO_ACCESS, device)
        if (c != null) return liveState(ctx, c, device)

        val last = LastPlayed.load(ctx) ?: return emptyState(ctx, Source.EMPTY, device)
        return State(
            source = Source.LAST, playing = false,
            pkg = last.pkg, appName = AppInfo.label(ctx, last.pkg), appIcon = AppInfo.icon(ctx, last.pkg),
            title = last.title, artist = last.artist,
            key = last.key, cover = LastPlayed.loadCover(ctx, last.key) ?: DefaultArt.cover(ctx), accent = last.accent,
            positionMs = 0, durationMs = 0, speed = 1f,
            open = AppInfo.launchIntent(ctx, last.pkg), device = device, extras = emptyList(),
        )
    }

    private var lastSavedKey: String? = null

    private fun liveState(ctx: Context, c: MediaController, device: OutputDevice.Info): State {
        val md = c.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: md?.description?.title?.toString()
            ?: ""
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: md?.description?.subtitle?.toString()
            ?: ""
        val cover = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

        val key = listOf(c.packageName, title, artist, cover?.width, cover?.height).joinToString("|")
        val shown = cover ?: DefaultArt.cover(ctx)
        val accent = Art.accent(key, shown)
        if (key != lastSavedKey) {
            lastSavedKey = key
            LastPlayed.save(ctx, LastPlayed.Entry(key, c.packageName, title, artist, accent), cover)
        }

        return State(
            source = Source.LIVE, playing = SessionHub.isPlaying(c),
            pkg = c.packageName,
            appName = AppInfo.label(ctx, c.packageName), appIcon = AppInfo.icon(ctx, c.packageName),
            title = title, artist = artist,
            key = key, cover = shown, accent = accent,
            positionMs = SessionHub.positionMs(c),
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
            speed = c.playbackState?.playbackSpeed ?: 1f,
            open = c.sessionActivity ?: AppInfo.launchIntent(ctx, c.packageName),
            device = device,
            extras = ExtraButtons.forSession(ctx, c),
        )
    }

    internal fun emptyState(ctx: Context, source: Source, device: OutputDevice.Info): State {
        val access = source != Source.NO_ACCESS
        return State(
            source = source, playing = false, pkg = null,
            appName = "", appIcon = null,
            title = ctx.getString(if (access) R.string.empty_title else R.string.no_access_title),
            artist = ctx.getString(if (access) R.string.empty_subtitle else R.string.no_access_subtitle),
            key = DefaultArt.KEY, cover = DefaultArt.cover(ctx), accent = Art.accent(DefaultArt.KEY, DefaultArt.cover(ctx)), positionMs = 0, durationMs = 0, speed = 1f,
            open = if (access) null else activityIntent(ctx, Intent(ctx, MainActivity::class.java), 10),
            device = device, extras = emptyList(),
        )
    }

    internal fun sampleState(ctx: Context, device: OutputDevice.Info): State {
        val cover = DefaultArt.cover(ctx)
        return State(
            source = Source.SAMPLE, playing = true, pkg = ctx.packageName,
            appName = ctx.getString(R.string.sample_app), appIcon = null,
            title = ctx.getString(R.string.sample_title), artist = ctx.getString(R.string.sample_artist),
            key = DefaultArt.KEY, cover = cover, accent = Art.accent(DefaultArt.KEY, cover),
            positionMs = 57_000, durationMs = 115_000, speed = 1f,
            open = null, device = device, extras = emptyList(),
        )
    }

    /** The widget for [s] in [theme]: the theme's style when [large], the small one-line widget otherwise. */
    internal fun views(ctx: Context, s: State, theme: Settings.Theme, large: Boolean): RemoteViews {
        val layout = theme.layout
        val bg = theme.background
        val rv = RemoteViews(ctx.packageName, if (large) layout.res else R.layout.widget_small)
        val off = !s.live
        val system = bg == Background.SYSTEM

        // Background
        val bgBitmap = if (system) null else Art.background(s.key, s.cover, bg, off)
        if (bgBitmap != null) {
            rv.setImageViewBitmap(R.id.bg_image, bgBitmap)
            rv.setViewVisibility(R.id.bg_image, View.VISIBLE)
        } else {
            rv.setViewVisibility(R.id.bg_image, View.GONE)
        }
        if (system) tintSystem(rv, off)

        // Cover tile or disc
        if (large && (layout == Layout.COVER || layout == Layout.DISC)) {
            val art = when {
                layout == Layout.COVER -> Art.tile(s.key, s.cover, off)
                // Without a cover the Disc gets the default record centred on its spindle.
                s.cover === DefaultArt.cover(ctx) -> Art.disc(DefaultArt.DISC_KEY, DefaultArt.disc(ctx), off)
                else -> Art.disc(s.key, s.cover, off)
            }
            if (art != null) {
                rv.setImageViewBitmap(R.id.cover, art)
                rv.setViewVisibility(R.id.cover, View.VISIBLE)
            } else {
                rv.setViewVisibility(R.id.cover, View.GONE)
            }
        }

        setTexts(rv, s, theme, large)
        s.open?.let { rv.setOnClickPendingIntent(R.id.widget_root, it) }

        // App
        if (s.pkg != null) {
            rv.setViewVisibility(R.id.chip_app, View.VISIBLE)
            if (s.appIcon != null) rv.setImageViewBitmap(R.id.app_icon, s.appIcon)
            else rv.setImageViewResource(R.id.app_icon, R.drawable.ic_music)
            // Where the app is only an icon at the left edge, pull the generic note in to line up
            // with the title (its glyph sits inside its box); a real app icon already fills its box.
            if (large && (layout == Layout.EDGE_LINE || layout == Layout.DISC)) {
                rv.setViewLayoutMargin(R.id.chip_app, RemoteViews.MARGIN_START, if (s.appIcon == null) -4f else 0f, TypedValue.COMPLEX_UNIT_DIP)
            }
            s.open?.let { rv.setOnClickPendingIntent(R.id.chip_app, it) }
        } else {
            // Gone in the large styles, so the output device moves to where the app was (with
            // INVISIBLE it stayed after an empty gap); the small widget keeps the app's place.
            val hide = if (large) View.GONE else View.INVISIBLE
            rv.setViewVisibility(R.id.chip_app, hide)
            rv.setViewVisibility(R.id.sep1, hide)
            if (!large) rv.setImageViewResource(R.id.app_icon, R.drawable.ic_music)
        }

        // Output device
        val serif = large && theme.font == Settings.Font.SERIF
        rv.setTextViewText(R.id.device_name, inFont(s.device.name, serif))
        if (s.pkg != null) rv.setTextViewText(R.id.app_name, inFont(s.appName, serif))
        if (large) {
            for ((id, text) in SEPARATORS) rv.setTextViewText(id, inFont(text, serif))
            rv.setViewVisibility(R.id.position, if (serif) View.GONE else View.VISIBLE)
            rv.setViewVisibility(R.id.position_s, if (serif) View.VISIBLE else View.GONE)
        }
        rv.setImageViewResource(R.id.device_icon, s.device.icon)

        // Play button: present once access is granted and there is something to play or resume.
        val canPlay = s.access && s.pkg != null
        rv.setViewVisibility(R.id.btn_play, if (canPlay) View.VISIBLE else View.GONE)
        rv.setImageViewResource(R.id.play_icon, if (s.playing) R.drawable.ic_pause else R.drawable.ic_play)
        if (!system) rv.setInt(R.id.play_icon, "setColorFilter", if (off) OFF_ICON else s.accent)
        rv.setOnClickPendingIntent(R.id.btn_play, broadcast(ctx, MediaWidgetProvider.ACTION_PLAY_PAUSE, 1))

        // Live controls, or "Resume on <app>"
        val liveVis = if (s.live) View.VISIBLE else View.GONE
        for (id in LIVE_ONLY) rv.setViewVisibility(id, liveVis)
        val resume = off && canPlay
        rv.setViewVisibility(R.id.resume_row, if (resume) View.VISIBLE else View.GONE)
        // Next to Play, ⏮ and ⏭ stay while resuming, dimmed and inert, so Play doesn't move.
        // Play grande keeps them in its progress row, which goes away with the time.
        val dimmed = resume && (!large || layout != Layout.BIG_PLAY)
        for (id in intArrayOf(R.id.btn_prev, R.id.btn_next)) {
            rv.setFloat(id, "setAlpha", if (dimmed) OFF_BUTTON_ALPHA else 1f)
            if (dimmed) {
                rv.setViewVisibility(id, View.VISIBLE)
                rv.setOnClickPendingIntent(id, null)
            }
        }
        if (resume) {
            rv.setTextViewText(R.id.resume_text, inFont(ctx.getString(R.string.resume_on, s.appName), serif))
            if (!large) rv.setViewVisibility(R.id.artist, View.GONE)
        }
        if (s.live) {
            setProgress(rv, s.positionMs, s.durationMs, s.playing, s.speed)
            rv.setTextViewText(R.id.duration, inFont(formatTime(s.durationMs), serif))
            rv.setOnClickPendingIntent(R.id.btn_prev, broadcast(ctx, MediaWidgetProvider.ACTION_PREV, 2))
            rv.setOnClickPendingIntent(R.id.btn_next, broadcast(ctx, MediaWidgetProvider.ACTION_NEXT, 3))
        }

        // Extra buttons (reserved slots)
        val extras = if (s.live && large) s.extras else emptyList()
        SLOTS.forEachIndexed { i, id ->
            val e = extras.getOrNull(i)
            if (e == null) {
                rv.setViewVisibility(id, View.GONE)
            } else {
                rv.setViewVisibility(id, View.VISIBLE)
                rv.setImageViewIcon(id, e.icon)
                rv.setContentDescription(id, e.description)
                rv.setOnClickPendingIntent(id, e.intent)
            }
        }
        return rv
    }

    /** Colours for the "System colours" background, resolved by the launcher (light/dark, palette). */
    private fun tintSystem(rv: RemoteViews, off: Boolean) {
        rv.setColorStateList(R.id.widget_root, "setBackgroundTintList", if (off) R.color.sys_bg_off else R.color.sys_bg)
        for (id in TEXTS) rv.setColorStateList(id, "setTextColor", R.color.sys_fg)
        for (id in ICONS) rv.setColorStateList(id, "setImageTintList", R.color.sys_fg)
        for (id in intArrayOf(R.id.chip_app, R.id.chip_device)) {
            rv.setColorStateList(id, "setBackgroundTintList", R.color.sys_chip)
        }
        rv.setColorStateList(R.id.btn_play, "setBackgroundTintList", if (off) R.color.sys_play_off else R.color.sys_play)
        rv.setColorStateList(R.id.play_icon, "setImageTintList", R.color.sys_play_icon)
        rv.setColorStateList(R.id.progress, "setProgressTintList", R.color.sys_fg)
        rv.setColorStateList(R.id.progress, "setProgressBackgroundTintList", R.color.sys_track)
    }

    private fun setProgress(rv: RemoteViews, pos: Long, duration: Long, playing: Boolean, speed: Float) {
        val hasDuration = duration > 0
        rv.setProgressBar(
            R.id.progress, 1000,
            if (hasDuration) ((pos * 1000) / duration).toInt().coerceIn(0, 1000) else 0,
            false,
        )
        // Chronometer ticks by itself; at speeds other than 1x it drifts until the next refresh.
        // Both the normal time and its serif twin: the one not shown ignores it.
        for (id in intArrayOf(R.id.position, R.id.position_s)) {
            rv.setChronometer(
                id,
                SystemClock.elapsedRealtime() - (pos / speed.coerceAtLeast(0.1f)).toLong(),
                null,
                playing && speed == 1f,
            )
            // A stopped Chronometer still recomputes its text from its base whenever the
            // launcher re-applies the views, so while paused the time crept forward: fix it as text.
            if (!(playing && speed == 1f)) rv.setTextViewText(id, formatTime(pos.coerceAtLeast(1)))
        }
    }

    /**
     * Title and artist in the chosen font and size. Each large style holds a Normal, a Poster and a
     * Serif pair of texts (widgets can't change their font), and shows one of them.
     */
    private fun setTexts(rv: RemoteViews, s: State, theme: Settings.Theme, large: Boolean) {
        val layout = theme.layout
        val hasArtist = s.artist.isNotBlank()
        if (!large) {
            rv.setTextViewText(R.id.title, s.title)
            rv.setTextViewText(R.id.artist, s.artist)
            rv.setViewVisibility(R.id.artist, if (hasArtist) View.VISIBLE else View.GONE)
            return
        }
        val font = theme.font
        val poster = font == Settings.Font.POSTER
        val k = theme.textSize.scale
        val (title, artist) = FONT_TEXTS.getValue(font)
        for ((f, pair) in FONT_TEXTS) if (f != font) {
            rv.setViewVisibility(pair.first, View.GONE)
            rv.setViewVisibility(pair.second, View.GONE)
        }
        rv.setTextViewText(title, s.title)
        rv.setTextViewText(artist, s.artist)
        rv.setViewVisibility(title, View.VISIBLE)
        rv.setViewVisibility(artist, if (hasArtist) View.VISIBLE else View.GONE)
        val titleSp = when (font) {
            Settings.Font.POSTER -> layout.titleSp * POSTER_TITLE
            Settings.Font.SERIF -> layout.titleSp * SERIF_TITLE
            Settings.Font.NORMAL -> layout.titleSp
        }
        val artistSp = if (poster) POSTER_ARTIST_SP else layout.artistSp
        rv.setTextViewTextSize(title, TypedValue.COMPLEX_UNIT_SP, titleSp * k)
        rv.setTextViewTextSize(artist, TypedValue.COMPLEX_UNIT_SP, artistSp * k)
        // Line: the artist normally follows the time ("1:01 / 3:31 · Artist"); in Poster it moves up.
        if (layout == Layout.EDGE_LINE) rv.setViewVisibility(R.id.sep3, if (poster || !hasArtist) View.GONE else View.VISIBLE)
    }

    /** [text] in the serif font when [serif], as it is otherwise. */
    private fun inFont(text: CharSequence, serif: Boolean): CharSequence =
        if (!serif) text else android.text.SpannableString(text).apply {
            setSpan(android.text.style.TypefaceSpan("serif"), 0, length, android.text.Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }

    private fun formatTime(ms: Long): String {
        if (ms <= 0) return "--:--"
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    private fun broadcast(ctx: Context, action: String, req: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, req,
            Intent(ctx, MediaWidgetProvider::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun activityIntent(ctx: Context, intent: Intent, req: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx, req, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

}

/** Everything drawn from a cover, cached by track, style and on/off state. */
object Art {
    private val cache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 24
    }
    private val accents = HashMap<String, Int>()

    @Synchronized
    private fun cached(key: String, make: () -> Bitmap?): Bitmap? {
        cache[key]?.let { return it }
        val b = runCatching { make() }.getOrNull() ?: return null
        cache[key] = b
        return b
    }

    @Synchronized
    fun accent(key: String, cover: Bitmap?): Int {
        if (cover == null) return 0xFF2C2C2C.toInt()
        return accents.getOrPut(key) { BackgroundRenderer.accent(cover) }
    }

    fun background(key: String, cover: Bitmap?, style: Settings.Background, off: Boolean): Bitmap? {
        cover ?: return null
        if (off) {
            val on = background(key, cover, style, false) ?: return null
            return cached("$key|bg|${style.key}|off") { BackgroundRenderer.dim(on) }
        }
        return cached("$key|bg|${style.key}") { BackgroundRenderer.render(cover, style) }
    }

    fun tile(key: String, cover: Bitmap?, off: Boolean): Bitmap? {
        cover ?: return null
        val on = cached("$key|tile") { BackgroundRenderer.tile(cover) } ?: return null
        return if (off) cached("$key|tile|off") { BackgroundRenderer.dim(on, 0.75f) } else on
    }

    fun disc(key: String, cover: Bitmap?, off: Boolean): Bitmap? {
        cover ?: return null
        val on = cached("$key|disc") { BackgroundRenderer.disc(cover) } ?: return null
        return if (off) cached("$key|disc|off") { BackgroundRenderer.dim(on, 0.75f) } else on
    }
}

/**
 * The cover used when there is none: nothing played yet, or an app that gives no artwork.
 * Drawn from a vector, so the backgrounds and the accent come from it like from a real cover.
 */
object DefaultArt {
    const val KEY = "default"
    const val DISC_KEY = "default-disc"
    @Volatile private var bitmap: Bitmap? = null
    @Volatile private var discBitmap: Bitmap? = null

    /** The same record, centred: for the Disc style, where it sits on the turntable's spindle. */
    fun disc(ctx: Context): Bitmap = discBitmap ?: synchronized(this) {
        discBitmap ?: Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).also {
            val d = ctx.getDrawable(R.drawable.default_disc)!!
            d.setBounds(0, 0, 512, 512)
            d.draw(Canvas(it))
            discBitmap = it
        }
    }

    fun cover(ctx: Context): Bitmap = bitmap ?: synchronized(this) {
        bitmap ?: Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).also {
            val d = ctx.getDrawable(R.drawable.default_cover)!!
            d.setBounds(0, 0, 512, 512)
            d.draw(Canvas(it))
            bitmap = it
        }
    }
}

/** Name, icon and launch intent of another app. */
object AppInfo {
    private val labels = mutableMapOf<String, String>()
    private val icons = mutableMapOf<String, Bitmap?>()

    fun label(ctx: Context, pkg: String): String = labels.getOrPut(pkg) {
        runCatching {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrNull()?.takeIf { it.isNotBlank() && it != pkg }
            ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }

    fun icon(ctx: Context, pkg: String): Bitmap? = icons.getOrPut(pkg) {
        runCatching {
            val d = ctx.packageManager.getApplicationIcon(pkg)
            val size = (24 * ctx.resources.displayMetrics.density).toInt()
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
                d.setBounds(0, 0, size, size)
                d.draw(Canvas(it))
            }
        }.getOrNull()
    }

    fun launchIntent(ctx: Context, pkg: String): PendingIntent? =
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let {
            PendingIntent.getActivity(ctx, pkg.hashCode(), it, PendingIntent.FLAG_IMMUTABLE)
        }
}
