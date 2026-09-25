package io.github.fowles.stochastic_strength.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ResumedActionTest {

    private class TestOwner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    /**
     * The case that matters: a permission dialog's result is delivered while the host is only
     * STARTED. The action must still run, once the host reaches RESUMED.
     */
    @Test
    fun actionInvokedBeforeResume_runsOnceResumed() = runComposeUiTest {
        val owner = TestOwner()
        var ran = 0
        lateinit var action: () -> Unit
        setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                action = rememberResumedAction { ran++ }
            }
        }
        runOnIdle { owner.registry.currentState = Lifecycle.State.STARTED }
        runOnIdle { action() }
        waitForIdle()
        assertEquals(0, ran)

        runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        waitForIdle()
        assertEquals(1, ran)
    }

    @Test
    fun actionInvokedWhileResumed_runsOnce() = runComposeUiTest {
        val owner = TestOwner()
        var ran = 0
        lateinit var action: () -> Unit
        setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                action = rememberResumedAction { ran++ }
            }
        }
        runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        runOnIdle { action() }
        waitForIdle()
        assertEquals(1, ran)
    }
}
