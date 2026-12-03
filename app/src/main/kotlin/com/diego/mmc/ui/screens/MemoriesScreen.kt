/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.diego.mmc.LocalPlayerAwareWindowInsets
import com.diego.mmc.LocalPlayerConnection
import com.diego.mmc.R
import com.diego.mmc.extensions.toMediaItem
import com.diego.mmc.playback.queues.ListQueue
import com.diego.mmc.ui.component.LocalMenuState
import com.diego.mmc.ui.component.NavigationTitle
import com.diego.mmc.ui.component.SongListItem
import com.diego.mmc.ui.menu.SongMenu
import com.diego.mmc.viewmodels.MemoriesViewModel

/**
 * M Music v1.8 (#22, #49): pantalla "Recuerdos".
 *
 * Dos secciones en una sola lista:
 * - "Lo que escuchabas antes": canciones de esta misma fecha en años anteriores.
 * - "Canciones duplicadas": repetidas en la biblioteca, con botón para quitarlas.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MemoriesScreen(
    navController: NavController,
    viewModel: MemoriesViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val onThisDaySongs by viewModel.onThisDaySongs.collectAsStateWithLifecycle()
    val duplicateSongs by viewModel.duplicateSongs.collectAsStateWithLifecycle()

    val lazyListState = rememberLazyListState()
    val onThisDayTitle = stringResource(R.string.on_this_day)
    val duplicatesTitle = stringResource(R.string.duplicate_songs)

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = lazyListState,
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        ) {
            item(key = "top_bar") {
                TopAppBar(
                    title = { Text(stringResource(R.string.memories)) },
                    navigationIcon = {
                        IconButton(onClick = { navController.navigateUp() }) {
                            Icon(
                                painter = painterResource(R.drawable.arrow_back),
                                contentDescription = stringResource(R.string.back),
                            )
                        }
                    },
                )
            }

            item(key = "on_this_day_header") {
                NavigationTitle(
                    title = onThisDayTitle,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (onThisDaySongs.isEmpty()) {
                item(key = "on_this_day_empty") {
                    Text(
                        text = stringResource(R.string.on_this_day_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal)
                            ),
                    )
                }
            } else {
                itemsIndexed(
                    items = onThisDaySongs,
                    key = { _, song -> "on_this_day_${song.id}" },
                ) { index, song ->
                    SongListItem(
                        song = song,
                        isActive = song.id == mediaMetadata?.id,
                        isPlaying = isPlaying,
                        showInLibraryIcon = true,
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
                                .combinedClickable(
                                    onClick = {
                                        if (song.id == mediaMetadata?.id) {
                                            playerConnection.togglePlayPause()
                                        } else {
                                            playerConnection.playQueue(
                                                ListQueue(
                                                    title = onThisDayTitle,
                                                    items = onThisDaySongs.map { it.toMediaItem() },
                                                    startIndex = index,
                                                ),
                                            )
                                        }
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        menuState.show {
                                            SongMenu(
                                                originalSong = song,
                                                onDismiss = menuState::dismiss,
                                            )
                                        }
                                    },
                                ).animateItem(),
                    )
                }
            }

            item(key = "duplicates_header") {
                NavigationTitle(
                    title = duplicatesTitle,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (duplicateSongs.isEmpty()) {
                item(key = "duplicates_empty") {
                    Text(
                        text = stringResource(R.string.duplicates_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal)
                            ),
                    )
                }
            } else {
                itemsIndexed(
                    items = duplicateSongs,
                    key = { _, song -> "duplicate_${song.id}" },
                ) { _, song ->
                    SongListItem(
                        song = song,
                        isActive = song.id == mediaMetadata?.id,
                        isPlaying = isPlaying,
                        showInLibraryIcon = true,
                        trailingContent = {
                            IconButton(
                                onClick = { viewModel.removeFromLibrary(song) },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.delete),
                                    contentDescription = stringResource(R.string.remove_from_library),
                                )
                            }
                        },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (song.id == mediaMetadata?.id) {
                                            playerConnection.togglePlayPause()
                                        } else {
                                            playerConnection.playQueue(
                                                ListQueue(
                                                    title = duplicatesTitle,
                                                    items = duplicateSongs.map { it.toMediaItem() },
                                                    startIndex = duplicateSongs.indexOf(song),
                                                ),
                                            )
                                        }
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        menuState.show {
                                            SongMenu(
                                                originalSong = song,
                                                onDismiss = menuState::dismiss,
                                            )
                                        }
                                    },
                                ).animateItem(),
                    )
                }
            }
        }
    }
}
