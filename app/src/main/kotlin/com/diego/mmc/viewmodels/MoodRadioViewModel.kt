/**
 * M Music v1.10 (#23): radio por estado de ánimo.
 *
 * Elige un estado de ánimo y se arma una radio que empieza a sonar:
 * primero se busca una canción semilla en la biblioteca del usuario
 * (si hay ritmos medidos por el modo DJ, se elige una con el ritmo que
 * encaja con el ánimo; si no, una de las más escuchadas), y la radio
 * de YouTube continúa con canciones parecidas. Si la biblioteca está
 * vacía, se busca en YouTube una canción del ánimo y la radio arranca
 * desde ahí.
 */
package com.diego.mmc.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.diego.mmc.R
import com.diego.mmc.constants.SongBpmJsonKey
import com.diego.mmc.db.entities.Song
import com.diego.mmc.innertube.YouTube
import com.diego.mmc.innertube.models.SongItem
import com.diego.mmc.models.toMediaMetadata
import com.diego.mmc.playback.queues.YouTubeQueue
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.get
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

enum class Mood(val queryEs: String, val bpmMin: Int?, val bpmMax: Int?) {
    HAPPY("música alegre para estar contento", 110, null),
    CALM("música tranquila relajante", null, 90),
    SAD("música triste baladas", null, 90),
    ENERGETIC("música con energía", 120, null),
    FOCUS("música para concentrarse estudiar", null, 100),
    PARTY("música de fiesta", 115, null),
    ROMANTIC("música romántica", null, 95),
    WORKOUT("música para hacer ejercicio", 125, null),
}

@HiltViewModel
class MoodRadioViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: com.diego.mmc.db.MusicDatabase,
) : ViewModel() {

    private val _loading = MutableStateFlow<Mood?>(null)
    val loading = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    fun moodName(mood: Mood): String =
        when (mood) {
            Mood.HAPPY -> context.getString(R.string.mood_happy)
            Mood.CALM -> context.getString(R.string.mood_calm)
            Mood.SAD -> context.getString(R.string.mood_sad)
            Mood.ENERGETIC -> context.getString(R.string.mood_energetic)
            Mood.FOCUS -> context.getString(R.string.mood_focus)
            Mood.PARTY -> context.getString(R.string.mood_party)
            Mood.ROMANTIC -> context.getString(R.string.mood_romantic)
            Mood.WORKOUT -> context.getString(R.string.mood_workout)
        }

    /** Arranca la radio del ánimo y devuelve la cola para reproducirla. */
    fun startMoodRadio(mood: Mood, onQueue: (YouTubeQueue) -> Unit) {
        if (_loading.value != null) return
        _loading.value = mood
        _error.value = null
        viewModelScope.launch {
            try {
                val queue = buildQueue(mood)
                if (queue != null) {
                    onQueue(queue)
                } else {
                    _error.value = context.getString(R.string.mood_radio_error)
                }
            } catch (e: Exception) {
                _error.value = context.getString(R.string.mood_radio_error)
            } finally {
                _loading.value = null
            }
        }
    }

    private suspend fun buildQueue(mood: Mood): YouTubeQueue? {
        // 1) Semilla de la biblioteca: ritmo que encaje, o la más escuchada.
        val bpmMap = loadBpmMap()
        val librarySongs = runCatching {
            database.songs(com.diego.mmc.constants.SongSortType.CREATE_DATE, false).first()
        }.getOrNull().orEmpty()
        val seed = pickSeed(librarySongs, bpmMap, mood)
        if (seed != null) return YouTubeQueue.radio(seed.toMediaMetadata())

        // 2) Sin biblioteca: buscar en YouTube una canción del ánimo.
        val online = YouTube.search(mood.queryEs, YouTube.SearchFilter.FILTER_SONG)
            .getOrNull()?.items?.filterIsInstance<SongItem>()?.firstOrNull()
        return online?.let { YouTubeQueue.radio(it.toMediaMetadata()) }
    }

    private fun loadBpmMap(): Map<String, Float> {
        val json = context.dataStore.get(SongBpmJsonKey, "{}") ?: "{}"
        val map = mutableMapOf<String, Float>()
        runCatching {
            val obj = JSONObject(json)
            obj.keys().forEach { key -> map[key] = obj.optDouble(key, 0.0).toFloat() }
        }
        return map
    }

    private fun pickSeed(
        songs: List<Song>,
        bpmMap: Map<String, Float>,
        mood: Mood,
    ): Song? {
        if (songs.isEmpty()) return null
        val inBand = songs.filter { song ->
            val bpm = bpmMap[song.id] ?: return@filter false
            (mood.bpmMin == null || bpm >= mood.bpmMin) &&
                (mood.bpmMax == null || bpm <= mood.bpmMax)
        }
        if (inBand.isNotEmpty()) return inBand.random()
        // Sin ritmos medidos: una canción al azar de la biblioteca.
        return songs.random()
    }
}
