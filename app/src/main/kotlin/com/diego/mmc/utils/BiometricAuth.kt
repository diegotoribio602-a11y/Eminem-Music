/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.utils

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.diego.mmc.R

/**
 * M Music v1.9 (#147/#64): autenticación con huella (o PIN del teléfono
 * como alternativa).
 *
 * La huella se pide con BiometricPrompt (BIOMETRIC_STRONG). Si el teléfono
 * no tiene huella enrolada, o el usuario toca "Usar PIN del teléfono", se
 * usa la pantalla de bloqueo del sistema (KeyguardManager): PIN, patrón o
 * contraseña del teléfono. Así no hay que guardar ningún PIN dentro de la
 * aplicación: la verificación la hace el sistema.
 *
 * Uso: `val biometricAuth = rememberBiometricAuth()` y luego
 * `biometricAuth.authenticate(título, subtítulo, onSuccess, onError)`.
 */
class BiometricAuth internal constructor(
    private val activity: FragmentActivity?,
    private val context: Context,
    private val launchKeyguard: (Intent, (Boolean) -> Unit) -> Unit,
) {
    /** ¿Puede el teléfono verificar con huella o con bloqueo de pantalla? */
    fun canAuthenticate(): Boolean {
        if (activity == null) return false
        val biometricOk =
            BiometricManager.from(context).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG,
            ) == BiometricManager.BIOMETRIC_SUCCESS
        if (biometricOk) return true
        val keyguardManager =
            context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return keyguardManager.isDeviceSecure
    }

    /** ¿Tiene el teléfono al menos una huella enrolada? */
    fun hasBiometric(): Boolean =
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG,
        ) == BiometricManager.BIOMETRIC_SUCCESS

    /**
     * Pide la huella (o el PIN del teléfono) y llama a [onSuccess] solo si
     * la verificación fue correcta. [onError] recibe el mensaje de error
     * cuando la verificación falla por un motivo distinto a que el usuario
     * la cancelara (cancelar no es un error: simplemente no se llama a
     * ninguno de los dos).
     */
    fun authenticate(
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val activity = this.activity ?: run {
            onError(context.getString(R.string.app_lock_failed))
            return
        }
        val biometricManager = BiometricManager.from(context)
        if (biometricManager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG,
            ) == BiometricManager.BIOMETRIC_SUCCESS
        ) {
            val prompt = BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(context),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult,
                    ) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(
                        errorCode: Int,
                        errString: CharSequence,
                    ) {
                        when (errorCode) {
                            // El usuario tocó "Usar PIN del teléfono".
                            BiometricPrompt.ERROR_NEGATIVE_BUTTON ->
                                confirmWithDeviceCredential(
                                    title,
                                    subtitle,
                                    onSuccess,
                                    onError,
                                )
                            // Cancelado por el usuario o por el sistema:
                            // no es un error, simplemente no se autentica.
                            BiometricPrompt.ERROR_USER_CANCELED,
                            BiometricPrompt.ERROR_CANCELED,
                            -> Unit
                            else -> onError(errString.toString())
                        }
                    }

                    override fun onAuthenticationFailed() {
                        // Huella no reconocida: el sistema deja reintentar
                        // solo, no hay nada que hacer aquí.
                    }
                },
            )
            val promptInfo =
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setNegativeButtonText(context.getString(R.string.use_phone_pin))
                    .setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG,
                    )
                    .build()
            prompt.authenticate(promptInfo)
        } else {
            // Sin huella enrolada: directamente a la pantalla de bloqueo
            // del sistema (PIN, patrón o contraseña).
            confirmWithDeviceCredential(title, subtitle, onSuccess, onError)
        }
    }

    /**
     * Si [requireAuth] es falso, ejecuta [action] directamente; si es
     * verdad, pide antes la huella (o el PIN del teléfono) y solo ejecuta
     * [action] si la verificación fue correcta. [onAuthError] se llama
     * cuando la verificación falla (no cuando el usuario la cancela).
     */
    fun runWithAuth(
        title: String,
        subtitle: String,
        requireAuth: Boolean,
        onAuthError: () -> Unit,
        action: () -> Unit,
    ) {
        if (!requireAuth) {
            action()
            return
        }
        authenticate(title, subtitle, action) { onAuthError() }
    }

    private fun confirmWithDeviceCredential(
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val keyguardManager =
            context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val intent = keyguardManager.createConfirmDeviceCredentialIntent(title, subtitle)
        if (intent == null) {
            onError(context.getString(R.string.app_lock_no_biometric))
            return
        }
        launchKeyguard(intent) { ok ->
            if (ok) onSuccess() else onError(context.getString(R.string.app_lock_failed))
        }
    }
}

@Composable
fun rememberBiometricAuth(): BiometricAuth {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var pendingKeyguardCallback by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val keyguardLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            pendingKeyguardCallback?.invoke(result.resultCode == Activity.RESULT_OK)
            pendingKeyguardCallback = null
        }
    return remember(activity, keyguardLauncher) {
        BiometricAuth(activity, context) { intent, callback ->
            pendingKeyguardCallback = callback
            keyguardLauncher.launch(intent)
        }
    }
}
