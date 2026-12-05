/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 *
 * SABR port (Eminem Music 1.2.0): ported from Metrolist v14 (KMP shared code).
 *
 * Upstream: `shared/src/commonMain/kotlin/com/metrolist/shared/playback/SeekableMediaSource.kt`.
 * That file was not part of the downloaded upstream snapshot, so this interface
 * is reconstructed from its uses: `SabrInputStream` (implements it) and
 * `SeekableMediaDataSource` / `ExoPlaybackPlayer` (consume it). Internal
 * consistency is what matters here: `SabrInputStream` and
 * `SeekableMediaDataSource` are ported together against THIS interface.
 */
package com.diego.mmc.playback.sabr

import java.io.Closeable

/**
 * A media source ExoPlayer can read from at any byte position, like a file
 * that grows while it is being downloaded. SABR streams implement this:
 * chunks arrive from the SABR server and are appended to a temporary file,
 * and the player reads whatever range it needs (including seeks backwards).
 */
interface SeekableMediaSource : Closeable {
    /** Total media size in bytes, or null if unknown. */
    val mediaSize: Long?

    /** Current sequential read position in bytes. */
    val mediaPosition: Long

    /** Furthest byte position that is already downloaded and readable. */
    val bufferedBytePosition: Long

    /**
     * Reads up to [length] bytes starting at byte [position] into [buffer].
     * Returns the number of bytes read, or -1 at end of input. Blocks until
     * the requested range is downloaded (or the stream fails / times out).
     */
    fun readAtMediaPosition(
        position: Long,
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int

    /**
     * Moves the sequential read position to [position] (a seek). Returns the
     * new position. May restart the chunk producer if the target range is
     * not downloaded yet.
     */
    fun seekToMediaPosition(position: Long): Long

    /** Whether [close] has been called. */
    val isClosed: Boolean

    /** Tells the source where the player currently is (milliseconds), so it
     *  can decide which chunks to request next. Called periodically and on
     *  seeks; the value comes from the live player position. */
    fun updatePlaybackPosition(positionMs: Long)
}
