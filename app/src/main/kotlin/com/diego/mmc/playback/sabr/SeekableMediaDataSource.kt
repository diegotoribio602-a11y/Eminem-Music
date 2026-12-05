/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 *
 * SABR port (Eminem Music 1.2.0): ported from Metrolist v14 (KMP shared code).
 *
 * Upstream: `private class SeekableMediaDataSource` in
 * `androidApp/src/main/kotlin/com/metrolist/android/playback/ExoPlaybackPlayer.kt`
 * (line ~4135). Differences from upstream:
 * - Top-level class in its own file (was a private nested class).
 * - `BaseDataSource(source !is LegacyAudioSource)` → `BaseDataSource(true)`:
 *   `LegacyAudioSource` is a v14 class for legacy local files and does not
 *   exist here; SABR is always network, so `isNetwork = true`.
 * - Package `com.diego.mmc.playback.sabr`.
 * Everything else is verbatim.
 *
 * This is the Media3 [DataSource] adapter that lets ExoPlayer read from a
 * [SeekableMediaSource] (a [SabrInputStream]) as if it were a file. Seeks
 * re-open the source at the new byte position; reads pull from the growing
 * temp file. Note: [close] only ends the transfer — it does NOT close the
 * underlying [SeekableMediaSource] (ExoPlayer re-opens the same DataSource
 * on every seek). The stream itself is closed by the owner (MusicService /
 * DownloadUtil) when the media is replaced or released.
 */
package com.diego.mmc.playback.sabr

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec

@UnstableApi
class SeekableMediaDataSource(
    private val source: SeekableMediaSource,
) : BaseDataSource(true) {
    private var opened = false
    private var uri = Uri.EMPTY
    private var readPosition = 0L
    private var bytesRemaining = C.LENGTH_UNSET.toLong()

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        source.seekToMediaPosition(dataSpec.position)
        readPosition = dataSpec.position
        val available = source.mediaSize?.minus(dataSpec.position)?.coerceAtLeast(0L)
        bytesRemaining =
            when {
                dataSpec.length != C.LENGTH_UNSET.toLong() -> available?.let { minOf(it, dataSpec.length) } ?: dataSpec.length
                available != null -> available
                else -> C.LENGTH_UNSET.toLong()
            }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val requested =
            if (bytesRemaining == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), bytesRemaining).toInt()
        val count = source.readAtMediaPosition(readPosition, buffer, offset, requested)
        if (count <= 0) return C.RESULT_END_OF_INPUT
        readPosition += count
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= count
        bytesTransferred(count)
        return count
    }

    override fun close() {
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    override fun getUri(): Uri = uri
}
