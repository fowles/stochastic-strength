package io.github.fowles.stochastic_strength.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import io.github.fowles.stochastic_strength.BuildConfig
import io.github.fowles.stochastic_strength.ui.AppPermission
import io.github.fowles.stochastic_strength.ui.Haptics
import io.github.fowles.stochastic_strength.ui.PermissionRequester
import io.github.fowles.stochastic_strength.ui.UiPlatform
import io.github.fowles.stochastic_strength.ui.rememberResumedAction

object AndroidUiPlatform {
    fun create(activity: ComponentActivity): UiPlatform {
        val context = activity.applicationContext
        return UiPlatform(
            haptics = AndroidHaptics(context),
            permissions = AndroidPermissionRequester,
            sendToBackground = { activity.moveTaskToBack(true) },
            dynamicColorScheme = { dark -> dynamicColorScheme(dark) },
            versionName = BuildConfig.VERSION_NAME,
            buildNumber = BuildConfig.VERSION_CODE.toString(),
        )
    }
}

private class AndroidHaptics(private val context: Context) : Haptics {
    override fun restOver() {
        val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
        val effect = VibrationEffect.startComposition()
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD)
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 80)
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 80)
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 80)
            .compose()
        vibrator.vibrate(effect)
    }
}

private object AndroidPermissionRequester : PermissionRequester {
    @Composable
    override fun rememberRequest(permission: AppPermission, then: () -> Unit): () -> Unit {
        val context = LocalContext.current
        val manifestName = when (permission) {
            AppPermission.Location -> Manifest.permission.ACCESS_FINE_LOCATION
            AppPermission.WorkoutInBackground -> Manifest.permission.POST_NOTIFICATIONS
        }
        // A permission result lands before the host is RESUMED, and navigation issued then is
        // dropped — so the continuation waits for RESUMED.
        val resumedThen = rememberResumedAction(then)
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { resumedThen() }
        return remember(launcher, manifestName) {
            {
                if (ContextCompat.checkSelfPermission(context, manifestName) == PackageManager.PERMISSION_GRANTED) resumedThen()
                else launcher.launch(manifestName)
            }
        }
    }
}

@Composable
private fun dynamicColorScheme(dark: Boolean): ColorScheme {
    val context = LocalContext.current
    return if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
}
