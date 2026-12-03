/**
 * M Music v1.10 (#106–#107 lugares, #108–#109 cápsulas): trabajo en
 * segundo plano.
 *
 * - PlacesWorker: cada 15 minutos mira dónde está el teléfono (con el
 *   GPS del sistema, sin internet) y si acaba de entrar en un lugar
 *   guardado, pone su lista. Guarda en DataStore si ya estaba dentro de
 *   cada lugar para no poner la lista una y otra vez.
 * - CapsuleWorker: una vez al día mira las cápsulas de tiempo y avisa
 *   con una notificación cuando llega la fecha de abrir una.
 */
package com.diego.mmc.playback.routines

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.ContextCompat.startForegroundService
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.diego.mmc.R
import com.diego.mmc.constants.PlaceStateJsonKey
import com.diego.mmc.playback.MusicService
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.safeDataStoreEdit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class PlacesWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            val context = applicationContext
            if (!hasLocationPermission(context)) return Result.success()
            val places = RoutineStore.loadPlaces(context)
            if (places.isEmpty()) return Result.success()
            val location = currentLocation(context) ?: return Result.success()

            val stateJson =
                context.dataStore.data.map { it[PlaceStateJsonKey] ?: "{}" }.first()
            val state = JSONObject(stateJson)
            var changed = false
            for (place in places) {
                val distance = distanceMeters(
                    location.latitude,
                    location.longitude,
                    place.latitude,
                    place.longitude,
                )
                val inside = distance <= place.radiusMeters
                val wasInside = state.optBoolean(place.id, false)
                if (inside && !wasInside && place.playlistId.isNotBlank()) {
                    Timber.tag("Places").i("Entered ${place.name}, playing ${place.playlistName}")
                    val intent =
                        Intent(context, MusicService::class.java)
                            .setAction(MusicService.ACTION_ROUTINE_TRIGGER)
                            .putExtra(MusicService.EXTRA_ROUTINE_ACTION, "play_playlist")
                            .putExtra(MusicService.EXTRA_ROUTINE_PLAYLIST_ID, place.playlistId)
                    startForegroundService(context, intent)
                }
                if (inside != wasInside) {
                    state.put(place.id, inside)
                    changed = true
                }
            }
            if (changed) {
                context.safeDataStoreEdit { it[PlaceStateJsonKey] = state.toString() }
            }
            Result.success()
        } catch (e: Exception) {
            Timber.tag("Places").e(e, "Places check failed")
            Result.retry()
        }
    }

    private fun hasLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    /** Ubicación actual: primero la última conocida, si no, una nueva con tiempo límite. */
    private suspend fun currentLocation(context: Context): Location? {
        return com.diego.mmc.utils.LocationHelper.currentLocation(context)
    }

    /** Distancia en metros entre dos puntos (fórmula de Haversine). */
    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadius = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a =
            sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadius * c
    }
}

class CapsuleWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            val context = applicationContext
            val capsules = RoutineStore.loadCapsules(context)
            val now = System.currentTimeMillis()
            val due = capsules.filter { !it.opened && it.openAtMillis <= now }
            if (due.isEmpty()) return Result.success()
            for (capsule in due) {
                notifyCapsule(context, capsule)
            }
            val updated = capsules.map { if (it.id in due.map { d -> d.id }) it.copy(opened = true) else it }
            RoutineStore.saveCapsules(context, updated)
            Result.success()
        } catch (e: Exception) {
            Timber.tag("Capsules").e(e, "Capsule check failed")
            Result.retry()
        }
    }

    private fun notifyCapsule(context: Context, capsule: TimeCapsule) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val text =
            if (capsule.songTitle.isNotBlank()) {
                context.getString(R.string.capsule_notification_with_song, capsule.message, capsule.songTitle)
            } else {
                capsule.message
            }
        val notification =
            NotificationCompat.Builder(context, "capsules")
                .setSmallIcon(R.drawable.album)
                .setContentTitle(context.getString(R.string.capsule_notification_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        capsule.id.hashCode(),
                        Intent(context, Class.forName("com.diego.mmc.MainActivity")),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
                .setAutoCancel(true)
                .build()
        NotificationManagerCompat.from(context).notify(capsule.id.hashCode(), notification)
    }
}

/** Programa los trabajos de lugares (cada 15 min) y cápsulas (cada día). */
object RoutinesBackgroundWork {
    private const val PLACES_WORK = "places_check"
    private const val CAPSULES_WORK = "capsules_check"

    fun schedule(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.enqueueUniquePeriodicWork(
            PLACES_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<PlacesWorker>(15, TimeUnit.MINUTES).build(),
        )
        workManager.enqueueUniquePeriodicWork(
            CAPSULES_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CapsuleWorker>(1, TimeUnit.DAYS).build(),
        )
    }

    /** Canal de notificaciones de las cápsulas (se crea al arrancar). */
    fun createCapsuleChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channel =
            NotificationChannel(
                "capsules",
                context.getString(R.string.capsule_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.capsule_channel_desc)
            }
        manager.createNotificationChannel(channel)
    }
}
