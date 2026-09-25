package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.platform.Logger
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal data class ReconcilePlan(
    val discardRecoveredWorkout: Boolean,
    val endLiveActivities: Boolean,
    val cancelRestAlarm: Boolean,
)

/**
 * What to do at launch with the platform state a dead process left behind (spec §3). A session
 * startup chose to resume keeps all of it — the collectors take over once the UI resumes the
 * controller. Without one, all of it goes: ending activities and cancelling the alarm are no-ops
 * when there are none.
 */
internal fun reconcilePlan(hasResumableSession: Boolean, recoveredWorkout: Boolean): ReconcilePlan =
    if (hasResumableSession) {
        ReconcilePlan(discardRecoveredWorkout = false, endLiveActivities = false, cancelRestAlarm = false)
    } else {
        ReconcilePlan(discardRecoveredWorkout = recoveredWorkout, endLiveActivities = true, cancelRestAlarm = true)
    }

/** HealthKit's recovery answers asynchronously; past this, treat it as "nothing recovered". */
private const val RECOVERY_TIMEOUT_MS = 5_000L

/** Runs on the main thread, before the collectors start (so none can act on a stale leftover). */
internal suspend fun reconcileLeftovers(
    hasResumableSession: Boolean,
    health: HealthWorkoutSession,
    liveActivities: LiveActivityPresenter,
    restAlarm: RestAlarm,
    logger: Logger,
) {
    val recovered = withTimeoutOrNull(RECOVERY_TIMEOUT_MS) {
        suspendCancellableCoroutine<Boolean> { cont -> health.recover { found -> if (cont.isActive) cont.resume(found) } }
    } ?: false
    val plan = reconcilePlan(hasResumableSession, recovered)
    logger.info("StartupReconcile", "resumable=$hasResumableSession recovered=$recovered → $plan")
    if (plan.discardRecoveredWorkout) health.discard()
    if (plan.endLiveActivities) liveActivities.end()
    if (plan.cancelRestAlarm) restAlarm.cancel()
}
