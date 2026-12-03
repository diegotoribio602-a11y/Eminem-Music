/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.playback.queues

import androidx.media3.common.MediaItem
import com.diego.mmc.constants.filterEminem
import com.diego.mmc.innertube.YouTube
import com.diego.mmc.innertube.models.WatchEndpoint
import com.diego.mmc.extensions.toMediaItem
import com.diego.mmc.models.MediaMetadata
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext

class YouTubeAlbumRadio(
    private var playlistId: String,
) : Queue {
    override val preloadItem: MediaMetadata? = null

    private val endpoint: WatchEndpoint
        get() = WatchEndpoint(
            playlistId = playlistId
        )

    private var albumSongCount = 0
    private var continuation: String? = null
    private var firstTimeLoaded: Boolean = false

    override suspend fun getInitialStatus(): Queue.Status = withContext(IO) {
        val albumSongs = YouTube.albumSongs(playlistId).getOrThrow()
        albumSongCount = albumSongs.size
        Queue.Status(
            title = albumSongs.first().album?.name.orEmpty(),
            // Eminem Music: solo Eminem, también dentro de un álbum.
            items = albumSongs.filterEminem().map { it.toMediaItem() },
            mediaItemIndex = 0
        )
    }

    override fun hasNextPage(): Boolean = !firstTimeLoaded || continuation != null

    override suspend fun nextPage(): List<MediaItem> = withContext(IO) {
        val nextResult = YouTube.next(endpoint, continuation).getOrThrow()
        continuation = nextResult.continuation
        if (!firstTimeLoaded) {
            firstTimeLoaded = true
            // Eminem Music: solo Eminem, también en la continuación.
            nextResult.items.subList(albumSongCount, nextResult.items.size).filterEminem().map { it.toMediaItem() }
        } else {
            nextResult.items.filterEminem().map { it.toMediaItem() }
        }
    }
}
