package io.github.fowles.stochastic_strength.ios

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BridgeLoggerTest {

    private class FakeSwiftBridge : SwiftBridge {
        val infoCalls = mutableListOf<Pair<String, String>>()
        val warnCalls = mutableListOf<Pair<String, String>>()

        override fun logInfo(tag: String, message: String) {
            infoCalls += tag to message
        }

        override fun logWarn(tag: String, message: String) {
            warnCalls += tag to message
        }

        override val liveActivities = object : LiveActivityPresenter {
            override fun update(content: LiveActivityContent) = Unit
            override fun end() = Unit
        }
    }

    @Test
    fun infoPassesThrough() {
        val bridge = FakeSwiftBridge()
        BridgeLogger(bridge).info("tag", "hello")

        assertEquals(listOf("tag" to "hello"), bridge.infoCalls)
        assertEquals(emptyList(), bridge.warnCalls)
    }

    @Test
    fun warnWithoutThrowablePassesMessage() {
        val bridge = FakeSwiftBridge()
        BridgeLogger(bridge).warn("tag", "something went wrong")

        assertEquals(listOf("tag" to "something went wrong"), bridge.warnCalls)
        assertEquals(emptyList(), bridge.infoCalls)
    }

    @Test
    fun warnWithThrowableAppendsStackTrace() {
        val bridge = FakeSwiftBridge()
        BridgeLogger(bridge).warn("tag", "msg", IllegalStateException("boom"))

        assertEquals(1, bridge.warnCalls.size)
        val (tag, message) = bridge.warnCalls.single()
        assertEquals("tag", tag)
        assertTrue(message.startsWith("msg\n"), "expected message to start with \"msg\\n\", was: $message")
        assertTrue(message.contains("IllegalStateException"), "expected exception class name in: $message")
    }
}
