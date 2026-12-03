/**
 * M Music v1.10 (#101–#109): guarda y carga rutinas, lugares y cápsulas
 * en DataStore como JSON.
 */
package com.diego.mmc.playback.routines

import android.content.Context
import com.diego.mmc.constants.CapsulesJsonKey
import com.diego.mmc.constants.PlacesJsonKey
import com.diego.mmc.constants.RoutinesJsonKey
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.safeDataStoreEdit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.json.JSONArray

object RoutineStore {
    suspend fun loadRoutines(context: Context): List<Routine> {
        val json = context.dataStore.data.map { it[RoutinesJsonKey] ?: "[]" }.first()
        return parseRoutines(json)
    }

    suspend fun saveRoutines(context: Context, routines: List<Routine>) {
        val arr = JSONArray()
        routines.forEach { arr.put(it.toJson()) }
        context.safeDataStoreEdit { it[RoutinesJsonKey] = arr.toString() }
    }

    suspend fun loadPlaces(context: Context): List<Place> {
        val json = context.dataStore.data.map { it[PlacesJsonKey] ?: "[]" }.first()
        return parsePlaces(json)
    }

    suspend fun savePlaces(context: Context, places: List<Place>) {
        val arr = JSONArray()
        places.forEach { arr.put(it.toJson()) }
        context.safeDataStoreEdit { it[PlacesJsonKey] = arr.toString() }
    }

    suspend fun loadCapsules(context: Context): List<TimeCapsule> {
        val json = context.dataStore.data.map { it[CapsulesJsonKey] ?: "[]" }.first()
        return parseCapsules(json)
    }

    suspend fun saveCapsules(context: Context, capsules: List<TimeCapsule>) {
        val arr = JSONArray()
        capsules.forEach { arr.put(it.toJson()) }
        context.safeDataStoreEdit { it[CapsulesJsonKey] = arr.toString() }
    }

    fun loadRoutinesBlocking(context: Context): List<Routine> =
        runBlocking { loadRoutines(context) }

    fun parseRoutines(json: String): List<Routine> =
        runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { Routine.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())

    fun parsePlaces(json: String): List<Place> =
        runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { Place.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())

    fun parseCapsules(json: String): List<TimeCapsule> =
        runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { TimeCapsule.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
}
