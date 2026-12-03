/**
 * M Music v1.10 (grupo 8, #148–#156): salud y bienestar.
 *
 * - Protección auditiva: avisa si el volumen está muy alto, si llevas
 *   muchos minutos seguidos con audífonos, y si llegaste al límite
 *   diario con audífonos. En modo "avisar y bajar", además baja el
 *   volumen. Los minutos con audífonos de cada día se guardan para el
 *   resumen.
 * - Modo estudio: música unos minutos y descanso, una y otra vez,
 *   hasta apagarlo. Presets 25-5 y 50-10, o minutos propios.
 * - Sonido ambiente automático: según la hora del día, pone un sonido
 *   ambiente (bosque por la mañana, lluvia por la tarde, olas por la
 *   noche) mientras suena música.
 *
 * Todo pasa en el teléfono; nada se envía a ningún sitio.
 */
package com.diego.mmc.playback

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.diego.mmc.constants.AmbientMixKey
import com.diego.mmc.constants.AutoAmbientKey
import com.diego.mmc.constants.HeadphoneMinutesJsonKey
import com.diego.mmc.constants.HearingProtectionKey
import com.diego.mmc.constants.StudyBreakMinutesKey
import com.diego.mmc.constants.StudyFocusMinutesKey
import com.diego.mmc.constants.StudyModeKey
import com.diego.mmc.utils.VoiceAnnouncer
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.get
import com.diego.mmc.utils.safeDataStoreEdit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import timber.log.Timber
import java.time.LocalDate

class HealthMonitor(
    private val context: Context,
    private val service: MusicService,
    private val scope: CoroutineScope,
) {
    private val announcer = VoiceAnnouncer(context)
    private var monitorJob: Job? = null
    private var studyJob: Job? = null

    private var continuousHeadphoneMinutes = 0
    private var loudMinutes = 0
    private var lastLoudWarningMs = 0L
    private var lastRestWarningMs = 0L
    private var lastDailyWarningDate: String? = null
    private var lastAmbientHour = -1

    fun start() {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            while (isActive) {
                try {
                    tick()
                } catch (e: Exception) {
                    Timber.tag(TAG).w(e, "HealthMonitor tick failed")
                }
                delay(TICK_MS)
            }
        }
        scope.launch { watchStudyMode() }
    }

    fun stop() {
        monitorJob?.cancel()
        studyJob?.cancel()
        announcer.shutdown()
    }

    private suspend fun tick() {
        val prefs = context.dataStore.data.first()
        val protection = prefs[HearingProtectionKey] ?: "off"
        val playing = runCatching { service.player.isPlaying }.getOrDefault(false)
        val headphones = areHeadphonesConnected()
        val volume = runCatching { service.playerVolume.value }.getOrDefault(1f)

        if (playing && headphones) {
            continuousHeadphoneMinutes++
            addHeadphoneMinute()
            if (protection != "off") {
                // Volumen muy alto varios minutos seguidos.
                if (volume >= LOUD_VOLUME) {
                    loudMinutes++
                    if (loudMinutes >= LOUD_MINUTES &&
                        System.currentTimeMillis() - lastLoudWarningMs > WARN_COOLDOWN_MS
                    ) {
                        lastLoudWarningMs = System.currentTimeMillis()
                        loudMinutes = 0
                        announcer.speak(
                            context.getString(com.diego.mmc.R.string.hearing_warning_loud),
                        )
                        if (protection == "warn_lower") {
                            service.playerVolume.value = 0.6f
                        }
                    }
                } else {
                    loudMinutes = 0
                }
                // Muchos minutos seguidos con audífonos: descansar.
                if (continuousHeadphoneMinutes >= REST_MINUTES &&
                    System.currentTimeMillis() - lastRestWarningMs > WARN_COOLDOWN_MS
                ) {
                    lastRestWarningMs = System.currentTimeMillis()
                    continuousHeadphoneMinutes = 0
                    announcer.speak(
                        context.getString(com.diego.mmc.R.string.hearing_warning_rest),
                    )
                }
                // Límite diario con audífonos.
                val todayMinutes = todayHeadphoneMinutes()
                val today = LocalDate.now().toString()
                if (todayMinutes >= DAILY_LIMIT_MINUTES && lastDailyWarningDate != today) {
                    lastDailyWarningDate = today
                    announcer.speak(
                        context.getString(com.diego.mmc.R.string.hearing_warning_rest),
                    )
                }
            }
        } else {
            continuousHeadphoneMinutes = 0
            loudMinutes = 0
        }

        // Sonido ambiente automático según la hora.
        if (playing && (prefs[AutoAmbientKey] ?: false)) {
            applyAutoAmbient()
        }
    }

    private suspend fun addHeadphoneMinute() {
        val today = LocalDate.now().toString()
        val json = context.dataStore.get(HeadphoneMinutesJsonKey, "{}") ?: "{}"
        val obj = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        obj.put(today, obj.optInt(today, 0) + 1)
        context.safeDataStoreEdit { it[HeadphoneMinutesJsonKey] = obj.toString() }
    }

    suspend fun todayHeadphoneMinutes(): Int {
        val today = LocalDate.now().toString()
        val json = context.dataStore.get(HeadphoneMinutesJsonKey, "{}") ?: "{}"
        return runCatching { JSONObject(json).optInt(today, 0) }.getOrDefault(0)
    }

    private fun areHeadphonesConnected(): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            if (devices.any {
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
            ) return true
        }
        @Suppress("DEPRECATION")
        return audioManager.isWiredHeadsetOn || audioManager.isBluetoothA2dpOn
    }

    private suspend fun applyAutoAmbient() {
        val hour = java.time.LocalTime.now().hour
        if (hour == lastAmbientHour) return
        lastAmbientHour = hour
        val sound = when (hour) {
            in 6..11 -> "forest"
            in 12..17 -> "rain"
            in 18..21 -> "waves"
            else -> "night"
        }
        val current = context.dataStore.get(AmbientMixKey, "{}") ?: "{}"
        val currentSound = runCatching { JSONObject(current).optString("sound") }.getOrDefault("")
        if (currentSound == sound) return
        val mix = JSONObject().apply {
            put("sound", sound)
            put("level", 0.2)
        }
        context.safeDataStoreEdit { it[AmbientMixKey] = mix.toString() }
    }

    /** Modo estudio: observa el ajuste y arranca/para el ciclo. */
    private suspend fun watchStudyMode() {
        var lastMode: String? = null
        while (scope.isActive) {
            val prefs = context.dataStore.data.first()
            val mode = prefs[StudyModeKey] ?: "off"
            if (mode != lastMode) {
                lastMode = mode
                studyJob?.cancel()
                if (mode != "off") {
                    val (focus, breakMinutes) = when (mode) {
                        "25-5" -> 25 to 5
                        "50-10" -> 50 to 10
                        else -> (prefs[StudyFocusMinutesKey] ?: 25) to
                            (prefs[StudyBreakMinutesKey] ?: 5)
                    }
                    studyJob = scope.launch { runStudyCycle(focus, breakMinutes) }
                }
            }
            delay(5_000)
        }
    }

    private suspend fun runStudyCycle(focusMinutes: Int, breakMinutes: Int) {
        while (scope.isActive) {
            delay(focusMinutes * 60_000L)
            if (!scope.isActive) return
            runCatching { service.player.pause() }
            announcer.speak(
                context.getString(com.diego.mmc.R.string.study_break_announce, breakMinutes),
            )
            delay(breakMinutes * 60_000L)
            if (!scope.isActive) return
            runCatching { service.player.play() }
            announcer.speak(context.getString(com.diego.mmc.R.string.study_focus_announce))
        }
    }

    private companion object {
        private const val TAG = "HealthMonitor"
        private const val TICK_MS = 60_000L
        private const val LOUD_VOLUME = 0.8f
        private const val LOUD_MINUTES = 5
        private const val REST_MINUTES = 60
        private const val DAILY_LIMIT_MINUTES = 240
        private const val WARN_COOLDOWN_MS = 30 * 60_000L
    }
}
