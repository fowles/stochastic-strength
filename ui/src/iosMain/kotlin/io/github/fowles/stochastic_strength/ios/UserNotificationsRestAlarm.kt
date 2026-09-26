package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.platform.Logger
import io.github.fowles.stochastic_strength.util.nowMs
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationInterruptionLevel
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

/** [RestAlarm] as one time-sensitive local notification, id [REST_OVER_ID]. */
class UserNotificationsRestAlarm(private val logger: Logger) : RestAlarm {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    override fun schedule(fireAtEpochMs: Long, body: String) {
        val content = UNMutableNotificationContent().apply {
            setTitle("Rest over")
            setBody(body)
            setSound(UNNotificationSound.defaultSound)
            setInterruptionLevel(UNNotificationInterruptionLevel.UNNotificationInterruptionLevelTimeSensitive)
        }
        // A time-interval trigger must be positive.
        val seconds = ((fireAtEpochMs - nowMs()) / 1000.0).coerceAtLeast(1.0)
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(seconds, repeats = false)
        val request = UNNotificationRequest.requestWithIdentifier(REST_OVER_ID, content, trigger)
        center.addNotificationRequest(request) { error ->
            error?.let { logger.warn(TAG, "rest alarm not scheduled: ${it.localizedDescription}") }
        }
    }

    // Pending only: a rest-over already delivered stays on screen as the alert it is.
    override fun cancel() = center.removePendingNotificationRequestsWithIdentifiers(listOf(REST_OVER_ID))

    override fun clearDelivered() = center.removeDeliveredNotificationsWithIdentifiers(listOf(REST_OVER_ID))

    private companion object { const val TAG = "RestAlarm" }
}

/**
 * The notification center's delegate: in the foreground everything shows except the rest alarm
 * (see [showsInForeground]). The center holds its delegate weakly — IosApp keeps this one.
 */
class ForegroundNotificationPolicy : NSObject(), UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        willPresentNotification: UNNotification,
        withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
    ) {
        val identifier = willPresentNotification.request.identifier
        if (showsInForeground(identifier)) {
            withCompletionHandler(
                UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList or UNNotificationPresentationOptionSound,
            )
        } else {
            withCompletionHandler(0uL)
            // Hidden, but still delivered: without this it lands in Notification Center for a rest
            // the user watched run out in the app.
            center.removeDeliveredNotificationsWithIdentifiers(listOf(identifier))
        }
    }
}
