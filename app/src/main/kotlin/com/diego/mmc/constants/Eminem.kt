/**
 * Eminem Music — constantes del artista.
 *
 * La aplicación solo reproduce música de Eminem. Toda la navegación, la
 * búsqueda y la radio se limitan a este artista.
 *
 * IDs verificados 2026-12-02:
 * - YouTube Music: UCedvOgsKFzcK3hA5taf3KoQ (canal "Eminem - Topic", el ID
 *   canónico de artista en YouTube Music; music.youtube.com lo muestra como
 *   "Eminem, Artist • 248M monthly audience").
 * - Spotify: 7dGJo4pcD2V6oG8kP0tJRR (73,3 M oyentes mensuales).
 * - Deezer: 13 (página oficial con discografía completa).
 */
package com.diego.mmc.constants

object Eminem {
    /** BrowseId del artista en YouTube Music (canal "Eminem - Topic"). */
    const val BROWSE_ID = "UCedvOgsKFzcK3hA5taf3KoQ"

    /** Nombre del artista tal como aparece en YouTube Music / Spotify / Deezer. */
    const val NAME = "Eminem"

    /** ID del artista en Spotify. */
    const val SPOTIFY_ID = "7dGJo4pcD2V6oG8kP0tJRR"

    /** ID del artista en Deezer. */
    const val DEEZER_ID = "13"

    /** Página del artista en Spotify (web). */
    const val SPOTIFY_URL = "https://open.spotify.com/artist/7dGJo4pcD2V6oG8kP0tJRR"

    /** Deep link al artista en la aplicación de Spotify. */
    const val SPOTIFY_DEEP_LINK = "spotify:artist:7dGJo4pcD2V6oG8kP0tJRR"

    /** Página del artista en Deezer (web). */
    const val DEEZER_URL = "https://www.deezer.com/artist/13"

    /** Deep link al artista en la aplicación de Deezer. */
    const val DEEZER_DEEP_LINK = "deezer://artist/13"

    /**
     * ¿Pertenece este artista a Eminem? Se usa para filtrar la búsqueda y
     * cualquier lista: solo entra lo de Eminem. Las colaboraciones cuentan
     * si Eminem es artista principal o invitado.
     */
    fun isEminemArtist(browseId: String?, name: String?): Boolean {
        if (browseId != null && browseId == BROWSE_ID) return true
        return name != null && name.trim().equals(NAME, ignoreCase = true)
    }
}
