/**
 * M Music v1.10 (rutinas, lugares y cápsulas #101–#109): modelos.
 *
 * - Rutina: una acción automática a una hora y unos días (por ejemplo,
 *   "Buenos días" a las 7:00 de lunes a viernes: poner una lista y decir
 *   un mensaje por voz).
 * - Lugar: un sitio guardado con su lista; al llegar, suena su lista.
 * - Cápsula de tiempo: un mensaje que se abre en el futuro (1 mes, 3
 *   meses, 6 meses, 1 año o 5 años), con la canción que sonaba al
 *   crearla si Diego quiere.
 *
 * Todo se guarda como JSON en DataStore (RoutinesJsonKey, PlacesJsonKey,
 * CapsulesJsonKey) para no tocar la base de datos.
 */
package com.diego.mmc.playback.routines

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Routine(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val enabled: Boolean = true,
    val hour: Int,
    val minute: Int,
    /** Días de la semana (1 = lunes … 7 = domingo, como java.time). Vacío = todos los días. */
    val days: Set<Int> = emptySet(),
    /** play_playlist | speak | volume | silence | open_app */
    val action: String = "play_playlist",
    val playlistId: String = "",
    val playlistName: String = "",
    val message: String = "",
    val volume: Int = 50, // 0..100, para la acción "volume"
    val packageName: String = "", // para la acción "open_app"
    val nextTriggerAt: Long = -1L,
) {
    fun toJson(): JSONObject =
        JSONObject().apply {
            put("id", id)
            put("name", name)
            put("enabled", enabled)
            put("hour", hour)
            put("minute", minute)
            put("days", JSONArray(days.toList()))
            put("action", action)
            put("playlistId", playlistId)
            put("playlistName", playlistName)
            put("message", message)
            put("volume", volume)
            put("packageName", packageName)
            put("nextTriggerAt", nextTriggerAt)
        }

    companion object {
        fun fromJson(obj: JSONObject): Routine =
            Routine(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", ""),
                enabled = obj.optBoolean("enabled", true),
                hour = obj.optInt("hour", 7),
                minute = obj.optInt("minute", 0),
                days =
                    obj.optJSONArray("days")?.let { arr ->
                        (0 until arr.length()).mapTo(mutableSetOf()) { arr.getInt(it) }
                    } ?: emptySet(),
                action = obj.optString("action", "play_playlist"),
                playlistId = obj.optString("playlistId", ""),
                playlistName = obj.optString("playlistName", ""),
                message = obj.optString("message", ""),
                volume = obj.optInt("volume", 50),
                packageName = obj.optString("packageName", ""),
                nextTriggerAt = obj.optLong("nextTriggerAt", -1L),
            )
    }
}

data class Place(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int = 200,
    val playlistId: String = "",
    val playlistName: String = "",
) {
    fun toJson(): JSONObject =
        JSONObject().apply {
            put("id", id)
            put("name", name)
            put("latitude", latitude)
            put("longitude", longitude)
            put("radiusMeters", radiusMeters)
            put("playlistId", playlistId)
            put("playlistName", playlistName)
        }

    companion object {
        fun fromJson(obj: JSONObject): Place =
            Place(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", ""),
                latitude = obj.optDouble("latitude", 0.0),
                longitude = obj.optDouble("longitude", 0.0),
                radiusMeters = obj.optInt("radiusMeters", 200),
                playlistId = obj.optString("playlistId", ""),
                playlistName = obj.optString("playlistName", ""),
            )
    }
}

data class TimeCapsule(
    val id: String = UUID.randomUUID().toString(),
    val message: String,
    val openAtMillis: Long,
    val songId: String = "",
    val songTitle: String = "",
    val opened: Boolean = false,
) {
    fun toJson(): JSONObject =
        JSONObject().apply {
            put("id", id)
            put("message", message)
            put("openAtMillis", openAtMillis)
            put("songId", songId)
            put("songTitle", songTitle)
            put("opened", opened)
        }

    companion object {
        fun fromJson(obj: JSONObject): TimeCapsule =
            TimeCapsule(
                id = obj.optString("id", UUID.randomUUID().toString()),
                message = obj.optString("message", ""),
                openAtMillis = obj.optLong("openAtMillis", 0L),
                songId = obj.optString("songId", ""),
                songTitle = obj.optString("songTitle", ""),
                opened = obj.optBoolean("opened", false),
            )
    }
}
