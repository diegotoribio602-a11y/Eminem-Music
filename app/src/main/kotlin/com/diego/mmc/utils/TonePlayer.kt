/**
 * M Music v1.10 (#90 prueba de audición, #87 juego 8D): reproductor de
 * tonos puros.
 *
 * Genera un tono senoidal a la frecuencia pedida y lo reproduce con
 * AudioTrack, pudiendo elegir el oído (izquierdo, derecho o los dos) y
 * el volumen. Se usa en la prueba de audición (para medir qué tan bajo
 * escucha Diego cada frecuencia en cada oído) y en el juego 8D (para
 * adivinar de qué lado viene el sonido).
 */
package com.diego.mmc.utils

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

object TonePlayer {
    private const val SAMPLE_RATE = 44100
    private var currentJob: Job? = null
    private var currentTrack: AudioTrack? = null

    enum class Ear { LEFT, RIGHT, BOTH }

    /**
     * Reproduce un tono de [frequencyHz] durante [durationMs], en el oído
     * indicado y con el volumen [volume] (0..1). Llama a [onFinished]
     * cuando termina. Si ya sonaba otro tono, lo corta.
     */
    fun playTone(
        frequencyHz: Int,
        durationMs: Int = 1500,
        ear: Ear = Ear.BOTH,
        volume: Float = 0.5f,
        scope: CoroutineScope,
        onFinished: (() -> Unit)? = null,
    ) {
        stop()
        val samples = (SAMPLE_RATE * durationMs / 1000)
        val buffer = ShortArray(samples)
        // Fundido de entrada y salida de 50 ms para no hacer "clic".
        val fade = (SAMPLE_RATE * 0.05).toInt()
        for (i in buffer.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            var value = sin(2.0 * PI * frequencyHz * t)
            val fadeIn = (i.toFloat() / fade).coerceIn(0f, 1f)
            val fadeOut = ((samples - i).toFloat() / fade).coerceIn(0f, 1f)
            value *= minOf(fadeIn, fadeOut).toDouble()
            buffer[i] = (value * 32767 * volume).toInt().toShort()
        }
        // AudioTrack estéreo: el mismo tono en un canal o en los dos.
        val stereo = ShortArray(samples * 2)
        for (i in buffer.indices) {
            stereo[i * 2] = if (ear == Ear.RIGHT) 0 else buffer[i]
            stereo[i * 2 + 1] = if (ear == Ear.LEFT) 0 else buffer[i]
        }
        val track =
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build(),
                )
                .setBufferSizeInBytes(stereo.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        currentTrack = track
        track.write(stereo, 0, stereo.size)
        track.play()
        currentJob =
            scope.launch(Dispatchers.IO) {
                // Esperar a que termine el tono.
                val playedMs = durationMs.toLong()
                kotlinx.coroutines.delay(playedMs + 100)
                stop()
                onFinished?.invoke()
            }
    }

    fun stop() {
        currentJob?.cancel()
        currentJob = null
        currentTrack?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        currentTrack = null
    }

    /** ¿Está sonando un tono ahora mismo? */
    fun isPlaying(): Boolean = currentTrack?.playState == AudioTrack.PLAYSTATE_PLAYING
}
