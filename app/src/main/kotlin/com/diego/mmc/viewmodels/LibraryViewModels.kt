/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)

package com.diego.mmc.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.diego.mmc.innertube.YouTube
import com.diego.mmc.innertube.models.ArtistItem
import com.diego.mmc.innertube.utils.completed
import com.diego.mmc.constants.AlbumFilter
import com.diego.mmc.constants.AlbumFilterKey
import com.diego.mmc.constants.AlbumSortDescendingKey
import com.diego.mmc.constants.AlbumSortType
import com.diego.mmc.constants.AlbumSortTypeKey
import com.diego.mmc.constants.ArtistFilter
import com.diego.mmc.constants.ArtistFilterKey
import com.diego.mmc.constants.ArtistSongSortDescendingKey
import com.diego.mmc.constants.ArtistSongSortType
import com.diego.mmc.constants.ArtistSongSortTypeKey
import com.diego.mmc.constants.ArtistSortDescendingKey
import com.diego.mmc.constants.ArtistSortType
import com.diego.mmc.constants.ArtistSortTypeKey
import com.diego.mmc.constants.HideExplicitKey
import com.diego.mmc.constants.HideVideoSongsKey
import com.diego.mmc.constants.HideYoutubeShortsKey
import com.diego.mmc.constants.PlaylistSortDescendingKey
import com.diego.mmc.constants.PlaylistSortType
import com.diego.mmc.constants.PlaylistSortTypeKey
import com.diego.mmc.constants.SongFilter
import com.diego.mmc.constants.SongFilterKey
import com.diego.mmc.constants.SongSortDescendingKey
import com.diego.mmc.constants.SongSortType
import com.diego.mmc.constants.SongSortTypeKey
import com.diego.mmc.constants.TopSize
import com.diego.mmc.db.MusicDatabase
import com.diego.mmc.db.entities.Playlist
import com.diego.mmc.db.entities.PlaylistEntity
import com.diego.mmc.db.entities.PlaylistFolderEntity
import com.diego.mmc.db.entities.Song
import com.diego.mmc.extensions.filterExplicit
import com.diego.mmc.extensions.filterExplicitAlbums
import com.diego.mmc.extensions.filterVideoSongs
import com.diego.mmc.extensions.filterYoutubeShorts
import com.diego.mmc.extensions.matchesNormalizedQuery
import com.diego.mmc.extensions.normalizeForSearch
import com.diego.mmc.extensions.toEnum
import com.diego.mmc.playback.DownloadUtil
import com.diego.mmc.utils.PodcastRefreshTrigger
import com.diego.mmc.utils.SyncUtils
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDateTime
import javax.inject.Inject

@HiltViewModel
class LibrarySongsViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    database: MusicDatabase,
    downloadUtil: DownloadUtil,
    private val syncUtils: SyncUtils,
) : ViewModel() {
    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()
    val debouncedSearchQuery = _searchQuery
        .debounce(300)
        .stateIn(viewModelScope, SharingStarted.Lazily, "")

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    val allSongs =
        context.dataStore.data
            .map {
                Triple(
                    Triple(
                        it[SongFilterKey].toEnum(SongFilter.LIKED),
                        it[SongSortTypeKey].toEnum(SongSortType.CREATE_DATE),
                        (it[SongSortDescendingKey] ?: true),
                    ),
                    it[HideExplicitKey] ?: false,
                    it[HideVideoSongsKey] ?: false
                )
            }.distinctUntilChanged()
            .flatMapLatest { (filterSort, hideExplicit, hideVideoSongs) ->
                val (filter, sortType, descending) = filterSort
                when (filter) {
                    SongFilter.LIBRARY -> database.songs(sortType, descending).map { it.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs) }
                    SongFilter.LIKED -> database.likedSongs(sortType, descending).map { it.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs) }
                    SongFilter.DOWNLOADED -> database.downloadedSongs(sortType, descending).map { it.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs) }
                    SongFilter.UPLOADED -> database.uploadedSongs(sortType, descending).map { it.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs) }
                }
            }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun syncLikedSongs() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncLikedSongs() }
    }

    fun syncLibrarySongs() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncLibrarySongs() }
    }

    fun syncUploadedSongs() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncUploadedSongs() }
    }
}

@HiltViewModel
class LibraryArtistsViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    private val database: MusicDatabase,
    private val syncUtils: SyncUtils,
) : ViewModel() {
    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()
    val debouncedSearchQuery = _searchQuery
        .debounce(300)
        .stateIn(viewModelScope, SharingStarted.Lazily, "")

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    val allArtists =
        context.dataStore.data
            .map {
                Triple(
                    it[ArtistFilterKey].toEnum(ArtistFilter.LIKED),
                    it[ArtistSortTypeKey].toEnum(ArtistSortType.CREATE_DATE),
                    it[ArtistSortDescendingKey] ?: true,
                )
            }.distinctUntilChanged()
            .flatMapLatest { (filter, sortType, descending) ->
                when (filter) {
                    ArtistFilter.LIKED -> database.artistsBookmarked(sortType, descending)
                    ArtistFilter.LIBRARY -> database.artists(sortType, descending)
                }
            }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val filteredArtists =
        combine(allArtists, searchQuery) { artists, query ->
            val normalizedQuery = query.normalizeForSearch()
            artists
                .filter { artist ->
                    matchesNormalizedQuery(normalizedQuery, artist.artist.name)
                }
                .distinctBy { it.id }
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun sync() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncArtistsSubscriptions() }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            allArtists.collect { artists ->
                artists
                    .map { it.artist }
                    .filter {
                        it.thumbnailUrl == null || Duration.between(
                            it.lastUpdateTime,
                            LocalDateTime.now()
                        ) > Duration.ofDays(10)
                    }.take(5)
                    .forEach { artist ->
                        YouTube.artist(artist.id).onSuccess { artistPage ->
                            database.query {
                                update(artist, artistPage)
                            }
                        }
                    }
            }
        }
    }
}

@HiltViewModel
class LibraryAlbumsViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    database: MusicDatabase,
    private val syncUtils: SyncUtils,
) : ViewModel() {
    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()
    val debouncedSearchQuery = _searchQuery
        .debounce(300)
        .stateIn(viewModelScope, SharingStarted.Lazily, "")

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    val allAlbums =
        context.dataStore.data
            .map {
                Pair(
                    Triple(
                        it[AlbumFilterKey].toEnum(AlbumFilter.LIKED),
                        it[AlbumSortTypeKey].toEnum(AlbumSortType.CREATE_DATE),
                        it[AlbumSortDescendingKey] ?: true,
                    ),
                    it[HideExplicitKey] ?: false
                )
            }.distinctUntilChanged()
            .flatMapLatest { (filterSort, hideExplicit) ->
                val (filter, sortType, descending) = filterSort
                when (filter) {
                    AlbumFilter.LIKED -> database.albumsLiked(sortType, descending).map { it.filterExplicitAlbums(hideExplicit) }
                    AlbumFilter.LIBRARY -> database.albums(sortType, descending).map { it.filterExplicitAlbums(hideExplicit) }
                    AlbumFilter.UPLOADED -> database.albumsUploaded(sortType, descending).map { it.filterExplicitAlbums(hideExplicit) }
                }
            }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun sync() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncLikedAlbums() }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            allAlbums.collect { albums ->
                albums
                    .filter {
                        it.album.songCount == 0
                    }.take(5)
                    .forEach { album ->
                        YouTube
                            .album(album.id)
                            .onSuccess { albumPage ->
                                database.query {
                                    update(album.album, albumPage, album.artists)
                                }
                            }.onFailure {
                                reportException(it)
                            }
                    }
            }
        }
    }
}

@HiltViewModel
class LibraryPlaylistsViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    private val database: MusicDatabase,
    private val syncUtils: SyncUtils,
) : ViewModel() {
    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()
    val debouncedSearchQuery = _searchQuery
        .debounce(300)
        .stateIn(viewModelScope, SharingStarted.Lazily, "")

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    val allPlaylists =
        context.dataStore.data
            .map {
                Triple(
                    it[PlaylistSortTypeKey].toEnum(PlaylistSortType.CREATE_DATE),
                    it[PlaylistSortDescendingKey] ?: true,
                    it[HideYoutubeShortsKey] ?: false
                )
            }.distinctUntilChanged()
            .flatMapLatest { (sortType, descending, hideYoutubeShorts) ->
                database.playlists(sortType, descending).map { it.filterYoutubeShorts(hideYoutubeShorts) }
            }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // M Music v1.8 (#36): carpetas de listas.
    val allFolders =
        database.playlistFolders()
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun createFolder(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            database.query {
                insert(PlaylistFolderEntity(name = trimmed))
            }
        }
    }

    /**
     * M Music v1.9 (#24): lista inteligente escrita con palabras
     * normales, por ejemplo "mis 20 favoritas de Ozuna" o "las que más
     * escucho". Crea una lista local (sin sincronizar con YouTube) con
     * las canciones que coinciden. [onResult] recibe el id de la lista
     * creada, o null si ninguna canción coincidió con la descripción.
     */
    fun createSmartPlaylist(description: String, onResult: (String?) -> Unit) {
        val trimmed = description.trim()
        if (trimmed.isEmpty()) {
            onResult(null)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val rule = parseSmartPlaylistDescription(trimmed)
            val allSongs = database.songs(SongSortType.CREATE_DATE, false).first()
            val matched =
                allSongs.filter { rule.matches(it) }.let { songs ->
                    when {
                        rule.mostPlayed -> songs.sortedByDescending { it.song.totalPlayTime }
                        rule.recent -> songs.sortedByDescending { it.song.inLibrary }
                        else -> songs
                    }
                }.take(rule.count)
            if (matched.isEmpty()) {
                withContext(Dispatchers.Main) { onResult(null) }
                return@launch
            }
            val name = trimmed.replaceFirstChar { it.uppercaseChar() }.take(60)
            val entity =
                PlaylistEntity(
                    name = name,
                    bookmarkedAt = LocalDateTime.now(),
                    isEditable = true,
                )
            database.insert(entity)
            database.addSongsToPlaylist(
                Playlist(playlist = entity, songCount = 0, songThumbnails = emptyList()),
                matched.map { it.song.id to null },
            )
            withContext(Dispatchers.Main) { onResult(entity.id) }
        }
    }

    fun renameFolder(
        folder: PlaylistFolderEntity,
        name: String,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed == folder.name) return
        viewModelScope.launch(Dispatchers.IO) {
            database.query {
                update(folder.copy(name = trimmed))
            }
        }
    }

    fun deleteFolder(folder: PlaylistFolderEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            database.query {
                clearPlaylistFolder(folder.id)
                delete(folder)
            }
        }
    }

    fun movePlaylistToFolder(
        playlistId: String,
        folderId: String?,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            database.query {
                updatePlaylistFolder(playlistId, folderId)
            }
        }
    }

    fun sync() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncSavedPlaylists() }
    }

    val topValue =
        context.dataStore.data
            .map { it[TopSize] ?: "50" }
            .distinctUntilChanged()
}

@HiltViewModel
class ArtistSongsViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    database: MusicDatabase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val artistId = savedStateHandle.get<String>("artistId")!!
    val artist =
        database
            .artist(artistId)
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    val songs =
        context.dataStore.data
            .map {
                Triple(
                    it[ArtistSongSortTypeKey].toEnum(ArtistSongSortType.CREATE_DATE) to (it[ArtistSongSortDescendingKey]
                        ?: true),
                    it[HideExplicitKey] ?: false,
                    it[HideVideoSongsKey] ?: false
                )
            }.distinctUntilChanged()
            .flatMapLatest { (sortDesc, hideExplicit, hideVideoSongs) ->
                val (sortType, descending) = sortDesc
                database.artistSongs(artistId, sortType, descending).map { it.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs) }
            }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
}

@HiltViewModel
class LibraryMixViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    database: MusicDatabase,
    private val syncUtils: SyncUtils,
) : ViewModel() {
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()
    val debouncedSearchQuery = _searchQuery
        .debounce(300)
        .stateIn(viewModelScope, SharingStarted.Lazily, "")

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    val syncAllLibrary = {
         viewModelScope.launch(Dispatchers.IO) {
             syncUtils.tryAutoSync()
         }
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            _isRefreshing.value = true
            syncUtils.performFullSyncSuspend()
            _isRefreshing.value = false
        }
    }

    val topValue =
        context.dataStore.data
            .map { it[TopSize] ?: "50" }
            .distinctUntilChanged()
    var artists =
        database
            .artistsBookmarked(
                ArtistSortType.CREATE_DATE,
                true,
            ).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    var albums = context.dataStore.data
        .map { it[HideExplicitKey] ?: false }
        .distinctUntilChanged()
        .flatMapLatest { hideExplicit ->
            database.albumsLiked(AlbumSortType.CREATE_DATE, true).map { it.filterExplicitAlbums(hideExplicit) }
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    var songs = context.dataStore.data
        .map { Triple(it[HideExplicitKey] ?: false, it[HideVideoSongsKey] ?: false, it[HideYoutubeShortsKey] ?: false) }
        .distinctUntilChanged()
        .flatMapLatest { (hideExplicit, hideVideoSongs, _) ->
            combine(
                database.songs(SongSortType.CREATE_DATE, true),
                database.songsInBookmarkedPlaylists()
            ) { librarySongs, playlistSongs ->
                (librarySongs + playlistSongs)
                    .distinctBy { it.id }
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
            }
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    var playlists = context.dataStore.data
        .map { it[HideYoutubeShortsKey] ?: false }
        .distinctUntilChanged()
        .flatMapLatest { hideYoutubeShorts ->
            database.playlists(PlaylistSortType.CREATE_DATE, true).map { it.filterYoutubeShorts(hideYoutubeShorts) }
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            albums.collect { albums ->
                albums
                    .filter {
                        it.album.songCount == 0
                    }.take(5)
                    .forEach { album ->
                        YouTube
                            .album(album.id)
                            .onSuccess { albumPage ->
                                database.query {
                                    update(album.album, albumPage, album.artists)
                                }
                            }.onFailure {
                                reportException(it)
                            }
                    }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            artists.collect { artists ->
                artists
                    .map { it.artist }
                    .filter {
                        it.thumbnailUrl == null ||
                                Duration.between(
                                    it.lastUpdateTime,
                                    LocalDateTime.now(),
                                ) > Duration.ofDays(10)
                    }.take(5)
                    .forEach { artist ->
                        YouTube.artist(artist.id).onSuccess { artistPage ->
                            database.query {
                                update(artist, artistPage)
                            }
                        }
                    }
            }
        }
    }
}

@HiltViewModel
class LibraryPodcastsViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    private val database: MusicDatabase,
    private val syncUtils: SyncUtils,
) : ViewModel() {
    // Subscribed podcast channels synced from YT Music
    val subscribedChannels = database.subscribedPodcasts()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // SE "Episodes for Later" playlist fetched from YT Music (like AccountScreen)
    private val _sePlaylist = MutableStateFlow<com.diego.mmc.innertube.models.PlaylistItem?>(null)
    val sePlaylist = _sePlaylist.asStateFlow()

    // RDPN "New Episodes" playlist fetched from YouTube Music (real thumbnail + episode count)
    private val _rdpnPlaylist = MutableStateFlow<com.diego.mmc.innertube.models.PlaylistItem?>(null)
    val rdpnPlaylist = _rdpnPlaylist.asStateFlow()

    // Podcast host channels fetched from YT Music library/podcast_channels
    private val _apiPodcastChannels = MutableStateFlow<List<ArtistItem>>(emptyList())

    // Podcast channels: API subscriptions + locally bookmarked artists that have podcasts
    // Only shows channels explicitly subscribed to (not derived from saved podcasts)
    val podcastChannels = kotlinx.coroutines.flow.combine(
        _apiPodcastChannels,
        database.bookmarkedPodcastChannels()
    ) { apiChannels, localPodcastChannels ->
        // Convert locally bookmarked podcast channels to ArtistItem format
        val localAsArtistItems = localPodcastChannels.map { artist ->
            ArtistItem(
                id = artist.id,
                title = artist.artist.name,
                thumbnail = artist.artist.thumbnailUrl,
                shuffleEndpoint = null,
                radioEndpoint = null,
            )
        }

        // Combine and deduplicate by ID (prefer API version if exists)
        val apiIds = apiChannels.map { it.id }.toSet()
        val uniqueLocalChannels = localAsArtistItems.filter { it.id !in apiIds }
        apiChannels + uniqueLocalChannels
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Downloaded podcast episodes
    val downloadedEpisodes =
        context.dataStore.data
            .map {
                Pair(
                    it[SongSortTypeKey].toEnum(SongSortType.CREATE_DATE) to (it[SongSortDescendingKey] ?: true),
                    it[HideExplicitKey] ?: false
                )
            }.distinctUntilChanged()
            .flatMapLatest { (sortDesc, hideExplicit) ->
                val (sortType, descending) = sortDesc
                database.downloadedPodcastEpisodes(sortType, descending).map { it.filterExplicit(hideExplicit) }
            }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // Saved podcast episodes (in library, not necessarily downloaded)
    val savedEpisodes =
        context.dataStore.data
            .map {
                Pair(
                    it[SongSortTypeKey].toEnum(SongSortType.CREATE_DATE) to (it[SongSortDescendingKey] ?: true),
                    it[HideExplicitKey] ?: false
                )
            }.distinctUntilChanged()
            .flatMapLatest { (sortDesc, hideExplicit) ->
                val (sortType, descending) = sortDesc
                database.savedPodcastEpisodes(sortType, descending).map { it.filterExplicit(hideExplicit) }
            }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private suspend fun fetchSePlaylist() {
        YouTube.library("FEmusic_liked_playlists").completed().onSuccess {
            _sePlaylist.value = it.items
                .filterIsInstance<com.diego.mmc.innertube.models.PlaylistItem>()
                .find { it.id == "SE" }
        }.onFailure {
            timber.log.Timber.e(it, "[PODCAST] Failed to fetch SE playlist")
        }
    }

    private suspend fun fetchPodcastChannels() {
        YouTube.libraryPodcastChannels().onSuccess { page ->
            val channels = page.items.filterIsInstance<ArtistItem>()
            _apiPodcastChannels.value = channels
            timber.log.Timber.d("[PODCAST] Fetched ${channels.size} podcast channels from YT Music")
        }.onFailure {
            timber.log.Timber.e(it, "[PODCAST] Failed to fetch podcast channels")
        }
    }

    private suspend fun fetchRdpnPlaylist() {
        YouTube.newEpisodesPlaylistInfo().onSuccess { item ->
            _rdpnPlaylist.value = item
            timber.log.Timber.d("[PODCAST] RDPN playlist: ${item.title}, thumbnail: ${item.thumbnail}")
        }.onFailure {
            timber.log.Timber.e(it, "[PODCAST] Failed to fetch RDPN playlist info")
        }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            fetchSePlaylist()
        }
        viewModelScope.launch(Dispatchers.IO) {
            fetchPodcastChannels()
        }
        viewModelScope.launch(Dispatchers.IO) {
            fetchRdpnPlaylist()
        }
        viewModelScope.launch(Dispatchers.IO) {
            syncUtils.syncPodcastSubscriptionsSuspend()
        }
        // Observe refresh trigger for auto-refresh after subscribe/unsubscribe
        viewModelScope.launch(Dispatchers.IO) {
            PodcastRefreshTrigger.refreshFlow.collect {
                // Small delay to allow YouTube's backend to update
                kotlinx.coroutines.delay(1500)
                fetchPodcastChannels()
            }
        }
    }

    fun clearPodcastData() {
        viewModelScope.launch(Dispatchers.IO) {
            syncUtils.clearPodcastData()
        }
    }

    suspend fun refreshAll() {
        fetchSePlaylist()
        fetchPodcastChannels()
        fetchRdpnPlaylist()
        syncUtils.syncPodcastSubscriptionsSuspend()
        syncUtils.syncEpisodesForLaterSuspend()
    }

    /**
     * Force refresh podcast channels. Called when screen becomes visible.
     */
    fun refreshChannels() {
        viewModelScope.launch(Dispatchers.IO) {
            fetchPodcastChannels()
        }
    }
}

/**
 * M Music v1.9 (#24): regla que se entiende de una descripción escrita
 * con palabras normales, como "mis 20 favoritas de Ozuna" o "las que
 * más escucho".
 */
private data class SmartPlaylistRule(
    val count: Int,
    val likedOnly: Boolean,
    val mostPlayed: Boolean,
    val recent: Boolean,
    val notPlayed: Boolean,
    val downloaded: Boolean,
    val shortOnly: Boolean,
    val longOnly: Boolean,
    val artist: String?,
    val keywords: List<String>,
) {
    fun matches(song: Song): Boolean {
        val title = song.song.title.normalizeForSearch()
        val artists = song.artists.map { it.name.normalizeForSearch() }
        if (likedOnly && !song.song.liked) return false
        if (notPlayed && song.song.totalPlayTime != 0L) return false
        if (downloaded && song.song.dateDownload == null) return false
        if (shortOnly && song.song.duration !in 0..<180) return false
        if (longOnly && song.song.duration <= 300) return false
        if (artist != null && artists.none { it.contains(artist.normalizeForSearch()) }) return false
        if (keywords.isNotEmpty()) {
            val haystack = title + " " + artists.joinToString(" ")
            if (keywords.any { keyword -> !haystack.contains(keyword.normalizeForSearch()) }) return false
        }
        return true
    }
}

private fun parseSmartPlaylistDescription(description: String): SmartPlaylistRule {
    val text = description.lowercase()
    val count = Regex("\\d+").find(text)?.value?.toIntOrNull()?.coerceIn(1, 200) ?: 25
    val likedOnly = text.contains("favorit") || text.contains("me gusta") || text.contains("que me gustan")
    val mostPlayed =
        text.contains("más escuchad") || text.contains("mas escuchad") ||
            text.contains("que más escucho") || text.contains("que mas escucho")
    val recent = text.contains("reciente") || text.contains("nueva") || text.contains("última") || text.contains("ultima")
    val notPlayed =
        text.contains("sin reproducir") || text.contains("no he escuchado") || text.contains("no escuchad")
    val downloaded = text.contains("descargad")
    val shortOnly = text.contains("corta")
    val longOnly = text.contains("larga")
    // Artista después de "de": "favoritas de Ozuna", "canciones de Eminem".
    val artist =
        Regex(" de ([a-záéíóúñü ]+?)(?: favorit| más| mas| reciente| nueva| última| ultima| corta| larga| descargad| sin | que |\$)")
            .find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    // Palabras sueltas que quedan: se buscan en el título o en el artista.
    val stopWords =
        setOf(
            "mis", "las", "los", "una", "uno", "con", "para", "por", "que", "más", "mas", "canciones", "cancion",
            "lista", "crear", "haz", "hazme", "pon", "quiero", "dame", "todas", "todos", "favoritas", "favoritos",
            "favorita", "favorito", "escuchadas", "escuchados", "escuchada", "escuchado", "escucho", "recientes",
            "reciente", "nuevas", "nuevos", "nueva", "nuevo", "últimas", "ultimas", "última", "ultima", "cortas",
            "cortos", "corta", "corto", "largas", "largos", "larga", "largo", "descargadas", "descargados",
            "descargada", "descargado", "reproducir", "reproducidas", "reproducidos", "gusta", "gustan", "sin",
            "he", "no", "de",
        )
    val keywords =
        text.split(Regex("[^a-záéíóúñü0-9]+"))
            .filter { it.length >= 3 && it !in stopWords && !it.all { char -> char.isDigit() } }
            .distinct()
    return SmartPlaylistRule(
        count = count,
        likedOnly = likedOnly,
        mostPlayed = mostPlayed,
        recent = recent,
        notPlayed = notPlayed,
        downloaded = downloaded,
        shortOnly = shortOnly,
        longOnly = longOnly,
        artist = artist,
        keywords = keywords,
    )
}
