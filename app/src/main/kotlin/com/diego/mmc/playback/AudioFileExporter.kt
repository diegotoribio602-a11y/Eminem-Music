/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.playback

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.getSystemService
import com.diego.mmc.constants.AudioExportFormat
import com.diego.mmc.constants.AudioExportFormatKey
import com.diego.mmc.constants.AudioQuality
import com.diego.mmc.constants.AudioQualityKey
import com.diego.mmc.db.MusicDatabase
import com.diego.mmc.db.entities.Song
import com.diego.mmc.innertube.YouTube
import com.diego.mmc.models.MediaMetadata
import com.diego.mmc.utils.InnerTubeXPlayer
import com.diego.mmc.utils.dataStore
import com.metrolist.innertubex.extraction.ContentHints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.IOException

/**
 * M Music v1.8 (#58, #60, #61, #63): descargar el audio como archivo.
 *
 * A diferencia de la descarga interna de la aplicación (que guarda la
 * canción en su caché para escucharla sin internet), esto guarda el audio
 * como un archivo normal en la carpeta Música/M Music del teléfono, para
 * que Diego lo pueda compartir, copiar o escuchar con otra aplicación.
 *
 * El archivo se guarda TAL CUAL viene del servidor, sin recomprimir
 * (#63): si viene en Opus se guarda .opus, si viene en M4A se guarda .m4a.
 * Por eso no se ofrece MP3: convertir a MP3 perdería calidad y necesita
 * un convertidor que el teléfono no tiene. El formato elegido en Ajustes
 * (Opus / M4A / Automático) solo orienta qué calidad se pide al servidor.
 */
class AudioFileExporter(
    private val context: Context,
    private val database: MusicDatabase,
) {
    data class ExportTrack(
        val videoId: String,
        val title: String,
        val artist: String,
    )

    sealed interface ExportResult {
        data class Success(
            val uri: Uri,
            val fileName: String,
            val formatLabel: String,
        ) : ExportResult

        data class Failure(
            val reason: String? = null,
        ) : ExportResult
    }

    data class ExportSummary(
        val succeeded: Int,
        val failed: Int,
        val lastFileName: String? = null,
    )

    private val connectivityManager = context.getSystemService<ConnectivityManager>()!!

    private val streamHttpClient =
        OkHttpClient.Builder()
            .proxy(YouTube.proxy)
            .proxyAuthenticator { _, response ->
                YouTube.proxyAuth?.let { auth ->
                    response.request.newBuilder()
                        .header("Proxy-Authorization", auth)
                        .build()
                } ?: response.request
            }.build()

    private suspend fun exportFormatPreference(): AudioExportFormat {
        val raw = context.dataStore.data.first()[AudioExportFormatKey]
        return try {
            if (raw.isNullOrBlank()) AudioExportFormat.AUTO else AudioExportFormat.valueOf(raw)
        } catch (_: IllegalArgumentException) {
            AudioExportFormat.AUTO
        }
    }

    private suspend fun audioQualityPreference(): AudioQuality {
        val raw = context.dataStore.data.first()[AudioQualityKey]
        return try {
            if (raw.isNullOrBlank()) AudioQuality.AUTO else AudioQuality.valueOf(raw)
        } catch (_: IllegalArgumentException) {
            AudioQuality.AUTO
        }
    }

    /**
     * Descarga una canción como archivo. [onProgress] recibe 0f..1f
     * (o -1f si el tamaño total no se conoce).
     */
    suspend fun exportSong(
        track: ExportTrack,
        onProgress: (Float) -> Unit = {},
    ): ExportResult =
        withContext(Dispatchers.IO) {
            exportSongInternal(track, onProgress)
        }

    private suspend fun exportSongInternal(
        track: ExportTrack,
        onProgress: (Float) -> Unit = {},
    ): ExportResult {
        return try {
            val formatPref = exportFormatPreference()
            val audioQuality =
                when (formatPref) {
                    AudioExportFormat.OPUS -> AudioQuality.HIGH
                    AudioExportFormat.M4A -> AudioQuality.LOW
                    AudioExportFormat.AUTO -> audioQualityPreference()
                }
            val song = database.songEntity(track.videoId)
            val playbackData =
                InnerTubeXPlayer.playerResponseForPlayback(
                    videoId = track.videoId,
                    audioQuality = audioQuality,
                    connectivityManager = connectivityManager,
                    contentHints =
                        ContentHints(
                            isExplicit = song?.explicit,
                            isUploaded = song?.isUploaded,
                        ),
                    allowBoundedRange = false,
                ).getOrElse {
                    Timber.tag(TAG).w(it, "Could not resolve stream for ${track.videoId}")
                    return ExportResult.Failure(it.message)
                }

            val mimeType = playbackData.format.mimeType.substringBefore(";").trim()
            val (extension, formatLabel) =
                when {
                    "opus" in mimeType || "opus" in playbackData.format.mimeType -> "opus" to "Opus"
                    mimeType == "audio/mp4" || "mp4a" in playbackData.format.mimeType -> "m4a" to "M4A"
                    mimeType == "audio/webm" -> "opus" to "Opus"
                    else -> "m4a" to "M4A"
                }
            val fileName = sanitizeFileName(track, extension)
            val totalBytes = playbackData.format.contentLength?.takeIf { it > 0L }

            val request =
                Request.Builder()
                    .get()
                    .url(playbackData.streamUrl)
                    .apply {
                        playbackData.streamHeaders.forEach { (name, value) ->
                            header(name, value)
                        }
                    }.build()

            val uri =
                context.contentResolver.insert(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    ContentValues().apply {
                        put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                        put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/M Music")
                        put(MediaStore.Audio.Media.TITLE, track.title)
                        put(MediaStore.Audio.Media.ARTIST, track.artist)
                    },
                ) ?: return ExportResult.Failure("MediaStore insert returned null")

            try {
                streamHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        context.contentResolver.delete(uri, null, null)
                        return ExportResult.Failure("HTTP ${response.code}")
                    }
                    val body = response.body ?: run {
                        context.contentResolver.delete(uri, null, null)
                        return ExportResult.Failure("Empty response")
                    }
                    val contentLength =
                        totalBytes ?: response.header("Content-Length")?.toLongOrNull()
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var downloaded = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (contentLength != null && contentLength > 0) {
                                    onProgress((downloaded.toFloat() / contentLength).coerceIn(0f, 1f))
                                } else {
                                    onProgress(-1f)
                                }
                            }
                            output.flush()
                        }
                    } ?: run {
                        context.contentResolver.delete(uri, null, null)
                        return ExportResult.Failure("Could not open output stream")
                    }
                }
            } catch (e: IOException) {
                Timber.tag(TAG).w(e, "Download failed for ${track.videoId}")
                context.contentResolver.delete(uri, null, null)
                return ExportResult.Failure(e.message)
            }

            onProgress(1f)
            ExportResult.Success(uri, fileName, formatLabel)
        } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Export failed for ${track.videoId}")
            ExportResult.Failure(e.message)
        }
    }

    /**
     * Descarga varias canciones como archivos, una tras otra.
     * [onProgress] recibe (descargadas, total).
     */
    suspend fun exportSongs(
        tracks: List<ExportTrack>,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): ExportSummary {
        var succeeded = 0
        var failed = 0
        var lastFileName: String? = null
        tracks.forEachIndexed { index, track ->
            when (val result = exportSong(track)) {
                is ExportResult.Success -> {
                    succeeded++
                    lastFileName = result.fileName
                }
                is ExportResult.Failure -> failed++
            }
            onProgress(index + 1, tracks.size)
        }
        return ExportSummary(succeeded, failed, lastFileName)
    }

    private fun sanitizeFileName(
        track: ExportTrack,
        extension: String,
    ): String {
        val base =
            if (track.artist.isBlank()) track.title else "${track.artist} - ${track.title}"
        val clean =
            base
                .replace(Regex("[/\\\\:*?\"<>|]"), "-")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(120)
                .ifBlank { "cancion" }
        return "$clean.$extension"
    }

    companion object {
        private const val TAG = "AudioFileExporter"
    }
}

/** Atajo para exportar desde una canción de la biblioteca. */
fun Song.toExportTrack(): AudioFileExporter.ExportTrack =
    AudioFileExporter.ExportTrack(
        videoId = id,
        title = song.title,
        artist = orderedArtists.joinToString(", ") { it.name },
    )

/** Atajo para exportar desde lo que suena en el reproductor. */
fun MediaMetadata.toExportTrack(): AudioFileExporter.ExportTrack =
    AudioFileExporter.ExportTrack(
        videoId = id,
        title = title,
        artist = artists.joinToString(", ") { it.name },
    )
