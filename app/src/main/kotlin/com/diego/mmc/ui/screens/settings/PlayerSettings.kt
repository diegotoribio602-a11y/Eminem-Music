/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.ui.screens.settings

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.core.app.NotificationManagerCompat
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.diego.mmc.BuildConfig
import com.diego.mmc.LocalPlayerAwareWindowInsets
import com.diego.mmc.R
import com.diego.mmc.constants.AnnounceEventsKey
import com.diego.mmc.constants.AnnounceSongKey
import com.diego.mmc.constants.AssistantTtsEngineKey
import com.diego.mmc.constants.AssistantTtsPitchKey
import com.diego.mmc.constants.AssistantTtsRateKey
import com.diego.mmc.constants.AudioExportFormat
import com.diego.mmc.constants.AudioExportFormatKey
import com.diego.mmc.constants.OfflineListeningKey
import com.diego.mmc.constants.DownloadAllPlaylistsKey
import com.diego.mmc.constants.RequireFingerprintForDownloadKey
import com.diego.mmc.utils.BackgroundWorkScheduler
import com.diego.mmc.constants.AudioNormalizationKey
import com.diego.mmc.constants.AudioOffload
import com.diego.mmc.constants.AudioTrackPlaybackParamsKey
import com.diego.mmc.constants.AudioQuality
import com.diego.mmc.constants.AudioQualityKey
import com.diego.mmc.constants.AutoDownloadOnLikeKey
import com.diego.mmc.constants.CrossfadeDurationKey
import com.diego.mmc.constants.CrossfadeEnabledKey
import com.diego.mmc.constants.CrossfadeGaplessKey
import com.diego.mmc.constants.AutoLoadMoreKey
import com.diego.mmc.constants.AutoRadioQueueKey
import com.diego.mmc.constants.AutoSkipNextOnErrorKey
import com.diego.mmc.constants.AutoplayKey
import com.diego.mmc.constants.DisableLoadMoreWhenRepeatAllKey
import com.diego.mmc.constants.EnableGoogleCastKey
import com.diego.mmc.constants.RadioNoRepeatKey
import com.diego.mmc.constants.HistoryDuration
import com.diego.mmc.constants.KeepScreenOn
import com.diego.mmc.constants.LoudnessLevel
import com.diego.mmc.constants.LoudnessLevelKey
import com.diego.mmc.constants.PauseOnMute
import com.diego.mmc.constants.PauseOnNotificationKey
import com.diego.mmc.constants.ReadNotificationBodyKey
import com.diego.mmc.constants.ReadNotificationsCarOnlyKey
import com.diego.mmc.constants.ReadNotificationsKey
import com.diego.mmc.constants.RemoteControlAddressKey
import com.diego.mmc.constants.RemoteControlKey
import com.diego.mmc.constants.RemoteControlPinKey
import com.diego.mmc.constants.PersistentQueueKey
import com.diego.mmc.constants.PersistentShuffleAcrossQueuesKey
import com.diego.mmc.constants.PreventDuplicateTracksInQueueKey
import com.diego.mmc.constants.RememberShuffleAndRepeatKey
import com.diego.mmc.constants.ResumeOnBluetoothConnectKey
import com.diego.mmc.constants.SeekExtraSeconds
import com.diego.mmc.constants.ShufflePlaylistFirstKey
import com.diego.mmc.constants.SimilarContent
import com.diego.mmc.constants.SkipSilenceInstantKey
import com.diego.mmc.constants.SkipSilenceKey
import com.diego.mmc.constants.StopMusicOnTaskClearKey
import com.diego.mmc.constants.VarispeedKey
import com.diego.mmc.ui.component.DefaultDialog
import com.diego.mmc.ui.component.TextFieldDialog
import com.diego.mmc.ui.component.EnumDialog
import com.diego.mmc.ui.component.IconButton
import com.diego.mmc.ui.component.Material3SettingsGroup
import com.diego.mmc.ui.component.Material3SettingsItem
import com.diego.mmc.ui.utils.backToMain
import com.diego.mmc.utils.rememberEnumPreference
import com.diego.mmc.utils.rememberPreference
import kotlin.math.roundToInt
import com.diego.mmc.ui.component.SleepTimerDialog
import com.diego.mmc.constants.SleepTimerEnabledKey
import com.diego.mmc.constants.SleepTimerRepeatKey
import com.diego.mmc.constants.SleepTimerCustomDaysKey
import com.diego.mmc.constants.SleepTimerEndTimeKey
import com.diego.mmc.constants.SleepTimerStartTimeKey
import com.diego.mmc.constants.SleepTimerDayTimesKey
import com.diego.mmc.ui.component.decodeDayTimes
import com.diego.mmc.ui.component.encodeDayTimes
import com.diego.mmc.constants.SleepTimerFadeOutKey
import com.diego.mmc.constants.SleepTimerStopAfterCurrentSongKey
import com.diego.mmc.ui.utils.getLoudnessLevelLabel
import com.diego.mmc.utils.VoiceAnnouncer
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSettings(
    navController: NavController
) {
    val (audioQuality, onAudioQualityChange) = rememberEnumPreference(
        AudioQualityKey,
        defaultValue = AudioQuality.AUTO
    )
    val (crossfadeEnabled, onCrossfadeEnabledChange) = rememberPreference(
        CrossfadeEnabledKey,
        defaultValue = false
    )
    val (crossfadeDuration, onCrossfadeDurationChange) = rememberPreference(
        CrossfadeDurationKey,
        defaultValue = 5f
    )
    val (crossfadeGapless, onCrossfadeGaplessChange) = rememberPreference(
        CrossfadeGaplessKey,
        defaultValue = true
    )
    val (persistentQueue, onPersistentQueueChange) = rememberPreference(
        PersistentQueueKey,
        defaultValue = true
    )
    val (skipSilence, onSkipSilenceChange) = rememberPreference(
        SkipSilenceKey,
        defaultValue = false
    )
    val (skipSilenceInstant, onSkipSilenceInstantChange) = rememberPreference(
        SkipSilenceInstantKey,
        defaultValue = false
    )
    val (audioNormalization, onAudioNormalizationChange) = rememberPreference(
        AudioNormalizationKey,
        defaultValue = true
    )

    val (loudnessLevel, onLoudnessLevelChange) = rememberEnumPreference(
        LoudnessLevelKey,
        defaultValue = LoudnessLevel.BALANCED,
    )

    val (audioOffload, onAudioOffloadChange) = rememberPreference(
        key = AudioOffload,
        defaultValue = false
    )

    val (audioTrackPlaybackParams, onAudioTrackPlaybackParamsChange) = rememberPreference(
        key = AudioTrackPlaybackParamsKey,
        defaultValue = true
    )

    val (varispeed, onVarispeedChange) = rememberPreference(
        key = VarispeedKey,
        defaultValue = false
    )

    val (enableGoogleCast, onEnableGoogleCastChange) = rememberPreference(
        key = EnableGoogleCastKey,
        defaultValue = true
    )

    val (seekExtraSeconds, onSeekExtraSeconds) = rememberPreference(
        SeekExtraSeconds,
        defaultValue = false
    )

    val (autoLoadMore, onAutoLoadMoreChange) = rememberPreference(
        AutoLoadMoreKey,
        defaultValue = true
    )
    val (autoRadioQueue, onAutoRadioQueueChange) = rememberPreference(
        AutoRadioQueueKey,
        defaultValue = true
    )
    val (disableLoadMoreWhenRepeatAll, onDisableLoadMoreWhenRepeatAllChange) = rememberPreference(
        DisableLoadMoreWhenRepeatAllKey,
        defaultValue = false
    )
    // M Music v1.10 (grupo 9): radio con locutor que no repite.
    val (radioNoRepeat, onRadioNoRepeatChange) = rememberPreference(
        RadioNoRepeatKey,
        defaultValue = false
    )
    val (autoDownloadOnLike, onAutoDownloadOnLikeChange) = rememberPreference(
        AutoDownloadOnLikeKey,
        defaultValue = false
    )
    val (similarContentEnabled, similarContentEnabledChange) = rememberPreference(
        key = SimilarContent,
        defaultValue = true
    )
    val (autoSkipNextOnError, onAutoSkipNextOnErrorChange) = rememberPreference(
        AutoSkipNextOnErrorKey,
        defaultValue = false
    )
    val (autoplay, onAutoplayChange) = rememberPreference(
        AutoplayKey,
        defaultValue = true
    )
    val (persistentShuffleAcrossQueues, onPersistentShuffleAcrossQueuesChange) = rememberPreference(
        PersistentShuffleAcrossQueuesKey,
        defaultValue = false
    )
    val (rememberShuffleAndRepeat, onRememberShuffleAndRepeatChange) = rememberPreference(
        RememberShuffleAndRepeatKey,
        defaultValue = true
    )
    val (shufflePlaylistFirst, onShufflePlaylistFirstChange) = rememberPreference(
        ShufflePlaylistFirstKey,
        defaultValue = false
    )
    val (preventDuplicateTracksInQueue, onPreventDuplicateTracksInQueueChange) = rememberPreference(
        PreventDuplicateTracksInQueueKey,
        defaultValue = false
    )
    val (stopMusicOnTaskClear, onStopMusicOnTaskClearChange) = rememberPreference(
        StopMusicOnTaskClearKey,
        defaultValue = false
    )
    val (pauseOnMute, onPauseOnMuteChange) = rememberPreference(
        PauseOnMute,
        defaultValue = false
    )
    // M Music v1.9 (#15): pausar cuando llega una notificación o nota de voz.
    val (pauseOnNotification, onPauseOnNotificationChange) = rememberPreference(
        PauseOnNotificationKey,
        defaultValue = false
    )
    // M Music v1.10 (#118–#123): leer notificaciones y control remoto.
    val (readNotifications, onReadNotificationsChange) = rememberPreference(
        ReadNotificationsKey,
        defaultValue = false
    )
    val (readNotificationsCarOnly, onReadNotificationsCarOnlyChange) = rememberPreference(
        ReadNotificationsCarOnlyKey,
        defaultValue = false
    )
    val (readNotificationBody, onReadNotificationBodyChange) = rememberPreference(
        ReadNotificationBodyKey,
        defaultValue = true
    )
    val (remoteControl, onRemoteControlChange) = rememberPreference(
        RemoteControlKey,
        defaultValue = false
    )
    val (remoteControlPin, onRemoteControlPinChange) = rememberPreference(
        RemoteControlPinKey,
        defaultValue = ""
    )
    val (remoteControlAddress, _) = rememberPreference(
        RemoteControlAddressKey,
        defaultValue = ""
    )
    var showPinDialog by remember { mutableStateOf(false) }
    val (resumeOnBluetoothConnect, onResumeOnBluetoothConnectChange) = rememberPreference(
        ResumeOnBluetoothConnectKey,
        defaultValue = false
    )
    val (keepScreenOn, onKeepScreenOnChange) = rememberPreference(
        KeepScreenOn,
        defaultValue = false
    )
    val (historyDuration, onHistoryDurationChange) = rememberPreference(
        HistoryDuration,
        defaultValue = 30f
    )

    // M Music v1.8 (#94, #95, #97): asistente de voz.
    val (announceSong, onAnnounceSongChange) = rememberPreference(
        AnnounceSongKey,
        defaultValue = false
    )
    // M Music v1.9 (#98): el asistente dice por voz lo que pasa.
    val (announceEvents, onAnnounceEventsChange) = rememberPreference(
        AnnounceEventsKey,
        defaultValue = false
    )
    val (assistantTtsEngine, onAssistantTtsEngineChange) = rememberPreference(
        AssistantTtsEngineKey,
        defaultValue = ""
    )
    val (assistantTtsRate, onAssistantTtsRateChange) = rememberPreference(
        AssistantTtsRateKey,
        defaultValue = 1f
    )
    val (assistantTtsPitch, onAssistantTtsPitchChange) = rememberPreference(
        AssistantTtsPitchKey,
        defaultValue = 1f
    )
    // M Music v1.8 (#60): formato del archivo de audio.
    val (audioExportFormat, onAudioExportFormatChange) = rememberEnumPreference(
        AudioExportFormatKey,
        defaultValue = AudioExportFormat.AUTO
    )
    // M Music v1.9 (#64): pedir la huella para descargar audio como archivo.
    val (requireFingerprintForDownload, onRequireFingerprintForDownloadChange) =
        rememberPreference(
            RequireFingerprintForDownloadKey,
            defaultValue = false
        )
    // Descarga en lote de listas (pedido de Diego 2026-11-30): al descargar
    // en una lista se descargan todas las demás guardadas, una tras otra.
    // Activado por defecto, como lo pidió Diego.
    val (downloadAllPlaylists, onDownloadAllPlaylistsChange) =
        rememberPreference(
            DownloadAllPlaylistsKey,
            defaultValue = true
        )
    // M Music v1.9 (#53): escuchar sin conexión programado.
    val (offlineListening, onOfflineListeningChange) = rememberPreference(
        OfflineListeningKey,
        defaultValue = false
    )
    val context = LocalContext.current
    val voiceAnnouncer = remember { VoiceAnnouncer(context) }
    val ttsEngines = remember { voiceAnnouncer.availableEngines() }
    val coroutineScope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        onDispose { voiceAnnouncer.shutdown() }
    }

    var showAssistantTtsEngineDialog by remember { mutableStateOf(false) }
    var showAssistantTtsRateDialog by remember { mutableStateOf(false) }
    var showAssistantTtsPitchDialog by remember { mutableStateOf(false) }
    var showAudioExportFormatDialog by remember { mutableStateOf(false) }

    var showAudioQualityDialog by remember {
        mutableStateOf(false)
    }

    var showLoudnessLevelDialog by remember {
        mutableStateOf(false)
    }

    if (showAudioQualityDialog) {
        EnumDialog(
            onDismiss = { showAudioQualityDialog = false },
            onSelect = {
                onAudioQualityChange(it)
                showAudioQualityDialog = false
            },
            title = stringResource(R.string.audio_quality),
            current = audioQuality,
            values = AudioQuality.values().toList(),
            valueText = {
                when (it) {
                    AudioQuality.AUTO -> stringResource(R.string.audio_quality_auto)
                    AudioQuality.HIGH -> stringResource(R.string.audio_quality_high)
                    AudioQuality.LOW -> stringResource(R.string.audio_quality_low)
                }
            }
        )
    }

    if (showLoudnessLevelDialog) {
        EnumDialog(
            onDismiss = { showLoudnessLevelDialog = false },
            onSelect = {
                onLoudnessLevelChange(it)
                showLoudnessLevelDialog = false
            },
            title = stringResource(R.string.loudness_level),
            current = loudnessLevel,
            values = LoudnessLevel.values().toList(),
            valueText = { getLoudnessLevelLabel(it) }
        )
    }

    // M Music v1.8 (#95, #97, #60): diálogos del asistente y del formato de archivo.
    if (showAssistantTtsEngineDialog) {
        EnumDialog(
            onDismiss = { showAssistantTtsEngineDialog = false },
            onSelect = {
                onAssistantTtsEngineChange(it)
                showAssistantTtsEngineDialog = false
            },
            title = stringResource(R.string.assistant_tts_engine),
            current = assistantTtsEngine,
            values = listOf("") + ttsEngines.map { it.name },
            valueText = { engineName ->
                if (engineName.isBlank()) {
                    stringResource(R.string.assistant_tts_engine_default)
                } else {
                    ttsEngines.find { it.name == engineName }?.label
                        ?: engineName
                }
            }
        )
    }

    if (showAssistantTtsRateDialog) {
        EnumDialog(
            onDismiss = { showAssistantTtsRateDialog = false },
            onSelect = {
                onAssistantTtsRateChange(it)
                showAssistantTtsRateDialog = false
            },
            title = stringResource(R.string.assistant_tts_rate),
            current = assistantTtsRate,
            values = listOf(0.75f, 1f, 1.25f),
            valueText = {
                when (it) {
                    0.75f -> stringResource(R.string.tts_rate_slow)
                    1.25f -> stringResource(R.string.tts_rate_fast)
                    else -> stringResource(R.string.tts_rate_normal)
                }
            }
        )
    }

    if (showAssistantTtsPitchDialog) {
        EnumDialog(
            onDismiss = { showAssistantTtsPitchDialog = false },
            onSelect = {
                onAssistantTtsPitchChange(it)
                showAssistantTtsPitchDialog = false
            },
            title = stringResource(R.string.assistant_tts_pitch),
            current = assistantTtsPitch,
            values = listOf(0.75f, 1f, 1.25f),
            valueText = {
                when (it) {
                    0.75f -> stringResource(R.string.tts_pitch_low)
                    1.25f -> stringResource(R.string.tts_pitch_high)
                    else -> stringResource(R.string.tts_pitch_normal)
                }
            }
        )
    }

    if (showAudioExportFormatDialog) {
        EnumDialog(
            onDismiss = { showAudioExportFormatDialog = false },
            onSelect = {
                onAudioExportFormatChange(it)
                showAudioExportFormatDialog = false
            },
            title = stringResource(R.string.audio_export_format),
            current = audioExportFormat,
            values = AudioExportFormat.values().toList(),
            valueText = {
                when (it) {
                    AudioExportFormat.AUTO -> stringResource(R.string.audio_export_format_auto)
                    AudioExportFormat.OPUS -> stringResource(R.string.audio_export_format_opus)
                    AudioExportFormat.M4A -> stringResource(R.string.audio_export_format_m4a)
                }
            }
        )
    }

    Column(
        Modifier
            .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Spacer(
            Modifier.windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(
                    WindowInsetsSides.Top
                )
            )
        )

        Material3SettingsGroup(
            title = stringResource(R.string.player),
            items = buildList {
                add(Material3SettingsItem(
                    icon = painterResource(R.drawable.graphic_eq),
                    title = { Text(stringResource(R.string.audio_quality)) },
                    description = {
                        Text(
                            when (audioQuality) {
                                AudioQuality.AUTO -> stringResource(R.string.audio_quality_auto)
                                AudioQuality.HIGH -> stringResource(R.string.audio_quality_high)
                                AudioQuality.LOW -> stringResource(R.string.audio_quality_low)
                            }
                        )
                    },
                    onClick = { showAudioQualityDialog = true }
                ))
                add(Material3SettingsItem(
                    icon = painterResource(R.drawable.linear_scale),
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
                ))
                if (crossfadeEnabled) {
                    add(Material3SettingsItem(
                        icon = painterResource(R.drawable.timer),
                        title = { Text(stringResource(R.string.crossfade_duration)) },
                        description = {
                            Column {
                                Text(pluralStringResource(R.plurals.seconds, crossfadeDuration.toInt(), crossfadeDuration.toInt()))
                                Slider(
                                    value = crossfadeDuration,
                                    onValueChange = onCrossfadeDurationChange,
                                    valueRange = 1f..15f,
                                    steps = 14
                                )
                            }
                        }
                    ))
                    add(Material3SettingsItem(
                        icon = painterResource(R.drawable.album),
                        title = { Text(stringResource(R.string.crossfade_gapless)) },
                        description = { Text(stringResource(R.string.crossfade_gapless_desc)) },
                        trailingContent = {
                            Switch(
                                checked = crossfadeGapless,
                                onCheckedChange = onCrossfadeGaplessChange,
                                thumbContent = {
                                    Icon(
                                        painter = painterResource(
                                            id = if (crossfadeGapless) R.drawable.check else R.drawable.close
                                        ),
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        },
                        onClick = { onCrossfadeGaplessChange(!crossfadeGapless) }
                    ))
                }
                add(Material3SettingsItem(
                    icon = painterResource(R.drawable.history),
                    title = { Text(stringResource(R.string.history_duration)) },
                    description = {
                        Column {
                            Text(historyDuration.roundToInt().toString())
                            Slider(
                                value = historyDuration,
                                onValueChange = onHistoryDurationChange,
                                valueRange = 1f..100f
                            )
                        }
                    }
                ))
                add(Material3SettingsItem(
                    icon = painterResource(R.drawable.fast_forward),
                    title = { Text(stringResource(R.string.skip_silence)) },
                    description = { Text(stringResource(R.string.skip_silence_desc)) },
                    trailingContent = {
                        Switch(
                            checked = skipSilence,
                            onCheckedChange = onSkipSilenceChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (skipSilence) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onSkipSilenceChange(!skipSilence) }
                ))
                add(Material3SettingsItem(
                    icon = painterResource(R.drawable.skip_next),
                    title = { Text(stringResource(R.string.skip_silence_instant)) },
                    description = { Text(stringResource(R.string.skip_silence_instant_desc)) },
                    trailingContent = {
                        Switch(
                            checked = skipSilenceInstant,
                            onCheckedChange = { onSkipSilenceInstantChange(it) },
                            enabled = skipSilence,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (skipSilenceInstant) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { if (skipSilence) onSkipSilenceInstantChange(!skipSilenceInstant) }
                ))
                add(Material3SettingsItem(
                    icon = painterResource(R.drawable.volume_up),
                    title = { Text(stringResource(R.string.audio_normalization)) },
                    trailingContent = {
                        Switch(
                            checked = audioNormalization,
                            onCheckedChange = onAudioNormalizationChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (audioNormalization) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onAudioNormalizationChange(!audioNormalization) }
                ))
                if (audioNormalization) {
                    add(Material3SettingsItem(
                        icon = painterResource(R.drawable.volume_up),
                        title = { Text(stringResource(R.string.loudness_level)) },
                        description = {
                            Text(getLoudnessLevelLabel(loudnessLevel))
                        },
                        onClick = { showLoudnessLevelDialog = true }
                    ))
                }
                add(Material3SettingsItem(
                    icon = painterResource(R.drawable.graphic_eq),
                    title = { Text(stringResource(R.string.audio_offload)) },
                    description = {
                        Text(
                            if (crossfadeEnabled) stringResource(R.string.audio_offload_disabled_by_crossfade)
                            else stringResource(R.string.audio_offload_description)
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = if (crossfadeEnabled) false else audioOffload,
                            onCheckedChange = onAudioOffloadChange,
                            enabled = !crossfadeEnabled,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (!crossfadeEnabled && audioOffload) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { if (!crossfadeEnabled) onAudioOffloadChange(!audioOffload) }
                ))
                add(Material3SettingsItem(
                    icon = painterResource(R.drawable.graphic_eq),
                    title = { Text(stringResource(R.string.varispeed)) },
                    description = {
                        Text(
                            stringResource(R.string.varispeed_description)
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = varispeed,
                            onCheckedChange = onVarispeedChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (varispeed) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onVarispeedChange(!varispeed) }
                ))
                add(Material3SettingsItem(
                    icon = painterResource(R.drawable.speed),
                    title = { Text(stringResource(R.string.audio_track_playback_params)) },
                    description = {
                        Text(stringResource(R.string.audio_track_playback_params_description))
                    },
                    trailingContent = {
                        Switch(
                            checked = audioTrackPlaybackParams,
                            onCheckedChange = onAudioTrackPlaybackParamsChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (audioTrackPlaybackParams) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onAudioTrackPlaybackParamsChange(!audioTrackPlaybackParams) }
                ))
                // Only show Cast setting in GMS builds (not in F-Droid/FOSS)
                if (BuildConfig.CAST_AVAILABLE) {
                    add(Material3SettingsItem(
                        icon = painterResource(R.drawable.cast),
                        title = { Text(stringResource(R.string.google_cast)) },
                        description = { Text(stringResource(R.string.google_cast_description)) },
                        trailingContent = {
                            Switch(
                                checked = enableGoogleCast,
                                onCheckedChange = onEnableGoogleCastChange,
                                thumbContent = {
                                    Icon(
                                        painter = painterResource(
                                            id = if (enableGoogleCast) R.drawable.check else R.drawable.close
                                        ),
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        },
                        onClick = { onEnableGoogleCastChange(!enableGoogleCast) }
                    ))
                }
                add(Material3SettingsItem(
                    icon = painterResource(R.drawable.arrow_forward),
                    title = { Text(stringResource(R.string.seek_seconds_addup)) },
                    description = { Text(stringResource(R.string.seek_seconds_addup_description)) },
                    trailingContent = {
                        Switch(
                            checked = seekExtraSeconds,
                            onCheckedChange = onSeekExtraSeconds,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (seekExtraSeconds) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onSeekExtraSeconds(!seekExtraSeconds) }
                ))
            }
        )

        Spacer(modifier = Modifier.height(27.dp))

        var showSleepTimerDialog by remember { mutableStateOf(false) }

        val (sleepTimerEnabled, onSleepTimerEnabledChange) = rememberPreference(
            SleepTimerEnabledKey,
            defaultValue = false
        )
        val (sleepTimerRepeat, onSleepTimerRepeatChange) = rememberPreference(
            SleepTimerRepeatKey,
            defaultValue = "daily"
        )
        val (sleepTimerStartTime, onSleepTimerStartTimeChange) = rememberPreference(
            SleepTimerStartTimeKey,
            defaultValue = "22:00"
        )
        val (sleepTimerEndTime, onSleepTimerEndTimeChange) = rememberPreference(
            SleepTimerEndTimeKey,
            defaultValue = "06:00"
        )
        val (sleepTimerCustomDays, onSleepTimerCustomDaysChange) = rememberPreference(
            SleepTimerCustomDaysKey,
            defaultValue = "0,1,2,3,4"
        )
        // Per-day time ranges used in custom mode
        val (sleepTimerDayTimes, onSleepTimerDayTimesChange) = rememberPreference(
            SleepTimerDayTimesKey,
            defaultValue = ""
        )

        val (sleepTimerStopAfterCurrentSong, onSleepTimerStopAfterCurrentSongChange) = rememberPreference (
        SleepTimerStopAfterCurrentSongKey,
        defaultValue = false)
        val (sleepTimerFadeOut, onSleepTimerFadeOutChange) = rememberPreference(
            SleepTimerFadeOutKey,
            false
        )

        if (showSleepTimerDialog) {
            val customDays = sleepTimerCustomDays.split(",").mapNotNull { it.toIntOrNull() }
            val dayTimesMap = decodeDayTimes(sleepTimerDayTimes)

            SleepTimerDialog(
                isVisible = true,
                onDismiss = { showSleepTimerDialog = false },
                onConfirm = { repeat, startTime, endTime, days, dayTimes ->
                    onSleepTimerRepeatChange(repeat)
                    onSleepTimerStartTimeChange(startTime)
                    onSleepTimerEndTimeChange(endTime)
                    onSleepTimerCustomDaysChange(days?.joinToString(",") ?: "0,1,2,3,4")
                    onSleepTimerDayTimesChange(encodeDayTimes(dayTimes))
                    showSleepTimerDialog = false
                },
                initialRepeat = sleepTimerRepeat,
                initialStartTime = sleepTimerStartTime,
                initialEndTime = sleepTimerEndTime,
                initialCustomDays = customDays,
                initialDayTimes = dayTimesMap
            )
        }

        Material3SettingsGroup(
            title = stringResource(R.string.sleep_timer),
            items = buildList {
                add(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.time_auto),
                        title = { Text(stringResource(R.string.enable_automatic_sleeptimer)) },
                        description = { Text(stringResource(R.string.sleeptimer_description)) },
                        trailingContent = {
                            Switch(
                                checked = sleepTimerEnabled,
                                onCheckedChange = onSleepTimerEnabledChange,
                                thumbContent = {
                                    Icon(
                                        painter = painterResource(
                                            id = if (sleepTimerEnabled) R.drawable.check else R.drawable.close
                                        ),
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        },
                        onClick = { onSleepTimerEnabledChange(!sleepTimerEnabled) }
                    )
                )

                    add(
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.baseline_event_repeat_24),
                            title = { Text(stringResource(R.string.sleep_timer_repeat)) },
                            description = {
                                Text(
                                    stringResource(R.string.sleep_timer_repeat_description)
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = sleepTimerEnabled,
                                    onCheckedChange = {showSleepTimerDialog = true},
                                    thumbContent = {
                                        Icon(
                                            painter = painterResource(
                                                id = if (sleepTimerEnabled) R.drawable.check else R.drawable.close
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize)
                                        )
                                    }
                                )
                            },
                            onClick = { showSleepTimerDialog = true }
                        )
                    )


                add(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.more_time),
                        title = { Text(stringResource(R.string.sleep_timer_stop_after_current_song_title)) },
                        description = { Text(stringResource(R.string.sleep_timer_stop_after_current_song_description)) },
                        trailingContent = {
                            Switch(
                                checked = sleepTimerStopAfterCurrentSong,
                                onCheckedChange = onSleepTimerStopAfterCurrentSongChange,
                                thumbContent = {
                                    Icon(
                                        painter = painterResource(
                                            id = if (sleepTimerStopAfterCurrentSong) R.drawable.check else R.drawable.close
                                        ),
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        },
                        onClick = { onSleepTimerStopAfterCurrentSongChange(!sleepTimerStopAfterCurrentSong) }
                    )
                )

                add(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.timer_arrow_down),
                        title = { Text(stringResource(R.string.sleep_timer_fade_out_title)) },
                        description = { Text(stringResource(R.string.sleep_timer_fade_out_description)) },
                        trailingContent = {
                            Switch(
                                checked = sleepTimerFadeOut,
                                onCheckedChange = onSleepTimerFadeOutChange,
                                thumbContent = {
                                    Icon(
                                        painter = painterResource(
                                            id = if (sleepTimerFadeOut) R.drawable.check else R.drawable.close
                                        ),
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        },
                        onClick = { onSleepTimerFadeOutChange(!sleepTimerFadeOut) }
                    )
                )

            }
        )

        Spacer(modifier = Modifier.height(16.dp))

        AlarmSettingsSection()

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.queue),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.queue_music),
                    title = { Text(stringResource(R.string.persistent_queue)) },
                    description = { Text(stringResource(R.string.persistent_queue_desc)) },
                    trailingContent = {
                        Switch(
                            checked = persistentQueue,
                            onCheckedChange = onPersistentQueueChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (persistentQueue) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onPersistentQueueChange(!persistentQueue) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.playlist_add),
                    title = { Text(stringResource(R.string.auto_load_more)) },
                    description = { Text(stringResource(R.string.auto_load_more_desc)) },
                    trailingContent = {
                        Switch(
                            checked = autoLoadMore,
                            onCheckedChange = onAutoLoadMoreChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (autoLoadMore) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onAutoLoadMoreChange(!autoLoadMore) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.radio),
                    title = { Text(stringResource(R.string.auto_radio_queue)) },
                    description = { Text(stringResource(R.string.auto_radio_queue_desc)) },
                    trailingContent = {
                        Switch(
                            checked = autoRadioQueue,
                            onCheckedChange = onAutoRadioQueueChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (autoRadioQueue) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onAutoRadioQueueChange(!autoRadioQueue) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.skip_next),
                    title = { Text(stringResource(R.string.autoplay)) },
                    description = { Text(stringResource(R.string.autoplay_desc)) },
                    trailingContent = {
                        Switch(
                            checked = autoplay,
                            onCheckedChange = onAutoplayChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (autoplay) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onAutoplayChange(!autoplay) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.repeat),
                    title = { Text(stringResource(R.string.disable_load_more_when_repeat_all)) },
                    description = { Text(stringResource(R.string.disable_load_more_when_repeat_all_desc)) },
                    trailingContent = {
                        Switch(
                            checked = disableLoadMoreWhenRepeatAll,
                            onCheckedChange = onDisableLoadMoreWhenRepeatAllChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (disableLoadMoreWhenRepeatAll) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onDisableLoadMoreWhenRepeatAllChange(!disableLoadMoreWhenRepeatAll) }
                ),
                // M Music v1.10 (grupo 9): radio con locutor que no repite.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.radio),
                    title = { Text(stringResource(R.string.radio_no_repeat)) },
                    description = { Text(stringResource(R.string.radio_no_repeat_desc)) },
                    trailingContent = {
                        Switch(
                            checked = radioNoRepeat,
                            onCheckedChange = onRadioNoRepeatChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (radioNoRepeat) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onRadioNoRepeatChange(!radioNoRepeat) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.download),
                    title = { Text(stringResource(R.string.auto_download_on_like)) },
                    description = { Text(stringResource(R.string.auto_download_on_like_desc)) },
                    trailingContent = {
                        Switch(
                            checked = autoDownloadOnLike,
                            onCheckedChange = onAutoDownloadOnLikeChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (autoDownloadOnLike) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onAutoDownloadOnLikeChange(!autoDownloadOnLike) }
                ),
                // M Music v1.8 (#60): formato del archivo de audio.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.download),
                    title = { Text(stringResource(R.string.audio_export_format)) },
                    description = {
                        Text(
                            when (audioExportFormat) {
                                AudioExportFormat.AUTO -> stringResource(R.string.audio_export_format_auto)
                                AudioExportFormat.OPUS -> stringResource(R.string.audio_export_format_opus)
                                AudioExportFormat.M4A -> stringResource(R.string.audio_export_format_m4a)
                            }
                        )
                    },
                    onClick = { showAudioExportFormatDialog = true }
                ),
                // M Music v1.9 (#64): pedir la huella para descargar audio.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.security),
                    title = { Text(stringResource(R.string.fingerprint_for_download)) },
                    description = { Text(stringResource(R.string.fingerprint_for_download_desc)) },
                    trailingContent = {
                        Switch(
                            checked = requireFingerprintForDownload,
                            onCheckedChange = onRequireFingerprintForDownloadChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (requireFingerprintForDownload) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onRequireFingerprintForDownloadChange(!requireFingerprintForDownload) }
                ),
                // Descarga en lote de listas (pedido de Diego 2026-11-30).
                Material3SettingsItem(
                    icon = painterResource(R.drawable.download),
                    title = { Text(stringResource(R.string.download_all_playlists)) },
                    description = { Text(stringResource(R.string.download_all_playlists_desc)) },
                    trailingContent = {
                        Switch(
                            checked = downloadAllPlaylists,
                            onCheckedChange = onDownloadAllPlaylistsChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (downloadAllPlaylists) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onDownloadAllPlaylistsChange(!downloadAllPlaylists) }
                ),
                // M Music v1.9 (#53): escuchar sin conexión programado.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.download),
                    title = { Text(stringResource(R.string.offline_listening)) },
                    description = { Text(stringResource(R.string.offline_listening_desc)) },
                    trailingContent = {
                        Switch(
                            checked = offlineListening,
                            onCheckedChange = { checked ->
                                onOfflineListeningChange(checked)
                                BackgroundWorkScheduler.setOfflineListeningEnabled(
                                    context,
                                    checked,
                                )
                            },
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (offlineListening) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = {
                        val checked = !offlineListening
                        onOfflineListeningChange(checked)
                        BackgroundWorkScheduler.setOfflineListeningEnabled(context, checked)
                    }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.similar),
                    title = { Text(stringResource(R.string.enable_similar_content)) },
                    description = { Text(stringResource(R.string.similar_content_desc)) },
                    trailingContent = {
                        Switch(
                            checked = similarContentEnabled,
                            onCheckedChange = similarContentEnabledChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (similarContentEnabled) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { similarContentEnabledChange(!similarContentEnabled) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.shuffle),
                    title = { Text(stringResource(R.string.persistent_shuffle_title)) },
                    description = { Text(stringResource(R.string.persistent_shuffle_desc)) },
                    trailingContent = {
                        Switch(
                            checked = persistentShuffleAcrossQueues,
                            onCheckedChange = onPersistentShuffleAcrossQueuesChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (persistentShuffleAcrossQueues) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onPersistentShuffleAcrossQueuesChange(!persistentShuffleAcrossQueues) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.shuffle),
                    title = { Text(stringResource(R.string.remember_shuffle_and_repeat)) },
                    description = { Text(stringResource(R.string.remember_shuffle_and_repeat_desc)) },
                    trailingContent = {
                        Switch(
                            checked = rememberShuffleAndRepeat,
                            onCheckedChange = onRememberShuffleAndRepeatChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (rememberShuffleAndRepeat) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onRememberShuffleAndRepeatChange(!rememberShuffleAndRepeat) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.shuffle),
                    title = { Text(stringResource(R.string.shuffle_playlist_first)) },
                    description = { Text(stringResource(R.string.shuffle_playlist_first_desc)) },
                    trailingContent = {
                        Switch(
                            checked = shufflePlaylistFirst,
                            onCheckedChange = onShufflePlaylistFirstChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (shufflePlaylistFirst) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onShufflePlaylistFirstChange(!shufflePlaylistFirst) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.queue_music),
                    title = { Text(stringResource(R.string.prevent_duplicate_tracks_in_queue)) },
                    description = { Text(stringResource(R.string.prevent_duplicate_tracks_in_queue_desc)) },
                    trailingContent = {
                        Switch(
                            checked = preventDuplicateTracksInQueue,
                            onCheckedChange = onPreventDuplicateTracksInQueueChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (preventDuplicateTracksInQueue) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onPreventDuplicateTracksInQueueChange(!preventDuplicateTracksInQueue) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.skip_next),
                    title = { Text(stringResource(R.string.auto_skip_next_on_error)) },
                    description = { Text(stringResource(R.string.auto_skip_next_on_error_desc)) },
                    trailingContent = {
                        Switch(
                            checked = autoSkipNextOnError,
                            onCheckedChange = onAutoSkipNextOnErrorChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (autoSkipNextOnError) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onAutoSkipNextOnErrorChange(!autoSkipNextOnError) }
                )
            )
        )

        Spacer(modifier = Modifier.height(27.dp))

        // M Music v1.8 (#94, #95, #97): asistente de voz.
        Material3SettingsGroup(
            title = stringResource(R.string.voice_assistant),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.mic),
                    title = { Text(stringResource(R.string.announce_song)) },
                    description = { Text(stringResource(R.string.announce_song_desc)) },
                    trailingContent = {
                        Switch(
                            checked = announceSong,
                            onCheckedChange = onAnnounceSongChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (announceSong) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onAnnounceSongChange(!announceSong) }
                ),
                // M Music v1.9 (#98): el asistente dice por voz lo que pasa.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.mic),
                    title = { Text(stringResource(R.string.announce_events)) },
                    description = { Text(stringResource(R.string.announce_events_desc)) },
                    trailingContent = {
                        Switch(
                            checked = announceEvents,
                            onCheckedChange = onAnnounceEventsChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (announceEvents) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onAnnounceEventsChange(!announceEvents) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.mic),
                    title = { Text(stringResource(R.string.assistant_tts_engine)) },
                    description = {
                        Text(
                            if (assistantTtsEngine.isBlank()) {
                                stringResource(R.string.assistant_tts_engine_default)
                            } else {
                                ttsEngines.find { it.name == assistantTtsEngine }?.label
                                    ?: assistantTtsEngine
                            }
                        )
                    },
                    onClick = { showAssistantTtsEngineDialog = true }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.volume_up),
                    title = { Text(stringResource(R.string.assistant_tts_rate)) },
                    description = {
                        Text(
                            when (assistantTtsRate) {
                                0.75f -> stringResource(R.string.tts_rate_slow)
                                1.25f -> stringResource(R.string.tts_rate_fast)
                                else -> stringResource(R.string.tts_rate_normal)
                            }
                        )
                    },
                    onClick = { showAssistantTtsRateDialog = true }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.volume_up),
                    title = { Text(stringResource(R.string.assistant_tts_pitch)) },
                    description = {
                        Text(
                            when (assistantTtsPitch) {
                                0.75f -> stringResource(R.string.tts_pitch_low)
                                1.25f -> stringResource(R.string.tts_pitch_high)
                                else -> stringResource(R.string.tts_pitch_normal)
                            }
                        )
                    },
                    onClick = { showAssistantTtsPitchDialog = true }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.mic),
                    title = { Text(stringResource(R.string.test_voice)) },
                    onClick = {
                        coroutineScope.launch {
                            voiceAnnouncer.speak("Hola, soy el asistente de M Music y te voy a avisar qué canción suena.")
                        }
                    }
                ),
            )
        )

        Spacer(modifier = Modifier.height(27.dp))

        // M Music v1.9 (#15): al activar, hace falta el permiso de acceso
        // a notificaciones. Si no está dado, se abre la pantalla del
        // sistema para darlo y se avisa con un mensaje; el ajuste se
        // activa cuando Diego vuelva y lo encienda de nuevo.
        val togglePauseOnNotification: () -> Unit = {
            if (!pauseOnNotification) {
                val granted =
                    NotificationManagerCompat.getEnabledListenerPackages(context)
                        .contains(context.packageName)
                if (granted) {
                    onPauseOnNotificationChange(true)
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.notification_access_needed),
                        Toast.LENGTH_LONG,
                    ).show()
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            } else {
                onPauseOnNotificationChange(false)
            }
        }

        // M Music v1.10 (#118): leer notificaciones en voz alta — usa el
        // mismo permiso de acceso a notificaciones que #15.
        val toggleReadNotifications: () -> Unit = {
            if (!readNotifications) {
                val granted =
                    NotificationManagerCompat.getEnabledListenerPackages(context)
                        .contains(context.packageName)
                if (granted) {
                    onReadNotificationsChange(true)
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.notification_access_needed),
                        Toast.LENGTH_LONG,
                    ).show()
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            } else {
                onReadNotificationsChange(false)
            }
        }

        Material3SettingsGroup(
            title = stringResource(R.string.misc),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.clear_all),
                    title = { Text(stringResource(R.string.stop_music_on_task_clear)) },
                    trailingContent = {
                        Switch(
                            checked = stopMusicOnTaskClear,
                            onCheckedChange = onStopMusicOnTaskClearChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (stopMusicOnTaskClear) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onStopMusicOnTaskClearChange(!stopMusicOnTaskClear) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.volume_off_pause),
                    title = { Text(stringResource(R.string.pause_music_when_media_is_muted)) },
                    trailingContent = {
                        Switch(
                            checked = pauseOnMute,
                            onCheckedChange = onPauseOnMuteChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (pauseOnMute) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onPauseOnMuteChange(!pauseOnMute) }
                ),
                // M Music v1.9 (#15): pausar cuando llega una notificación
                // o una nota de voz (necesita permiso de acceso a
                // notificaciones; al activar sin permiso se abre la
                // pantalla del sistema para darlo).
                Material3SettingsItem(
                    icon = painterResource(R.drawable.notification),
                    title = { Text(stringResource(R.string.pause_on_notification)) },
                    description = { Text(stringResource(R.string.pause_on_notification_desc)) },
                    trailingContent = {
                        Switch(
                            checked = pauseOnNotification,
                            onCheckedChange = { togglePauseOnNotification() },
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (pauseOnNotification) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { togglePauseOnNotification() }
                ),
                // M Music v1.10 (#118–#120): leer notificaciones en voz alta.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.volume_up),
                    title = { Text(stringResource(R.string.read_notifications)) },
                    description = { Text(stringResource(R.string.read_notifications_desc)) },
                    trailingContent = {
                        Switch(
                            checked = readNotifications,
                            onCheckedChange = { toggleReadNotifications() },
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (readNotifications) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { toggleReadNotifications() }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.ic_android_auto),
                    title = { Text(stringResource(R.string.read_notifications_car_only)) },
                    description = { Text(stringResource(R.string.read_notifications_car_only_desc)) },
                    trailingContent = {
                        Switch(
                            checked = readNotificationsCarOnly,
                            onCheckedChange = onReadNotificationsCarOnlyChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (readNotificationsCarOnly) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onReadNotificationsCarOnlyChange(!readNotificationsCarOnly) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.notification),
                    title = { Text(stringResource(R.string.read_notification_body)) },
                    description = { Text(stringResource(R.string.read_notification_body_desc)) },
                    trailingContent = {
                        Switch(
                            checked = readNotificationBody,
                            onCheckedChange = onReadNotificationBodyChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (readNotificationBody) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onReadNotificationBodyChange(!readNotificationBody) }
                ),
                // M Music v1.10 (#121–#123): control remoto por Wi-Fi.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.cast),
                    title = { Text(stringResource(R.string.remote_control)) },
                    description = {
                        Text(
                            stringResource(R.string.remote_control_desc) +
                                if (remoteControlAddress.isNotBlank()) "\n${stringResource(R.string.remote_control_address)}: $remoteControlAddress" else "",
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = remoteControl,
                            onCheckedChange = onRemoteControlChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (remoteControl) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onRemoteControlChange(!remoteControl) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.key),
                    title = { Text(stringResource(R.string.remote_control_pin)) },
                    description = {
                        Text(
                            if (remoteControlPin.isBlank()) stringResource(R.string.remote_control_pin_empty)
                            else stringResource(R.string.remote_control_pin_set),
                        )
                    },
                    onClick = { showPinDialog = true }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.bluetooth),
                    title = { Text(stringResource(R.string.resume_on_bluetooth_connect)) },
                    trailingContent = {
                        Switch(
                            checked = resumeOnBluetoothConnect,
                            onCheckedChange = onResumeOnBluetoothConnectChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (resumeOnBluetoothConnect) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onResumeOnBluetoothConnectChange(!resumeOnBluetoothConnect) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.screenshot),
                    title = { Text(stringResource(R.string.keep_screen_on_when_player_is_expanded)) },
                    trailingContent = {
                        Switch(
                            checked = keepScreenOn,
                            onCheckedChange = onKeepScreenOnChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (keepScreenOn) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onKeepScreenOnChange(!keepScreenOn) }
                )
            )
        )
        Spacer(modifier = Modifier.height(16.dp))
    }

    TopAppBar(
        title = { Text(stringResource(R.string.player_and_audio)) },
        navigationIcon = {
            IconButton(
                onClick = navController::navigateUp,
                onLongClick = navController::backToMain
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = stringResource(R.string.back)
                )
            }
        }
    )

    // M Music v1.10 (#121–#123): PIN del control remoto (4 cifras).
    if (showPinDialog) {
        TextFieldDialog(
            title = { Text(stringResource(R.string.remote_control_pin)) },
            initialTextFieldValue = androidx.compose.ui.text.input.TextFieldValue(remoteControlPin),
            placeholder = { Text("1234") },
            isInputValid = { it.length == 4 && it.all { c -> c.isDigit() } },
            keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword,
            onDone = { onRemoteControlPinChange(it) },
            onDismiss = { showPinDialog = false },
        )
    }
}
