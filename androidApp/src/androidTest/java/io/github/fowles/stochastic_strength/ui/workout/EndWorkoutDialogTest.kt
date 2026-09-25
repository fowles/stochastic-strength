// Temporary: this test reaches `internal` :ui code from :androidApp until Task 14 moves it into :ui.
@file:Suppress("INVISIBLE_REFERENCE")

package io.github.fowles.stochastic_strength.ui.workout

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class EndWorkoutDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun eachButtonReportsItsChoice() {
        val picked = mutableListOf<String>()
        rule.setContent {
            EndWorkoutDialog(
                onSave = { picked += "save" },
                onDiscard = { picked += "discard" },
                onDismiss = { picked += "dismiss" },
            )
        }
        rule.onNodeWithText("Save to history").performClick()
        rule.onNodeWithText("Discard").performClick()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("save", "discard", "dismiss"), picked)
    }
}
