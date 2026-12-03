/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.diego.mmc.R
import com.diego.mmc.constants.AppLockKey
import com.diego.mmc.utils.rememberBiometricAuth
import com.diego.mmc.utils.rememberPreference

/**
 * M Music v1.9 (#147): puerta del bloqueo de la aplicación.
 *
 * Si el bloqueo está activado y la aplicación no está desbloqueada en esta
 * sesión, muestra la pantalla de bloqueo en lugar de todo el contenido.
 * Al salir de la aplicación (ir a otra app o apagar la pantalla) se vuelve
 * a bloquear. Si el bloqueo se acaba de activar en esta sesión, el usuario
 * ya está dentro: no se le pide la huella hasta que salga de la aplicación.
 */
@Composable
fun AppLockGate(content: @Composable () -> Unit) {
    val appLockEnabled by rememberPreference(AppLockKey, defaultValue = false)
    var unlocked by remember { mutableStateOf(false) }
    var wasLockEnabled by remember { mutableStateOf(appLockEnabled) }

    LaunchedEffect(appLockEnabled) {
        if (appLockEnabled && !wasLockEnabled) unlocked = true
        wasLockEnabled = appLockEnabled
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) unlocked = false
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (appLockEnabled && !unlocked) {
        AppLockScreen(onUnlocked = { unlocked = true })
    } else {
        content()
    }
}

/**
 * Pantalla de bloqueo: fondo negro, título claro y botón "Desbloquear".
 * La huella se pide sola en cuanto aparece la pantalla; el botón sirve
 * para reintentarlo. No depende del tema de la aplicación: negro con
 * letras blancas se lee igual en modo claro y en modo oscuro.
 */
@Composable
fun AppLockScreen(onUnlocked: () -> Unit) {
    val biometricAuth = rememberBiometricAuth()
    var error by remember { mutableStateOf<String?>(null) }
    val title = stringResource(R.string.app_lock_title)
    val subtitle = stringResource(R.string.app_lock_subtitle)

    fun ask() {
        error = null
        biometricAuth.authenticate(title, subtitle, onUnlocked) { error = it }
    }

    // Pedir la huella en cuanto aparece la pantalla.
    LaunchedEffect(Unit) { ask() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.lock),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(72.dp),
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            error?.let {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = it,
                    color = Color(0xFFFF8A80),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(32.dp))
            Button(
                onClick = { ask() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color.Black,
                ),
            ) {
                Text(text = stringResource(R.string.app_lock_unlock))
            }
        }
    }
}
