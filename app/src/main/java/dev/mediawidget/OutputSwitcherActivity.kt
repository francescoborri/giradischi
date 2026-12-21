package dev.mediawidget

import android.app.Activity
import android.content.Intent
import android.media.MediaRouter2
import android.os.Build
import android.os.Bundle
import android.provider.Settings

/**
 * Invisible trampoline opened by the output-device chip: shows the system output switcher
 * for the playing app, falling back to Bluetooth settings where the switcher can't be opened.
 */
class OutputSwitcherActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(EXTRA_PACKAGE)
        openMediaOutputPanel(pkg) || openRouterSwitcher() || openBluetoothSettings()
        finish()
    }

    private fun openMediaOutputPanel(pkg: String?): Boolean = runCatching {
        val i = Intent("com.android.settings.panel.action.MEDIA_OUTPUT")
            .putExtra("com.android.settings.panel.extra.PACKAGE_NAME", pkg ?: packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (i.resolveActivity(packageManager) == null) return false
        startActivity(i)
        true
    }.getOrDefault(false)

    private fun openRouterSwitcher(): Boolean =
        Build.VERSION.SDK_INT >= 34 &&
            runCatching { MediaRouter2.getInstance(this).showSystemOutputSwitcher() }.getOrDefault(false)

    private fun openBluetoothSettings(): Boolean = runCatching {
        startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    companion object {
        const val EXTRA_PACKAGE = "pkg"
    }
}
