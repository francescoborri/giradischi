package io.github.francescoborri.giradischi

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService

class MediaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ensureListener(ctx)
        WidgetUpdater.updateAll(ctx)
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) {
        WidgetUpdater.updateAll(ctx)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        when (val action = intent.action) {
            ACTION_PLAY_PAUSE, ACTION_PREV, ACTION_NEXT -> {
                if (SessionHub.command(ctx, action)) return
                if (action != ACTION_PLAY_PAUSE) return
                // Nothing live: try to restart what played last.
                val pending = goAsync()
                Resumer.resume(ctx, LastPlayed.load(ctx)?.pkg) {
                    Handler(Looper.getMainLooper()).postDelayed({
                        WidgetUpdater.updateAll(ctx)
                        pending.finish()
                    }, 1_500)
                }
            }
            else -> super.onReceive(ctx, intent)
        }
    }

    /** Asks the system to bind the listener again if it was killed. */
    private fun ensureListener(ctx: Context) {
        if (SessionHub.hasAccess(ctx)) {
            runCatching { NotificationListenerService.requestRebind(SessionHub.listenerComponent(ctx)) }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "io.github.francescoborri.giradischi.PLAY_PAUSE"
        const val ACTION_PREV = "io.github.francescoborri.giradischi.PREV"
        const val ACTION_NEXT = "io.github.francescoborri.giradischi.NEXT"
    }
}
