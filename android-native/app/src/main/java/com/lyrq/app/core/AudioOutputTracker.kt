package com.lyrq.app.core

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import java.util.Locale

data class AudioOutputProfile(
    val key: String,
    val label: String,
)

/**
 * Tracks the active Android audio output (Bluetooth, USB, Wired, Speaker) with zero
 * permissions so SettingsStore can auto-apply a separate lyrics timing offset per device.
 */
object AudioOutputTracker {
    private val nonAlnumRegex = Regex("""[^a-z0-9]+""")

    private var audioManager: AudioManager? = null
    private var callback: AudioDeviceCallback? = null
    private var onChanged: ((AudioOutputProfile) -> Unit)? = null

    fun start(context: Context, listener: (AudioOutputProfile) -> Unit) {
        stop()
        val mgr = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager = mgr
        onChanged = listener

        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                emitCurrent(mgr)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                emitCurrent(mgr)
            }
        }
        callback = cb
        mgr.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
        emitCurrent(mgr)
    }

    fun stop() {
        val mgr = audioManager
        val cb = callback
        if (mgr != null && cb != null) {
            runCatching { mgr.unregisterAudioDeviceCallback(cb) }
        }
        callback = null
        audioManager = null
        onChanged = null
    }

    private fun emitCurrent(mgr: AudioManager) {
        val profile = detectActiveOutput(mgr)
        onChanged?.invoke(profile)
    }

    private fun detectActiveOutput(mgr: AudioManager): AudioOutputProfile {
        val outputs = runCatching {
            mgr.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        }.getOrDefault(emptyList())

        val bt = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        }
        if (bt != null) {
            val rawName = bt.productName?.toString()?.trim().orEmpty()
            val label = rawName.ifBlank { "Bluetooth Audio" }
            val slug = label.lowercase(Locale.ROOT).replace(nonAlnumRegex, "_").trim('_').ifBlank { "device" }
            return AudioOutputProfile(key = "bt_$slug", label = label)
        }

        val usb = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        if (usb != null) {
            val rawName = usb.productName?.toString()?.trim().orEmpty()
            val label = rawName.ifBlank { "USB Audio" }
            val slug = label.lowercase(Locale.ROOT).replace(nonAlnumRegex, "_").trim('_').ifBlank { "device" }
            return AudioOutputProfile(key = "usb_$slug", label = label)
        }

        val wired = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        }
        if (wired != null) {
            return AudioOutputProfile(key = "wired", label = "Wired Headphones")
        }

        return AudioOutputProfile(key = "speaker", label = "Phone Speaker")
    }
}
