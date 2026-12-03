/**
 * M Music v1.10 (grupo 9): rankings.
 *
 * Las canciones más escuchadas en el periodo elegido: día, semana,
 * mes o año. El periodo se guarda, así la próxima vez abre en el
 * mismo. Tocar una canción la pone; el botón de arriba pone todo el
 * ranking en orden, de la más escuchada a la menos.
 */
package com.diego.mmc.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.diego.mmc.constants.RankingPeriodKey
import com.diego.mmc.db.entities.Song
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.safeDataStoreEdit
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import javax.inject.Inject

@HiltViewModel
class RankingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: com.diego.mmc.db.MusicDatabase,
) : ViewModel() {
    private val _period = MutableStateFlow("week")
    val period = _period.asStateFlow()

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs = _songs.asStateFlow()

    init {
        viewModelScope.launch {
            _period.value = context.dataStore.data.first()[RankingPeriodKey] ?: "week"
            load()
        }
    }

    fun setPeriod(newPeriod: String) {
        _period.value = newPeriod
        viewModelScope.launch {
            context.safeDataStoreEdit { it[RankingPeriodKey] = newPeriod }
            load()
        }
    }

    private suspend fun load() {
        val now = LocalDateTime.now()
        val from = when (_period.value) {
            "day" -> now.minusDays(1)
            "month" -> now.minusDays(30)
            "year" -> now.minusDays(365)
            else -> now.minusDays(7)
        }
        _songs.value = runCatching {
            database.mostPlayedSongs(fromTimeStamp = from, limit = 50, toTimeStamp = now).first()
        }.getOrDefault(emptyList())
    }
}
