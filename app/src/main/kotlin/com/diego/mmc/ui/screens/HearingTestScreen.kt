/**
 * M Music v1.10 (#90 prueba de audición, #91 perfil de audición).
 *
 * Prueba de audición sencilla: reproduce tonos puros a 6 frecuencias
 * (250, 500, 1000, 2000, 4000 y 8000 Hz) en cada oído, cada vez más
 * bajitos, y Diego toca "Lo escucho" o "No lo escucho". Al terminar, la
 * aplicación calcula qué frecuencias escucha más bajo y guarda un
 * perfil que sube esas frecuencias al escuchar música, y un balance
 * izquierda/derecha si un oído escucha menos que el otro. El perfil se
 * guarda en HearingProfileKey y el balance en HearingBalanceKey, y el
 * procesador de efectos los aplica al sonido.
 *
 * No es un examen médico: es solo para que la música suene mejor para
 * él. Si nota que escucha mucho menos de un oído, conviene ir al médico.
 */
package com.diego.mmc.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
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
import androidx.navigation.NavController
import com.diego.mmc.R
import com.diego.mmc.constants.HearingBalanceKey
import com.diego.mmc.constants.HearingProfileKey
import androidx.compose.material3.TopAppBar
import com.diego.mmc.utils.TonePlayer
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.safeDataStoreEdit
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.log10

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HearingTestScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val frequencies = listOf(250, 500, 1000, 2000, 4000, 8000)
    // Volúmenes de mayor a menor: se baja hasta que ya no se escucha.
    val volumes = listOf(0.5f, 0.4f, 0.3f, 0.2f, 0.1f)

    var step by remember { mutableStateOf(0) } // índice en la lista de pruebas
    var isPlaying by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf("") }
    // Umbral por (frecuencia, oído): el volumen más bajo que sí se escuchó.
    val thresholds = remember { mutableMapOf<Pair<Int, TonePlayer.Ear>, Float>() }
    // Cuántas veces se ha escuchado el tono en el paso actual.
    val heardAttempts = remember { mutableMapOf<Pair<Int, TonePlayer.Ear>, Int>() }

    // Lista de pruebas: cada frecuencia en cada oído.
    val tests =
        remember {
            frequencies.flatMap { freq ->
                listOf(freq to TonePlayer.Ear.LEFT, freq to TonePlayer.Ear.RIGHT)
            }
        }

    fun playCurrent() {
        if (step >= tests.size) return
        val (freq, ear) = tests[step]
        // Volumen actual: según cuántas veces se ha escuchado en este paso.
        val heardCount = heardAttempts[freq to ear] ?: 0
        val volume = volumes.getOrElse(heardCount) { volumes.last() }
        isPlaying = true
        TonePlayer.playTone(
            frequencyHz = freq,
            durationMs = 1500,
            ear = ear,
            volume = volume,
            scope = scope,
            onFinished = { isPlaying = false },
        )
    }

    fun finishTest() {
        TonePlayer.stop()
        // Umbral por frecuencia: el peor oído (el que necesita más volumen).
        val profile = JSONObject()
        var leftSum = 0f
        var rightSum = 0f
        var leftCount = 0
        var rightCount = 0
        for (freq in frequencies) {
            val leftThreshold = thresholds[freq to TonePlayer.Ear.LEFT] ?: 0.5f
            val rightThreshold = thresholds[freq to TonePlayer.Ear.RIGHT] ?: 0.5f
            leftSum += leftThreshold; leftCount++
            rightSum += rightThreshold; rightCount++
            val worst = maxOf(leftThreshold, rightThreshold)
            // Ganancia: si escucha bien (umbral 0.2 o menos), 0 dB; si
            // necesita 0.5, hasta 9 dB de refuerzo.
            val gainDb = ((worst - 0.2f) * 30f).coerceIn(0f, 12f)
            if (gainDb > 0.5f) profile.put(freq.toString(), gainDb.toDouble())
        }
        val avgLeft = leftSum / leftCount
        val avgRight = rightSum / rightCount
        // Balance: positivo si el oído derecho escucha menos.
        val balance = ((avgRight - avgLeft) / 0.3f).coerceIn(-1f, 1f)
        scope.launch {
            context.safeDataStoreEdit {
                it[HearingProfileKey] = profile.toString()
                it[HearingBalanceKey] = balance
            }
        }
        val boosted = profile.keys().asSequence().toList()
        summary =
            if (boosted.isEmpty() && balance in -0.1f..0.1f) {
                context.getString(R.string.hearing_test_result_good)
            } else {
                context.getString(
                    R.string.hearing_test_result_profile,
                    boosted.joinToString(", ") { "$it Hz" },
                    if (balance > 0.1f) context.getString(R.string.hearing_test_right_weaker)
                    else if (balance < -0.1f) context.getString(R.string.hearing_test_left_weaker)
                    else context.getString(R.string.hearing_test_balanced),
                )
            }
        finished = true
    }

    Column {
        TopAppBar(
            title = { Text(stringResource(R.string.hearing_test)) },
            navigationIcon = {
                IconButton(
                    onClick = {
                        TonePlayer.stop()
                        navController.navigateUp()
                    },
                ) {
                    Icon(
                        painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back),
                    )
                }
            },
        )
        LazyColumn(modifier = Modifier.padding(horizontal = 16.dp)) {
            item {
                if (finished) {
                    Text(text = summary, modifier = Modifier.padding(vertical = 16.dp))
                    Text(
                        text = stringResource(R.string.hearing_test_saved),
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                    Button(
                        onClick = { navController.navigateUp() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.hearing_test_done))
                    }
                } else {
                    Text(
                        text = stringResource(R.string.hearing_test_intro),
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                    val (freq, ear) = tests.getOrElse(step) { 0 to TonePlayer.Ear.BOTH }
                    Text(
                        text = stringResource(
                            R.string.hearing_test_step,
                            step + 1,
                            tests.size,
                            freq,
                            if (ear == TonePlayer.Ear.LEFT) stringResource(R.string.hearing_test_left_ear)
                            else stringResource(R.string.hearing_test_right_ear),
                        ),
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    LinearProgressIndicator(
                        progress = { (step.toFloat() / tests.size).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    )
                    Button(
                        onClick = { playCurrent() },
                        enabled = !isPlaying,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (isPlaying) stringResource(R.string.hearing_test_playing)
                            else stringResource(R.string.hearing_test_play),
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            // Lo escuchó: registrar el volumen actual como
                            // umbral y probar más bajito (o pasar al
                            // siguiente si ya se probó el más bajito).
                            val heardCount = heardAttempts[freq to ear] ?: 0
                            val volume = volumes.getOrElse(heardCount) { volumes.last() }
                            thresholds[freq to ear] = volume
                            heardAttempts[freq to ear] = heardCount + 1
                            TonePlayer.stop()
                            if (heardCount + 1 >= volumes.size) {
                                step++
                                if (step >= tests.size) finishTest()
                            }
                        },
                        enabled = !isPlaying,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.hearing_test_heard))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            // No lo escuchó: el umbral es el volumen
                            // anterior (o el máximo si nunca lo escuchó).
                            TonePlayer.stop()
                            step++
                            if (step >= tests.size) finishTest()
                        },
                        enabled = !isPlaying,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.hearing_test_not_heard))
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(text = stringResource(R.string.hearing_test_note))
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
