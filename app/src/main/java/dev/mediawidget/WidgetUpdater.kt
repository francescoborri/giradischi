package dev.mediawidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaMetadata
import android.media.session.MediaController
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews

/** Builds the widget's state from the current session (or the last one) and draws it. */
object WidgetUpdater {

    private data class State(
        val access: Boolean,
        val live: Boolean,
        val playing: Boolean,
        val pkg: String?,
        val appName: String,
        val appIcon: Bitmap?,
        val title: String,
        val artist: String,
        val bg: Bitmap?,
        val accent: Int,
        val positionMs: Long,
        val durationMs: Long,
        val speed: Float,
        val open: PendingIntent?,
        val device: OutputDevice.Info,
    )

    private val SIZE_SMALL = SizeF(180f, 50f)
    private val SIZE_LARGE = SizeF(250f, 130f)

    /** In-memory cache of the last rendered background, keyed by track. */
    private var bgKey: String? = null
    private var bgCache: BackgroundRenderer.Result? = null

    private fun ids(ctx: Context): IntArray = AppWidgetManager.getInstance(ctx)
        .getAppWidgetIds(ComponentName(ctx, MediaWidgetProvider::class.java))

    /** Redraws every widget. Returns true while something is playing. */
    fun updateAll(ctx: Context): Boolean {
        val ids = ids(ctx)
        if (ids.isEmpty()) return false
        val s = buildState(ctx)
        AppWidgetManager.getInstance(ctx).updateAppWidget(
            ids,
            RemoteViews(mapOf(SIZE_SMALL to views(ctx, s, false), SIZE_LARGE to views(ctx, s, true))),
        )
        return s.playing
    }

    /** Cheap refresh of the progress bar and elapsed time only. */
    fun updateProgress(ctx: Context) {
        val ids = ids(ctx)
        if (ids.isEmpty()) return
        val c = SessionHub.current(ctx) ?: return
        val duration = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
        val pos = SessionHub.positionMs(c)
        val playing = SessionHub.isPlaying(c)
        val speed = c.playbackState?.playbackSpeed ?: 1f
        val small = RemoteViews(ctx.packageName, R.layout.widget_small)
        val large = RemoteViews(ctx.packageName, R.layout.widget_large)
        setProgress(large, pos, duration, playing, speed)
        AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(
            ids, RemoteViews(mapOf(SIZE_SMALL to small, SIZE_LARGE to large)),
        )
    }

    private fun buildState(ctx: Context): State {
        val sessions = SessionHub.sessions(ctx)
        val c = sessions?.let { SessionHub.select(it) }
        val device = OutputDevice.current(ctx, c)
        if (sessions == null) {
            return emptyState(ctx, access = false, device = device)
        }
        if (c != null) return liveState(ctx, c, device)

        val last = LastPlayed.load(ctx) ?: return emptyState(ctx, access = true, device = device)
        val bg = if (bgKey == last.key && bgCache != null) bgCache!!.bitmap else LastPlayed.loadBackground(ctx)
        return State(
            access = true, live = false, playing = false,
            pkg = last.pkg, appName = AppInfo.label(ctx, last.pkg), appIcon = AppInfo.icon(ctx, last.pkg),
            title = last.title, artist = last.artist,
            bg = bg, accent = last.accent,
            positionMs = 0, durationMs = 0, speed = 1f,
            open = AppInfo.launchIntent(ctx, last.pkg), device = device,
        )
    }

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
        if (key != bgKey) {
            bgKey = key
            bgCache = cover?.let { runCatching { BackgroundRenderer.render(it) }.getOrNull() }
            LastPlayed.save(
                ctx,
                LastPlayed.Entry(key, c.packageName, title, artist, bgCache?.accent ?: DEFAULT_ACCENT),
                bgCache?.bitmap,
            )
        }

        return State(
            access = true, live = true, playing = SessionHub.isPlaying(c),
            pkg = c.packageName,
            appName = AppInfo.label(ctx, c.packageName), appIcon = AppInfo.icon(ctx, c.packageName),
            title = title, artist = artist,
            bg = bgCache?.bitmap, accent = bgCache?.accent ?: DEFAULT_ACCENT,
            positionMs = SessionHub.positionMs(c),
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
            speed = c.playbackState?.playbackSpeed ?: 1f,
            open = c.sessionActivity ?: AppInfo.launchIntent(ctx, c.packageName),
            device = device,
        )
    }

    private fun emptyState(ctx: Context, access: Boolean, device: OutputDevice.Info) = State(
        access = access, live = false, playing = false, pkg = null,
        appName = "", appIcon = null,
        title = ctx.getString(if (access) R.string.empty_title else R.string.no_access_title),
        artist = ctx.getString(if (access) R.string.empty_subtitle else R.string.no_access_subtitle),
        bg = null, accent = DEFAULT_ACCENT, positionMs = 0, durationMs = 0, speed = 1f,
        open = if (access) null else activityIntent(ctx, Intent(ctx, MainActivity::class.java), 10),
        device = device,
    )

    private fun views(ctx: Context, s: State, large: Boolean): RemoteViews {
        val rv = RemoteViews(ctx.packageName, if (large) R.layout.widget_large else R.layout.widget_small)

        if (s.bg != null) {
            rv.setImageViewBitmap(R.id.bg_image, s.bg)
            rv.setViewVisibility(R.id.bg_image, View.VISIBLE)
        } else {
            rv.setViewVisibility(R.id.bg_image, View.GONE)
        }

        rv.setTextViewText(R.id.title, s.title)
        rv.setTextViewText(R.id.artist, s.artist)
        rv.setViewVisibility(R.id.artist, if (s.artist.isBlank()) View.GONE else View.VISIBLE)

        s.open?.let { rv.setOnClickPendingIntent(R.id.widget_root, it) }

        // Play button: always present once access is granted; it resumes when nothing is live.
        val showControls = s.access && s.pkg != null
        rv.setViewVisibility(R.id.btn_play, if (showControls) View.VISIBLE else View.GONE)
        rv.setImageViewResource(R.id.play_icon, if (s.playing) R.drawable.ic_pause else R.drawable.ic_play)
        rv.setInt(R.id.play_icon, "setColorFilter", s.accent)
        rv.setOnClickPendingIntent(R.id.btn_play, broadcast(ctx, MediaWidgetProvider.ACTION_PLAY_PAUSE, 1))

        if (large) {
            // App chip
            if (s.pkg != null) {
                rv.setViewVisibility(R.id.chip_app, View.VISIBLE)
                rv.setTextViewText(R.id.app_name, s.appName)
                if (s.appIcon != null) rv.setImageViewBitmap(R.id.app_icon, s.appIcon)
                else rv.setImageViewResource(R.id.app_icon, R.drawable.ic_music)
                s.open?.let { rv.setOnClickPendingIntent(R.id.chip_app, it) }
            } else {
                rv.setViewVisibility(R.id.chip_app, View.INVISIBLE)
            }

            // Output device chip
            rv.setTextViewText(R.id.device_name, s.device.name)
            rv.setImageViewResource(R.id.device_icon, s.device.icon)
            rv.setOnClickPendingIntent(
                R.id.chip_device,
                activityIntent(
                    ctx,
                    Intent(ctx, OutputSwitcherActivity::class.java)
                        .putExtra(OutputSwitcherActivity.EXTRA_PACKAGE, s.pkg),
                    11,
                ),
            )

            // Progress row: only while a session is live.
            rv.setViewVisibility(R.id.progress_row, if (s.live) View.VISIBLE else View.GONE)
            if (s.live) {
                setProgress(rv, s.positionMs, s.durationMs, s.playing, s.speed)
                rv.setTextViewText(R.id.duration, formatTime(s.durationMs))
                rv.setOnClickPendingIntent(R.id.btn_prev, broadcast(ctx, MediaWidgetProvider.ACTION_PREV, 2))
                rv.setOnClickPendingIntent(R.id.btn_next, broadcast(ctx, MediaWidgetProvider.ACTION_NEXT, 3))
            }
        } else {
            if (s.appIcon != null) rv.setImageViewBitmap(R.id.app_icon, s.appIcon)
            else rv.setImageViewResource(R.id.app_icon, R.drawable.ic_music)
            val nav = if (s.live) View.VISIBLE else View.GONE
            rv.setViewVisibility(R.id.btn_prev, nav)
            rv.setViewVisibility(R.id.btn_next, nav)
            rv.setOnClickPendingIntent(R.id.btn_prev, broadcast(ctx, MediaWidgetProvider.ACTION_PREV, 2))
            rv.setOnClickPendingIntent(R.id.btn_next, broadcast(ctx, MediaWidgetProvider.ACTION_NEXT, 3))
        }
        return rv
    }

    private fun setProgress(rv: RemoteViews, pos: Long, duration: Long, playing: Boolean, speed: Float) {
        val hasDuration = duration > 0
        rv.setProgressBar(
            R.id.progress, 1000,
            if (hasDuration) ((pos * 1000) / duration).toInt().coerceIn(0, 1000) else 0,
            false,
        )
        // Chronometer ticks by itself; at speeds other than 1x it drifts until the next refresh.
        rv.setChronometer(
            R.id.position,
            SystemClock.elapsedRealtime() - (pos / speed.coerceAtLeast(0.1f)).toLong(),
            null,
            playing && speed == 1f,
        )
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

    private const val DEFAULT_ACCENT = 0xFF2C2C2C.toInt()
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
