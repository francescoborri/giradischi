package io.github.francescoborri.giradischi

import android.app.Activity
import android.content.Context
import android.view.View

/**
 * Release build: the Dev tools are not here, every hook does nothing.
 * The real ones are in src/debug, and only "Giradischi Dev" has them.
 */
object DevTools {
    fun state(ctx: Context): WidgetUpdater.State? = null
    fun isForcing(ctx: Context): Boolean = false
    fun noteUpdate(full: Boolean) {}
    fun headerButton(activity: Activity, accent: Int): View? = null
    fun previewTag(ctx: Context): String? = null
}
