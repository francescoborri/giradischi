package io.github.francescoborri.giradischi

import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.media.session.MediaController

/**
 * Extra buttons for the two reserved slots of each widget style (all but Minimal).
 *
 * The slots are already in the layouts, hidden. To fill them, return up to two entries
 * here: for example the session's custom actions (like, shuffle...), as the system media
 * notification does, or standard commands chosen in the app (seek ±10 s for podcasts).
 */
object ExtraButtons {

    class Extra(val icon: Icon, val description: CharSequence, val intent: PendingIntent)

    const val SLOTS = 2

    fun forSession(ctx: Context, c: MediaController?): List<Extra> = emptyList()
}
