package io.github.matguitarist.androidlib.shell

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal

/**
 * Biometric (or device screen lock) prompt. Uses Android's built-in BiometricPrompt
 * (API 30+ supports fingerprint, face unlock, and PIN/pattern/password fallback without extra libraries).
 */
object AppLock {
    private const val AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    private var activeSignal: CancellationSignal? = null

    /** True when the phone runs API 30+ and has biometrics or a screen lock set up. */
    fun canAuthenticate(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val manager = context.getSystemService(BiometricManager::class.java) ?: return false
        return manager.canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    }

    /** Shows the system biometric prompt and runs [onSuccess] only when the person authenticates. */
    fun authenticate(
        context: Context,
        title: CharSequence,
        subtitle: CharSequence? = null,
        onSuccess: () -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        activeSignal?.cancel()
        val signal = CancellationSignal()
        activeSignal = signal
        val builder = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setAllowedAuthenticators(AUTHENTICATORS)
        if (subtitle != null) builder.setSubtitle(subtitle)
        builder.build().authenticate(
            signal,
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (activeSignal === signal) activeSignal = null
                    onSuccess()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (activeSignal === signal) activeSignal = null
                }
            },
        )
    }
}
