/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.diego.mmc.db.MusicDatabase
import com.diego.mmc.db.entities.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneOffset
import javax.inject.Inject

/**
 * M Music v1.8 (#22, #49): pantalla "Recuerdos".
 *
 * - "Lo que escuchabas antes": canciones escuchadas en esta misma fecha
 *   (mismo mes y día) en años anteriores.
 * - "Canciones duplicadas": canciones de la biblioteca con el mismo título.
 */
@HiltViewModel
class MemoriesViewModel
@Inject
constructor(
    private val database: MusicDatabase,
) : ViewModel() {
    private val today = LocalDate.now()
    private val todayStartMs =
        today.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    private val monthDay = "%02d-%02d".format(today.monthValue, today.dayOfMonth)

    val onThisDaySongs =
        database.onThisDaySongs(monthDay, todayStartMs)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val duplicateSongs =
        database.duplicateSongs()
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** Quita la canción de la biblioteca (también de YouTube Music). */
    fun removeFromLibrary(song: Song) {
        viewModelScope.launch(Dispatchers.IO) {
            database.query {
                update(song.song.toggleLibrary())
            }
        }
    }
}
