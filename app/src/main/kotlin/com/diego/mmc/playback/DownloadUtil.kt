/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.diego.mmc.innertube.YouTube
import com.diego.mmc.innertube.models.SongItem
import com.metrolist.innertubex.extraction.ContentHints
import com.diego.mmc.constants.AudioQuality
import com.diego.mmc.constants.AudioQualityKey
import com.diego.mmc.db.MusicDatabase
import com.diego.mmc.db.entities.AlbumEntity
import com.diego.mmc.db.entities.FormatEntity
import com.diego.mmc.db.entities.Song
import com.diego.mmc.db.entities.SongEntity
import com.diego.mmc.di.DownloadCache
import com.diego.mmc.di.PlayerCache
import com.diego.mmc.models.MediaMetadata
import com.diego.mmc.models.toMediaMetadata
import com.diego.mmc.playback.sabr.SabrInputStream
import com.diego.mmc.playback.sabr.SeekableMediaDataSource
import com.diego.mmc.playback.sabr.sabrAudioPlaybackChunks
import com.diego.mmc.utils.InnerTubeXPlayer
import com.diego.mmc.utils.enumPreference
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import timber.log.Timber
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadUtil
@Inject
constructor(
    @ApplicationContext private val context: Context,
    val database: MusicDatabase,
    val databaseProvider: DatabaseProvider,
    @DownloadCache val downloadCache: Cache,
    @PlayerCache val playerCache: Cache,
) {
    private val TAG = "DownloadUtil"
    private val connectivityManager = context.getSystemService<ConnectivityManager>()!!
    private val audioQuality by enumPreference(context, AudioQualityKey, AudioQuality.AUTO)
    private val songUrlCache = StreamUrlCache()
    private val streamHttpClient =
        OkHttpClient.Builder()
            .proxy(YouTube.proxy)
            .proxyAuthenticator { _, response ->
                YouTube.proxyAuth?.let { auth ->
                    response.request.newBuilder()
                        .header("Proxy-Authorization", auth)
                        .build()
                } ?: response.request
            }
            .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadPreparations = Semaphore(3)

    val downloads = MutableStateFlow<Map<String, Download>>(emptyMap())

    // ------------------------------------------------------------------
    // SABR 1.2.0 — descargas por SABR (Metrolist v14).
    //
    // Igual que en MusicService: un stream SABR por canción (mediaId) que
    // baja los segmentos a un archivo temporal y lo lee
    // SeekableMediaDataSource. La descarga NO tiene reproductor, así que
    // playbackPositionMs es null (sin límite de readahead: baja todo lo
    // rápido que puede). El stream se cierra cuando la descarga termina,
    // falla, se detiene o se elimina (onDownloadChanged / onDownloadRemoved).
    // Ver SABR-PORT-PLAN.md §3.5.
    // ------------------------------------------------------------------
    private val downloadSabrStreams = ConcurrentHashMap<String, SabrInputStream>()

    private fun closeDownloadSabrStream(mediaId: String) {
        downloadSabrStreams.remove(mediaId)?.let { stream ->
            try {
                stream.close()
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "Error al cerrar el stream SABR de descarga de $mediaId")
            }
            Timber.tag("SABR").i("Stream SABR de descarga cerrado: $mediaId")
        }
    }

    private fun createDownloadSabrStream(
        mediaId: String,
        data: InnerTubeXPlayer.PlaybackData,
    ): SabrInputStream {
        val bootstrap = data.sabrBootstrap!!
        val existing = downloadSabrStreams[mediaId]
        if (existing != null && !existing.isClosed) return existing
        if (existing != null) downloadSabrStreams.remove(mediaId, existing)
        val httpClient = runBlocking { InnerTubeXPlayer.extractionHttpClient() }
        val stream =
            SabrInputStream(
                mediaSize = data.format.contentLength,
                streamFactory = { initialPlayerTimeMs, _ ->
                    sabrAudioPlaybackChunks(
                        httpClient = httpClient,
                        bootstrap = bootstrap,
                        // Sin reproductor: null desactiva el límite de
                        // readahead (ver SabrPlaybackChunks.kt). La posición
                        // que ofrece el factory se ignora a propósito.
                        playbackPositionMs = null,
                        initialPlayerTimeMs = initialPlayerTimeMs,
                        logger = com.metrolist.innertubex.InnerTubeLogger { event ->
                            Timber.tag("SABR").d(event.message)
                        },
                    )
                },
                tempDirectory = context.cacheDir,
            )
        downloadSabrStreams[mediaId] = stream
        Timber.tag("SABR").i("Stream SABR de descarga creado: $mediaId (itag ${data.format.itag})")
        return stream
    }

    /**
     * SABR 1.2.0: igual que la fábrica de MusicService, pero el delegado es
     * la caché de descarga (playerCache de lectura, sin escritura: el
     * DownloadManager escribe en downloadCache). Atiende `sabr://` con
     * [SeekableMediaDataSource] y delega el resto a la caché normal.
     */
    private fun createSabrAwareDownloadDataSourceFactory(): DataSource.Factory =
        DataSource.Factory {
            object : DataSource {
                private var delegate: DataSource? = null
                private var currentUri: Uri = Uri.EMPTY
                private val pendingTransferListeners = mutableListOf<TransferListener>()

                override fun addTransferListener(transferListener: TransferListener) {
                    delegate?.addTransferListener(transferListener)
                        ?: pendingTransferListeners.add(transferListener)
                }

                override fun open(dataSpec: DataSpec): Long {
                    currentUri = dataSpec.uri
                    val target: DataSource =
                        if (dataSpec.uri.scheme == "sabr") {
                            val stream = dataSpec.uri.authority?.let { downloadSabrStreams[it] }
                                ?: throw IOException("Stream SABR de descarga no disponible: ${dataSpec.uri}")
                            SeekableMediaDataSource(stream)
                        } else {
                            CacheDataSource
                                .Factory()
                                .setCache(playerCache)
                                .setCacheWriteDataSinkFactory(null)
                                .setUpstreamDataSourceFactory(
                                    OkHttpDataSource.Factory(streamHttpClient),
                                ).createDataSource()
                        }
                    pendingTransferListeners.forEach { target.addTransferListener(it) }
                    pendingTransferListeners.clear()
                    delegate = target
                    return target.open(dataSpec)
                }

                override fun read(
                    buffer: ByteArray,
                    offset: Int,
                    length: Int,
                ): Int = delegate?.read(buffer, offset, length) ?: -1

                override fun close() {
                    // Solo termina la transferencia; el stream SABR lo cierra
                    // onDownloadChanged / onDownloadRemoved, no aquí.
                    delegate?.close()
                    delegate = null
                }

                override fun getUri(): Uri = delegate?.uri ?: currentUri

                override fun getResponseHeaders(): Map<String, List<String>> =
                    delegate?.responseHeaders ?: emptyMap()
            }
        }

    private val dataSourceFactory =
        ResolvingDataSource.Factory(
            createSabrAwareDownloadDataSourceFactory(),
        ) { dataSpec ->
            val mediaId = dataSpec.key ?: error("No media id")
            val length = if (dataSpec.length >= 0) dataSpec.length else 1

            if (playerCache.isCached(mediaId, dataSpec.position, length)) {
                return@Factory dataSpec
            }

            songUrlCache[mediaId]?.let { cachedStream ->
                return@Factory dataSpec.withResolvedStream(cachedStream)
            }
            val cacheGeneration = songUrlCache.generation(mediaId)

            val playbackData = runBlocking(Dispatchers.IO) {
                val song = database.songEntity(mediaId)
                InnerTubeXPlayer.playerResponseForPlayback(
                    mediaId,
                    audioQuality = audioQuality,
                    connectivityManager = connectivityManager,
                    contentHints = ContentHints(
                        isExplicit = song?.explicit,
                        isUploaded = song?.isUploaded,
                    ),
                    allowBoundedRange = false,
                )
            }.getOrThrow()
            val format = playbackData.format

            // SABR 1.2.0: si el extractor usó un cliente SABR, streamUrl es
            // `sabr://<videoId>` y NO es una URL HTTP: el Range probe de
            // abajo fallaría. El tamaño viene del formato; si no lo hay, la
            // descarga sigue sin él.
            val isSabr = playbackData.sabrBootstrap != null
            val actualContentLength =
                format.contentLength?.takeIf { it > 0L } ?: if (isSabr) {
                    null
                } else {
                    run {
                        val request = okhttp3.Request.Builder()
                            .get()
                            .url(playbackData.streamUrl)
                            .apply {
                                playbackData.streamHeaders.forEach { (name, value) ->
                                    header(name, value)
                                }
                            }
                            .header("Range", "bytes=0-0")
                            .build()
                        try {
                            streamHttpClient.newCall(request).execute().use { response ->
                                downloadContentLength(
                                    statusCode = response.code,
                                    contentRange = response.header("Content-Range"),
                                    contentLength = response.header("Content-Length"),
                                )
                            }
                        } catch (_: IOException) {
                            null
                        }
                    }
                }

            database.query {
                if (actualContentLength != null) {
                    upsert(
                        FormatEntity(
                            id = mediaId,
                            itag = format.itag,
                            mimeType = format.mimeType.substringBefore(";"),
                            codecs =
                                format.mimeType
                                    .substringAfter("codecs=", missingDelimiterValue = "")
                                    .substringBefore(";")
                                    .trim()
                                    .removeSurrounding("\""),
                            bitrate = format.bitrate,
                            sampleRate = format.audioSampleRate,
                            contentLength = actualContentLength,
                            loudnessDb = playbackData.audioConfig?.loudnessDb,
                            perceptualLoudnessDb = playbackData.audioConfig?.perceptualLoudnessDb,
                            playbackUrl = playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                        ),
                    )
                } else {
                    deleteFormat(mediaId)
                }

                // Metadata registration only — dateDownload is intentionally NOT set here.
                // It belongs solely to onDownloadChanged()'s STATE_COMPLETED branch below,
                // which only fires once the download has actually finished. Setting it here
                // (at URL-resolve time, i.e. the moment the download merely *starts*) would
                // mark the song as "cached" before a single byte is written.
                val existing = getSongByIdBlocking(mediaId)?.song
                val updatedSong = existing ?: SongEntity(
                    id = mediaId,
                    title = playbackData.videoDetails?.title ?: "Unknown",
                    duration = playbackData.videoDetails?.lengthSeconds?.toIntOrNull() ?: 0,
                    thumbnailUrl = playbackData.videoDetails?.thumbnail?.thumbnails?.lastOrNull()?.url,
                    dateDownload = null,
                    isDownloaded = false
                )

                upsert(updatedSong)
            }

            val streamUrl = playbackData.streamUrl

            // SABR 1.2.0: stream SABR, no va a songUrlCache (la URL no es
            // HTTP). Se crea el stream y se devuelve la URI `sabr://` para
            // que la fábrica SABR la atienda con SeekableMediaDataSource.
            if (isSabr) {
                createDownloadSabrStream(mediaId, playbackData)
                Timber.tag(TAG).i("RESOLVED STREAM SABR (descarga): $mediaId | client=${playbackData.streamClient} | itag=${format.itag} | len=${format.contentLength}")
                return@Factory dataSpec.withUri(Uri.parse(streamUrl))
            }

            songUrlCache.put(
                mediaId = mediaId,
                url = streamUrl,
                requestHeaders = playbackData.streamHeaders,
                clientName = playbackData.streamClient,
                expiresInSeconds = playbackData.streamExpiresInSeconds,
                requireBoundedRange = playbackData.requireBoundedRange,
                rangeChunkSizeBytes = playbackData.rangeChunkSizeBytes,
                useRangeChunks = playbackData.useRangeChunks,
                expectedGeneration = cacheGeneration,
            )
            dataSpec.withResolvedStream(
                CachedStreamUrl(
                    url = streamUrl,
                    requestHeaders = playbackData.streamHeaders,
                    clientName = playbackData.streamClient,
                    requireBoundedRange = playbackData.requireBoundedRange,
                    rangeChunkSizeBytes = playbackData.rangeChunkSizeBytes,
                    useRangeChunks = playbackData.useRangeChunks,
                ),
            )
        }

    val downloadNotificationHelper =
        DownloadNotificationHelper(context, ExoDownloadService.CHANNEL_ID)

    @OptIn(DelicateCoroutinesApi::class)
    val downloadManager: DownloadManager =
        DownloadManager(
            context,
            databaseProvider,
            downloadCache,
            dataSourceFactory,
            Executor(Runnable::run)
        ).apply {
            maxParallelDownloads = 3
            addListener(
                object : DownloadManager.Listener {
                    override fun onDownloadChanged(
                        downloadManager: DownloadManager,
                        download: Download,
                        finalException: Exception?,
                    ) {
                        if (download.state == Download.STATE_FAILED && finalException.isExpiredStreamError()) {
                            songUrlCache.invalidate(download.request.id)
                        }

                        downloads.update { map ->
                            map.toMutableMap().apply {
                                set(download.request.id, download)
                            }
                        }

                        scope.launch {
                            when (download.state) {
                                Download.STATE_COMPLETED -> {
                                    // SABR 1.2.0: la descarga terminó, el
                                    // stream SABR ya no se necesita.
                                    closeDownloadSabrStream(download.request.id)
                                    removeFromPlayerCache(download.request.id)
                                    database.updateDownloadedInfo(download.request.id, true, LocalDateTime.now())
                                }
                                Download.STATE_FAILED,
                                Download.STATE_STOPPED,
                                Download.STATE_REMOVING -> {
                                    // SABR 1.2.0: la descarga no terminó, el
                                    // stream SABR ya no se necesita.
                                    closeDownloadSabrStream(download.request.id)
                                    database.updateDownloadedInfo(download.request.id, false, null)
                                }
                                else -> {
                                }
                            }
                        }
                    }

                    override fun onDownloadRemoved(
                        downloadManager: DownloadManager,
                        download: Download,
                    ) {
                        val downloadId = download.request.id
                        songUrlCache.invalidate(downloadId)
                        // SABR 1.2.0: descarga eliminada, cerrar su stream.
                        closeDownloadSabrStream(downloadId)

                        runCatching {
                            database.updateDownloadedInfo(downloadId, false, null)
                        }.onSuccess {
                            downloads.update { map ->
                                map.toMutableMap().apply {
                                    remove(downloadId)
                                }
                            }
                            Timber.tag(TAG).d("Successfully removed download $downloadId from in-memory map")
                        }.onFailure { error ->
                            Timber.tag(TAG).e(error, "Failed to update database for removed download $downloadId, keeping in-memory entry")
                        }
                    }
                }
            )
        }

    init {
        val result = mutableMapOf<String, Download>()
        downloadManager.downloadIndex.getDownloads().use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.download.request.id] = cursor.download
            }
        }
        downloads.value = result
        scope.launch {
            result.values
                .filter { it.state == Download.STATE_COMPLETED }
                .forEach { removeFromPlayerCache(it.request.id) }
        }
    }

    fun getDownload(songId: String): Flow<Download?> = downloads.map { it[songId] }

    fun download(song: Song) = download(song.toMediaMetadata())

    fun download(song: SongItem) = download(song.toMediaMetadata())

    fun download(mediaMetadata: MediaMetadata) {
        scope.launch {
            downloadPreparations.withPermit {
                if (!shouldPrepareDownload(downloads.value[mediaMetadata.id]?.state)) return@withPermit

                mediaMetadata.album?.let { album ->
                    if (database.albumEntity(album.id) == null) {
                        database.insert(
                            AlbumEntity(
                                id = album.id,
                                title = album.title,
                                thumbnailUrl = mediaMetadata.thumbnailUrl,
                                songCount = 0,
                                duration = 0,
                            ),
                        )
                    }
                }

                val existing = database.getSongByIdBlocking(mediaMetadata.id)
                if (existing == null) {
                    database.insert(mediaMetadata)
                } else {
                    database.update(
                        existing,
                        mediaMetadata,
                        overwriteTitle = false,
                        overwriteArtists = false,
                    )
                }

                if (!shouldPrepareDownload(downloadManager.downloadIndex.getDownload(mediaMetadata.id)?.state)) {
                    return@withPermit
                }

                val request =
                    DownloadRequest
                        .Builder(mediaMetadata.id, mediaMetadata.id.toUri())
                        .setCustomCacheKey(mediaMetadata.id)
                        .setData(mediaMetadata.title.toByteArray())
                        .build()
                DownloadService.sendAddDownload(
                    context,
                    ExoDownloadService::class.java,
                    request,
                    false,
                )

                val albumArtwork = database.getSongByIdBlocking(mediaMetadata.id)?.album?.thumbnailUrl
                downloadArtworkUrls(mediaMetadata.thumbnailUrl, albumArtwork).forEach { artworkUrl ->
                    runCatching {
                        context.imageLoader.execute(
                            ImageRequest
                                .Builder(context)
                                .data(artworkUrl)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .networkCachePolicy(CachePolicy.ENABLED)
                                .build(),
                        )
                    }
                }
            }
        }
    }

    fun download(songId: String) {
        scope.launch {
            database.getSongByIdBlocking(songId)?.let { song ->
                download(song)
            }
        }
    }

    fun release() {
        scope.cancel()
    }

    private fun removeFromPlayerCache(songId: String) {
        runCatching { playerCache.removeResource(songId) }
            .onFailure { Timber.tag(TAG).w(it, "Failed to remove downloaded song $songId from player cache") }
    }

    private fun Throwable?.isExpiredStreamError(): Boolean {
        var current = this
        while (current != null) {
            if (current is HttpDataSource.InvalidResponseCodeException &&
                (current.responseCode == 403 || current.responseCode == 410 || current.responseCode == 416)
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }
}

internal fun shouldPrepareDownload(downloadState: Int?): Boolean = downloadState != Download.STATE_COMPLETED

internal fun downloadArtworkUrls(
    songArtwork: String?,
    albumArtwork: String?,
): List<String> = listOfNotNull(songArtwork, albumArtwork).filter(String::isNotBlank).distinct()

internal fun downloadContentLength(
    statusCode: Int,
    contentRange: String?,
    contentLength: String?,
): Long? {
    val rangePattern =
        when (statusCode) {
            206 -> PARTIAL_CONTENT_RANGE
            416 -> UNSATISFIED_CONTENT_RANGE
            else -> null
        }
    if (rangePattern != null) {
        return contentRange
            ?.trim()
            ?.let(rangePattern::matchEntire)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull()
            ?.takeIf { it > 0L }
    }
    return if (statusCode == 200) contentLength?.toLongOrNull()?.takeIf { it > 0L } else null
}

private val PARTIAL_CONTENT_RANGE = Regex("""bytes\s+0-0/(\d+)""", RegexOption.IGNORE_CASE)
private val UNSATISFIED_CONTENT_RANGE = Regex("""bytes\s+\*/(\d+)""", RegexOption.IGNORE_CASE)
