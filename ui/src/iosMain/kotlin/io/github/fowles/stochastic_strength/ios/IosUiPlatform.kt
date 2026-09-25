package io.github.fowles.stochastic_strength.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.fowles.stochastic_strength.ui.AppPermission
import io.github.fowles.stochastic_strength.ui.PermissionRequester
import io.github.fowles.stochastic_strength.ui.UiPlatform
import io.github.fowles.stochastic_strength.ui.rememberResumedAction
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

fun iosUiPlatform(health: HealthWorkoutSession): UiPlatform = UiPlatform(
    // A fresh generator per buzz: nothing here may hold a view controller.
    haptics = {
        dispatch_async(dispatch_get_main_queue()) {
            UINotificationFeedbackGenerator().notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeWarning)
        }
    },
    permissions = IosPermissionRequester(health),
    // iOS has no public way to background an app; mid-set the back-swipe is simply swallowed.
    sendToBackground = {},
    versionName = IosBuildConfig.VERSION_NAME,
    buildNumber = IosBuildConfig.VERSION_CODE,
)

private class IosPermissionRequester(private val health: HealthWorkoutSession) : PermissionRequester {
    @Composable
    override fun rememberRequest(permission: AppPermission, then: () -> Unit): () -> Unit {
        // Stable across recompositions (rememberResumedAction remembers it), so it can key remember.
        val resumedThen = rememberResumedAction(then)
        return remember(permission, resumedThen) {
            when (permission) {
                AppPermission.Location -> LocationAuthorization().let { auth -> fun() { auth.request(resumedThen) } }
                AppPermission.WorkoutInBackground -> fun() { requestWorkoutInBackground(resumedThen) }
            }
        }
    }

    /**
     * Notifications (the rest-over alarm), then Health (the workout session that keeps the app
     * running). Each completion runs whether or not the user was asked.
     */
    private fun requestWorkoutInBackground(then: () -> Unit) {
        UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(
            UNAuthorizationOptionAlert or UNAuthorizationOptionSound,
        ) { _, _ -> dispatch_async(dispatch_get_main_queue()) { health.requestAuthorization(then) } }
    }
}

/** Asks for when-in-use location once; [request]'s continuation runs when the user has answered. */
private class LocationAuthorization : NSObject(), CLLocationManagerDelegateProtocol {
    private val manager = CLLocationManager()
    private var pending: (() -> Unit)? = null

    init { manager.delegate = this }

    fun request(then: () -> Unit) {
        if (manager.authorizationStatus != kCLAuthorizationStatusNotDetermined) {
            then()
            return
        }
        pending = then
        manager.requestWhenInUseAuthorization()
    }

    // Also fires once when the delegate is set; that call finds the status still undetermined.
    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
        if (manager.authorizationStatus == kCLAuthorizationStatusNotDetermined) return
        pending?.invoke()
        pending = null
    }
}
