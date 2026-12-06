package com.fuwanime.ui.lock

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.registerForAuthenticationResult
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fuwanime.R
import com.fuwanime.data.AppLock
import com.fuwanime.data.lockAvailable

val LocalAppLock = staticCompositionLocalOf<AppLock?> { null }
val LocalAppLockAuth = staticCompositionLocalOf<AppLockAuth?> { null }

/** Wraps the system prompt (fingerprint/face, or screen lock) so Compose code can ask for one authentication. */
class AppLockAuth(private val activity: ComponentActivity, private val lock: AppLock) {
    private var onSuccess: (() -> Unit)? = null

    // Must be registered during onCreate; ComponentActivity is enough (no FragmentActivity) since biometric 1.4.0.
    private val launcher = activity.registerForAuthenticationResult(object : AuthenticationResultCallback {
        override fun onAuthResult(result: AuthenticationResult) {
            lock.authenticating = false
            val done = onSuccess
            onSuccess = null
            if (result is AuthenticationResult.Success) done?.invoke()
        }

        override fun onAuthAttemptFailed() {}
    })

    /** True when a biometric or the device credential can be used right now (see [lockAvailable]). */
    fun available(): Boolean {
        val can = BiometricManager.from(activity).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
        val secure = activity.getSystemService(Context.KEYGUARD_SERVICE).let { (it as? KeyguardManager)?.isDeviceSecure == true }
        return lockAvailable(Build.VERSION.SDK_INT, can, secure)
    }

    fun request(titleRes: Int, subtitleRes: Int, onSuccess: () -> Unit) {
        if (lock.authenticating) return
        lock.authenticating = true
        this.onSuccess = onSuccess
        val req = biometricRequest(activity.getString(titleRes), Biometric.Fallback.DeviceCredential) {
            setSubtitle(activity.getString(subtitleRes))
            setMinStrength(Biometric.Strength.Class2)
        }
        runCatching { launcher.launch(req) }.onFailure { lock.authenticating = false }
    }

    fun promptUnlock() = request(R.string.applock_prompt_title, R.string.applock_prompt_sub) { lock.unlock() }
}

/** Opaque cover over the whole app (nav rail included); the button re-opens the prompt after a cancel. */
@Composable
fun LockOverlay(onUnlock: () -> Unit) {
    // Back leaves the app instead of popping a screen behind the cover.
    val activity = LocalContext.current as? Activity
    BackHandler { activity?.moveTaskToBack(true) }
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.applock_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock) { Text(stringResource(R.string.applock_unlock)) }
        }
    }
}
