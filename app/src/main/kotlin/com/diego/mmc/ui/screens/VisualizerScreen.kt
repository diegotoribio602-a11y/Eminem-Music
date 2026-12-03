/**
 * M Music v1.10 (#92): visualizador.
 *
 * Dibuja en tiempo real las 32 bandas de frecuencias de lo que suena
 * (graves a la izquierda, agudos a la derecha). El procesador de efectos
 * calcula el espectro mientras suena la música y lo publica en
 * VisualizerData; esta pantalla solo lo dibuja. Si no suena nada, las
 * barras se quedan abajo.
 */
package com.diego.mmc.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.diego.mmc.LocalPlayerConnection
import com.diego.mmc.R
import com.diego.mmc.constants.VisualizerKey
import com.diego.mmc.eq.audio.VisualizerData
import androidx.compose.material3.TopAppBar
import com.diego.mmc.utils.rememberPreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisualizerScreen(navController: NavController) {
    val spectrum by VisualizerData.spectrum.collectAsStateWithLifecycle()
    val (visualizerEnabled, onVisualizerEnabledChange) =
        rememberPreference(VisualizerKey, defaultValue = false)
    val playerConnection = LocalPlayerConnection.current ?: return
    val currentSong by playerConnection.currentSong.collectAsStateWithLifecycle()
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()

    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.visualizer)) },
            navigationIcon = {
                IconButton(onClick = navController::navigateUp) {
                    Icon(
                        painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back),
                    )
                }
            },
        )
        Text(
            text = currentSong?.song?.title ?: stringResource(R.string.visualizer_no_song),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Text(
            text =
                if (isPlaying) stringResource(R.string.visualizer_playing)
                else stringResource(R.string.visualizer_paused),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Canvas(
            modifier = Modifier.fillMaxWidth().height(240.dp).padding(horizontal = 16.dp),
        ) {
            val barCount = spectrum.size
            val gap = 4.dp.toPx()
            val barWidth = (size.width - gap * (barCount - 1)) / barCount
            for (i in spectrum.indices) {
                val x = i * (barWidth + gap)
                val magnitude = spectrum[i].coerceIn(0f, 1f)
                val barHeight = (magnitude * size.height).coerceAtLeast(4.dp.toPx())
                // Fondo de la barra (pista).
                drawRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, size.height),
                )
                // Barra desde abajo.
                drawRect(
                    color = barColor,
                    topLeft = Offset(x, size.height - barHeight),
                    size = Size(barWidth, barHeight),
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.visualizer_desc),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (!visualizerEnabled) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.visualizer_enable_hint),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            androidx.compose.material3.Button(
                onClick = { onVisualizerEnabledChange(true) },
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                Text(stringResource(R.string.visualizer_enable))
            }
        }
    }
}
