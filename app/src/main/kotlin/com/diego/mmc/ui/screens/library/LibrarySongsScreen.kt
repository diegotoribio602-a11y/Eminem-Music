/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.ui.screens.library

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.diego.mmc.innertube.YouTube
import com.diego.mmc.LocalPlayerAwareWindowInsets
import com.diego.mmc.LocalPlayerConnection
import com.diego.mmc.R
import com.diego.mmc.constants.CONTENT_TYPE_HEADER
import com.diego.mmc.constants.CONTENT_TYPE_SONG
import com.diego.mmc.constants.HideExplicitKey
import com.diego.mmc.constants.SongFilter
import com.diego.mmc.constants.SongFilterKey
import com.diego.mmc.constants.SongSortDescendingKey
import com.diego.mmc.constants.SongSortType
import com.diego.mmc.constants.SongSortTypeKey
import com.diego.mmc.constants.YtmSyncKey
import com.diego.mmc.extensions.fileNameAndSize
import com.diego.mmc.extensions.matchesNormalizedQuery
import com.diego.mmc.extensions.normalizeForSearch
import com.diego.mmc.extensions.toMediaItem
import com.diego.mmc.playback.queues.ListQueue
import com.diego.mmc.ui.component.ChipsRow
import com.diego.mmc.ui.component.DefaultDialog
import com.diego.mmc.ui.component.HideOnScrollFAB
import com.diego.mmc.ui.component.LibrarySearchEmptyPlaceholder
import com.diego.mmc.ui.component.LibrarySearchHeader
import com.diego.mmc.ui.component.LocalMenuState
import com.diego.mmc.ui.component.SongListItem
import com.diego.mmc.ui.component.SortHeader
import com.diego.mmc.ui.menu.SongMenu
import com.diego.mmc.ui.utils.isScrollingUp
import com.diego.mmc.utils.rememberEnumPreference
import com.diego.mmc.utils.rememberPreference
import com.diego.mmc.viewmodels.LibrarySongsViewModel
import timber.log.Timber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibrarySongsScreen(
    navController: NavController,
    onDeselect: () -> Unit,
    viewModel: LibrarySongsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val menuState = LocalMenuState.current
    val uploadUnsupportedFormatStr = stringResource(R.string.upload_unsupported_format)
    val uploadFileTooLargeStr = stringResource(R.string.upload_file_too_large)
    val uploadFailedStr = stringResource(R.string.upload_failed)
    val uploadCompleteStr = stringResource(R.string.upload_complete)
    val queueAllSongsStr = stringResource(R.string.queue_all_songs)
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val (sortType, onSortTypeChange) =
        rememberEnumPreference(
            SongSortTypeKey,
            SongSortType.CREATE_DATE,
        )
    val (sortDescending, onSortDescendingChange) = rememberPreference(SongSortDescendingKey, true)

    val (ytmSync) = rememberPreference(YtmSyncKey, true)
    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)

    val songs by viewModel.allSongs.collectAsStateWithLifecycle()
    var isSearchActive by rememberSaveable { mutableStateOf(false) }

    // M Music v1.9 (#19): búsqueda avanzada en la biblioteca.
    var showAdvancedSearch by rememberSaveable { mutableStateOf(false) }
    var advancedArtist by rememberSaveable { mutableStateOf("") }
    var advancedYear by rememberSaveable { mutableStateOf("") }
    // Duración: 0 = cualquiera, 1 = corta (menos de 3 minutos), 2 = larga (más de 5 minutos).
    var advancedDuration by rememberSaveable { mutableIntStateOf(0) }
    var advancedLikedOnly by rememberSaveable { mutableStateOf(false) }
    var advancedDownloadedOnly by rememberSaveable { mutableStateOf(false) }
    var advancedNotPlayedOnly by rememberSaveable { mutableStateOf(false) }
    val advancedFiltersActive =
        advancedArtist.isNotBlank() || advancedYear.isNotBlank() || advancedDuration != 0 ||
            advancedLikedOnly || advancedDownloadedOnly || advancedNotPlayedOnly
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val debouncedSearchQuery by viewModel.debouncedSearchQuery.collectAsStateWithLifecycle()
    val normalizedQuery = remember(debouncedSearchQuery) { debouncedSearchQuery.normalizeForSearch() }

    var filter by rememberEnumPreference(SongFilterKey, SongFilter.LIKED)

    // Upload state
    var showUploadDialog by remember { mutableStateOf(false) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }
    var currentUploadIndex by remember { mutableIntStateOf(0) }
    var totalUploads by remember { mutableIntStateOf(0) }
    var currentFileName by remember { mutableStateOf("") }
    var isUploading by remember { mutableStateOf(false) }
    var uploadJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris: List<Uri> ->
            if (uris.isNotEmpty()) {
                uris.forEach { uri ->
                    try {
                        val takeFlags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                        context.contentResolver.takePersistableUriPermission(uri, takeFlags)
                    } catch (e: SecurityException) {
                        Timber.w(e, "Could not take persistable permission")
                    }
                }
                uploadJob =
                    scope.launch {
                        isUploading = true
                        showUploadDialog = true
                        totalUploads = uris.size
                        var successCount = 0

                        uris.forEachIndexed { index, uri ->
                            currentUploadIndex = index + 1
                            uploadProgress = 0f

                            try {
                                val (fileName, contentLength) =
                                    withContext(Dispatchers.IO) {
                                        context.contentResolver.fileNameAndSize(uri)
                                    }
                                currentFileName = fileName

                                if (fileName.substringAfterLast('.', "").lowercase() !in YouTube.SUPPORTED_UPLOAD_TYPES) {
                                    Toast.makeText(context, uploadUnsupportedFormatStr, Toast.LENGTH_SHORT).show()
                                    return@forEachIndexed
                                }
                                if (contentLength >= YouTube.MAX_UPLOAD_SIZE) {
                                    Toast.makeText(context, uploadFileTooLargeStr, Toast.LENGTH_SHORT).show()
                                    return@forEachIndexed
                                }
                                if (contentLength <= 0) {
                                    Toast.makeText(context, uploadFailedStr, Toast.LENGTH_SHORT).show()
                                    return@forEachIndexed
                                }

                                val result =
                                    YouTube.uploadSong(
                                        filename = fileName,
                                        contentLength = contentLength,
                                        content = { checkNotNull(context.contentResolver.openInputStream(uri)) },
                                        onProgress = { progress -> uploadProgress = progress },
                                    )

                                if (result.getOrThrow()) successCount++
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Toast
                                    .makeText(
                                        context,
                                        uploadFailedStr + ": ${e.message}",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                            }
                        }

                        isUploading = false

                        if (successCount > 0) {
                            // Show completion briefly
                            uploadProgress = 1f
                            currentFileName = uploadCompleteStr
                            kotlinx.coroutines.delay(1000)

                            // Show toast on main thread
                            withContext(Dispatchers.Main) {
                                Toast
                                    .makeText(
                                        context,
                                        uploadCompleteStr,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                            }

                            showUploadDialog = false

                            // Refresh uploaded songs
                            viewModel.syncUploadedSongs()
                        } else {
                            showUploadDialog = false
                        }
                    }
            }
        }

    LaunchedEffect(Unit) {
        if (ytmSync) {
            when (filter) {
                SongFilter.LIKED -> viewModel.syncLikedSongs()
                SongFilter.LIBRARY -> viewModel.syncLibrarySongs()
                SongFilter.UPLOADED -> viewModel.syncUploadedSongs()
                else -> return@LaunchedEffect
            }
        }
    }

    val lazyListState = rememberLazyListState()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val scrollToTop =
        backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsStateWithLifecycle()

    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            lazyListState.animateScrollToItem(0)
            backStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    val filteredSongs =
        (if (hideExplicit) {
            songs.filter { !it.song.explicit }
        } else {
            songs
        }).filter { song ->
            val artistNames = song.artists.map { it.name }.toTypedArray()
            matchesNormalizedQuery(normalizedQuery, song.song.title, song.album?.title, *artistNames) &&
                // M Music v1.9 (#19): búsqueda avanzada.
                (advancedArtist.isBlank() ||
                    song.artists.any {
                        it.name.normalizeForSearch().contains(advancedArtist.trim().normalizeForSearch())
                    }) &&
                (advancedYear.isBlank() || song.song.year?.toString() == advancedYear.trim()) &&
                when (advancedDuration) {
                    1 -> song.song.duration in 0..<180
                    2 -> song.song.duration > 300
                    else -> true
                } &&
                (!advancedLikedOnly || song.song.liked) &&
                (!advancedDownloadedOnly || song.song.dateDownload != null) &&
                (!advancedNotPlayedOnly || song.song.totalPlayTime == 0L)
        }

    // Upload progress dialog
    if (showUploadDialog) {
        DefaultDialog(
            onDismiss = {
                if (isUploading) {
                    uploadJob?.cancel()
                    isUploading = false
                }
                showUploadDialog = false
            },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.upload),
                    contentDescription = null,
                )
            },
            title = { Text(stringResource(R.string.uploading)) },
            buttons = {
                TextButton(
                    onClick = {
                        if (isUploading) {
                            uploadJob?.cancel()
                            isUploading = false
                        }
                        showUploadDialog = false
                    },
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        ) {
            Text(
                text = stringResource(R.string.upload_progress, currentUploadIndex, totalUploads),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = currentFileName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(16.dp))
            LinearProgressIndicator(
                progress = { uploadProgress },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    // M Music v1.9 (#19): diálogo de búsqueda avanzada.
    if (showAdvancedSearch) {
        AdvancedSearchDialog(
            artist = advancedArtist,
            onArtistChange = { advancedArtist = it },
            year = advancedYear,
            onYearChange = { advancedYear = it },
            duration = advancedDuration,
            onDurationChange = { advancedDuration = it },
            likedOnly = advancedLikedOnly,
            onLikedOnlyChange = { advancedLikedOnly = it },
            downloadedOnly = advancedDownloadedOnly,
            onDownloadedOnlyChange = { advancedDownloadedOnly = it },
            notPlayedOnly = advancedNotPlayedOnly,
            onNotPlayedOnlyChange = { advancedNotPlayedOnly = it },
            onClear = {
                advancedArtist = ""
                advancedYear = ""
                advancedDuration = 0
                advancedLikedOnly = false
                advancedDownloadedOnly = false
                advancedNotPlayedOnly = false
            },
            onDismiss = { showAdvancedSearch = false },
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = lazyListState,
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        ) {
            item(
                key = "filter",
                contentType = CONTENT_TYPE_HEADER,
            ) {
                Row {
                    Spacer(Modifier.width(12.dp))
                    FilterChip(
                        label = { Text(stringResource(R.string.songs)) },
                        selected = true,
                        colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surface),
                        onClick = onDeselect,
                        shape = RoundedCornerShape(16.dp),
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.close),
                                contentDescription = "",
                            )
                        },
                    )
                    ChipsRow(
                        chips =
                            listOf(
                                SongFilter.LIKED to stringResource(R.string.filter_liked),
                                SongFilter.LIBRARY to stringResource(R.string.filter_library),
                                SongFilter.UPLOADED to stringResource(R.string.filter_uploaded),
                                SongFilter.DOWNLOADED to stringResource(R.string.filter_downloaded),
                            ),
                        currentValue = filter,
                        onValueUpdate = {
                            filter = it
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item(
                key = "header",
                contentType = CONTENT_TYPE_HEADER,
            ) {
                LibrarySearchHeader(
                    isSearchActive = isSearchActive,
                    searchQuery = searchQuery,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onBack = {
                        isSearchActive = false
                        viewModel.updateSearchQuery("")
                    },
                    keyboardController = keyboardController,
                    modifier = Modifier.padding(start = 16.dp),
                ) {
                    SortHeader(
                        sortType = sortType,
                        sortDescending = sortDescending,
                        onSortTypeChange = onSortTypeChange,
                        onSortDescendingChange = onSortDescendingChange,
                        sortTypeText = { sortType ->
                            when (sortType) {
                                SongSortType.CREATE_DATE -> R.string.sort_by_create_date
                                SongSortType.NAME -> R.string.sort_by_name
                                SongSortType.ARTIST -> R.string.sort_by_artist
                                SongSortType.PLAY_TIME -> R.string.sort_by_play_time
                            }
                        },
                    )

                    Spacer(Modifier.weight(1f))

                    Text(
                        text =
                            pluralStringResource(
                                R.plurals.n_song,
                                filteredSongs.size,
                                filteredSongs.size,
                            ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )

                    IconButton(
                        onClick = { isSearchActive = true },
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp).size(40.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.search),
                            contentDescription = stringResource(R.string.search),
                        )
                    }

                    // M Music v1.9 (#19): botón de búsqueda avanzada.
                    IconButton(
                        onClick = { showAdvancedSearch = true },
                        modifier = Modifier.padding(end = 8.dp).size(40.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.tune),
                            contentDescription =
                                stringResource(
                                    if (advancedFiltersActive) R.string.advanced_search_active else R.string.advanced_search,
                                ),
                            tint =
                                if (advancedFiltersActive) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            if (filteredSongs.isEmpty() && searchQuery.isNotBlank()) {
                item(
                    key = "empty_search_result",
                    contentType = CONTENT_TYPE_HEADER,
                ) {
                    LibrarySearchEmptyPlaceholder(modifier = Modifier.animateItem())
                }
            }

            itemsIndexed(
                items = filteredSongs,
                key = { index, item -> "${item.song.id}_$index" },
                contentType = { _, _ -> CONTENT_TYPE_SONG },
            ) { index, song ->
                SongListItem(
                    song = song,
                    showInLibraryIcon = true,
                    isActive = song.id == mediaMetadata?.id,
                    isPlaying = isPlaying,
                    showLikedIcon = true,
                    showDownloadIcon = filter != SongFilter.DOWNLOADED,
                    trailingContent = {
                        IconButton(
                            onClick = {
                                menuState.show {
                                    SongMenu(
                                        originalSong = song,
                                        onDismiss = menuState::dismiss,
                                    )
                                }
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.more_vert),
                                contentDescription = stringResource(R.string.more_options),
                            )
                        }
                    },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (song.id == mediaMetadata?.id) {
                                    playerConnection.togglePlayPause()
                                } else {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = queueAllSongsStr,
                                            items = filteredSongs.map { it.toMediaItem() },
                                            startIndex = index,
                                        ),
                                    )
                                }
                            }.animateItem(),
                )
            }
        }

        // Show upload FAB when on UPLOADED filter, shuffle FAB otherwise
        HideOnScrollFAB(
            visible = if (filter == SongFilter.UPLOADED) true else filteredSongs.isNotEmpty(),
            lazyListState = lazyListState,
            icon = if (filter == SongFilter.UPLOADED) R.drawable.upload else R.drawable.shuffle,
            onClick = {
                if (filter == SongFilter.UPLOADED) {
                    filePickerLauncher.launch(
                        arrayOf(
                            "audio/mpeg",
                            "audio/mp4",
                            "audio/x-m4a",
                            "audio/flac",
                            "audio/ogg",
                            "audio/x-ms-wma",
                        ),
                    )
                } else {
                    playerConnection.playQueue(
                        ListQueue(
                            title = queueAllSongsStr,
                            items = filteredSongs.shuffled().map { it.toMediaItem() },
                        ),
                    )
                }
            },
        )
    }
}

/**
 * M Music v1.9 (#19): búsqueda avanzada en la biblioteca — filtrar por
 * artista, año, duración (corta/larga), solo favoritas, solo descargadas
 * y solo sin reproducir. Los filtros se aplican en cuanto se cambian.
 */
@Composable
private fun AdvancedSearchDialog(
    artist: String,
    onArtistChange: (String) -> Unit,
    year: String,
    onYearChange: (String) -> Unit,
    duration: Int,
    onDurationChange: (Int) -> Unit,
    likedOnly: Boolean,
    onLikedOnlyChange: (Boolean) -> Unit,
    downloadedOnly: Boolean,
    onDownloadedOnlyChange: (Boolean) -> Unit,
    notPlayedOnly: Boolean,
    onNotPlayedOnlyChange: (Boolean) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    DefaultDialog(
        onDismiss = onDismiss,
        icon = {
            Icon(
                painter = painterResource(R.drawable.tune),
                contentDescription = null,
            )
        },
        title = { Text(stringResource(R.string.advanced_search)) },
        buttons = {
            TextButton(onClick = onClear) {
                Text(stringResource(R.string.advanced_search_clear))
            }
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.apply))
            }
        },
    ) {
        OutlinedTextField(
            value = artist,
            onValueChange = onArtistChange,
            label = { Text(stringResource(R.string.advanced_search_artist)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = year,
            onValueChange = { onYearChange(it.filter { char -> char.isDigit() }.take(4)) },
            label = { Text(stringResource(R.string.advanced_search_year)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.advanced_search_duration),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.fillMaxWidth(),
        )
        listOf(
            0 to R.string.advanced_search_any,
            1 to R.string.advanced_search_short,
            2 to R.string.advanced_search_long,
        ).forEach { (value, labelRes) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { onDurationChange(value) },
            ) {
                RadioButton(
                    selected = duration == value,
                    onClick = { onDurationChange(value) },
                )
                Text(stringResource(labelRes))
            }
        }
        Spacer(Modifier.height(8.dp))
        listOf(
            Triple(likedOnly, R.string.advanced_search_favorites, onLikedOnlyChange),
            Triple(downloadedOnly, R.string.advanced_search_downloaded, onDownloadedOnlyChange),
            Triple(notPlayedOnly, R.string.advanced_search_not_played, onNotPlayedOnlyChange),
        ).forEach { (checked, labelRes, onChange) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { onChange(!checked) },
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = onChange,
                )
                Text(stringResource(labelRes))
            }
        }
    }
}
