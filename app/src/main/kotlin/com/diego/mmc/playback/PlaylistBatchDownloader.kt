package com.diego.mmc.playback

import android.content.Context
import android.widget.Toast
import com.diego.mmc.R
import com.diego.mmc.constants.PlaylistSortType
import com.diego.mmc.db.MusicDatabase
import com.diego.mmc.utils.reportException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * M Music v1.9 (pedido de Diego 2026-11-30): descarga en lote de listas.
 *
 * Cuando Diego le da a descargar en UNA lista, se descargan
 * automáticamente TODAS las demás listas que tiene guardadas, una tras
 * otra, con el mismo mecanismo de descarga como archivos de v1.8 (a
 * Música/M Music). Ya no tiene que ir lista por lista dándole a
 * descargar en cada una.
 *
 * Tiene su propio alcance (scope) de aplicación: la descarga puede durar
 * mucho (cientos de canciones) y no debe cortarse si Diego sale de la
 * pantalla de la biblioteca mientras tanto.
 *
 * Cada canción se descarga una sola vez por lote aunque esté en varias
 * listas. Si se vuelve a lanzar el lote otro día, las canciones se
 * vuelven a descargar (el teléfono guarda el archivo otra vez con otro
 * nombre) — saltar las que ya están guardadas queda para v2.0.
 */
object PlaylistBatchDownloader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isRunning = false
        private set

    /**
     * Empieza la descarga en lote. [firstPlaylistId] es la lista en la
     * que Diego le dio a descargar: esa va primera y luego las demás.
     * Si ya hay una descarga en lote en curso, no hace nada.
     */
    fun start(
        context: Context,
        database: MusicDatabase,
        firstPlaylistId: String,
    ) {
        if (isRunning) {
            Toast.makeText(context, R.string.batch_download_running, Toast.LENGTH_SHORT).show()
            return
        }
        isRunning = true
        val appContext = context.applicationContext
        scope.launch {
            try {
                runBatch(appContext, database, firstPlaylistId)
            } catch (e: Exception) {
                Timber.tag("BatchDownload").e(e, "Batch playlist download failed")
                reportException(e)
            } finally {
                isRunning = false
            }
        }
    }

    private suspend fun runBatch(
        context: Context,
        database: MusicDatabase,
        firstPlaylistId: String,
    ) {
        val exporter = AudioFileExporter(context, database)
        val playlists = database.playlists(PlaylistSortType.CREATE_DATE, false).first()
        // La lista tocada va primera; las demás siguen en el orden guardado.
        val ordered = playlists.sortedBy { if (it.id == firstPlaylistId) 0 else 1 }
        if (ordered.isEmpty()) return
        toast(context, context.getString(R.string.batch_download_started))
        val seenVideoIds = mutableSetOf<String>()
        var playlistsOk = 0
        var songsOk = 0
        var songsFailed = 0
        ordered.forEachIndexed { index, playlist ->
            val songs = database.playlistSongs(playlist.id).first()
            val tracks =
                songs.mapNotNull { playlistSong ->
                    val track = playlistSong.song.toExportTrack()
                    if (seenVideoIds.add(track.videoId)) track else null
                }
            if (tracks.isEmpty()) return@forEachIndexed
            // Aviso por lista: el lector de pantalla anuncia cada aviso.
            toast(
                context,
                context.getString(
                    R.string.batch_download_playlist,
                    index + 1,
                    ordered.size,
                    playlist.playlist.name,
                ),
            )
            val summary = exporter.exportSongs(tracks)
            songsOk += summary.succeeded
            songsFailed += summary.failed
            if (summary.succeeded > 0) playlistsOk++
        }
        toast(
            context,
            context.getString(
                R.string.batch_download_done,
                playlistsOk,
                ordered.size,
                songsOk,
                songsFailed,
            ),
        )
    }

    private suspend fun toast(context: Context, message: String) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}
