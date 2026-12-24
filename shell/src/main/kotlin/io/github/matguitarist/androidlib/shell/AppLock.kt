package io.github.matguitarist.androidlib.shell

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import androidx.annotation.RequiresPermission

/**
 * Biometric (or device screen lock) prompt. Uses Android's built-in BiometricPrompt
 * (API 30+ supports fingerprint, face unlock, and PIN/pattern/password fallback without extra libraries).
 *
 * The app's manifest declares `android.permission.USE_BIOMETRIC`; the library doesn't, so apps that use
 * the rest of `:shell` don't ask for it.
 */
object AppLock {
    /** [authenticate]'s error code when this phone can't ask: before Android 11. */
    const val ERROR_UNSUPPORTED = -1

    @SuppressLint("InlinedApi") // plain numbers, only used from API 30
    private const val AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    private var activeSignal: CancellationSignal? = null
    private var answeredAt = Long.MIN_VALUE

    /** True when the phone runs API 30+ and has biometrics or a screen lock set up. */
    @RequiresPermission(Manifest.permission.USE_BIOMETRIC)
    fun canAuthenticate(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val manager = context.getSystemService(BiometricManager::class.java) ?: return false
        return manager.canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    }

    /** Shows the system biometric prompt and runs [onSuccess] only when the person authenticates. */
    @RequiresPermission(Manifest.permission.USE_BIOMETRIC)
    fun authenticate(
        context: Context,
        title: CharSequence,
        subtitle: CharSequence? = null,
        onSuccess: () -> Unit,
    ) = authenticate(context, title, subtitle, onError = { _, _ -> }, onSuccess = onSuccess)

    /**
     * Same, and tells [onError] when the prompt closes without an unlock (a `BiometricPrompt.BIOMETRIC_ERROR_*` code
     * and Android's own words for it, or [ERROR_UNSUPPORTED]), so a lock screen can offer to try again.
     * A prompt replaced by a newer call says nothing.
     */
    @RequiresPermission(Manifest.permission.USE_BIOMETRIC)
    fun authenticate(
        context: Context,
        title: CharSequence,
        subtitle: CharSequence?,
        onError: (code: Int, message: CharSequence) -> Unit,
        onSuccess: () -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onError(ERROR_UNSUPPORTED, "")
            return
        }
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
                    finish(signal)
                    onSuccess()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (finish(signal)) onError(errorCode, errString)
                }
            },
        )
    }

    /**
     * True while the prompt shows and for [graceMs] after its answer. Typing a PIN leaves the app for a moment;
     * an app that locks in onStop checks this so coming back from its own prompt doesn't lock it again.
     */
    fun isOwnPrompt(graceMs: Long = 2_000): Boolean =
        activeSignal != null || (answeredAt != Long.MIN_VALUE && SystemClock.elapsedRealtime() - answeredAt < graceMs)

    /** Keeps [activity] out of screenshots and the recent apps' previews while [hidden]. */
    fun hideContent(activity: Activity, hidden: Boolean) {
        if (hidden) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /** False when a newer prompt has already taken [signal]'s place. */
    private fun finish(signal: CancellationSignal): Boolean {
        if (activeSignal !== signal) return false
        activeSignal = null
        answeredAt = SystemClock.elapsedRealtime()
        return true
    }
}
