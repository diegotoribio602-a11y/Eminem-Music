/**
 * Eminem Music — Radio SOLO de Eminem (§5.4 del diseño).
 *
 * NO usa la radio de YouTube (RD<videoId>), porque mezcla artistas parecidos.
 * En su lugar construye el repertorio desde la propia página del artista:
 * canciones principales + canciones de cada álbum y sencillo, deduplicadas
 * por videoId, barajadas, y en bucle infinito (al acabarse la cola se vuelve
 * a barajar el mismo repertorio).
 *
 * Si la carga en línea falla (sin red), usa como respaldo la biblioteca
 * local descargada — que solo puede contener Eminem por construcción — si
 * quien crea la cola pasa [fallbackSongs].
 */
package com.diego.mmc.playback.queues

import androidx.media3.common.MediaItem
import com.diego.mmc.constants.Eminem
import com.diego.mmc.extensions.toMediaItem
import com.diego.mmc.innertube.YouTube
import com.diego.mmc.innertube.models.AlbumItem
import com.diego.mmc.innertube.models.SongItem
import com.diego.mmc.models.MediaMetadata
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

class EminemRadio(
    private val fallbackSongs: (suspend () -> List<MediaItem>)? = null,
) : Queue {
    override val preloadItem: MediaMetadata? = null

    /** Repertorio completo de Eminem cargado en [getInitialStatus]. */
    private var pool: List<MediaItem> = emptyList()

    override suspend fun getInitialStatus(): Queue.Status = withContext(IO) {
        val songs = try {
            loadEminemSongs().ifEmpty { throw IllegalStateException("Sin canciones de Eminem") }
        } catch (e: Exception) {
            // Sin red: respaldo con la biblioteca local descargada.
            val fallback = try {
                fallbackSongs?.invoke().orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
            if (fallback.isEmpty()) throw e
            fallback
        }
        pool = songs
        Queue.Status(
            title = "Radio de Eminem",
            items = pool.shuffled(),
            mediaItemIndex = 0,
        )
    }

    /** Radio infinita: siempre hay otra tanda barajada del mismo repertorio. */
    override fun hasNextPage(): Boolean = pool.isNotEmpty()

    override suspend fun nextPage(): List<MediaItem> = withContext(IO) {
        pool.shuffled()
    }

    private suspend fun loadEminemSongs(): List<MediaItem> = coroutineScope {
        val page = YouTube.artist(Eminem.BROWSE_ID).getOrThrow()
        val topSongs = mutableListOf<SongItem>()
        val albums = linkedMapOf<String, AlbumItem>()
        for (section in page.sections) {
            for (item in section.items) {
                when (item) {
                    is SongItem -> if (Eminem.isEminemItem(item)) topSongs += item
                    is AlbumItem -> albums[item.playlistId] = item
                    else -> Unit
                }
            }
            // Secciones de álbumes/sencillos: traer la lista completa por "ver más".
            if (section.items.any { it is AlbumItem }) {
                val moreEndpoint = section.moreEndpoint ?: continue
                try {
                    val firstPage = YouTube.artistItems(moreEndpoint).getOrNull()
                    if (firstPage != null) {
                        for (item in firstPage.items) {
                            if (item is AlbumItem) albums[item.playlistId] = item
                        }
                        var continuation = firstPage.continuation
                        var guard = 0
                        while (continuation != null && guard < 5) {
                            val contPage =
                                YouTube.artistItemsContinuation(continuation).getOrNull() ?: break
                            for (item in contPage.items) {
                                if (item is AlbumItem) albums[item.playlistId] = item
                            }
                            continuation = contPage.continuation
                            guard++
                        }
                    }
                } catch (_: Exception) {
                    // La lista parcial de la portada del artista basta.
                }
            }
        }
        // Canciones de cada álbum (en paralelo; 30 álbumes cubren estudio,
        // recopilatorios, EPs y los sencillos principales).
        val albumSongs = albums.values.take(30).map { album ->
            async {
                runCatching { YouTube.albumSongs(album.playlistId, album).getOrThrow() }
                    .getOrNull().orEmpty()
            }
        }.awaitAll().flatten()
        (topSongs + albumSongs)
            .filter { Eminem.isEminemItem(it) }
            .distinctBy { it.id }
            .shuffled()
            .take(600)
            .map { it.toMediaItem() }
    }
}
