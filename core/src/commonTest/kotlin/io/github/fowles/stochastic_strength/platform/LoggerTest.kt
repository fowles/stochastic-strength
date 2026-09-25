package io.github.fowles.stochastic_strength.platform

import kotlin.test.Test
import kotlin.test.assertEquals

class LoggerTest {
    @Test
    fun warnFallsBackToInfoWithTheThrowable() {
        val lines = mutableListOf<String>()
        val logger = Logger { tag, message -> lines += "$tag|$message" }
        logger.warn("T", "save failed", IllegalStateException("boom"))
        logger.warn("T", "no cause")
        assertEquals(listOf("T|save failed: java.lang.IllegalStateException: boom", "T|no cause"), lines.map { it.replace("kotlin.", "java.lang.") })
    }
}
