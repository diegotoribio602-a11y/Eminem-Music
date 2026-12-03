/**
 * M Music v1.10 (grupo 7): ajustes del asistente por voz.
 *
 * - Órdenes por voz (#99): interruptor general.
 * - Asistente sin abrir la aplicación (#100): explica que el mosaico
 *   de ajustes rápidos abre el asistente y empieza a escuchar.
 * - Una voz distinta por dispositivo (#96): elige la voz del motor
 *   para el dispositivo que suena ahora (coche, camión, altavoz…), o
 *   déjala en la voz general.
 * - Bajar la música cuando habla el asistente (#16).
 * - Voz del asistente: una voz concreta del motor de voz.
 */
package com.diego.mmc.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.navigation.NavController
import com.diego.mmc.LocalPlayerAwareWindowInsets
import com.diego.mmc.R
import com.diego.mmc.constants.AssistantVoiceKey
import com.diego.mmc.constants.AssistantVoicePerDeviceJsonKey
import com.diego.mmc.constants.DuckMusicOnAssistantKey
import com.diego.mmc.constants.VoiceOrdersKey
import com.diego.mmc.ui.component.EnumDialog
import androidx.compose.material3.IconButton
import com.diego.mmc.ui.component.Material3SettingsGroup
import com.diego.mmc.ui.component.Material3SettingsItem
import androidx.compose.material3.TopAppBar
import com.diego.mmc.ui.utils.backToMain
import com.diego.mmc.utils.AudioDeviceHelper
import com.diego.mmc.utils.VoiceAnnouncer
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.get
import com.diego.mmc.utils.rememberPreference
import com.diego.mmc.utils.safeDataStoreEdit
import kotlinx.coroutines.launch
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantSettings(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val voiceAnnouncer = remember { VoiceAnnouncer(context) }
    var voices by remember { mutableStateOf<List<android.speech.tts.Voice>>(emptyList()) }
    var showVoiceDialog by remember { mutableStateOf(false) }
    var showDeviceVoiceDialog by remember { mutableStateOf(false) }
    var deviceVoiceMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    val (voiceOrders, onVoiceOrdersChange) = rememberPreference(
        key = VoiceOrdersKey,
        defaultValue = true,
    )
    val (duckMusic, onDuckMusicChange) = rememberPreference(
        key = DuckMusicOnAssistantKey,
        defaultValue = true,
    )
    val (assistantVoice, onAssistantVoiceChange) = rememberPreference(
        key = AssistantVoiceKey,
        defaultValue = "",
    )

    LaunchedEffect(Unit) {
        voices = voiceAnnouncer.availableVoices()
        val json = context.dataStore.get(AssistantVoicePerDeviceJsonKey, "{}") ?: "{}"
        deviceVoiceMap = runCatching {
            val obj = JSONObject(json)
            val map = mutableMapOf<String, String>()
            obj.keys().forEach { key -> map[key] = obj.optString(key) }
            map
        }.getOrDefault(emptyMap())
    }

    DisposableEffect(Unit) {
        onDispose { voiceAnnouncer.shutdown() }
    }

    val currentDevice = AudioDeviceHelper.currentOutputDeviceName(context)
    val currentDeviceVoice = currentDevice?.let { deviceVoiceMap[it] }.orEmpty()

    fun saveDeviceVoiceMap(map: Map<String, String>) {
        deviceVoiceMap = map
        scope.launch {
            context.safeDataStoreEdit {
                it[AssistantVoicePerDeviceJsonKey] = JSONObject(map as Map<*, *>).toString()
            }
        }
    }

    if (showVoiceDialog) {
        EnumDialog(
            onDismiss = { showVoiceDialog = false },
            onSelect = {
                onAssistantVoiceChange(it)
                showVoiceDialog = false
            },
            title = stringResource(R.string.assistant_voice),
            current = assistantVoice,
            values = listOf("") + voices.map { it.name },
            valueText = { voiceName ->
                if (voiceName.isBlank()) stringResource(R.string.assistant_voice_default)
                else voiceName
            },
        )
    }

    if (showDeviceVoiceDialog && currentDevice != null) {
        EnumDialog(
            onDismiss = { showDeviceVoiceDialog = false },
            onSelect = { voiceName ->
                val map = deviceVoiceMap.toMutableMap()
                if (voiceName.isBlank()) map.remove(currentDevice) else map[currentDevice] = voiceName
                saveDeviceVoiceMap(map)
                showDeviceVoiceDialog = false
            },
            title = stringResource(R.string.voice_per_device),
            current = currentDeviceVoice,
            values = listOf("") + voices.map { it.name },
            valueText = { voiceName ->
                if (voiceName.isBlank()) stringResource(R.string.assistant_voice_default)
                else voiceName
            },
        )
    }

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.voice_orders)) },
            navigationIcon = {
                IconButton(onClick = navController::backToMain) {
                    Icon(
                        painterResource(R.drawable.arrow_back),
                        contentDescription = null,
                    )
                }
            },
        )

        Material3SettingsGroup(
            title = stringResource(R.string.voice_orders),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.mic),
                    title = { Text(stringResource(R.string.voice_orders)) },
                    description = { Text(stringResource(R.string.voice_orders_desc)) },
                    trailingContent = {
                        Switch(checked = voiceOrders, onCheckedChange = onVoiceOrdersChange)
                    },
                    onClick = { onVoiceOrdersChange(!voiceOrders) },
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.mic),
                    title = { Text(stringResource(R.string.voice_assistant_anywhere)) },
                    description = { Text(stringResource(R.string.voice_assistant_anywhere_desc)) },
                    onClick = { navController.navigate("voice_assistant") },
                ),
            ),
        )

        Spacer(modifier = Modifier.height(16.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.assistant_voice),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.mic),
                    title = { Text(stringResource(R.string.assistant_voice)) },
                    description = {
                        Text(
                            assistantVoice.ifBlank {
                                stringResource(R.string.assistant_voice_default)
                            },
                        )
                    },
                    onClick = { showVoiceDialog = true },
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.cast),
                    title = { Text(stringResource(R.string.voice_per_device)) },
                    description = {
                        Text(
                            if (currentDevice == null) {
                                stringResource(R.string.voice_per_device_no_device)
                            } else if (currentDeviceVoice.isBlank()) {
                                stringResource(
                                    R.string.voice_per_device_current,
                                    currentDevice,
                                    stringResource(R.string.assistant_voice_default),
                                )
                            } else {
                                stringResource(
                                    R.string.voice_per_device_current,
                                    currentDevice,
                                    currentDeviceVoice,
                                )
                            },
                        )
                    },
                    onClick = {
                        if (currentDevice != null) showDeviceVoiceDialog = true
                    },
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.volume_down),
                    title = { Text(stringResource(R.string.duck_music_on_assistant)) },
                    description = { Text(stringResource(R.string.duck_music_on_assistant_desc)) },
                    trailingContent = {
                        Switch(checked = duckMusic, onCheckedChange = onDuckMusicChange)
                    },
                    onClick = { onDuckMusicChange(!duckMusic) },
                ),
            ),
        )

        Spacer(modifier = Modifier.height(27.dp))

        Text(
            text = stringResource(R.string.voice_assistant_examples),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 18.dp),
        )
        Spacer(modifier = Modifier.height(27.dp))
    }
}
