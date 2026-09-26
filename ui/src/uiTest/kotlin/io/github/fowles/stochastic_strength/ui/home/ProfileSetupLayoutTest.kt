package io.github.fowles.stochastic_strength.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.github.fowles.stochastic_strength.ui.theme.Typography
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ProfileSetupLayoutTest {
    /**
     * At iPhone 17's 402 pt width every strength-level label must fit its third of the row on
     * one line (both platforms used to wrap "Intermediate" there).
     */
    @Test
    fun strengthLevelLabelsFitOnOneLineAtIphoneWidth() = runComposeUiTest {
        setContent {
            MaterialTheme(typography = Typography) {
                Box(Modifier.width(402.dp)) {
                    // Same padding HomeScreen gives it.
                    ProfileSetupContent(
                        onConfirm = { _, _, _ -> },
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                    )
                }
            }
        }
        for (label in listOf("Beginner", "Intermediate", "Advanced")) {
            val results = mutableListOf<TextLayoutResult>()
            onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
                .config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            assertEquals(1, results.single().lineCount, "\"$label\" line count")
        }
    }
}
