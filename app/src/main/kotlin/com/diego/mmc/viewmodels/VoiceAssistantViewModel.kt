/**
 * M Music v1.10 (#99, #100, #16): asistente por voz.
 *
 * Escucha con el reconocedor de voz de Android (sin nube propia: usa
 * el reconocedor del teléfono, en español de México), entiende la orden
 * con [VoiceCommandParser] y la ejecuta con el reproductor. El
 * resultado se dice en voz alta con el asistente y se muestra en la
 * pantalla, para que Diego sepa qué se entendió y qué se hizo.
 */
package com.diego.mmc.viewmodels

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.diego.mmc.R
import com.diego.mmc.db.entities.PlaylistEntity
import com.diego.mmc.innertube.YouTube
import com.diego.mmc.innertube.models.SongItem
import com.diego.mmc.models.toMediaMetadata
import com.diego.mmc.playback.PlayerConnection
import com.diego.mmc.playback.VoiceCommand
import com.diego.mmc.playback.VoiceCommandParser
import com.diego.mmc.playback.queues.YouTubeQueue
import com.diego.mmc.utils.VoiceAnnouncer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class VoiceAssistantViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: com.diego.mmc.db.MusicDatabase,
) : ViewModel() {
    private val announcer = VoiceAnnouncer(context)

    private val _listening = MutableStateFlow(false)
    val listening = _listening.asStateFlow()

    private val _heardText = MutableStateFlow("")
    val heardText = _heardText.asStateFlow()

    private val _resultText = MutableStateFlow("")
    val resultText = _resultText.asStateFlow()

    private var recognizer: SpeechRecognizer? = null
    private var playerConnection: PlayerConnection? = null

    fun attachPlayerConnection(connection: PlayerConnection) {
        playerConnection = connection
    }

    /** Empieza a escuchar. Llama a [onNoRecognizer] si el teléfono no tiene reconocedor. */
    fun startListening(onNoRecognizer: () -> Unit) {
        if (_listening.value) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onNoRecognizer()
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.let { _heardText.value = it }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onResults(results: Bundle?) {
                _listening.value = false
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                _heardText.value = text
                if (text.isNotBlank()) executeCommand(text)
            }

            override fun onError(error: Int) {
                _listening.value = false
                if (error != SpeechRecognizer.ERROR_CLIENT &&
                    error != SpeechRecognizer.ERROR_NO_MATCH
                ) {
                    Timber.tag(TAG).w("Speech recognition error: $error")
                }
                if (_heardText.value.isBlank()) {
                    _resultText.value = context.getString(R.string.voice_command_not_understood)
                }
            }
        }
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(listener)
                startListening(intent)
            }
            _listening.value = true
            _heardText.value = ""
            _resultText.value = ""
        } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Could not start speech recognition")
            _listening.value = false
            onNoRecognizer()
        }
    }

    fun stopListening() {
        try {
            recognizer?.stopListening()
        } catch (_: Exception) {
        }
        _listening.value = false
    }

    /** Ejecuta una orden ya escrita (también sirve para probar sin hablar). */
    fun executeCommand(text: String) {
        val command = VoiceCommandParser.parse(text)
        viewModelScope.launch {
            val result = runCommand(command)
            _resultText.value = result
            announcer.speak(result)
        }
    }

    private suspend fun runCommand(command: VoiceCommand): String {
        val connection = playerConnection
        return when (command) {
            is VoiceCommand.PlaySong -> {
                val song = YouTube.search(command.query, YouTube.SearchFilter.FILTER_SONG)
                    .getOrNull()?.items?.filterIsInstance<SongItem>()?.firstOrNull()
                if (song == null) {
                    context.getString(R.string.voice_command_not_found, command.query)
                } else {
                    connection?.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
                    context.getString(R.string.voice_command_playing, song.title)
                }
            }
            VoiceCommand.PlaySimilar -> {
                connection?.startRadioSeamlessly()
                context.getString(R.string.voice_command_similar)
            }
            VoiceCommand.Repeat -> {
                val mode = connection?.cycleRepeatMode() ?: 0
                val name = when (mode) {
                    1 -> context.getString(R.string.repeat_one)
                    2 -> context.getString(R.string.repeat_all)
                    else -> context.getString(R.string.repeat_off)
                }
                context.getString(R.string.voice_command_repeat, name)
            }
            VoiceCommand.NextSong -> {
                val windows = connection?.queueWindows?.value.orEmpty()
                val index = connection?.currentMediaItemIndex?.value ?: -1
                val next = windows.getOrNull(index + 1)
                val title = next?.mediaItem?.mediaMetadata?.title?.toString()
                if (title.isNullOrBlank()) {
                    context.getString(R.string.voice_command_no_next)
                } else {
                    context.getString(R.string.voice_command_next_is, title)
                }
            }
            is VoiceCommand.GoToNumber -> {
                val count = connection?.queueWindows?.value?.size ?: 0
                if (command.number in 1..count) {
                    connection?.seekToQueueIndex(command.number - 1)
                    context.getString(R.string.voice_command_go_to, command.number)
                } else {
                    context.getString(R.string.voice_command_number_out_of_range, count)
                }
            }
            is VoiceCommand.SleepTimer -> {
                connection?.startSleepTimer(command.minutes)
                context.getString(R.string.voice_command_timer, command.minutes)
            }
            VoiceCommand.SpeedUp -> {
                val speed = connection?.changeSpeed(0.1f) ?: 1f
                context.getString(R.string.voice_command_speed, speed)
            }
            VoiceCommand.SpeedDown -> {
                val speed = connection?.changeSpeed(-0.1f) ?: 1f
                context.getString(R.string.voice_command_speed, speed)
            }
            VoiceCommand.PitchUp -> {
                val pitch = connection?.changePitch(0.1f) ?: 1f
                context.getString(R.string.voice_command_pitch, pitch)
            }
            VoiceCommand.PitchDown -> {
                val pitch = connection?.changePitch(-0.1f) ?: 1f
                context.getString(R.string.voice_command_pitch, pitch)
            }
            VoiceCommand.DownloadCurrent -> {
                val ok = connection?.downloadCurrentSong() ?: false
                if (ok) context.getString(R.string.voice_command_downloading)
                else context.getString(R.string.voice_command_no_song)
            }
            VoiceCommand.Lyrics -> {
                // La pantalla abre la letra de la canción que suena.
                context.getString(R.string.voice_command_lyrics)
            }
            VoiceCommand.Recognize -> {
                val song = connection?.currentSong?.value
                val title = song?.song?.title
                val artists = song?.artists?.joinToString(", ") { it.name }
                if (title.isNullOrBlank()) {
                    context.getString(R.string.voice_command_no_song)
                } else {
                    context.getString(R.string.voice_command_now_playing, title, artists.orEmpty())
                }
            }
            is VoiceCommand.CreatePlaylist -> {
                database.query {
                    insert(
                        PlaylistEntity(
                            name = command.name,
                            bookmarkedAt = java.time.LocalDateTime.now(),
                            isEditable = true,
                        ),
                    )
                }
                context.getString(R.string.voice_command_playlist_created, command.name)
            }
            is VoiceCommand.RenamePlaylist -> {
                val playlist = runCatching {
                    database.playlists(
                        com.diego.mmc.constants.PlaylistSortType.CREATE_DATE,
                        false,
                    ).first().firstOrNull {
                        it.playlist.name.equals(command.oldName, ignoreCase = true)
                    }
                }.getOrNull()
                if (playlist != null) {
                    database.query { update(playlist.playlist.copy(name = command.newName)) }
                    context.getString(R.string.voice_command_playlist_renamed, command.newName)
                } else {
                    context.getString(R.string.voice_command_playlist_not_found, command.oldName)
                }
            }
            VoiceCommand.Pause -> {
                connection?.pause()
                context.getString(R.string.voice_command_paused)
            }
            VoiceCommand.Resume -> {
                connection?.play()
                context.getString(R.string.voice_command_resumed)
            }
            VoiceCommand.Next -> {
                connection?.seekToNext()
                context.getString(R.string.voice_command_next)
            }
            VoiceCommand.Previous -> {
                connection?.seekToPrevious()
                context.getString(R.string.voice_command_previous)
            }
            VoiceCommand.VolumeUp -> {
                adjustVolume(AudioManager.ADJUST_RAISE)
                context.getString(R.string.voice_command_volume_up)
            }
            VoiceCommand.VolumeDown -> {
                adjustVolume(AudioManager.ADJUST_LOWER)
                context.getString(R.string.voice_command_volume_down)
            }
            VoiceCommand.Unknown -> context.getString(R.string.voice_command_not_understood)
        }
    }

    private fun adjustVolume(direction: Int) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
    }

    override fun onCleared() {
        recognizer?.destroy()
        announcer.shutdown()
        super.onCleared()
    }

    private companion object {
        private const val TAG = "VoiceAssistant"
    }
}
