package com.media.usbrecorder.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Build.VERSION_CODES

/** Satu input audio yang bisa dipakai untuk merekam. */
data class InputDevice(
    val id: Int,
    val name: String,
    val type: Int,
    val isUsb: Boolean,
    val sampleRates: IntArray,
    val channelCounts: IntArray,
    val address: String?
) {
    val typeLabel: String
        get() = when (type) {
            AudioDeviceInfo.TYPE_USB_DEVICE -> "USB audio interface"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB accessory"
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Mikrofon internal"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Headset kabel"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
            else -> "Input lain"
        }

    val maxChannels: Int get() = channelCounts.maxOrNull() ?: 1
    val maxSampleRate: Int get() = sampleRates.maxOrNull() ?: 48000
}

/**
 * Membaca daftar input dari AudioManager. USB dideteksi lewat TYPE_USB_DEVICE /
 * TYPE_USB_HEADSET / TYPE_USB_ACCESSORY. Tidak ada fallback diam-diam ke mikrofon internal:
 * pemanggil harus memilih perangkat USB secara eksplisit.
 */
object UsbAudioDevices {

    fun isUsbType(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_ACCESSORY

    fun listInputs(context: Context): List<InputDevice> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .filter { it.isSource }
            .map { info -> info.toInputDevice() }
            .sortedWith(compareByDescending<InputDevice> { it.isUsb }.thenBy { it.name })
    }

    fun usbInputs(context: Context): List<InputDevice> = listInputs(context).filter { it.isUsb }

    fun findById(context: Context, id: Int): InputDevice? =
        listInputs(context).firstOrNull { it.id == id }

    private fun AudioDeviceInfo.toInputDevice(): InputDevice {
        return InputDevice(id, productName.toString(), type, isUsbType(type), sampleRates, channelCounts,
            if (Build.VERSION.SDK_INT >= 28) address else null)
    }

    private fun typeLabelOf(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB audio interface"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB accessory"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Mikrofon internal"
        else -> "Input audio"
    }
}
