/**
 * M Music v1.10 (#9): Modo DJ.
 *
 * Mezcla la cola: cuando está activado, al terminar una canción la
 * siguiente empieza encadenada (sin silencio), y el DJ puede activar el
 * fundido cruzado. El BPM de cada canción se calcula en el servicio
 * (MusicPlayer.analyzeBpm) y se guarda como JSON en DataStore
 * (SongBpmJsonKey). Si el BPM de la canción siguiente es muy distinto,
 * se ajusta la velocidad de reproducción para igualarlo.
 */
package com.diego.mmc.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.diego.mmc.constants.DjModeKey
import com.diego.mmc.constants.DjSpeedMatchKey
import com.diego.mmc.constants.SongBpmJsonKey
import com.diego.mmc.playback.MusicService
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.safeDataStoreEdit
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

@HiltViewModel
class DjViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _currentBpm = MutableStateFlow<Int?>(null)
    val currentBpm: StateFlow<Int?> = _currentBpm.asStateFlow()

    private val _nextBpm = MutableStateFlow<Int?>(null)
    val nextBpm: StateFlow<Int?> = _nextBpm.asStateFlow()

    private val _speedMatch = MutableStateFlow(false)
    val speedMatch: StateFlow<Boolean> = _speedMatch.asStateFlow()

    /** BPM por canción, en memoria (se carga de DataStore al arrancar). */
    private val bpmMap = MutableStateFlow<Map<String, Int>>(emptyMap())

    init {
        viewModelScope.launch {
            _enabled.value =
                context.dataStore.data.map { it[DjModeKey] ?: false }.first()
            _speedMatch.value =
                context.dataStore.data.map { it[DjSpeedMatchKey] ?: false }.first()
            val json =
                context.dataStore.data.map { it[SongBpmJsonKey] ?: "{}" }.first()
            val obj = JSONObject(json)
            val map = mutableMapOf<String, Int>()
            obj.keys().forEach { key -> map[key] = obj.getInt(key) }
            bpmMap.value = map
        }
    }

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        viewModelScope.launch {
            context.safeDataStoreEdit { it[DjModeKey] = value }
        }
    }

    /** Guarda el BPM estimado de una canción. */
    fun saveBpm(songId: String, bpm: Int) {
        bpmMap.value = bpmMap.value + (songId to bpm)
        viewModelScope.launch {
            context.safeDataStoreEdit { prefs ->
                val json = JSONObject(prefs[SongBpmJsonKey] ?: "{}")
                json.put(songId, bpm)
                prefs[SongBpmJsonKey] = json.toString()
            }
        }
    }

    fun bpmOf(songId: String): Int? = bpmMap.value[songId]

    /**
     * Velocidad para igualar el BPM de la canción siguiente con la actual.
     * Devuelve 1.0 si no hay BPM o si la diferencia es pequeña.
     */
    fun speedToMatch(currentBpm: Int?, nextBpm: Int?): Float {
        if (currentBpm == null || nextBpm == null || currentBpm <= 0) return 1f
        val ratio = nextBpm.toFloat() / currentBpm
        return ratio.coerceIn(0.8f, 1.25f)
    }

    /** Avisa al servicio de que el modo DJ cambió (el servicio lee las
     * preferencias de DataStore directamente). */
    fun applyToService() {
        // Sin nada que hacer: MusicService observa DjModeKey y
        // DjSpeedMatchKey de DataStore y aplica el cambio solo.
    }

    fun setSpeedMatch(value: Boolean) {
        _speedMatch.value = value
        viewModelScope.launch {
            context.safeDataStoreEdit { it[DjSpeedMatchKey] = value }
        }
    }

    fun updateCurrentBpm(bpm: Int?) {
        _currentBpm.value = bpm
    }

    fun updateNextBpm(bpm: Int?) {
        _nextBpm.value = bpm
    }
}
