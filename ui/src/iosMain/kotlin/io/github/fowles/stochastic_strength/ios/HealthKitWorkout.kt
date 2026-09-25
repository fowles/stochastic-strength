package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.platform.Logger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.HealthKit.HKHealthStore
import platform.HealthKit.HKLiveWorkoutBuilder
import platform.HealthKit.HKObjectType
import platform.HealthKit.HKWorkoutActivityTypeTraditionalStrengthTraining
import platform.HealthKit.HKWorkoutConfiguration
import platform.HealthKit.HKWorkoutSession
import platform.HealthKit.HKWorkoutSessionLocationTypeIndoor
import platform.HealthKit.recoverActiveWorkoutSessionWithCompletion
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * [HealthWorkoutSession] over HealthKit's iPhone workout session (iOS 26). A running session is
 * what keeps the process alive with the phone locked. Failures (no authorization, no entitlement
 * in an unsigned build) are logged and leave the session inactive: the workout itself never
 * depends on HealthKit.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class HealthKitWorkout(private val logger: Logger) : HealthWorkoutSession {
    private val store = HKHealthStore()
    private var session: HKWorkoutSession? = null
    private var builder: HKLiveWorkoutBuilder? = null

    override val isActive: Boolean get() = session != null

    override fun requestAuthorization(done: () -> Unit) {
        if (!HKHealthStore.isHealthDataAvailable()) return done()
        store.requestAuthorizationToShareTypes(setOf(HKObjectType.workoutType()), readTypes = null) { _, error ->
            error?.let { logger.warn(TAG, "Health authorization failed: ${it.localizedDescription}") }
            dispatch_async(dispatch_get_main_queue()) { done() }
        }
    }

    override fun begin(startEpochMs: Long) {
        if (session != null || !HKHealthStore.isHealthDataAvailable()) return
        val config = HKWorkoutConfiguration().apply {
            activityType = HKWorkoutActivityTypeTraditionalStrengthTraining
            locationType = HKWorkoutSessionLocationTypeIndoor
        }
        val created = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            val s = HKWorkoutSession(healthStore = store, configuration = config, error = error.ptr)
            val failure = error.value
            if (failure != null) {
                logger.warn(TAG, "workout session refused: ${failure.localizedDescription}")
                null
            } else {
                s
            }
        } ?: return
        adopt(created)
        val start = epochDate(startEpochMs)
        created.startActivityWithDate(start)
        builder?.beginCollectionWithStartDate(start) { ok, error ->
            if (!ok) logger.warn(TAG, "workout collection didn't begin: ${error?.localizedDescription}")
        }
        logger.info(TAG, "workout session began (start $startEpochMs)")
    }

    override fun save(endEpochMs: Long) {
        val s = session ?: return
        val b = builder
        session = null
        builder = null
        val end = epochDate(endEpochMs)
        s.end()
        b?.endCollectionWithEndDate(end) { ok, error ->
            if (!ok) {
                logger.warn(TAG, "workout collection didn't end: ${error?.localizedDescription}")
            } else {
                b.finishWorkoutWithCompletion { workout, finishError ->
                    if (workout == null) logger.warn(TAG, "workout not saved: ${finishError?.localizedDescription}")
                    else logger.info(TAG, "workout saved to Health (end $endEpochMs)")
                }
            }
        }
    }

    override fun discard() {
        val s = session ?: return
        builder?.discardWorkout()
        s.end()
        session = null
        builder = null
        logger.info(TAG, "workout session discarded")
    }

    override fun recover(done: (Boolean) -> Unit) {
        if (!HKHealthStore.isHealthDataAvailable()) return done(false)
        store.recoverActiveWorkoutSessionWithCompletion { recovered, error ->
            dispatch_async(dispatch_get_main_queue()) {
                error?.let { logger.warn(TAG, "workout recovery failed: ${it.localizedDescription}") }
                if (recovered != null && session == null) adopt(recovered)
                logger.info(TAG, "workout recovery: ${if (recovered != null) "adopted a session" else "none"}")
                done(recovered != null)
            }
        }
    }

    private fun adopt(s: HKWorkoutSession) {
        session = s
        builder = s.associatedWorkoutBuilder()
    }

    private fun epochDate(epochMs: Long) = NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0)

    private companion object { const val TAG = "HealthWorkout" }
}
