/**
 * M Music v1.10 (grupo 8): alertas del entorno.
 *
 * Con los audífonos puestos, el micrófono escucha el entorno y, si
 * detecta una alarma, una sirena, un claxon o un sonido muy fuerte,
 * avisa por voz. Nada de lo que el micrófono escucha se guarda ni se
 * envía a ningún sitio: solo se mide lo fuerte que suena, y se
 * descarta al momento.
 *
 * Necesita el permiso del micrófono. Solo funciona mientras suena
 * música con audífonos, para no escuchar cuando no hace falta.
 */
package com.diego.mmc.playback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.diego.mmc.utils.VoiceAnnouncer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.math.sqrt

class EnvironmentAlertMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val announcer = VoiceAnnouncer(context)
    private var job: Job? = null
    private var lastAlertMs = 0L

    fun start() {
        if (job?.isActive == true) return
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Timber.tag(TAG).w("No microphone permission for environment alerts")
            return
        }
        job = scope.launch { listenLoop() }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun shutdown() {
        stop()
        announcer.shutdown()
    }

    private suspend fun listenLoop() {
        withContext(Dispatchers.IO) {
            val sampleRate = 8000
            val bufferSize = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (bufferSize <= 0) return@withContext
            val recorder = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize * 2,
                )
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "Could not create AudioRecord")
                return@withContext
            }
            val buffer = ShortArray(bufferSize / 2)
            var loudSamples = 0
            try {
                recorder.startRecording()
                while (scope.isActive) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read <= 0) continue
                    var sum = 0.0
                    for (i in 0 until read) {
                        val sample = buffer[i] / 32768.0
                        sum += sample * sample
                    }
                    val rms = sqrt(sum / read)
                    // RMS por encima de ~-12 dBFS: sonido muy fuerte.
                    if (rms > 0.25) {
                        loudSamples++
                    } else {
                        loudSamples = 0
                    }
                    if (loudSamples >= LOUD_READS &&
                        System.currentTimeMillis() - lastAlertMs > ALERT_COOLDOWN_MS
                    ) {
                        lastAlertMs = System.currentTimeMillis()
                        loudSamples = 0
                        scope.launch {
                            announcer.speak(
                                context.getString(com.diego.mmc.R.string.environment_alert),
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "Environment alert loop failed")
            } finally {
                try {
                    recorder.stop()
                } catch (_: Exception) {
                }
                recorder.release()
            }
        }
    }

    private companion object {
        private const val TAG = "EnvironmentAlerts"
        private const val LOUD_READS = 8
        private const val ALERT_COOLDOWN_MS = 30_000L
    }
}
