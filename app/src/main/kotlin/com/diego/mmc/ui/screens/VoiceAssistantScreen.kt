/**
 * M Music v1.10 (#99): asistente por voz.
 *
 * Un botón grande con el micrófono: al tocarlo, la aplicación escucha
 * y ejecuta la orden (poner una canción, parecidas, repetir, qué
 * canción sigue, canción número X, temporizador, más rápido, tono,
 * descarga, letra, crear o renombrar lista…). Lo que se entendió y
 * lo que se hizo se ve en la pantalla y se dice en voz alta. También
 * se puede escribir la orden a mano, sin hablar. Pide el permiso del
 * micrófono la primera vez.
 */
package com.diego.mmc.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.diego.mmc.LocalPlayerConnection
import com.diego.mmc.R
import androidx.compose.material3.TopAppBar
import com.diego.mmc.viewmodels.VoiceAssistantViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceAssistantScreen(
    navController: NavController,
    autoStart: Boolean = false,
    viewModel: VoiceAssistantViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val listening by viewModel.listening.collectAsStateWithLifecycle()
    val heardText by viewModel.heardText.collectAsStateWithLifecycle()
    val resultText by viewModel.resultText.collectAsStateWithLifecycle()
    var typedCommand by remember { mutableStateOf("") }
    var noRecognizer by remember { mutableStateOf(false) }

    LaunchedEffect(playerConnection) {
        viewModel.attachPlayerConnection(playerConnection)
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) viewModel.startListening { noRecognizer = true }
    }

    fun startListening() {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.startListening { noRecognizer = true }
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(autoStart) {
        if (autoStart) startListening()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.voice_orders)) },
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
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = {
                    if (listening) viewModel.stopListening() else startListening()
                },
                modifier = Modifier.size(120.dp),
            ) {
                Icon(
                    painterResource(R.drawable.mic),
                    contentDescription = stringResource(R.string.voice_orders),
                    modifier = Modifier.size(56.dp),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = if (listening) stringResource(R.string.voice_listening)
                else stringResource(R.string.voice_command_hint),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (heardText.isNotBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = heardText,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (resultText.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = resultText,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            if (noRecognizer) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.voice_no_recognizer),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            OutlinedTextField(
                value = typedCommand,
                onValueChange = { typedCommand = it },
                label = { Text(stringResource(R.string.voice_command_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = {
                    if (typedCommand.isNotBlank()) {
                        viewModel.executeCommand(typedCommand)
                        typedCommand = ""
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = typedCommand.isNotBlank(),
            ) {
                Text(stringResource(R.string.voice_command_send))
            }
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.voice_assistant_examples),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
