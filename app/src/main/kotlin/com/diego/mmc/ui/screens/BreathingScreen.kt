/**
 * M Music v1.10 (grupo 8): respiración guiada.
 *
 * Una voz y una vibración marcan cuándo inspirar, aguantar y soltar.
 * La música respira contigo: sube un poco al inspirar y baja al
 * soltar. Patrones: relajación 4-7-8, cuadrada, tranquila y coherente.
 */
package com.diego.mmc.ui.screens

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.diego.mmc.LocalPlayerConnection
import com.diego.mmc.R
import androidx.compose.material3.TopAppBar
import com.diego.mmc.utils.VoiceAnnouncer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class BreathingPattern(
    val nameRes: Int,
    val phases: List<Pair<Int, Int>>,
)

private val PATTERNS = listOf(
    BreathingPattern(
        R.string.breathing_478,
        listOf(R.string.breathing_in to 4, R.string.breathing_hold to 7, R.string.breathing_out to 8),
    ),
    BreathingPattern(
        R.string.breathing_square,
        listOf(
            R.string.breathing_in to 4,
            R.string.breathing_hold to 4,
            R.string.breathing_out to 4,
            R.string.breathing_hold to 4,
        ),
    ),
    BreathingPattern(
        R.string.breathing_calm,
        listOf(R.string.breathing_in to 4, R.string.breathing_out to 6),
    ),
    BreathingPattern(
        R.string.breathing_coherent,
        listOf(R.string.breathing_in to 5, R.string.breathing_out to 5),
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BreathingScreen(navController: NavController) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val scope = rememberCoroutineScope()
    val announcer = remember { VoiceAnnouncer(context) }
    var selectedPattern by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var phaseText by remember { mutableStateOf("") }
    var secondsLeft by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun vibrateOnce() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                it.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                it.vibrate(200)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        running = false
        phaseText = ""
        playerConnection.setBreathingVolume(1f)
    }

    DisposableEffect(Unit) {
        onDispose {
            job?.cancel()
            playerConnection.setBreathingVolume(1f)
            announcer.shutdown()
        }
    }

    fun start() {
        val pattern = PATTERNS[selectedPattern]
        running = true
        job = scope.launch {
            while (true) {
                for ((phaseRes, seconds) in pattern.phases) {
                    val text = context.getString(phaseRes)
                    phaseText = text
                    vibrateOnce()
                    launch { announcer.speak(text) }
                    playerConnection.setBreathingVolume(
                        if (phaseRes == R.string.breathing_in) 1f else 0.6f,
                    )
                    for (left in seconds downTo 1) {
                        secondsLeft = left
                        delay(1000)
                    }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.guided_breathing)) },
            navigationIcon = {
                IconButton(onClick = navController::navigateUp) {
                    Icon(
                        painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back),
                    )
                }
            },
        )
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(16.dp))
            PATTERNS.forEachIndexed { index, pattern ->
                OutlinedButton(
                    onClick = { if (!running) selectedPattern = index },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    enabled = !running,
                ) {
                    Text(
                        stringResource(pattern.nameRes) +
                            if (selectedPattern == index) " ✓" else "",
                    )
                }
            }
            Spacer(modifier = Modifier.height(32.dp))
            if (phaseText.isNotBlank()) {
                Text(
                    text = phaseText,
                    style = MaterialTheme.typography.displayMedium,
                )
                Text(
                    text = "$secondsLeft",
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(modifier = Modifier.height(32.dp))
            Button(
                onClick = { if (running) stop() else start() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        if (running) R.string.breathing_stop else R.string.breathing_start,
                    ),
                )
            }
        }
    }
}
