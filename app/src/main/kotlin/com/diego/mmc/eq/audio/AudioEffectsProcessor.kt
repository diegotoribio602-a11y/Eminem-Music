/**
 * M Music v1.10 (efectos de audio #84–#93): procesador de efectos.
 *
 * Un solo procesador en la cadena de audio que aplica, sin cambiar el
 * resto del sonido:
 * - Reverberación (#84): reverberación de Schroeder (filtros de peine +
 *   pasos) con preajustes (estudio, pequeña, mediana, sala, catedral,
 *   azulejos). Da sensación de espacio.
 * - Excitador (#85): añade armónicos suaves a los agudos para que el
 *   sonido suene más brillante y presente.
 * - Audio 8D (#86): mueve el sonido de izquierda a derecha despacio,
 *   como si girara alrededor de la cabeza (mejor con audífonos).
 * - Sonidos de ambiente (#88): lluvia, mar, bosque o fuego generados
 *   por la aplicación y mezclados bajito con la música.
 * - Sonidos binaurales (#89): dos tonos casi iguales, uno por oído, cuya
 *   diferencia es la frecuencia elegida (relajación, concentración).
 * - Perfil de audición (#91): ganancias por frecuencia medidas en la
 *   prueba de audición (#90), aplicadas con filtros de pico.
 * - Visualizador (#92): calcula el espectro (frecuencias) de lo que
 *   suena para dibujarlo en la pantalla.
 *
 * Todo se controla con preferencias de DataStore; el servicio las lee y
 * las aplica aquí. Con todo apagado, el sonido pasa sin tocarse.
 */
package com.diego.mmc.eq.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

@UnstableApi
class AudioEffectsProcessor : BaseAudioProcessor() {
    // ---- Ajustes (los pone el servicio desde DataStore) ----
    @Volatile var reverbPreset: String = "off"
    @Volatile var exciterAmount: Float = 0f // 0..1
    @Volatile var eightDEnabled: Boolean = false
    @Volatile var eightDSpeedHz: Float = 0.08f
    @Volatile var ambientMix: String = "off" // off|rain|wind|waves|forest|fire|night
    @Volatile var ambientLevel: Float = 0.15f // 0..0.5
    @Volatile var binauralEnabled: Boolean = false
    @Volatile var binauralBeatHz: Float = 10f // 4..40
    @Volatile var binauralBaseHz: Float = 200f
    /** Balance de audición: -1 (más a la izquierda) .. 1 (más a la derecha). */
    @Volatile var hearingBalance: Float = 0f
    /** Visualizador: si está apagado no se calcula el espectro (ahorra batería). */
    @Volatile var visualizerEnabled: Boolean = false

    /** Perfil de audición: frecuencia (Hz) -> ganancia (dB). */
    @Volatile
    var hearingProfile: Map<Int, Float> = emptyMap()
        set(value) {
            field = value
            rebuildHearingFilters()
        }

    private var sampleRate = 0
    private var channelCount = 0

    // ---- Reverberación (Schroeder, por canal) ----
    private data class ReverbParams(val combDelaysMs: FloatArray, val feedback: Float, val mix: Float)
    private val reverbPresets =
        mapOf(
            "studio" to ReverbParams(floatArrayOf(25f, 27f, 29f, 31f), 0.70f, 0.15f),
            "small" to ReverbParams(floatArrayOf(30f, 33f, 36f, 39f), 0.78f, 0.22f),
            "medium" to ReverbParams(floatArrayOf(38f, 41f, 44f, 47f), 0.82f, 0.28f),
            "hall" to ReverbParams(floatArrayOf(48f, 52f, 56f, 60f), 0.86f, 0.35f),
            "cathedral" to ReverbParams(floatArrayOf(62f, 67f, 72f, 77f), 0.89f, 0.42f),
            "tiles" to ReverbParams(floatArrayOf(20f, 22f, 24f, 26f), 0.60f, 0.18f),
        )
    private var combBuffers: Array<FloatArray> = emptyArray()
    private var combPos: IntArray = IntArray(0)
    private var allpassBuffers: Array<FloatArray> = emptyArray()
    private var allpassPos: IntArray = IntArray(0)
    private var currentReverb: ReverbParams? = null

    // ---- Audio 8D ----
    private var panPhase = 0.0

    // ---- Sonidos de ambiente ----
    private var brownNoise = 0f
    private var seaPhase = 0.0
    private var fireTimer = 0
    private var ambientSampleCount = 0L

    // ---- Binaurales ----
    private var binauralPhaseL = 0.0
    private var binauralPhaseR = 0.0

    // ---- Perfil de audición ----
    private var hearingFilters: List<BiquadFilter> = emptyList()

    // ---- Visualizador ----
    private val fftSize = 1024
    private val fftRing = FloatArray(fftSize)
    private var fftRingPos = 0
    private var fftFilled = 0
    private val _spectrum = MutableStateFlow(FloatArray(32))
    val spectrum = _spectrum.asStateFlow()
    private var framesSinceFft = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount > 2) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        rebuildReverb()
        rebuildHearingFilters()
        return inputAudioFormat
    }

    private fun rebuildReverb() {
        val params = reverbPresets[reverbPreset]
        currentReverb = params
        if (params == null || sampleRate <= 0) {
            combBuffers = emptyArray()
            allpassBuffers = emptyArray()
            return
        }
        val channels = maxOf(channelCount, 1)
        combBuffers = Array(channels * 4) { i ->
            FloatArray(((params.combDelaysMs[i % 4] * sampleRate / 1000f).toInt().coerceAtLeast(16)))
        }
        combPos = IntArray(channels * 4)
        // Dos pasos por canal (retardos cortos).
        val allpassLen = (5.0f * sampleRate / 1000f).toInt().coerceAtLeast(16)
        val allpassLen2 = (1.7f * sampleRate / 1000f).toInt().coerceAtLeast(8)
        allpassBuffers = Array(channels * 2) { i -> FloatArray(if (i % 2 == 0) allpassLen else allpassLen2) }
        allpassPos = IntArray(channels * 2)
    }

    private fun rebuildHearingFilters() {
        if (sampleRate <= 0) {
            hearingFilters = emptyList()
            return
        }
        hearingFilters =
            hearingProfile.entries
                .filter { it.value != 0f && it.key < sampleRate / 2 }
                .map { (freq, gainDb) ->
                    BiquadFilter(
                        sampleRate = sampleRate,
                        frequency = freq.toDouble(),
                        gain = gainDb.toDouble(),
                        q = 1.0,
                        filterType = com.diego.mmc.eq.data.FilterType.PK,
                    )
                }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val out = replaceOutputBuffer(inputBuffer.remaining())
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        out.order(ByteOrder.LITTLE_ENDIAN)
        val frameCount = inputBuffer.remaining() / 2 / channelCount
        val basePosition = inputBuffer.position()
        val reverb = currentReverb
        val reverbOn = reverb != null
        val exciterOn = exciterAmount > 0.01f
        val eightDOn = eightDEnabled && channelCount == 2
        val ambientOn = ambientMix != "off" && ambientLevel > 0.01f
        val binauralOn = binauralEnabled && channelCount == 2
        val hearingOn = hearingFilters.isNotEmpty()

        repeat(frameCount) { frameIndex ->
            var left = 0f
            var right = 0f
            repeat(channelCount) { ch ->
                val sampleIndex = basePosition + (frameIndex * channelCount + ch) * 2
                val s = inputBuffer.getShort(sampleIndex) / 32768f
                if (ch == 0) left = s else right = s
            }
            if (channelCount == 1) right = left

            // Perfil de audición: ganancia por frecuencia.
            if (hearingOn) {
                for (filter in hearingFilters) {
                    val (newLeft, newRight) = filter.processStereo(left.toDouble(), right.toDouble())
                    left = newLeft.toFloat()
                    right = newRight.toFloat()
                }
            }

            // Excitador: agudos saturados suavemente, mezclados bajito.
            if (exciterOn) {
                val hpL = highPass(left)
                val excite = tanh(hpL * 4f) * 0.5f
                left += excite * exciterAmount * 0.4f
                right += excite * exciterAmount * 0.4f
            }

            // Reverberación.
            if (reverbOn && reverb != null) {
                left = applyReverb(left, 0, reverb)
                right = applyReverb(right, 1, reverb)
            }

            // Audio 8D: paneo lento de izquierda a derecha.
            if (eightDOn) {
                panPhase += 2.0 * PI * eightDSpeedHz / sampleRate
                if (panPhase > 2 * PI) panPhase -= 2 * PI
                val lGain = (0.5 + 0.5 * sin(panPhase)).toFloat()
                val rGain = (0.5 + 0.5 * sin(panPhase + PI)).toFloat()
                left *= (0.35f + 0.65f * lGain)
                right *= (0.35f + 0.65f * rGain)
            }

            // Sonidos de ambiente generados.
            if (ambientOn) {
                val amb = ambientSample() * ambientLevel
                left += amb
                right += amb
            }

            // Binaurales: un tono por oído.
            if (binauralOn) {
                binauralPhaseL += 2.0 * PI * binauralBaseHz / sampleRate
                binauralPhaseR += 2.0 * PI * (binauralBaseHz + binauralBeatHz) / sampleRate
                left += (sin(binauralPhaseL) * 0.04).toFloat()
                right += (sin(binauralPhaseR) * 0.04).toFloat()
            }

            // Balance de audición: compensar el oído que escucha menos.
            if (hearingBalance != 0f) {
                val leftGain = (1f - maxOf(0f, hearingBalance) * 0.5f).coerceIn(0.5f, 1f)
                val rightGain = (1f - maxOf(0f, -hearingBalance) * 0.5f).coerceIn(0.5f, 1f)
                left *= leftGain
                right *= rightGain
            }

            // Visualizador: guardar la mezcla en mono.
            if (visualizerEnabled) pushVisualizerSample((left + right) * 0.5f)

            out.putShort((left.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            if (channelCount == 2) {
                out.putShort((right.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            }
        }
        out.flip()
    }

    // Excitador: pasa-altos de primer orden (estado entre llamadas).
    private var hpPrevIn = 0f
    private var hpPrevOut = 0f
    private fun highPass(x: Float): Float {
        // Pasa-altos de primer orden (corte ~4 kHz a 44.1 kHz).
        val alpha = 0.7f
        val y = alpha * (hpPrevOut + x - hpPrevIn)
        hpPrevIn = x
        hpPrevOut = y
        return y
    }

    private fun applyReverb(input: Float, channel: Int, params: ReverbParams): Float {
        var wet = 0f
        for (i in 0 until 4) {
            val idx = channel * 4 + i
            val buf = combBuffers[idx]
            val pos = combPos[idx]
            val delayed = buf[pos]
            buf[pos] = input + delayed * params.feedback
            combPos[idx] = (pos + 1) % buf.size
            wet += delayed
        }
        wet *= 0.25f
        // Dos pasos para suavizar.
        for (j in 0 until 2) {
            val idx = channel * 2 + j
            val buf = allpassBuffers[idx]
            val pos = allpassPos[idx]
            val delayed = buf[pos]
            val out = -wet + delayed
            buf[pos] = wet + delayed * 0.5f
            allpassPos[idx] = (pos + 1) % buf.size
            wet = out
        }
        return input * (1f - params.mix) + wet * params.mix
    }

    private fun ambientSample(): Float {
        ambientSampleCount++
        return when (ambientMix) {
            "rain" -> {
                // Ruido marrón (lluvia suave).
                val white = (Math.random() * 2 - 1).toFloat()
                brownNoise = (brownNoise + 0.02f * white) / 1.02f
                brownNoise * 3.5f
            }
            "waves" -> {
                // Olas: ruido marrón con volumen que sube y baja despacio.
                seaPhase += 2.0 * PI * 0.1 / sampleRate
                val white = (Math.random() * 2 - 1).toFloat()
                brownNoise = (brownNoise + 0.02f * white) / 1.02f
                brownNoise * 3.0f * (0.6f + 0.4f * sin(seaPhase).toFloat())
            }
            "wind" -> {
                // Viento: ruido marrón con ráfagas lentas.
                seaPhase += 2.0 * PI * 0.05 / sampleRate
                val white = (Math.random() * 2 - 1).toFloat()
                brownNoise = (brownNoise + 0.03f * white) / 1.03f
                brownNoise * 2.5f * (0.7f + 0.3f * sin(seaPhase).toFloat())
            }
            "forest" -> {
                // Bosque: ruido suave filtrado (viento entre hojas).
                val white = (Math.random() * 2 - 1).toFloat()
                brownNoise = (brownNoise + 0.05f * white) / 1.05f
                brownNoise * 2.0f
            }
            "fire" -> {
                // Fuego: chasquidos aleatorios sobre ruido bajo.
                fireTimer--
                val white = (Math.random() * 2 - 1).toFloat()
                brownNoise = (brownNoise + 0.02f * white) / 1.02f
                val crackle = if (fireTimer <= 0 && Math.random() < 0.02) {
                    fireTimer = (Math.random() * 2000).toInt()
                    (Math.random() * 2 - 1).toFloat() * 0.8f
                } else {
                    0f
                }
                brownNoise * 1.5f + crackle
            }
            "night" -> {
                // Noche: grillos (tonos agudos pulsados) sobre ruido bajo.
                val t = ambientSampleCount.toDouble() / sampleRate
                val chirp = if ((t * 4).toInt() % 2 == 0) sin(2 * PI * 4200 * t).toFloat() * 0.08f else 0f
                val white = (Math.random() * 2 - 1).toFloat()
                brownNoise = (brownNoise + 0.02f * white) / 1.02f
                brownNoise * 1.0f + chirp
            }
            else -> 0f
        }
    }

    private fun pushVisualizerSample(sample: Float) {
        fftRing[fftRingPos] = sample
        fftRingPos = (fftRingPos + 1) % fftSize
        if (fftFilled < fftSize) fftFilled++
        framesSinceFft++
        if (fftFilled >= fftSize && framesSinceFft >= fftSize / 2) {
            framesSinceFft = 0
            computeSpectrum()
        }
    }

    private fun computeSpectrum() {
        // Ventana de Hann + FFT radix-2 de 1024 puntos, 32 bandas.
        val re = FloatArray(fftSize)
        val im = FloatArray(fftSize)
        for (i in 0 until fftSize) {
            val idx = (fftRingPos + i) % fftSize
            val window = 0.5f * (1f - cos(2 * PI * i / fftSize).toFloat())
            re[i] = fftRing[idx] * window
        }
        fft(re, im)
        val bands = FloatArray(32)
        for (b in bands.indices) {
            // Bandas logarítmicas de ~60 Hz a ~16 kHz.
            val f0 = 60.0 * Math.pow(16000.0 / 60.0, b / 32.0)
            val f1 = 60.0 * Math.pow(16000.0 / 60.0, (b + 1) / 32.0)
            val bin0 = (f0 * fftSize / sampleRate).toInt().coerceIn(0, fftSize / 2 - 1)
            val bin1 = (f1 * fftSize / sampleRate).toInt().coerceIn(bin0 + 1, fftSize / 2)
            var mag = 0f
            for (k in bin0 until bin1) {
                mag = maxOf(mag, sqrt(re[k] * re[k] + im[k] * im[k]))
            }
            bands[b] = (mag / (fftSize / 4f)).coerceIn(0f, 1f)
        }
        _spectrum.value = bands
    }

    /** FFT iterativa radix-2 (el tamaño debe ser potencia de 2). */
    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wr = cos(angle).toFloat()
            val wi = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var wpr = 1f
                var wpi = 0f
                for (k in 0 until len / 2) {
                    val ur = re[i + k]
                    val ui = im[i + k]
                    val vr = re[i + k + len / 2] * wpr - im[i + k + len / 2] * wpi
                    val vi = re[i + k + len / 2] * wpi + im[i + k + len / 2] * wpr
                    re[i + k] = ur + vr
                    im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr
                    im[i + k + len / 2] = ui - vi
                    val nwr = wpr * wr - wpi * wi
                    wpi = wpr * wi + wpi * wr
                    wpr = nwr
                }
                i += len
            }
            len *= 2
        }
    }

    fun resetState() {
        panPhase = 0.0
        brownNoise = 0f
        seaPhase = 0.0
        ambientSampleCount = 0L
        hpPrevIn = 0f
        hpPrevOut = 0f
        binauralPhaseL = 0.0
        binauralPhaseR = 0.0
        fftRingPos = 0
        fftFilled = 0
        framesSinceFft = 0
        hearingFilters.forEach { it.reset() }
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) = resetState()

    override fun onReset() {
        sampleRate = 0
        channelCount = 0
        resetState()
    }
}
