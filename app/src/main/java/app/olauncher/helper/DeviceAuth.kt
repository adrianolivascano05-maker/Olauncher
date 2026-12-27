package app.olauncher.helper

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.RequiresApi
import app.olauncher.R

/**
 * The phone's own lock (fingerprint, face, PIN, pattern or password) asked before something
 * opens. Android checks it; the launcher never sees or keeps any of it.
 */
object DeviceAuth {

    const val REQUEST_CONFIRM = 1301

    private var pending: (() -> Unit)? = null

    /** True when the phone has a screen lock, so there is something to ask for. */
    fun isAvailable(context: Context): Boolean =
        (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceSecure == true

    /**
     * Asks for the phone's lock, then runs [onSuccess]. Without a screen lock on the phone it
     * runs [onSuccess] at once. A cancel or a failure runs nothing.
     */
    fun authenticate(activity: Activity, title: String, onSuccess: () -> Unit) {
        if (!isAvailable(activity)) {
            onSuccess()
            return
        }
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> prompt(activity, title, onSuccess) {
                setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            }

            // Android 9's prompt has no PIN fallback: the lock screen below asks for either
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> prompt(activity, title, onSuccess) {
                @Suppress("DEPRECATION")
                setDeviceCredentialAllowed(true)
            }

            else -> {
                val keyguard = activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                @Suppress("DEPRECATION")
                val intent: Intent? = keyguard.createConfirmDeviceCredentialIntent(title, null)
                if (intent == null) {
                    onSuccess()
                    return
                }
                pending = onSuccess
                @Suppress("DEPRECATION")
                activity.startActivityForResult(intent, REQUEST_CONFIRM)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun prompt(activity: Activity, title: String, onSuccess: () -> Unit, setUp: BiometricPrompt.Builder.() -> Unit) {
        try {
            BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(activity.getString(R.string.auth_subtitle))
                .apply(setUp)
                .build()
                .authenticate(CancellationSignal(), activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onSuccess()
                })
        } catch (e: Exception) {
            e.printStackTrace()
            activity.showToast(activity.getString(R.string.auth_failed))
        }
    }

    /** From MainActivity: true when the result was the lock screen asked for here. */
    fun onActivityResult(requestCode: Int, resultCode: Int): Boolean {
        if (requestCode != REQUEST_CONFIRM) return false
        val run = pending
        pending = null
        if (resultCode == Activity.RESULT_OK) run?.invoke()
        return true
    }
}
