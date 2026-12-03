package com.diego.mmc.utils

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.diego.mmc.R
import com.diego.mmc.constants.KnownReleasesKey
import com.diego.mmc.constants.NewReleasesAlertsKey
import com.diego.mmc.constants.SongSortType
import com.diego.mmc.db.MusicDatabase
import com.diego.mmc.innertube.YouTube
import com.diego.mmc.innertube.models.AlbumItem
import com.diego.mmc.playback.DownloadUtil
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.safeDataStoreEdit
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * M Music v1.9 (#73, #53): trabajo en segundo plano — respaldo
 * automático diario y escucha sin conexión programada. Los workers no
 * pueden usar @HiltWorker sin más configuración, así que toman las
 * dependencias con un EntryPoint de Hilt.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface BackgroundWorkEntryPoint {
    fun database(): MusicDatabase
    fun downloadUtil(): DownloadUtil
}

/**
 * M Music v1.9 (#73): respaldo automático diario. Escribe el mismo
 * respaldo que "Crear respaldo" en filesDir/auto-backups/ con la fecha
 * del día y guarda solo los últimos 5.
 */
class AutoBackupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            val entryPoint =
                EntryPointAccessors.fromApplication(applicationContext, BackgroundWorkEntryPoint::class.java)
            val dir = File(applicationContext.filesDir, "auto-backups").apply { mkdirs() }
            val date = LocalDate.now().format(DateTimeFormatter.ISO_DATE)
            val file = File(dir, "respaldo-$date.zip")
            FileOutputStream(file).use { output ->
                BackupWriter.writeBackup(applicationContext, entryPoint.database(), output)
            }
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
            Timber.tag("AutoBackup").i("Auto backup written: ${file.name}")
            Result.success()
        } catch (e: Exception) {
            Timber.tag("AutoBackup").e(e, "Auto backup failed")
            Result.retry()
        }
    }
}

/**
 * M Music v1.9 (#53): escucha sin conexión programada. Una vez al día,
 * con Wi-Fi, descarga las 20 canciones que más escucha el usuario para
 * que estén disponibles sin internet.
 */
class OfflineListeningWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            val entryPoint =
                EntryPointAccessors.fromApplication(applicationContext, BackgroundWorkEntryPoint::class.java)
            val topSongs =
                entryPoint.database().songs(SongSortType.PLAY_TIME, true).first().take(20)
            topSongs.forEach { entryPoint.downloadUtil().download(it) }
            Timber.tag("OfflineListening").i("Scheduled offline listening: ${topSongs.size} songs queued")
            Result.success()
        } catch (e: Exception) {
            Timber.tag("OfflineListening").e(e, "Scheduled offline listening failed")
            Result.retry()
        }
    }
}

/**
 * M Music v1.10 (#127): avisos de lanzamientos nuevos. Una vez al día, con
 * internet, revisa los últimos lanzamientos de cada artista seguido
 * (marcado en la biblioteca) y avisa con una notificación cuando sale algo
 * nuevo (álbumes y sencillos). La primera vez que se revisa un artista, sus
 * lanzamientos actuales se guardan como "ya conocidos" SIN avisar, para no
 * avisar de todo lo que ya existía.
 */
class NewReleasesWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            val context = applicationContext
            val enabled = context.dataStore.data.map { it[NewReleasesAlertsKey] ?: true }.first()
            if (!enabled) return Result.success()
            val entryPoint =
                EntryPointAccessors.fromApplication(context, BackgroundWorkEntryPoint::class.java)
            val artists = entryPoint.database().bookmarkedArtistEntitiesByNameAsc().take(40)
            if (artists.isEmpty()) return Result.success()

            val knownJson =
                context.dataStore.data.map { it[KnownReleasesKey] ?: "{}" }.first()
            val known = JSONObject(knownJson)
            var changed = false

            for (artist in artists) {
                val page = runCatching { YouTube.artist(artist.id).getOrNull() }.getOrNull()
                    ?: continue
                val latest =
                    page.sections
                        .filter { section ->
                            val t = section.title.lowercase()
                            "latest" in t || "últim" in t || "lanzamiento" in t ||
                                "release" in t || "nuevo" in t || "reciente" in t
                        }
                        .flatMap { it.items }
                        .filterIsInstance<AlbumItem>()
                        .take(5)
                if (latest.isEmpty()) continue
                val knownIds =
                    known.optJSONArray(artist.id)?.let { arr ->
                        (0 until arr.length()).mapTo(mutableSetOf()) { arr.getString(it) }
                    } ?: mutableSetOf()
                val isFirstCheck = !known.has(artist.id)
                val fresh = latest.filter { it.id !in knownIds }
                known.put(artist.id, JSONArray((knownIds + latest.map { it.id }).toList()))
                changed = true
                if (!isFirstCheck) {
                    fresh.take(3).forEach { album ->
                        notifyNewRelease(context, artist.name, album.title)
                    }
                }
                Timber.tag("NewReleases").i("Checked ${artist.name}: ${latest.size} latest, ${fresh.size} new")
            }
            if (changed) {
                context.safeDataStoreEdit { it[KnownReleasesKey] = known.toString() }
            }
            Result.success()
        } catch (e: Exception) {
            Timber.tag("NewReleases").e(e, "New releases check failed")
            Result.retry()
        }
    }

    private fun notifyNewRelease(context: Context, artistName: String, title: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val notification =
            NotificationCompat.Builder(context, "new_releases")
                .setSmallIcon(R.drawable.album)
                .setContentTitle(context.getString(R.string.new_release_title))
                .setContentText(context.getString(R.string.new_release_text, artistName, title))
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText(context.getString(R.string.new_release_text, artistName, title)),
                )
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        artistName.hashCode(),
                        Intent(context, Class.forName("com.diego.mmc.MainActivity")),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
                .setAutoCancel(true)
                .build()
        NotificationManagerCompat.from(context).notify(artistName.hashCode(), notification)
    }
}

/**
 * M Music v1.9 (#73, #53): enciende o apaga el trabajo programado.
 */
object BackgroundWorkScheduler {
    private const val AUTO_BACKUP_WORK = "auto_backup"
    private const val OFFLINE_LISTENING_WORK = "offline_listening"
    private const val NEW_RELEASES_WORK = "new_releases"

    fun setAutoBackupEnabled(context: Context, enabled: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (enabled) {
            val request =
                PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.DAYS)
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                            .build(),
                    )
                    .build()
            workManager.enqueueUniquePeriodicWork(
                AUTO_BACKUP_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        } else {
            workManager.cancelUniqueWork(AUTO_BACKUP_WORK)
        }
    }

    fun setOfflineListeningEnabled(context: Context, enabled: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (enabled) {
            val request =
                PeriodicWorkRequestBuilder<OfflineListeningWorker>(1, TimeUnit.DAYS)
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.UNMETERED)
                            .build(),
                    )
                    .build()
            workManager.enqueueUniquePeriodicWork(
                OFFLINE_LISTENING_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        } else {
            workManager.cancelUniqueWork(OFFLINE_LISTENING_WORK)
        }
    }

    // M Music v1.10 (#127): avisos de lanzamientos nuevos, una vez al día.
    fun setNewReleasesAlertsEnabled(context: Context, enabled: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (enabled) {
            val request =
                PeriodicWorkRequestBuilder<NewReleasesWorker>(1, TimeUnit.DAYS)
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build(),
                    )
                    .build()
            workManager.enqueueUniquePeriodicWork(
                NEW_RELEASES_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        } else {
            workManager.cancelUniqueWork(NEW_RELEASES_WORK)
        }
    }
}
