package io.github.francescoborri.giradischi

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable

/**
 * Finds the apps that can play media. Android has no single reliable flag for that, so
 * several signals are combined:
 *  - a MediaBrowserService (music, podcast and video apps; also chats, for voice messages);
 *  - a receiver for the media buttons;
 *  - the "audio" or "video" app category (precise, but few apps declare it);
 *  - apps the widget has already seen playing, and apps the user added by hand.
 * Only apps with a launcher icon are listed.
 */
object AppCatalog {

    class Entry(
        val pkg: String,
        val label: String,
        val icon: Drawable,
        val reason: Int,
        val suggested: Boolean,
    )

    private const val MEDIA_BROWSER = "android.media.browse.MediaBrowserService"

    /** Categories of apps that can play something but are not media players. */
    private val NON_MEDIA_CATEGORIES = setOf(
        ApplicationInfo.CATEGORY_SOCIAL,
        ApplicationInfo.CATEGORY_PRODUCTIVITY,
        ApplicationInfo.CATEGORY_MAPS,
        ApplicationInfo.CATEGORY_ACCESSIBILITY,
        ApplicationInfo.CATEGORY_IMAGE,
    )

    /** Chats that often declare no category: never suggested. */
    private val CHATS = setOf(
        "org.telegram.messenger", "org.telegram.messenger.web", "org.telegram.plus",
        "org.thunderdog.challegram", "com.whatsapp", "com.whatsapp.w4b",
        "org.thoughtcrime.securesms", "com.facebook.orca", "com.discord",
    )

    private fun launchable(ctx: Context): Map<String, ApplicationInfo> {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, 0)
            .map { it.activityInfo.applicationInfo }
            .filter { it.packageName != ctx.packageName }
            .associateBy { it.packageName }
    }

    private fun browserApps(ctx: Context): Set<String> =
        ctx.packageManager.queryIntentServices(Intent(MEDIA_BROWSER), 0)
            .map { it.serviceInfo.packageName }.toSet()

    private fun buttonApps(ctx: Context): Set<String> =
        ctx.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON), 0)
            .map { it.activityInfo.packageName }.toSet()

    private fun isSuggested(info: ApplicationInfo, browser: Boolean, buttons: Boolean): Boolean {
        val cat = info.category
        if (cat == ApplicationInfo.CATEGORY_AUDIO || cat == ApplicationInfo.CATEGORY_VIDEO) return true
        if (info.packageName in CHATS || cat in NON_MEDIA_CATEGORIES) return false
        return browser || buttons
    }

    private fun reason(info: ApplicationInfo, browser: Boolean, buttons: Boolean, manual: Boolean): Int = when {
        manual -> R.string.reason_manual
        info.category == ApplicationInfo.CATEGORY_AUDIO -> R.string.reason_audio
        info.category == ApplicationInfo.CATEGORY_VIDEO -> R.string.reason_video
        info.packageName in CHATS || info.category == ApplicationInfo.CATEGORY_SOCIAL -> R.string.reason_chat
        browser -> R.string.reason_player
        buttons -> R.string.reason_buttons
        else -> R.string.reason_seen
    }

    /** Media apps to switch on the first time, before the user has chosen. */
    fun suggested(ctx: Context): Set<String> {
        val apps = launchable(ctx)
        val browser = browserApps(ctx)
        val buttons = buttonApps(ctx)
        return apps.values.filter {
            isSuggested(it, it.packageName in browser, it.packageName in buttons)
        }.map { it.packageName }.toSet()
    }

    /** Every app that can play media, suggested ones first, then by name. */
    fun candidates(ctx: Context): List<Entry> {
        val pm = ctx.packageManager
        val apps = launchable(ctx)
        val browser = browserApps(ctx)
        val buttons = buttonApps(ctx)
        val manual = Settings.manual(ctx)
        val seen = Settings.seen(ctx)
        val allowed = Settings.allowed(ctx)
        val pkgs = apps.keys.filter {
            val info = apps.getValue(it)
            it in browser || it in buttons || it in seen || it in manual || it in allowed ||
                info.category == ApplicationInfo.CATEGORY_AUDIO || info.category == ApplicationInfo.CATEGORY_VIDEO
        }
        return pkgs.map { pkg ->
            val info = apps.getValue(pkg)
            val b = pkg in browser
            val k = pkg in buttons
            Entry(
                pkg = pkg,
                label = pm.getApplicationLabel(info).toString(),
                icon = pm.getApplicationIcon(info),
                reason = reason(info, b, k, pkg in manual),
                suggested = isSuggested(info, b, k) || pkg in manual,
            )
        }.sortedWith(compareBy<Entry>({ !it.suggested }, { it.label.lowercase() }))
    }

    /** All launchable apps that are not already candidates, for "add another app". */
    fun others(ctx: Context, exclude: Set<String>): List<Pair<String, String>> {
        val pm = ctx.packageManager
        return launchable(ctx).values
            .filter { it.packageName !in exclude }
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }
    }
}
