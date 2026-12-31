package cn.starlight.meowra.gallery.privacy

import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.BiometricPrompt
import androidx.biometric.registerForAuthenticationResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import kotlin.collections.iterator

internal class PrivateAlbumAuthentication(private val activity: ComponentActivity) {
    private var pendingResult: ((Boolean) -> Unit)? = null
    val isAuthenticating: Boolean get() = pendingResult != null

    private val launcher = activity.registerForAuthenticationResult { result ->
        val callback = pendingResult ?: return@registerForAuthenticationResult
        pendingResult = null
        if (activity.isFinishing || activity.isDestroyed) return@registerForAuthenticationResult
        if (result is AuthenticationResult.Error) {
            when (result.errorCode) {
                BiometricPrompt.ERROR_HW_NOT_PRESENT,
                BiometricPrompt.ERROR_HW_UNAVAILABLE,
                BiometricPrompt.ERROR_NO_BIOMETRICS,
                BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> {
                    Toast.makeText(activity, result.errString, Toast.LENGTH_SHORT).show()
                }
            }
        }
        callback(result is AuthenticationResult.Success)
    }

    fun authenticate(title: String, onResult: (Boolean) -> Unit) {
        if (isAuthenticating || activity.isFinishing ||
            !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        ) {
            onResult(false)
            return
        }
        pendingResult = onResult
        launcher.launch(biometricRequest(title, Biometric.Fallback.DeviceCredential) {
            setMinStrength(
                if (Build.VERSION.SDK_INT in Build.VERSION_CODES.P..Build.VERSION_CODES.Q) {
                    Biometric.Strength.Class2
                } else {
                    Biometric.Strength.Class3()
                },
            )
        })
    }

    fun cancel() {
        val callback = pendingResult ?: return
        pendingResult = null
        launcher.cancel()
        callback(false)
    }
}

internal class PrivateAlbumSession : ViewModel() {
    data class PrivacyChange(val isPrivate: Boolean, val approvedAt: Long)

    private val authenticatedAt = mutableStateMapOf<String, Long>()
    val immediateRoutes = mutableStateMapOf<String, Unit>()
    var privacyChange by mutableStateOf<PrivacyChange?>(null)

    fun authenticate(albumId: String, timestamp: Long = SystemClock.elapsedRealtime()) {
        authenticatedAt[albumId] = timestamp
    }

    fun isAuthenticated(albumId: String, timeoutMillis: Long?): Boolean =
        remainingMillis(albumId, timeoutMillis) > 0

    fun remainingMillis(albumId: String, timeoutMillis: Long?): Long {
        val since = authenticatedAt[albumId] ?: return 0
        return timeoutMillis?.let { (it - (SystemClock.elapsedRealtime() - since)).coerceAtLeast(0) }
            ?: Long.MAX_VALUE
    }

    fun nextExpiryAt(timeoutMillis: Long): Long? =
        authenticatedAt.values.minOrNull()?.plus(timeoutMillis)

    fun expire(timeoutMillis: Long) {
        val now = SystemClock.elapsedRealtime()
        for ((key, value) in authenticatedAt.toMap()) {
            if (now - value >= timeoutMillis) authenticatedAt.remove(key)
        }
    }

    fun revoke(albumId: String) {
        authenticatedAt.remove(albumId)
    }

    fun clear() {
        authenticatedAt.clear()
        immediateRoutes.clear()
        privacyChange = null
    }
}
