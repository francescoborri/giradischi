package dev.mediawidget

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock

/** Finds the media session the widget should show and sends commands to it. */
object SessionHub {

    /** Apps whose sessions are never shown (voice messages, in-chat videos...). */
    private val EXCLUDED = setOf(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.telegram.plus",
        "org.thunderdog.challegram",
        "com.whatsapp",
    )

    private val ACTIVE_STATES = setOf(
        PlaybackState.STATE_PLAYING,
        PlaybackState.STATE_BUFFERING,
        PlaybackState.STATE_CONNECTING,
        PlaybackState.STATE_FAST_FORWARDING,
        PlaybackState.STATE_REWINDING,
        PlaybackState.STATE_SKIPPING_TO_NEXT,
        PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
        PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM,
    )

    fun listenerComponent(ctx: Context) = ComponentName(ctx, MediaListenerService::class.java)

    /** All sessions, or null when notification access has not been granted. */
    fun sessions(ctx: Context): List<MediaController>? = try {
        ctx.getSystemService(MediaSessionManager::class.java)
            .getActiveSessions(listenerComponent(ctx))
    } catch (_: SecurityException) {
        null
    }

    fun hasAccess(ctx: Context) = sessions(ctx) != null

    private fun stateOf(c: MediaController) = c.playbackState?.state ?: PlaybackState.STATE_NONE

    fun isPlaying(c: MediaController) = stateOf(c) in ACTIVE_STATES

    /**
     * The session to show: the first one that is playing, otherwise the first paused one
     * that has something to show. Sessions come ordered by recency from the system.
     */
    fun select(list: List<MediaController>): MediaController? {
        val valid = list.filter { it.packageName !in EXCLUDED }
        return valid.firstOrNull { isPlaying(it) }
            ?: valid.firstOrNull {
                stateOf(it) == PlaybackState.STATE_PAUSED && it.metadata != null
            }
    }

    fun current(ctx: Context): MediaController? = sessions(ctx)?.let { select(it) }

    /** Position in ms, extrapolated from the last state update while playing. */
    fun positionMs(c: MediaController): Long {
        val st = c.playbackState ?: return 0
        var pos = st.position
        if (st.state == PlaybackState.STATE_PLAYING && st.lastPositionUpdateTime > 0) {
            val dt = SystemClock.elapsedRealtime() - st.lastPositionUpdateTime
            pos += (dt * st.playbackSpeed).toLong()
        }
        return pos.coerceAtLeast(0)
    }

    /** Returns false when there was no live session to send the command to. */
    fun command(ctx: Context, action: String): Boolean {
        val c = current(ctx) ?: return false
        val tc = c.transportControls
        when (action) {
            MediaWidgetProvider.ACTION_PLAY_PAUSE -> if (isPlaying(c)) tc.pause() else tc.play()
            MediaWidgetProvider.ACTION_PREV -> tc.skipToPrevious()
            MediaWidgetProvider.ACTION_NEXT -> tc.skipToNext()
        }
        return true
    }
}
