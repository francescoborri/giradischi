package io.github.francescoborri.giradischi

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.media.MediaBrowserService
import android.view.KeyEvent

/**
 * Restarts the last played media after its session is gone, the way Android's own media
 * controls do: connect to the app's MediaBrowserService asking for its most recent item,
 * then send play. If the app does not support it, fall back to a media play key, which the
 * system routes to the last app that handled media buttons.
 */
object Resumer {

    private const val TIMEOUT_MS = 6_000L
    private const val KEEP_CONNECTED_MS = 15_000L

    private val handler = Handler(Looper.getMainLooper())
    private var browser: MediaBrowser? = null

    fun resume(ctx: Context, pkg: String?, done: () -> Unit) {
        val app = ctx.applicationContext
        val svc = pkg?.let {
            app.packageManager
                .queryIntentServices(Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(it), 0)
                .firstOrNull()?.serviceInfo
        }
        if (svc == null) {
            playKey(app)
            done()
            return
        }

        browser?.disconnect()
        var finished = false
        fun finish(ok: Boolean) {
            if (finished) return
            finished = true
            if (!ok) playKey(app)
            done()
        }

        lateinit var b: MediaBrowser
        b = MediaBrowser(
            app,
            ComponentName(svc.packageName, svc.name),
            object : MediaBrowser.ConnectionCallback() {
                override fun onConnected() {
                    runCatching { MediaController(app, b.sessionToken).transportControls.play() }
                        .onSuccess { finish(true) }
                        .onFailure { finish(false) }
                    handler.postDelayed({ if (browser === b) disconnect() }, KEEP_CONNECTED_MS)
                }

                override fun onConnectionFailed() {
                    finish(false)
                    if (browser === b) browser = null
                }

                override fun onConnectionSuspended() {
                    if (browser === b) browser = null
                }
            },
            Bundle().apply { putBoolean(MediaBrowserService.BrowserRoot.EXTRA_RECENT, true) },
        )
        browser = b
        handler.postDelayed({
            if (!finished) {
                finish(false)
                if (browser === b) disconnect()
            }
        }, TIMEOUT_MS)
        b.connect()
    }

    private fun disconnect() {
        browser?.disconnect()
        browser = null
    }

    private fun playKey(ctx: Context) {
        val am = ctx.getSystemService(AudioManager::class.java)
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
    }
}
