/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 *
 * SABR port (Eminem Music 1.2.0): ported from Metrolist v14 (KMP shared code).
 *
 * Upstream: `shared/src/commonMain/kotlin/com/metrolist/shared/youtube/playback/SabrPlaybackStreams.kt`
 * (`sabrAudioPlaybackChunks`). Differences from upstream:
 * - `kotlinx.atomicfu.atomic` → `java.util.concurrent.atomic.AtomicBoolean`
 *   (atomicfu is a KMP-only dependency; the app does not use it).
 * - Package `com.diego.mmc.playback.sabr`.
 * Everything else is verbatim.
 */
package com.diego.mmc.playback.sabr

import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrAudioStream
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import com.metrolist.innertubex.sabr.SabrFailureKind
import com.metrolist.innertubex.sabr.SabrProtocolException
import com.metrolist.innertubex.sabr.SabrResponseDiagnostics
import io.ktor.client.HttpClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Wraps [SabrAudioStream.chunks] as the chunk flow a [SabrInputStream] consumes.
 *
 * [tokenSupplier] provides a late streaming token (poToken) if the server
 * asks for attestation mid-stream. It may be null: the preferred SABR client
 * (`WEB_REMIX_SABR`) passed upstream's benchmarks WITHOUT a PO token, so
 * playback starts without one and only requests it if attestation is required.
 *
 * [playbackPositionMs] may be null (deviation from upstream, which always
 * passed a player position): downloads have no player, and passing null
 * disables SABR's readahead throttling so the download fetches everything
 * as fast as possible instead of waiting for a playback position that
 * never advances.
 */
@OptIn(ExperimentalSabrApi::class)
fun sabrAudioPlaybackChunks(
    httpClient: HttpClient,
    bootstrap: SabrBootstrap,
    playbackPositionMs: (() -> Long)?,
    initialPlayerTimeMs: Long,
    onResponse: ((SabrResponseDiagnostics) -> Unit)? = null,
    requestRetryDelay: suspend (Long) -> Unit = { delay(it) },
    logger: InnerTubeLogger = InnerTubeLogger.NONE,
    tokenSupplier: (suspend () -> ByteArray?)? = null,
    onAttestationPending: (() -> Unit)? = null,
): Flow<SabrChunk> =
    flow {
        val tokenAvailable = AtomicBoolean(bootstrap.poToken?.isNotEmpty() == true)
        emitAll(
            SabrAudioStream(
                httpClient = httpClient,
                bootstrap = bootstrap,
                maxRequestsWithoutProgress = MAX_NO_PROGRESS_REQUESTS,
                playbackPositionMs = playbackPositionMs,
                onResponse = onResponse,
                requestRetryDelay = requestRetryDelay,
                initialPlayerTimeMs = initialPlayerTimeMs,
                logger = logger,
                tokenSupplier =
                    tokenSupplier?.let { supplier ->
                        { supplier()?.also { if (it.isNotEmpty() && it.size <= 16 * 1024) tokenAvailable.set(true) } }
                    },
            ).chunks()
                .catch { error ->
                    if (tokenAvailable.get() && error is SabrProtocolException && error.kind == SabrFailureKind.ATTESTATION_REQUIRED) {
                        onAttestationPending?.invoke()
                    }
                    throw error
                },
        )
    }

// The first response can request a backoff before it supplies audio.
private const val MAX_NO_PROGRESS_REQUESTS = 2
