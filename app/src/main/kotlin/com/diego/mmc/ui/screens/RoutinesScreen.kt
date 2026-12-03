/**
 * M Music v1.10 (#101–#109): rutinas, lugares y cápsulas del tiempo.
 *
 * Una sola pantalla con tres secciones:
 * - Rutinas: acciones automáticas a una hora y unos días (poner una
 *   lista, decir un mensaje, cambiar el volumen, silencio o abrir una
 *   aplicación). Hay plantillas para empezar rápido.
 * - Lugares: sitios guardados con su lista; al llegar, suena su lista.
 * - Cápsulas del tiempo: mensajes que se abren en el futuro.
 */
package com.diego.mmc.ui.screens

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.diego.mmc.LocalPlayerConnection
import com.diego.mmc.R
import com.diego.mmc.playback.routines.Place
import com.diego.mmc.playback.routines.Routine
import com.diego.mmc.playback.routines.TimeCapsule
import com.diego.mmc.ui.component.EnumDialog
import com.diego.mmc.ui.component.Material3SettingsGroup
import com.diego.mmc.ui.component.Material3SettingsItem
import androidx.compose.material3.TopAppBar
import com.diego.mmc.utils.LocationHelper
import com.diego.mmc.viewmodels.RoutinesViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutinesScreen(
    navController: NavController,
    viewModel: RoutinesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val routines by viewModel.routines.collectAsStateWithLifecycle()
    val places by viewModel.places.collectAsStateWithLifecycle()
    val capsules by viewModel.capsules.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playerConnection = LocalPlayerConnection.current ?: return
    val currentSong by playerConnection.currentSong.collectAsStateWithLifecycle()

    var showRoutineDialog by remember { mutableStateOf(false) }
    var editingRoutine by remember { mutableStateOf<Routine?>(null) }
    var showPlaceDialog by remember { mutableStateOf(false) }
    var showCapsuleDialog by remember { mutableStateOf(false) }

    fun actionName(action: String): String =
        when (action) {
            "speak" -> context.getString(R.string.routine_action_speak)
            "volume" -> context.getString(R.string.routine_action_volume)
            "silence" -> context.getString(R.string.routine_action_silence)
            "open_app" -> context.getString(R.string.routine_action_open_app)
            else -> context.getString(R.string.routine_action_play_playlist)
        }

    fun daysText(days: Set<Int>): String {
        if (days.isEmpty()) return context.getString(R.string.routine_every_day)
        val names =
            listOf(
                context.getString(R.string.day_monday),
                context.getString(R.string.day_tuesday),
                context.getString(R.string.day_wednesday),
                context.getString(R.string.day_thursday),
                context.getString(R.string.day_friday),
                context.getString(R.string.day_saturday),
                context.getString(R.string.day_sunday),
            )
        return days.sorted().joinToString(", ") { names[it - 1] }
    }

    Column {
        TopAppBar(
            title = { Text(stringResource(R.string.routines)) },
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
                // ---- Rutinas ----
                Text(
                    text = stringResource(R.string.routines),
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(
                    text = stringResource(R.string.routines_desc),
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                // Plantillas.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            viewModel.saveRoutines(
                                routines + Routine(
                                    name = context.getString(R.string.routine_template_morning),
                                    hour = 7, minute = 0,
                                    days = setOf(1, 2, 3, 4, 5),
                                    action = "play_playlist",
                                ),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.routine_template_morning)) }
                    OutlinedButton(
                        onClick = {
                            viewModel.saveRoutines(
                                routines + Routine(
                                    name = context.getString(R.string.routine_template_sleep),
                                    hour = 23, minute = 0,
                                    action = "silence",
                                ),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.routine_template_sleep)) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            viewModel.saveRoutines(
                                routines + Routine(
                                    name = context.getString(R.string.routine_template_rest),
                                    hour = 15, minute = 0,
                                    action = "volume", volume = 30,
                                ),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.routine_template_rest)) }
                    OutlinedButton(
                        onClick = {
                            viewModel.saveRoutines(
                                routines + Routine(
                                    name = context.getString(R.string.routine_template_blank),
                                    hour = 8, minute = 0,
                                    action = "play_playlist",
                                ),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.routine_template_blank)) }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            items(routines, key = { it.id }) { routine ->
                Material3SettingsItem(
                    icon = painterResource(R.drawable.timer),
                    title = { Text(routine.name) },
                    description = {
                        Text(
                            "%02d:%02d — ${daysText(routine.days)}\n${actionName(routine.action)}" +
                                (routine.playlistName.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""),
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = routine.enabled,
                            onCheckedChange = { enabled ->
                                viewModel.saveRoutines(
                                    routines.map { if (it.id == routine.id) it.copy(enabled = enabled) else it },
                                )
                            },
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (routine.enabled) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = {
                        editingRoutine = routine
                        showRoutineDialog = true
                    },
                )
            }
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        editingRoutine = null
                        showRoutineDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.routine_add)) }
                Spacer(modifier = Modifier.height(24.dp))

                // ---- Lugares ----
                Text(
                    text = stringResource(R.string.places),
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(
                    text = stringResource(R.string.places_desc),
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            items(places, key = { it.id }) { place ->
                Material3SettingsItem(
                    icon = painterResource(R.drawable.ic_push_pin),
                    title = { Text(place.name) },
                    description = {
                        Text(
                            "${place.playlistName} — ${place.radiusMeters} m",
                        )
                    },
                    onClick = { viewModel.deletePlace(place.id) },
                )
            }
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { showPlaceDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.place_add)) }
                Spacer(modifier = Modifier.height(24.dp))

                // ---- Cápsulas ----
                Text(
                    text = stringResource(R.string.time_capsules),
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(
                    text = stringResource(R.string.time_capsules_desc),
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            items(capsules, key = { it.id }) { capsule ->
                val dateText =
                    SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                        .format(Date(capsule.openAtMillis))
                Material3SettingsItem(
                    icon = painterResource(R.drawable.timer),
                    title = { Text(capsule.message) },
                    description = {
                        Text(
                            stringResource(R.string.capsule_open_date, dateText) +
                                (if (capsule.songTitle.isNotBlank()) "\n${capsule.songTitle}" else "") +
                                (if (capsule.opened) "\n${stringResource(R.string.capsule_opened)}" else ""),
                        )
                    },
                    onClick = { viewModel.deleteCapsule(capsule.id) },
                )
            }
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { showCapsuleDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.capsule_add)) }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showRoutineDialog) {
        RoutineEditorDialog(
            existing = editingRoutine,
            playlists = playlists.map { it.playlist.id to it.playlist.name },
            onDismiss = { showRoutineDialog = false },
            onSave = { routine ->
                val updated =
                    if (editingRoutine != null) {
                        routines.map { if (it.id == routine.id) routine else it }
                    } else {
                        routines + routine
                    }
                viewModel.saveRoutines(updated)
                showRoutineDialog = false
            },
            onDelete = {
                editingRoutine?.let { viewModel.deleteRoutine(it.id) }
                showRoutineDialog = false
            },
        )
    }

    if (showPlaceDialog) {
        PlaceEditorDialog(
            playlists = playlists.map { it.playlist.id to it.playlist.name },
            onDismiss = { showPlaceDialog = false },
            onSave = { place ->
                viewModel.savePlaces(places + place)
                showPlaceDialog = false
            },
        )
    }

    if (showCapsuleDialog) {
        CapsuleEditorDialog(
            currentSongId = currentSong?.song?.id,
            currentSongTitle = currentSong?.song?.title,
            onDismiss = { showCapsuleDialog = false },
            onSave = { capsule ->
                viewModel.saveCapsules(capsules + capsule)
                showCapsuleDialog = false
            },
        )
    }
}

@Composable
private fun RoutineEditorDialog(
    existing: Routine?,
    playlists: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSave: (Routine) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var hour by remember { mutableStateOf((existing?.hour ?: 7).toString()) }
    var minute by remember { mutableStateOf((existing?.minute ?: 0).toString()) }
    var days by remember { mutableStateOf(existing?.days ?: emptySet()) }
    var action by remember { mutableStateOf(existing?.action ?: "play_playlist") }
    var playlistId by remember { mutableStateOf(existing?.playlistId ?: "") }
    var message by remember { mutableStateOf(existing?.message ?: "") }
    var volume by remember { mutableStateOf(existing?.volume ?: 50) }
    var packageName by remember { mutableStateOf(existing?.packageName ?: "") }
    var showActionDialog by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var showAppDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val dayNames =
        listOf(
            stringResource(R.string.day_monday),
            stringResource(R.string.day_tuesday),
            stringResource(R.string.day_wednesday),
            stringResource(R.string.day_thursday),
            stringResource(R.string.day_friday),
            stringResource(R.string.day_saturday),
            stringResource(R.string.day_sunday),
        )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.routine_add)) },
        text = {
            Column {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.routine_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = hour,
                        onValueChange = { hour = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text(stringResource(R.string.routine_hour)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    TextField(
                        value = minute,
                        onValueChange = { minute = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text(stringResource(R.string.routine_minute)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = stringResource(R.string.routine_days))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (day in 1..7) {
                        FilterChip(
                            selected = day in days,
                            onClick = {
                                days = if (day in days) days - day else days + day
                            },
                            label = { Text(dayNames[day - 1].take(2)) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showActionDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when (action) {
                            "speak" -> stringResource(R.string.routine_action_speak)
                            "volume" -> stringResource(R.string.routine_action_volume)
                            "silence" -> stringResource(R.string.routine_action_silence)
                            "open_app" -> stringResource(R.string.routine_action_open_app)
                            else -> stringResource(R.string.routine_action_play_playlist)
                        },
                    )
                }
                if (action == "play_playlist") {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showPlaylistDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            playlists.firstOrNull { it.first == playlistId }?.second
                                ?: stringResource(R.string.routine_choose_playlist),
                        )
                    }
                }
                if (action == "speak") {
                    Spacer(modifier = Modifier.height(8.dp))
                    TextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text(stringResource(R.string.routine_message)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (action == "volume") {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = stringResource(R.string.routine_volume_value, volume))
                    Slider(
                        value = volume.toFloat(),
                        onValueChange = { volume = it.roundToInt() },
                        valueRange = 0f..100f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (action == "open_app") {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showAppDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            packageName.ifBlank { stringResource(R.string.routine_choose_app) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val h = hour.toIntOrNull()?.coerceIn(0, 23) ?: 7
                    val m = minute.toIntOrNull()?.coerceIn(0, 59) ?: 0
                    onSave(
                        Routine(
                            id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                            name = name.ifBlank { "Rutina" },
                            hour = h, minute = m, days = days, action = action,
                            playlistId = playlistId,
                            playlistName = playlists.firstOrNull { it.first == playlistId }?.second ?: "",
                            message = message, volume = volume, packageName = packageName,
                        ),
                    )
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (existing != null) {
                    TextButton(onClick = onDelete) { Text(stringResource(R.string.delete)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )

    if (showActionDialog) {
        EnumDialog(
            onDismiss = { showActionDialog = false },
            onSelect = {
                action = it
                showActionDialog = false
            },
            title = stringResource(R.string.routine_action),
            current = action,
            values = listOf("play_playlist", "speak", "volume", "silence", "open_app"),
            valueText = {
                when (it) {
                    "speak" -> context.getString(R.string.routine_action_speak)
                    "volume" -> context.getString(R.string.routine_action_volume)
                    "silence" -> context.getString(R.string.routine_action_silence)
                    "open_app" -> context.getString(R.string.routine_action_open_app)
                    else -> context.getString(R.string.routine_action_play_playlist)
                }
            },
        )
    }
    if (showPlaylistDialog) {
        EnumDialog(
            onDismiss = { showPlaylistDialog = false },
            onSelect = {
                playlistId = it
                showPlaylistDialog = false
            },
            title = stringResource(R.string.routine_choose_playlist),
            current = playlistId,
            values = playlists.map { it.first },
            valueText = { id -> playlists.firstOrNull { it.first == id }?.second ?: id },
        )
    }
    if (showAppDialog) {
        AppPickerDialog(
            onDismiss = { showAppDialog = false },
            onSelect = {
                packageName = it
                showAppDialog = false
            },
        )
    }
}

@Composable
private fun AppPickerDialog(
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    LaunchedEffect(Unit) {
        val pm = context.packageManager
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN, null).apply {
            addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        }
        apps =
            pm.queryIntentActivities(intent, 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .distinctBy { it.first }
                .sortedBy { it.second }
    }
    EnumDialog(
        onDismiss = onDismiss,
        onSelect = onSelect,
        title = stringResource(R.string.routine_choose_app),
        current = "",
        values = apps.map { it.first },
        valueText = { pkg -> apps.firstOrNull { it.first == pkg }?.second ?: pkg },
    )
}

@Composable
private fun PlaceEditorDialog(
    playlists: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSave: (Place) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var radius by remember { mutableStateOf(200) }
    var playlistId by remember { mutableStateOf("") }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var locationStatus by remember { mutableStateOf(context.getString(R.string.place_location_pending)) }
    var location by remember { mutableStateOf<android.location.Location?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.place_add)) },
        text = {
            Column {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.place_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = stringResource(R.string.place_radius, radius))
                Slider(
                    value = radius.toFloat(),
                    onValueChange = { radius = it.roundToInt() },
                    valueRange = 50f..1000f,
                    steps = 18,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showPlaylistDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        playlists.firstOrNull { it.first == playlistId }?.second
                            ?: stringResource(R.string.routine_choose_playlist),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            locationStatus = context.getString(R.string.place_location_searching)
                            val loc = LocationHelper.currentLocation(context)
                            location = loc
                            locationStatus =
                                if (loc != null) context.getString(R.string.place_location_found)
                                else context.getString(R.string.place_location_failed)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.place_use_my_location)) }
                Text(text = locationStatus, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val loc = location ?: return@Button
                    onSave(
                        Place(
                            name = name.ifBlank { "Lugar" },
                            latitude = loc.latitude,
                            longitude = loc.longitude,
                            radiusMeters = radius,
                            playlistId = playlistId,
                            playlistName = playlists.firstOrNull { it.first == playlistId }?.second ?: "",
                        ),
                    )
                },
                enabled = location != null,
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
    if (showPlaylistDialog) {
        EnumDialog(
            onDismiss = { showPlaylistDialog = false },
            onSelect = {
                playlistId = it
                showPlaylistDialog = false
            },
            title = stringResource(R.string.routine_choose_playlist),
            current = playlistId,
            values = playlists.map { it.first },
            valueText = { id -> playlists.firstOrNull { it.first == id }?.second ?: id },
        )
    }
}

@Composable
private fun CapsuleEditorDialog(
    currentSongId: String?,
    currentSongTitle: String?,
    onDismiss: () -> Unit,
    onSave: (TimeCapsule) -> Unit,
) {
    var message by remember { mutableStateOf("") }
    var months by remember { mutableStateOf(1) }
    var includeSong by remember { mutableStateOf(false) }
    var showWhenDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    fun monthsText(m: Int): String =
        when (m) {
            1 -> context.getString(R.string.capsule_1_month)
            3 -> context.getString(R.string.capsule_3_months)
            6 -> context.getString(R.string.capsule_6_months)
            12 -> context.getString(R.string.capsule_1_year)
            else -> context.getString(R.string.capsule_5_years)
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.capsule_add)) },
        text = {
            Column {
                TextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text(stringResource(R.string.capsule_message)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showWhenDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(monthsText(months)) }
                if (currentSongTitle != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Switch(
                            checked = includeSong,
                            onCheckedChange = { includeSong = it },
                        )
                        Text(
                            text = stringResource(R.string.capsule_include_song),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    if (includeSong) {
                        Text(text = currentSongTitle, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cal = Calendar.getInstance()
                    cal.add(Calendar.MONTH, months)
                    onSave(
                        TimeCapsule(
                            message = message.ifBlank { "Cápsula" },
                            openAtMillis = cal.timeInMillis,
                            songId = if (includeSong) currentSongId ?: "" else "",
                            songTitle = if (includeSong) currentSongTitle ?: "" else "",
                        ),
                    )
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
    if (showWhenDialog) {
        EnumDialog(
            onDismiss = { showWhenDialog = false },
            onSelect = {
                months = it
                showWhenDialog = false
            },
            title = stringResource(R.string.capsule_when),
            current = months,
            values = listOf(1, 3, 6, 12, 60),
            valueText = { monthsText(it) },
        )
    }
}
