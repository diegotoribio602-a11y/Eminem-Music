/**
 * M Music v1.10 (grupo 8): salud y bienestar.
 *
 * - Protección auditiva: apagada, solo avisar, o avisar y bajar el
 *   volumen. Y el resumen de hoy: cuántos minutos con audífonos.
 * - Sonido ambiente automático según la hora del día.
 * - Modo estudio: 25-5, 50-10 o minutos propios.
 * - Alertas del entorno: con los audífonos, el micrófono avisa de
 *   sonidos muy fuertes. Nada se guarda ni se envía.
 * - Entradas a respiración guiada, brújula, reloj de mesa y
 *   dedicatorias.
 */
package com.diego.mmc.ui.screens.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import com.diego.mmc.R
import com.diego.mmc.constants.AutoAmbientKey
import com.diego.mmc.constants.EnvironmentAlertsKey
import com.diego.mmc.constants.HeadphoneMinutesJsonKey
import com.diego.mmc.constants.HearingProtectionKey
import com.diego.mmc.constants.StudyBreakMinutesKey
import com.diego.mmc.constants.StudyFocusMinutesKey
import com.diego.mmc.constants.StudyModeKey
import com.diego.mmc.ui.component.EnumDialog
import androidx.compose.material3.IconButton
import com.diego.mmc.ui.component.Material3SettingsGroup
import com.diego.mmc.ui.component.Material3SettingsItem
import androidx.compose.material3.TopAppBar
import com.diego.mmc.ui.utils.backToMain
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.get
import com.diego.mmc.utils.rememberPreference
import org.json.JSONObject
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthSettings(navController: NavController) {
    val context = LocalContext.current

    val (hearingProtection, onHearingProtectionChange) = rememberPreference(
        key = HearingProtectionKey,
        defaultValue = "off",
    )
    val (autoAmbient, onAutoAmbientChange) = rememberPreference(
        key = AutoAmbientKey,
        defaultValue = false,
    )
    val (studyMode, onStudyModeChange) = rememberPreference(
        key = StudyModeKey,
        defaultValue = "off",
    )
    val (studyFocus, onStudyFocusChange) = rememberPreference(
        key = StudyFocusMinutesKey,
        defaultValue = 25,
    )
    val (studyBreak, onStudyBreakChange) = rememberPreference(
        key = StudyBreakMinutesKey,
        defaultValue = 5,
    )
    val (environmentAlerts, onEnvironmentAlertsChange) = rememberPreference(
        key = EnvironmentAlertsKey,
        defaultValue = false,
    )

    var showHearingDialog by remember { mutableStateOf(false) }
    var showStudyDialog by remember { mutableStateOf(false) }
    var todayMinutes by remember { mutableIntStateOf(0) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) onEnvironmentAlertsChange(true)
    }

    LaunchedEffect(Unit) {
        val json = context.dataStore.get(HeadphoneMinutesJsonKey, "{}") ?: "{}"
        todayMinutes = runCatching {
            JSONObject(json).optInt(LocalDate.now().toString(), 0)
        }.getOrDefault(0)
    }

    if (showHearingDialog) {
        EnumDialog(
            onDismiss = { showHearingDialog = false },
            onSelect = {
                onHearingProtectionChange(it)
                showHearingDialog = false
            },
            title = stringResource(R.string.hearing_protection),
            current = hearingProtection,
            values = listOf("off", "warn", "warn_lower"),
            valueText = {
                when (it) {
                    "off" -> stringResource(R.string.hearing_protection_off)
                    "warn" -> stringResource(R.string.hearing_protection_warn)
                    else -> stringResource(R.string.hearing_protection_warn_lower)
                }
            },
        )
    }

    if (showStudyDialog) {
        EnumDialog(
            onDismiss = { showStudyDialog = false },
            onSelect = {
                onStudyModeChange(it)
                showStudyDialog = false
            },
            title = stringResource(R.string.study_mode),
            current = studyMode,
            values = listOf("off", "25-5", "50-10", "personalizado"),
            valueText = {
                when (it) {
                    "off" -> stringResource(R.string.hearing_protection_off)
                    "25-5" -> stringResource(R.string.study_preset_25_5)
                    "50-10" -> stringResource(R.string.study_preset_50_10)
                    else -> stringResource(R.string.study_preset_custom)
                }
            },
        )
    }

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.health_wellbeing)) },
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
            title = stringResource(R.string.hearing_protection),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.volume_up),
                    title = { Text(stringResource(R.string.hearing_protection)) },
                    description = { Text(stringResource(R.string.hearing_protection_desc)) },
                    onClick = { showHearingDialog = true },
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.history),
                    title = { Text(stringResource(R.string.headphone_summary)) },
                    description = {
                        Text(stringResource(R.string.headphone_summary_today, todayMinutes))
                    },
                ),
            ),
        )

        Spacer(modifier = Modifier.height(16.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.health_wellbeing),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.graphic_eq),
                    title = { Text(stringResource(R.string.auto_ambient)) },
                    description = { Text(stringResource(R.string.auto_ambient_desc)) },
                    trailingContent = {
                        Switch(checked = autoAmbient, onCheckedChange = onAutoAmbientChange)
                    },
                    onClick = { onAutoAmbientChange(!autoAmbient) },
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.timer),
                    title = { Text(stringResource(R.string.study_mode)) },
                    description = { Text(stringResource(R.string.study_mode_desc)) },
                    onClick = { showStudyDialog = true },
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.mic),
                    title = { Text(stringResource(R.string.environment_alerts)) },
                    description = { Text(stringResource(R.string.environment_alerts_desc)) },
                    trailingContent = {
                        Switch(
                            checked = environmentAlerts,
                            onCheckedChange = { checked ->
                                if (!checked) {
                                    onEnvironmentAlertsChange(false)
                                } else if (ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                ) {
                                    onEnvironmentAlertsChange(true)
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                        )
                    },
                    onClick = {
                        if (environmentAlerts) {
                            onEnvironmentAlertsChange(false)
                        } else if (ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            onEnvironmentAlertsChange(true)
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                ),
            ),
        )

        if (studyMode == "personalizado") {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.study_focus, studyFocus),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
            Slider(
                value = studyFocus.toFloat(),
                onValueChange = { onStudyFocusChange(it.toInt()) },
                valueRange = 5f..120f,
                steps = 22,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
            Text(
                text = stringResource(R.string.study_break, studyBreak),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
            Slider(
                value = studyBreak.toFloat(),
                onValueChange = { onStudyBreakChange(it.toInt()) },
                valueRange = 1f..30f,
                steps = 28,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.health_wellbeing),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.favorite),
                    title = { Text(stringResource(R.string.guided_breathing)) },
                    description = { Text(stringResource(R.string.guided_breathing_desc)) },
                    onClick = { navController.navigate("breathing") },
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.explore_outlined),
                    title = { Text(stringResource(R.string.compass)) },
                    description = { Text(stringResource(R.string.compass_desc)) },
                    onClick = { navController.navigate("compass") },
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.timer),
                    title = { Text(stringResource(R.string.desk_clock)) },
                    description = { Text(stringResource(R.string.desk_clock_desc)) },
                    onClick = { navController.navigate("desk_clock") },
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.mic),
                    title = { Text(stringResource(R.string.dedications)) },
                    description = { Text(stringResource(R.string.dedications_desc)) },
                    onClick = { navController.navigate("dedications") },
                ),
            ),
        )

        Spacer(modifier = Modifier.height(27.dp))
    }
}
