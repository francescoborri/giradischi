package io.github.francescoborri.giradischi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.notification.NotificationListenerService

/**
 * Kept alive by the system once notification access is granted. Watches media sessions
 * and audio outputs and refreshes the widget when anything changes.
 */
class MediaListenerService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private var msm: MediaSessionManager? = null
    private val watched = mutableMapOf<MediaController, MediaController.Callback>()

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener {
        watch(it.orEmpty())
        scheduleUpdate()
    }

    private val audioCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = scheduleUpdate()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = scheduleUpdate()
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = scheduleUpdate()
    }

    private val updateRunnable = Runnable { update() }
    private val tickRunnable = object : Runnable {
        override fun run() {
            WidgetUpdater.updateProgress(this@MediaListenerService)
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onListenerConnected() {
        val m = getSystemService(MediaSessionManager::class.java)
        msm = m
        val cn = SessionHub.listenerComponent(this)
        m.addOnActiveSessionsChangedListener(sessionsListener, cn, handler)
        watch(m.getActiveSessions(cn))
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(audioCallback, handler)
        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        })
        scheduleUpdate()
    }

    override fun onListenerDisconnected() {
        msm?.removeOnActiveSessionsChangedListener(sessionsListener)
        msm = null
        watch(emptyList())
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(audioCallback)
        runCatching { unregisterReceiver(screenReceiver) }
        handler.removeCallbacksAndMessages(null)
    }

    private fun watch(list: List<MediaController>) {
        Settings.markSeen(this, list.map { it.packageName })
        watched.forEach { (c, cb) -> c.unregisterCallback(cb) }
        watched.clear()
        for (c in list) {
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = scheduleUpdate()
                override fun onMetadataChanged(metadata: MediaMetadata?) = scheduleUpdate()
                override fun onSessionDestroyed() = scheduleUpdate()
                override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) = scheduleUpdate()
            }
            c.registerCallback(cb, handler)
            watched[c] = cb
        }
    }

    private fun scheduleUpdate() {
        handler.removeCallbacks(updateRunnable)
        handler.postDelayed(updateRunnable, DEBOUNCE_MS)
    }

    private fun update() {
        val playing = WidgetUpdater.updateAll(this)
        handler.removeCallbacks(tickRunnable)
        if (playing && getSystemService(PowerManager::class.java).isInteractive) {
            handler.postDelayed(tickRunnable, TICK_MS)
        }
    }

    companion object {
        private const val DEBOUNCE_MS = 250L
        private const val TICK_MS = 5_000L
    }
}
