/**
 * M Music v1.10 (#92): visualizador.
 *
 * Estado compartido del espectro de lo que suena: el procesador de
 * efectos escribe aquí las 32 bandas (0..1) y la pantalla del
 * visualizador las lee para dibujarlas.
 */
package com.diego.mmc.eq.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object VisualizerData {
    private val _spectrum = MutableStateFlow(FloatArray(32))
    val spectrum = _spectrum.asStateFlow()

    fun update(bands: FloatArray) {
        _spectrum.value = bands
    }
}
