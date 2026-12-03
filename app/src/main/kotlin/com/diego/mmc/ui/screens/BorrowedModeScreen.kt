/**
 * M Music v1.10 (#146): modo prestado.
 *
 * Cuando Diego presta el teléfono, esta pantalla es lo único que se ve:
 * la canción que suena y los botones de reproducir, pausar, anterior y
 * siguiente. Nada de listas, ajustes ni biblioteca. Para salir hace
 * falta la huella o el PIN del teléfono (la misma verificación que el
 * bloqueo de la aplicación), así quien tiene el teléfono no puede salir
 * del modo prestado por su cuenta.
 */
package com.diego.mmc.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.diego.mmc.LocalPlayerConnection
import com.diego.mmc.R
import com.diego.mmc.constants.BorrowedModeKey
import androidx.compose.material3.TopAppBar
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.rememberBiometricAuth
import com.diego.mmc.utils.safeDataStoreEdit
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BorrowedModeScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current ?: return
    val currentSong by playerConnection.currentSong.collectAsStateWithLifecycle()
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val biometricAuth = rememberBiometricAuth()
    var authError by remember { mutableStateOf("") }

    fun exitBorrowedMode() {
        biometricAuth.authenticate(
            title = context.getString(R.string.borrowed_mode_exit),
            subtitle = context.getString(R.string.borrowed_mode_desc),
            onSuccess = {
                scope.launch {
                    context.safeDataStoreEdit { it[BorrowedModeKey] = false }
                }
                navController.navigateUp()
            },
            onError = { message -> authError = message },
        )
    }

    // Atrás no sale del modo prestado: pide la huella como el botón.
    BackHandler { exitBorrowedMode() }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.borrowed_mode)) },
            navigationIcon = {
                IconButton(onClick = { exitBorrowedMode() }) {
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
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(R.string.borrowed_mode),
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(modifier = Modifier.height(32.dp))
            Text(
                text = currentSong?.song?.title ?: stringResource(R.string.visualizer_no_song),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = currentSong?.artists?.joinToString(", ") { it.name }.orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(modifier = Modifier.height(32.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { playerConnection.seekToPrevious() },
                    modifier = Modifier.size(64.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.skip_previous),
                        contentDescription = stringResource(R.string.previous),
                        modifier = Modifier.size(48.dp),
                    )
                }
                IconButton(
                    onClick = {
                        if (isPlaying) playerConnection.pause() else playerConnection.play()
                    },
                    modifier = Modifier.size(96.dp),
                ) {
                    Icon(
                        painterResource(
                            if (isPlaying) R.drawable.pause else R.drawable.play,
                        ),
                        contentDescription =
                            if (isPlaying) stringResource(R.string.pause) else stringResource(R.string.play),
                        modifier = Modifier.size(72.dp),
                    )
                }
                IconButton(
                    onClick = { playerConnection.seekToNext() },
                    modifier = Modifier.size(64.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.skip_next),
                        contentDescription = stringResource(R.string.next),
                        modifier = Modifier.size(48.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(48.dp))
            OutlinedButton(
                onClick = { exitBorrowedMode() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.borrowed_mode_exit))
            }
            if (authError.isNotBlank()) {
                Text(
                    text = authError,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}
