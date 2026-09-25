package io.github.fowles.stochastic_strength.ui.workout

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class EndWorkoutDialogTest {
    @Test
    fun eachButtonReportsItsChoice() = runComposeUiTest {
        val picked = mutableListOf<String>()
        setContent {
            EndWorkoutDialog(
                onSave = { picked += "save" },
                onDiscard = { picked += "discard" },
                onDismiss = { picked += "dismiss" },
            )
        }
        onNodeWithText("Save to history").performClick()
        onNodeWithText("Discard").performClick()
        onNodeWithText("Cancel").performClick()
        assertEquals(listOf("save", "discard", "dismiss"), picked)
    }
}
