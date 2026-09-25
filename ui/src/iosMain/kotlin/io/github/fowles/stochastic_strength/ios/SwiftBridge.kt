package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.platform.Logger

/**
 * What only Swift can do for the Kotlin app — the one Kotlin interface Swift implements. No
 * sealed types, flows or coroutines cross into Swift; plain data holders and strings are fine.
 * 3b adds `liveActivities: LiveActivityPresenter`, whose `update` takes a flat Kotlin data class
 * (`LiveActivityContent`) rather than the sealed `WorkoutNotificationState`.
 */
interface SwiftBridge {
    /** os.Logger `.info`. */
    fun logInfo(tag: String, message: String)

    /** os.Logger `.error`. */
    fun logWarn(tag: String, message: String)
}

/**
 * The container's [Logger] on iOS: os_log through Swift, errors at error level with their stack.
 * Never log tokens or auth responses here — os.Logger output is marked public and can end up in
 * device sysdiagnose logs.
 */
class BridgeLogger(private val bridge: SwiftBridge) : Logger {
    override fun info(tag: String, message: String) = bridge.logInfo(tag, message)

    override fun warn(tag: String, message: String, throwable: Throwable?) =
        bridge.logWarn(tag, if (throwable == null) message else "$message\n${throwable.stackTraceToString()}")
}
