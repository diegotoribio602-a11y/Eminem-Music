/**
 * M Music v1.10 (#101–#109): rutinas, lugares y cápsulas.
 *
 * Expone las listas guardadas en DataStore y las listas de música
 * locales (para elegir qué lista pone una rutina o un lugar). Al guardar
 * un cambio, vuelve a programar las rutinas con AlarmManager.
 */
package com.diego.mmc.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.diego.mmc.constants.PlaylistSortType
import com.diego.mmc.db.MusicDatabase
import com.diego.mmc.db.entities.Playlist
import com.diego.mmc.playback.routines.Place
import com.diego.mmc.playback.routines.Routine
import com.diego.mmc.playback.routines.RoutineScheduler
import com.diego.mmc.playback.routines.RoutineStore
import com.diego.mmc.playback.routines.TimeCapsule
import com.diego.mmc.utils.dataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RoutinesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) : ViewModel() {
    private val _routines = MutableStateFlow<List<Routine>>(emptyList())
    val routines: StateFlow<List<Routine>> = _routines.asStateFlow()

    private val _places = MutableStateFlow<List<Place>>(emptyList())
    val places: StateFlow<List<Place>> = _places.asStateFlow()

    private val _capsules = MutableStateFlow<List<TimeCapsule>>(emptyList())
    val capsules: StateFlow<List<TimeCapsule>> = _capsules.asStateFlow()

    val playlists: StateFlow<List<Playlist>> =
        database.playlists(PlaylistSortType.CREATE_DATE, false)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    init {
        viewModelScope.launch {
            _routines.value = RoutineStore.loadRoutines(context)
            _places.value = RoutineStore.loadPlaces(context)
            _capsules.value = RoutineStore.loadCapsules(context)
        }
    }

    fun saveRoutines(routines: List<Routine>) {
        _routines.value = routines
        viewModelScope.launch {
            RoutineStore.saveRoutines(context, routines)
            RoutineScheduler.scheduleAll(context, routines)
        }
    }

    fun savePlaces(places: List<Place>) {
        _places.value = places
        viewModelScope.launch {
            RoutineStore.savePlaces(context, places)
        }
    }

    fun saveCapsules(capsules: List<TimeCapsule>) {
        _capsules.value = capsules
        viewModelScope.launch {
            RoutineStore.saveCapsules(context, capsules)
        }
    }

    fun deleteRoutine(id: String) = saveRoutines(_routines.value.filter { it.id != id })

    fun deletePlace(id: String) = savePlaces(_places.value.filter { it.id != id })

    fun deleteCapsule(id: String) = saveCapsules(_capsules.value.filter { it.id != id })
}
