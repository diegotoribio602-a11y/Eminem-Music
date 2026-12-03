/**
 * M Music v1.10 (#93): ecualizador por dispositivo.
 *
 * Devuelve el nombre del dispositivo por el que sale el sonido ahora
 * mismo (audífonos Bluetooth, audífonos con cable, bocina del teléfono…).
 * Se usa para guardar qué perfil de ecualizador corresponde a cada
 * dispositivo y para aplicar ese perfil cuando Diego se conecta a él.
 */
package com.diego.mmc.utils

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

object AudioDeviceHelper {
    fun currentOutputDeviceName(context: Context): String {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "Altavoz"
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val sink =
            devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP } ?:
                devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                } ?:
                devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                } ?:
                devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER } ?:
                devices.firstOrNull()
        return sink?.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Altavoz"
    }
}
