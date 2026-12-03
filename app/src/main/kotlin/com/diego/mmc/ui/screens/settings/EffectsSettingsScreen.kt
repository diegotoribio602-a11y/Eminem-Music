/**
 * M Music v1.10 (efectos de audio #84–#93): pantalla de efectos.
 *
 * Desde aquí Diego enciende y ajusta todos los efectos de sonido:
 * reverberación, excitador, audio 8D (y su juego), sonidos de ambiente,
 * sonidos binaurales, prueba y perfil de audición, visualizador, y el
 * ecualizador por dispositivo. Los ajustes se guardan en DataStore y el
 * servicio los aplica al sonido en cuanto cambian.
 */
package com.diego.mmc.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.diego.mmc.LocalNavController
import com.diego.mmc.R
import com.diego.mmc.constants.AmbientMixKey
import com.diego.mmc.constants.BinauralKey
import com.diego.mmc.constants.EightDKey
import com.diego.mmc.constants.EightDMotionKey
import com.diego.mmc.constants.EqProfilePerDeviceJsonKey
import com.diego.mmc.constants.ExciterKey
import com.diego.mmc.constants.HearingProfileKey
import com.diego.mmc.constants.ReverbKey
import com.diego.mmc.constants.VisualizerKey
import com.diego.mmc.ui.component.EnumDialog
import com.diego.mmc.ui.component.Material3SettingsGroup
import com.diego.mmc.ui.component.Material3SettingsItem
import androidx.compose.material3.TopAppBar
import com.diego.mmc.ui.screens.equalizer.EQViewModel
import com.diego.mmc.utils.AudioDeviceHelper
import com.diego.mmc.utils.TonePlayer
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.rememberPreference
import com.diego.mmc.utils.safeDataStoreEdit
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EffectsSettingsScreen(
    navController: NavController,
    eqViewModel: EQViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localNavController = LocalNavController.current ?: navController

    val (reverb, onReverbChange) = rememberPreference(ReverbKey, defaultValue = "off")
    val (exciter, onExciterChange) = rememberPreference(ExciterKey, defaultValue = false)
    val (eightD, onEightDChange) = rememberPreference(EightDKey, defaultValue = false)
    val (eightDMotion, onEightDMotionChange) = rememberPreference(EightDMotionKey, defaultValue = true)
    val (ambientJson, onAmbientJsonChange) = rememberPreference(AmbientMixKey, defaultValue = "{}")
    val (binaural, onBinauralChange) = rememberPreference(BinauralKey, defaultValue = "off")
    val (visualizer, onVisualizerChange) = rememberPreference(VisualizerKey, defaultValue = false)
    val (hearingProfileJson, _) = rememberPreference(HearingProfileKey, defaultValue = "{}")
    val (eqPerDeviceJson, onEqPerDeviceJsonChange) =
        rememberPreference(EqProfilePerDeviceJsonKey, defaultValue = "{}")

    var showReverbDialog by remember { mutableStateOf(false) }
    var showAmbientDialog by remember { mutableStateOf(false) }
    var showBinauralDialog by remember { mutableStateOf(false) }
    var showEqDeviceDialog by remember { mutableStateOf(false) }

    val ambient =
        runCatching {
            val obj = JSONObject(ambientJson)
            obj.optString("sound", "off") to obj.optDouble("level", 0.15).toFloat()
        }.getOrDefault("off" to 0.15f)
    val (ambientSound, ambientLevel) = ambient

    fun setAmbient(sound: String, level: Float) {
        val obj = JSONObject()
        obj.put("sound", sound)
        obj.put("level", level.toDouble())
        onAmbientJsonChange(obj.toString())
    }

    val eqState by eqViewModel.state.collectAsStateWithLifecycle()
    val currentDevice = AudioDeviceHelper.currentOutputDeviceName(context)
    val deviceProfileId =
        runCatching { JSONObject(eqPerDeviceJson).optString(currentDevice, "") }.getOrDefault("")
    val deviceProfileName =
        eqState.profiles.firstOrNull { it.id == deviceProfileId }?.name
            ?: stringResource(R.string.eq_per_device_none)

    // ---- Juego 8D (#87) ----
    var gameTarget by remember { mutableStateOf<String?>(null) }
    var gameMessage by remember { mutableStateOf("") }
    var gameScore by remember { mutableStateOf(0) }
    var gamePlaying by remember { mutableStateOf(false) }
    val gameOptions = listOf("left", "right", "front", "back")

    fun playGameSound() {
        val target = gameOptions.random()
        gameTarget = target
        gameMessage = ""
        gamePlaying = true
        val (ear, volume) =
            when (target) {
                "left" -> TonePlayer.Ear.LEFT to 0.6f
                "right" -> TonePlayer.Ear.RIGHT to 0.6f
                "front" -> TonePlayer.Ear.BOTH to 0.6f
                else -> TonePlayer.Ear.BOTH to 0.25f // atrás: más bajito
            }
        TonePlayer.playTone(
            frequencyHz = 880,
            durationMs = 1200,
            ear = ear,
            volume = volume,
            scope = scope,
            onFinished = { gamePlaying = false },
        )
    }

    fun answerGame(choice: String) {
        val target = gameTarget ?: return
        if (choice == target) {
            gameScore++
            gameMessage = context.getString(R.string.audio_8d_game_correct)
        } else {
            val targetText =
                when (target) {
                    "left" -> context.getString(R.string.audio_8d_game_left)
                    "right" -> context.getString(R.string.audio_8d_game_right)
                    "front" -> context.getString(R.string.audio_8d_game_front)
                    else -> context.getString(R.string.audio_8d_game_back)
                }
            gameMessage = context.getString(R.string.audio_8d_game_wrong, targetText)
        }
        gameTarget = null
    }

    fun reverbName(value: String): String =
        when (value) {
            "studio" -> context.getString(R.string.reverb_studio)
            "small" -> context.getString(R.string.reverb_small)
            "medium" -> context.getString(R.string.reverb_medium)
            "hall" -> context.getString(R.string.reverb_hall)
            "cathedral" -> context.getString(R.string.reverb_cathedral)
            "tiles" -> context.getString(R.string.reverb_tiles)
            else -> context.getString(R.string.reverb_off)
        }

    fun ambientName(value: String): String =
        when (value) {
            "rain" -> context.getString(R.string.ambient_rain)
            "wind" -> context.getString(R.string.ambient_wind)
            "waves" -> context.getString(R.string.ambient_waves)
            "forest" -> context.getString(R.string.ambient_forest)
            "fire" -> context.getString(R.string.ambient_fire)
            "night" -> context.getString(R.string.ambient_night)
            else -> context.getString(R.string.ambient_off)
        }

    fun binauralName(value: String): String =
        when (value) {
            "relax" -> context.getString(R.string.binaural_relax)
            "focus" -> context.getString(R.string.binaural_focus)
            "sleep" -> context.getString(R.string.binaural_sleep)
            "energy" -> context.getString(R.string.binaural_energy)
            else -> context.getString(R.string.binaural_off)
        }

    Column {
        TopAppBar(
            title = { Text(stringResource(R.string.audio_effects)) },
            navigationIcon = {
                IconButton(onClick = navController::navigateUp) {
                    Icon(
                        painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back),
                    )
                }
            },
        )
        LazyColumn(modifier = Modifier.padding(horizontal = 16.dp)) {
            item {
                Material3SettingsGroup(
                    title = stringResource(R.string.audio_effects),
                    items =
                        listOf(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.graphic_eq),
                                title = { Text(stringResource(R.string.reverb)) },
                                description = { Text(reverbName(reverb)) },
                                onClick = { showReverbDialog = true },
                            ),
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.volume_up),
                                title = { Text(stringResource(R.string.exciter)) },
                                description = { Text(stringResource(R.string.exciter_desc)) },
                                trailingContent = {
                                    Switch(
                                        checked = exciter,
                                        onCheckedChange = onExciterChange,
                                        thumbContent = {
                                            Icon(
                                                painter = painterResource(
                                                    id = if (exciter) R.drawable.check else R.drawable.close
                                                ),
                                                contentDescription = null,
                                                modifier = Modifier.size(SwitchDefaults.IconSize)
                                            )
                                        }
                                    )
                                },
                                onClick = { onExciterChange(!exciter) }
                            ),
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.bluetooth),
                                title = { Text(stringResource(R.string.audio_8d)) },
                                description = { Text(stringResource(R.string.audio_8d_desc)) },
                                trailingContent = {
                                    Switch(
                                        checked = eightD,
                                        onCheckedChange = onEightDChange,
                                        thumbContent = {
                                            Icon(
                                                painter = painterResource(
                                                    id = if (eightD) R.drawable.check else R.drawable.close
                                                ),
                                                contentDescription = null,
                                                modifier = Modifier.size(SwitchDefaults.IconSize)
                                            )
                                        }
                                    )
                                },
                                onClick = { onEightDChange(!eightD) }
                            ),
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.speed),
                                title = { Text(stringResource(R.string.audio_8d_motion)) },
                                description = { Text(stringResource(R.string.audio_8d_motion_desc)) },
                                trailingContent = {
                                    Switch(
                                        checked = eightDMotion,
                                        onCheckedChange = onEightDMotionChange,
                                        thumbContent = {
                                            Icon(
                                                painter = painterResource(
                                                    id = if (eightDMotion) R.drawable.check else R.drawable.close
                                                ),
                                                contentDescription = null,
                                                modifier = Modifier.size(SwitchDefaults.IconSize)
                                            )
                                        }
                                    )
                                },
                                onClick = { onEightDMotionChange(!eightDMotion) }
                            ),
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.cloud),
                                title = { Text(stringResource(R.string.ambient_sounds)) },
                                description = { Text(ambientName(ambientSound)) },
                                onClick = { showAmbientDialog = true },
                            ),
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.music_note),
                                title = { Text(stringResource(R.string.binaural)) },
                                description = { Text(binauralName(binaural)) },
                                onClick = { showBinauralDialog = true },
                            ),
                        ),
                )
                if (ambientSound != "off") {
                    Text(
                        text = stringResource(R.string.ambient_level, (ambientLevel * 100).roundToInt()),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                    Slider(
                        value = ambientLevel,
                        onValueChange = { setAmbient(ambientSound, it) },
                        valueRange = 0.05f..0.5f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))

                // Juego 8D (#87).
                Material3SettingsGroup(
                    title = stringResource(R.string.audio_8d_game),
                    items =
                        listOf(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.bluetooth),
                                title = { Text(stringResource(R.string.audio_8d_game)) },
                                description = { Text(stringResource(R.string.audio_8d_game_desc)) },
                                onClick = { playGameSound() },
                            ),
                        ),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = stringResource(R.string.audio_8d_game_score, gameScore))
                if (gameMessage.isNotEmpty()) {
                    Text(text = gameMessage, modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { playGameSound() },
                    enabled = !gamePlaying,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (gamePlaying) stringResource(R.string.hearing_test_playing)
                        else stringResource(R.string.audio_8d_game_play),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                androidx.compose.foundation.layout.Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { answerGame("left") },
                        enabled = gameTarget != null,
                        modifier = Modifier.weight(1f).padding(end = 4.dp),
                    ) { Text(stringResource(R.string.audio_8d_game_left)) }
                    OutlinedButton(
                        onClick = { answerGame("front") },
                        enabled = gameTarget != null,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    ) { Text(stringResource(R.string.audio_8d_game_front)) }
                    OutlinedButton(
                        onClick = { answerGame("right") },
                        enabled = gameTarget != null,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    ) { Text(stringResource(R.string.audio_8d_game_right)) }
                    OutlinedButton(
                        onClick = { answerGame("back") },
                        enabled = gameTarget != null,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                    ) { Text(stringResource(R.string.audio_8d_game_back)) }
                }
                Spacer(modifier = Modifier.height(16.dp))

                // Audición (#90/#91).
                Material3SettingsGroup(
                    title = stringResource(R.string.hearing_test),
                    items =
                        listOf(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.volume_up),
                                title = { Text(stringResource(R.string.hearing_test)) },
                                description = {
                                    Text(
                                        if (hearingProfileJson.isBlank() || hearingProfileJson == "{}") {
                                            stringResource(R.string.hearing_profile_none)
                                        } else {
                                            stringResource(R.string.hearing_profile_active, hearingProfileJson)
                                        },
                                    )
                                },
                                onClick = { localNavController.navigate("hearing_test") },
                            ),
                        ),
                )
                if (hearingProfileJson.isNotBlank() && hearingProfileJson != "{}") {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                context.safeDataStoreEdit {
                                    it[HearingProfileKey] = "{}"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.hearing_profile_clear))
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))

                // Visualizador (#92).
                Material3SettingsGroup(
                    title = stringResource(R.string.visualizer),
                    items =
                        listOf(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.stats),
                                title = { Text(stringResource(R.string.visualizer)) },
                                description = { Text(stringResource(R.string.visualizer_desc)) },
                                trailingContent = {
                                    Switch(
                                        checked = visualizer,
                                        onCheckedChange = onVisualizerChange,
                                        thumbContent = {
                                            Icon(
                                                painter = painterResource(
                                                    id = if (visualizer) R.drawable.check else R.drawable.close
                                                ),
                                                contentDescription = null,
                                                modifier = Modifier.size(SwitchDefaults.IconSize)
                                            )
                                        }
                                    )
                                },
                                onClick = {
                                    onVisualizerChange(!visualizer)
                                    localNavController.navigate("visualizer")
                                }
                            ),
                        ),
                )
                Spacer(modifier = Modifier.height(16.dp))

                // Ecualizador por dispositivo (#93).
                Material3SettingsGroup(
                    title = stringResource(R.string.eq_per_device),
                    items =
                        listOf(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.bluetooth),
                                title = { Text(stringResource(R.string.eq_per_device)) },
                                description = {
                                    Text(
                                        stringResource(R.string.eq_per_device_current, currentDevice) +
                                            "\n" + deviceProfileName,
                                    )
                                },
                                onClick = { showEqDeviceDialog = true },
                            ),
                        ),
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        if (showReverbDialog) {
            EnumDialog(
                onDismiss = { showReverbDialog = false },
                onSelect = {
                    onReverbChange(it)
                    showReverbDialog = false
                },
                title = stringResource(R.string.reverb),
                current = reverb,
                values = listOf("off", "studio", "small", "medium", "hall", "cathedral", "tiles"),
                valueText = { reverbName(it) },
            )
        }
        if (showAmbientDialog) {
            EnumDialog(
                onDismiss = { showAmbientDialog = false },
                onSelect = {
                    setAmbient(it, ambientLevel)
                    showAmbientDialog = false
                },
                title = stringResource(R.string.ambient_sounds),
                current = ambientSound,
                values = listOf("off", "rain", "wind", "waves", "forest", "fire", "night"),
                valueText = { ambientName(it) },
            )
        }
        if (showBinauralDialog) {
            EnumDialog(
                onDismiss = { showBinauralDialog = false },
                onSelect = {
                    onBinauralChange(it)
                    showBinauralDialog = false
                },
                title = stringResource(R.string.binaural),
                current = binaural,
                values = listOf("off", "relax", "focus", "sleep", "energy"),
                valueText = { binauralName(it) },
            )
        }
        if (showEqDeviceDialog) {
            EnumDialog(
                onDismiss = { showEqDeviceDialog = false },
                onSelect = { profileId ->
                    val obj =
                        runCatching { JSONObject(eqPerDeviceJson) }.getOrElse { JSONObject() }
                    if (profileId == null) {
                        obj.remove(currentDevice)
                    } else {
                        obj.put(currentDevice, profileId)
                    }
                    onEqPerDeviceJsonChange(obj.toString())
                    showEqDeviceDialog = false
                },
                title = stringResource(R.string.eq_per_device_choose),
                current = deviceProfileId.ifEmpty { null },
                values = listOf(null) + eqState.profiles.map { it.id },
                valueText = { id ->
                    if (id == null) stringResource(R.string.eq_per_device_none)
                    else eqState.profiles.firstOrNull { it.id == id }?.name ?: id
                },
            )
        }
    }
}
