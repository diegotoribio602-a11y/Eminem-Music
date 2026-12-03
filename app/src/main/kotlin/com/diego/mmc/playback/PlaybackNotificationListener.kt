/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.playback

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.media3.common.Player
import com.diego.mmc.constants.PauseOnNotificationKey
import com.diego.mmc.constants.ReadNotificationBodyKey
import com.diego.mmc.constants.ReadNotificationsCarOnlyKey
import com.diego.mmc.constants.ReadNotificationsKey
import com.diego.mmc.utils.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * M Music v1.9 (#15): pausar cuando llega algo.
 *
 * Cuando llega una notificación (o una nota de voz) y el ajuste está
 * activo, la música se pausa para que Diego pueda escuchar lo que llegó.
 * No se reanuda sola: él vuelve a darle a reproducir cuando quiera.
 *
 * M Music v1.10 (#118–#120): leer las notificaciones en voz alta.
 * Cuando llega una notificación y el ajuste está activo, la aplicación
 * dice en voz alta quién escribe y, si Diego quiere, también el mensaje
 * (con la voz del asistente). Si está sonando música, se pausa primero
 * para que se entienda bien, y no se reanuda sola. Se puede limitar a
 * solo cuando está en el auto (Bluetooth del auto o Android Auto).
 *
 * Las notificaciones de la propia M Music no se leen ni pausan (son las
 * de su propio reproductor). Funciona solo si Diego da el permiso de
 * acceso a notificaciones en los ajustes del teléfono; sin ese permiso el
 * servicio no recibe nada y la función queda apagada.
 */
class PlaybackNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        if (notification.packageName == packageName) return
        scope.launch {
            try {
                val prefs = dataStore.data.first()
                val pauseEnabled = prefs[PauseOnNotificationKey] ?: false
                val readEnabled = prefs[ReadNotificationsKey] ?: false
                if (!pauseEnabled && !readEnabled) return@launch
                val player = NotificationPauseController.player ?: return@launch

                // M Music v1.10 (#119): solo en el auto si está activado.
                if (readEnabled && (prefs[ReadNotificationsCarOnlyKey] == true) && !isCarAudioActive()) {
                    return@launch
                }

                // Pausar la música para que se entienda lo que llegó.
                if (player.isPlaying) {
                    withContext(Dispatchers.Main) {
                        player.pause()
                    }
                }

                // M Music v1.10 (#118): leer la notificación en voz alta.
                if (readEnabled) {
                    readNotificationAloud(notification, prefs[ReadNotificationBodyKey] ?: false)
                }
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "Could not handle notification")
            }
        }
    }

    /** ¿Está sonando el audio por el Bluetooth del auto o Android Auto? */
    private fun isCarAudioActive(): Boolean {
        val audioManager = getSystemService(AUDIO_SERVICE) as? android.media.AudioManager
            ?: return false
        val devices = audioManager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
        return devices.any {
            it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        }
    }

    /** Dice en voz alta quién escribe y, si Diego quiere, el mensaje. */
    private suspend fun readNotificationAloud(
        sbn: StatusBarNotification,
        readBody: Boolean,
    ) {
        // No leer durante una llamada.
        val audioManager = getSystemService(AUDIO_SERVICE) as? android.media.AudioManager
        if (audioManager?.mode == android.media.AudioManager.MODE_IN_CALL) return
        val notification = sbn.notification ?: return
        // No leer notificaciones permanentes (reproductores, sistema).
        if (notification.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0) return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val body = bigText.ifBlank { text }
        if (title.isBlank() && body.isBlank()) return
        val appName =
            runCatching {
                packageManager.getApplicationLabel(
                    packageManager.getApplicationInfo(sbn.packageName, 0),
                ).toString()
            }.getOrDefault(sbn.packageName)
        val spoken =
            when {
                readBody && title.isNotBlank() && body.isNotBlank() -> "$appName: $title dice: $body"
                readBody && body.isNotBlank() -> "$appName: $body"
                title.isNotBlank() -> "$appName: mensaje de $title"
                else -> "$appName: llegó un mensaje"
            }
        Timber.tag(TAG).i("Reading notification aloud: $spoken")
        val announcer =
            com.diego.mmc.utils.VoiceAnnouncer(applicationContext)
        announcer.speak(spoken)
        announcer.shutdown()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PlaybackNotificationListener"
    }
}

/**
 * M Music v1.9 (#15): aquí guarda el servicio de música el reproductor
 * activo, para que el escucha de notificaciones pueda pausarlo. Se pone
 * al arrancar el reproductor y se limpia al apagarlo.
 */
object NotificationPauseController {
    var player: Player? = null
}
