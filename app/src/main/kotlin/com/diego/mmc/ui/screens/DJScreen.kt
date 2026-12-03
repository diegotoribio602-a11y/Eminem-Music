/**
 * M Music v1.10 (#9): Modo DJ.
 *
 * Pantalla del DJ: enciende el modo DJ (las canciones se encadenan sin
 * silencio), muestra el BPM de la canción actual y de la siguiente, y
 * permite igualar la velocidad según el BPM y ajustar el fundido cruzado.
 */
package com.diego.mmc.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.diego.mmc.LocalPlayerConnection
import com.diego.mmc.R
import com.diego.mmc.constants.CrossfadeDurationKey
import com.diego.mmc.constants.CrossfadeEnabledKey
import com.diego.mmc.ui.component.Material3SettingsGroup
import com.diego.mmc.ui.component.Material3SettingsItem
import androidx.compose.material3.TopAppBar
import com.diego.mmc.utils.rememberPreference
import com.diego.mmc.viewmodels.DjViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DJScreen(
    navController: NavController,
    viewModel: DjViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val currentSong by playerConnection.currentSong.collectAsStateWithLifecycle()
    val queueWindows by playerConnection.queueWindows.collectAsStateWithLifecycle()
    val currentIndex by playerConnection.currentMediaItemIndex.collectAsStateWithLifecycle()
    val djEnabled by viewModel.enabled.collectAsStateWithLifecycle()
    val speedMatch by viewModel.speedMatch.collectAsStateWithLifecycle()
    val (crossfadeEnabled, onCrossfadeEnabledChange) =
        rememberPreference(CrossfadeEnabledKey, defaultValue = false)
    val (crossfadeDuration, onCrossfadeDurationChange) =
        rememberPreference(CrossfadeDurationKey, defaultValue = 5f)

    val currentBpm = currentSong?.song?.id?.let { viewModel.bpmOf(it) }
    val nextMediaId =
        queueWindows.getOrNull(currentIndex + 1)?.mediaItem?.mediaId
    val nextBpm = nextMediaId?.let { viewModel.bpmOf(it) }
    val matchSpeed =
        if (djEnabled && speedMatch) viewModel.speedToMatch(currentBpm, nextBpm) else 1f

    Column {
        TopAppBar(
            title = { Text(stringResource(R.string.dj_mode)) },
            navigationIcon = {
                IconButton(onClick = navController::navigateUp) {
                    Icon(
                        painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back),
                    )
                }
            },
        )
        LazyColumn(
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            item {
                Material3SettingsGroup(
                    title = stringResource(R.string.dj_mode),
                    items =
                        listOf(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.equalizer),
                                title = { Text(stringResource(R.string.dj_mode)) },
                                description = { Text(stringResource(R.string.dj_mode_desc)) },
                                trailingContent = {
                                    Switch(
                                        checked = djEnabled,
                                        onCheckedChange = { viewModel.setEnabled(it) },
                                        thumbContent = {
                                            Icon(
                                                painter = painterResource(
                                                    id = if (djEnabled) R.drawable.check else R.drawable.close
                                                ),
                                                contentDescription = null,
                                                modifier = Modifier.size(SwitchDefaults.IconSize)
                                            )
                                        }
                                    )
                                },
                                onClick = { viewModel.setEnabled(!djEnabled) }
                            ),
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.speed),
                                title = { Text(stringResource(R.string.dj_speed_match)) },
                                description = { Text(stringResource(R.string.dj_speed_match_desc)) },
                                trailingContent = {
                                    Switch(
                                        checked = speedMatch,
                                        onCheckedChange = { viewModel.setSpeedMatch(it) },
                                        thumbContent = {
                                            Icon(
                                                painter = painterResource(
                                                    id = if (speedMatch) R.drawable.check else R.drawable.close
                                                ),
                                                contentDescription = null,
                                                modifier = Modifier.size(SwitchDefaults.IconSize)
                                            )
                                        }
                                    )
                                },
                                onClick = { viewModel.setSpeedMatch(!speedMatch) }
                            ),
                        ),
                )
                Spacer(modifier = Modifier.height(16.dp))
                Material3SettingsGroup(
                    title = stringResource(R.string.dj_bpm_title),
                    items =
                        listOf(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.music_note),
                                title = { Text(stringResource(R.string.dj_current_bpm)) },
                                description = {
                                    Text(
                                        currentSong?.song?.title
                                            ?.let { "$it — ${currentBpm?.let { "$it BPM" } ?: stringResource(R.string.dj_bpm_unknown)}" }
                                            ?: stringResource(R.string.dj_no_song),
                                    )
                                },
                            ),
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.skip_next),
                                title = { Text(stringResource(R.string.dj_next_bpm)) },
                                description = {
                                    Text(
                                        nextBpm?.let { "$it BPM" }
                                            ?: stringResource(R.string.dj_bpm_unknown),
                                    )
                                },
                            ),
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.speed),
                                title = { Text(stringResource(R.string.dj_match_speed)) },
                                description = {
                                    Text(
                                        if (matchSpeed != 1f) {
                                            stringResource(R.string.dj_match_speed_value, (matchSpeed * 100).roundToInt())
                                        } else {
                                            stringResource(R.string.dj_match_speed_none)
                                        },
                                    )
                                },
                            ),
                        ),
                )
                Spacer(modifier = Modifier.height(16.dp))
                Material3SettingsGroup(
                    title = stringResource(R.string.crossfade),
                    items =
                        listOf(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.volume_up),
                                title = { Text(stringResource(R.string.crossfade)) },
                                description = { Text(stringResource(R.string.crossfade_desc)) },
                                trailingContent = {
                                    Switch(
                                        checked = crossfadeEnabled,
                                        onCheckedChange = onCrossfadeEnabledChange,
                                        thumbContent = {
                                            Icon(
                                                painter = painterResource(
                                                    id = if (crossfadeEnabled) R.drawable.check else R.drawable.close
                                                ),
                                                contentDescription = null,
                                                modifier = Modifier.size(SwitchDefaults.IconSize)
                                            )
                                        }
                                    )
                                },
                                onClick = { onCrossfadeEnabledChange(!crossfadeEnabled) }
                            ),
                        ),
                )
                if (crossfadeEnabled) {
                    Text(
                        text = stringResource(R.string.dj_crossfade_seconds, crossfadeDuration.roundToInt()),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                    Slider(
                        value = crossfadeDuration,
                        onValueChange = onCrossfadeDurationChange,
                        valueRange = 1f..12f,
                        steps = 10,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
