/**
 * M Music v1.10 (grupo 9): rankings.
 */
package com.diego.mmc.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.diego.mmc.LocalPlayerAwareWindowInsets
import com.diego.mmc.LocalPlayerConnection
import com.diego.mmc.R
import com.diego.mmc.extensions.toMediaItem
import com.diego.mmc.playback.queues.ListQueue
import com.diego.mmc.ui.component.EmptyPlaceholder
import com.diego.mmc.ui.component.SongListItem
import androidx.compose.material3.TopAppBar
import com.diego.mmc.viewmodels.RankingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RankingsScreen(
    navController: NavController,
    viewModel: RankingsViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val period by viewModel.period.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val periods = listOf("day", "week", "month", "year")

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.rankings)) },
            navigationIcon = {
                IconButton(onClick = navController::navigateUp) {
                    Icon(
                        painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back),
                    )
                }
            },
        )
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            periods.forEach { value ->
                Button(
                    onClick = { viewModel.setPeriod(value) },
                    modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
                ) {
                    Text(
                        stringResource(
                            when (value) {
                                "day" -> R.string.ranking_day
                                "month" -> R.string.ranking_month
                                "year" -> R.string.ranking_year
                                else -> R.string.ranking_week
                            },
                        ) + if (period == value) " ✓" else "",
                    )
                }
            }
        }
        if (songs.isNotEmpty()) {
            Button(
                onClick = {
                    playerConnection.playQueue(
                        ListQueue(
                            title = null,
                            items = songs.map { it.toMediaItem() },
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.ranking_play_all))
            }
        }
        LazyColumn(
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (songs.isEmpty()) {
                item {
                    EmptyPlaceholder(
                        icon = R.drawable.music_note,
                        text = stringResource(R.string.ranking_empty),
                    )
                }
            } else {
                itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                    SongListItem(
                        song = song,
                        albumIndex = index + 1,
                        isSwipeable = false,
                    )
                }
            }
        }
    }
}
