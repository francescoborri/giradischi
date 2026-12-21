package io.github.francescoborri.giradischi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** What played last, kept on disk so the widget can offer to resume it after the session is gone. */
object LastPlayed {

    data class Entry(
        val key: String,
        val pkg: String,
        val title: String,
        val artist: String,
        val accent: Int,
    )

    private const val PREFS = "last_played"
    private const val COVER_FILE = "last_cover.webp"
    private const val COVER_MAX = 512

    private var cachedKey: String? = null
    private var cachedCover: Bitmap? = null

    fun load(ctx: Context): Entry? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pkg = p.getString("pkg", null) ?: return null
        return Entry(
            key = p.getString("key", "").orEmpty(),
            pkg = pkg,
            title = p.getString("title", "").orEmpty(),
            artist = p.getString("artist", "").orEmpty(),
            accent = p.getInt("accent", 0xFF1D3B3A.toInt()),
        )
    }

    /** Saves the track and a downscaled copy of its cover (the background is drawn from it). */
    fun save(ctx: Context, e: Entry, cover: Bitmap?) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("key", e.key)
            .putString("pkg", e.pkg)
            .putString("title", e.title)
            .putString("artist", e.artist)
            .putInt("accent", e.accent)
            .apply()
        val f = File(ctx.filesDir, COVER_FILE)
        val small = cover?.let { downscale(it) }
        cachedKey = e.key
        cachedCover = small
        if (small == null) {
            f.delete()
        } else {
            runCatching {
                f.outputStream().use { small.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, it) }
            }
        }
        File(ctx.filesDir, "last_bg.webp").delete() // left over by version 0.1
    }

    fun loadCover(ctx: Context, key: String): Bitmap? {
        if (cachedKey == key) return cachedCover
        val f = File(ctx.filesDir, COVER_FILE)
        cachedCover = if (f.exists()) BitmapFactory.decodeFile(f.path) else null
        cachedKey = key
        return cachedCover
    }

    private fun downscale(b: Bitmap): Bitmap {
        val src = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
        val m = maxOf(src.width, src.height)
        if (m <= COVER_MAX) return src
        val s = COVER_MAX.toFloat() / m
        return Bitmap.createScaledBitmap(src, (src.width * s).toInt(), (src.height * s).toInt(), true)
    }
}
