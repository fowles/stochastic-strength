package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.platform.Logger

/**
 * What only Swift can do for the Kotlin app — the one Kotlin interface Swift implements. Plain
 * strings in, so Swift never handles Kotlin types. 3b adds the Live Activity presenter.
 */
interface SwiftBridge {
    /** os.Logger `.info`. */
    fun logInfo(tag: String, message: String)

    /** os.Logger `.error`. */
    fun logWarn(tag: String, message: String)
}

/** The container's [Logger] on iOS: os_log through Swift, errors at error level with their stack. */
class BridgeLogger(private val bridge: SwiftBridge) : Logger {
    override fun info(tag: String, message: String) = bridge.logInfo(tag, message)

    override fun warn(tag: String, message: String, throwable: Throwable?) =
        bridge.logWarn(tag, if (throwable == null) message else "$message\n${throwable.stackTraceToString()}")
}
