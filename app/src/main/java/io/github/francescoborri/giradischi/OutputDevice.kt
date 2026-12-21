package io.github.francescoborri.giradischi

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.session.MediaController

/** Name and icon of the device media audio is currently routed to. */
object OutputDevice {

    data class Info(val name: String, val icon: Int)

    private val BLUETOOTH = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST,
        AudioDeviceInfo.TYPE_HEARING_AID,
    )
    private val WIRED = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
    )
    private val EXTERNAL = setOf(
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_DOCK,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_AUX_LINE,
    )
    private val HDMI = setOf(
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HDMI_EARC,
    )

    fun current(ctx: Context, controller: MediaController?): Info {
        if (controller?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE) {
            return Info(ctx.getString(R.string.output_remote), R.drawable.ic_cast)
        }
        val am = ctx.getSystemService(AudioManager::class.java)
        val routed = runCatching {
            am.getAudioDevicesForAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
            ).firstOrNull()
        }.getOrNull()
        val dev = routed ?: am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).maxByOrNull { rank(it.type) }

        val product = dev?.productName?.toString()?.trim().orEmpty()
        return when (dev?.type) {
            in BLUETOOTH -> Info(
                product.ifEmpty { ctx.getString(R.string.output_bluetooth) },
                if (dev?.type == AudioDeviceInfo.TYPE_BLE_SPEAKER) R.drawable.ic_speaker else R.drawable.ic_headphones,
            )
            in WIRED -> Info(ctx.getString(R.string.output_wired), R.drawable.ic_headphones)
            in EXTERNAL -> Info(product.ifEmpty { ctx.getString(R.string.output_external) }, R.drawable.ic_speaker)
            in HDMI -> Info("HDMI", R.drawable.ic_cast)
            else -> Info(ctx.getString(R.string.output_phone), R.drawable.ic_phone)
        }
    }

    private fun rank(type: Int) = when (type) {
        in BLUETOOTH -> 4
        in WIRED -> 3
        in EXTERNAL, in HDMI -> 2
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 1
        else -> 0
    }
}
