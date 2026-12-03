/**
 * M Music v1.10 (#9): Modo DJ — detector de ritmo.
 *
 * Procesador de audio que pasa el sonido sin cambiarlo y, mientras la
 * canción suena, aprende su ritmo (pulsaciones por minuto). Funciona con
 * la energía del sonido: mide la energía en ventanas cortas, saca la
 * "envolvente de inicio" (cuánto sube la energía de una ventana a la
 * siguiente, que marca los golpes) y busca con autocorrelación el
 * intervalo que más se repite entre 60 y 180 pulsaciones por minuto.
 * Necesita unos 15 segundos de música con ritmo marcado para dar un
 * resultado; en canciones lentas o sin percusión puede no encontrarlo.
 * El servicio lee [estimateBpm] cuando cambia de canción y guarda el
 * resultado para no tener que volver a aprenderlo.
 */
package com.diego.mmc.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

@UnstableApi
class BpmAudioProcessor : BaseAudioProcessor() {
    private var sampleRate = 0
    private var channelCount = 0

    // Ventana de análisis: 2048 muestras (~46 ms a 44.1 kHz).
    private val hopFrames = 2048
    private val maxHops = 1400 // ~65 s de música.

    private val hopEnergy = ArrayList<Float>(maxHops)
    private var pendingEnergy = 0.0
    private var pendingFrames = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        if (sampleRate > 0 && channelCount > 0 && hopEnergy.size < maxHops) {
            accumulateEnergy(inputBuffer)
        }
        replaceOutputBuffer(inputBuffer.remaining()).apply {
            put(inputBuffer)
            flip()
        }
    }

    private fun accumulateEnergy(inputBuffer: ByteBuffer) {
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val frameCount = inputBuffer.remaining() / 2 / channelCount
        val basePosition = inputBuffer.position()
        repeat(frameCount) { frameIndex ->
            var sum = 0.0
            repeat(channelCount) { channelIndex ->
                val sampleIndex = basePosition + (frameIndex * channelCount + channelIndex) * 2
                val s = inputBuffer.getShort(sampleIndex).toInt()
                sum += (s * s).toDouble()
            }
            // Energía media por muestra de este cuadro.
            pendingEnergy += sum / channelCount
            pendingFrames++
            if (pendingFrames >= hopFrames) {
                hopEnergy.add(pendingEnergy.toFloat())
                pendingEnergy = 0.0
                pendingFrames = 0
            }
        }
    }

    /** Segundos de música analizados hasta ahora. */
    fun analyzedSeconds(): Float {
        if (sampleRate <= 0) return 0f
        return (hopEnergy.size * hopFrames).toFloat() / sampleRate
    }

    /**
     * Estima el ritmo en pulsaciones por minuto, o null si aún no hay
     * suficiente música analizada o no se encontró un ritmo claro.
     */
    fun estimateBpm(): Int? {
        if (sampleRate <= 0 || hopEnergy.size < 300) return null // < ~14 s
        val hopSeconds = hopFrames.toDouble() / sampleRate
        // Envolvente de inicio: subidas de energía (en escala logarítmica).
        val onset = FloatArray(hopEnergy.size)
        var prevLog = ln(hopEnergy[0].toDouble() + 1.0)
        for (i in 1 until hopEnergy.size) {
            val log = ln(hopEnergy[i].toDouble() + 1.0)
            onset[i] = (log - prevLog).toFloat().coerceAtLeast(0f)
            prevLog = log
        }
        // Quitar la media para que la autocorrelación no se dispare.
        val mean = onset.average().toFloat()
        for (i in onset.indices) onset[i] -= mean

        val minLag = (60.0 / 180.0 / hopSeconds).toInt().coerceAtLeast(1) // 180 BPM
        val maxLag = (60.0 / 60.0 / hopSeconds).toInt() // 60 BPM
        var bestLag = -1
        var bestScore = 0.0
        for (lag in minLag..minOf(maxLag, onset.size / 2)) {
            var score = 0.0
            for (i in 0 until onset.size - lag) {
                score += onset[i] * onset[i + lag]
            }
            // Pequeña preferencia por ritmos de 90 a 170 BPM (los más
            // comunes en la música que escucha Diego).
            val bpm = 60.0 / (lag * hopSeconds)
            val weight = if (bpm in 90.0..170.0) 1.15 else 1.0
            score *= weight
            if (score > bestScore) {
                bestScore = score
                bestLag = lag
            }
        }
        if (bestLag <= 0) return null
        // Confianza: la autocorrelación en el mejor intervalo debe destacar
        // sobre la energía total; si no, no hay un ritmo claro.
        var totalEnergy = 0.0
        for (v in onset) totalEnergy += v * v
        if (totalEnergy <= 0.0 || bestScore / totalEnergy < 0.08) return null
        var bpm = 60.0 / (bestLag * hopSeconds)
        // Si el ritmo cae por debajo de 90, puede ser la mitad del real.
        if (bpm < 90) bpm *= 2
        if (bpm > 180) bpm /= 2
        return bpm.toInt().coerceIn(60, 180)
    }

    fun resetTracking() {
        hopEnergy.clear()
        pendingEnergy = 0.0
        pendingFrames = 0
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) = resetTracking()

    override fun onReset() {
        sampleRate = 0
        channelCount = 0
        resetTracking()
    }

    // Para pruebas: permite alimentar muestras directamente.
    internal fun feedMonoSamples(samples: ShortArray) {
        val buffer = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { buffer.putShort(it) }
        buffer.flip()
        val savedRate = sampleRate
        val savedChannels = channelCount
        sampleRate = 44100
        channelCount = 1
        accumulateEnergy(buffer)
        sampleRate = savedRate
        channelCount = savedChannels
    }
}
