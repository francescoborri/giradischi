package dev.mediawidget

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
    private const val BG_FILE = "last_bg.webp"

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

    fun save(ctx: Context, e: Entry, bg: Bitmap?) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("key", e.key)
            .putString("pkg", e.pkg)
            .putString("title", e.title)
            .putString("artist", e.artist)
            .putInt("accent", e.accent)
            .apply()
        val f = File(ctx.filesDir, BG_FILE)
        if (bg == null) {
            f.delete()
        } else {
            runCatching {
                f.outputStream().use { bg.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, it) }
            }
        }
    }

    fun loadBackground(ctx: Context): Bitmap? {
        val f = File(ctx.filesDir, BG_FILE)
        return if (f.exists()) BitmapFactory.decodeFile(f.path) else null
    }
}
