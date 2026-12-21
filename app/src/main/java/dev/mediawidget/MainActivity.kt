package dev.mediawidget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Only screen of the app: explains and requests notification access. */
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var grant: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        status = TextView(this).apply { textSize = 17f }
        grant = Button(this).apply {
            text = getString(R.string.grant_access)
            setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(
                            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                            SessionHub.listenerComponent(this@MainActivity).flattenToString(),
                        )
                )
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, pad, pad, pad)
            fitsSystemWindows = true
            addView(TextView(context).apply {
                text = getString(R.string.app_name)
                textSize = 26f
                setPadding(0, 0, 0, pad / 2)
            })
            addView(status)
            addView(grant)
        })
    }

    override fun onResume() {
        super.onResume()
        val ok = SessionHub.hasAccess(this)
        status.text = getString(if (ok) R.string.status_ok else R.string.status_missing)
        grant.text = getString(if (ok) R.string.manage_access else R.string.grant_access)
        WidgetUpdater.updateAll(this)
    }
}
