package io.github.fowles.stochastic_strength.ui.workout

import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.MuscleGroup
import io.github.fowles.stochastic_strength.data.model.WeightUnit
import io.github.fowles.stochastic_strength.domain.model.PlannedExercise
import io.github.fowles.stochastic_strength.ui.components.RowPlace
import io.github.fowles.stochastic_strength.ui.components.findCustomActionsNode
import io.github.fowles.stochastic_strength.ui.components.isTalkBackFocusable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * [ExercisePreviewRow]'s TalkBack-accessible alternative to swipe-to-reject: one custom action
 * per removal reason, labelled the same as [ExerciseActionRow]'s buttons, alongside whatever move
 * actions [io.github.fowles.stochastic_strength.ui.components.CircuitBlockList] hands it (covered
 * generically in `CircuitBlockListCustomActionsTest`). This row's `.clickable(onTap)` already
 * merges its descendants into one TalkBack stop, so [theCustomActionsNodeIsReachableByTalkBack]
 * is expected to pass without any extra wiring — asserted anyway so a future change to that
 * merge can't silently reopen the same reachability gap `EntryRowCustomActionsTest` guards.
 */
@OptIn(ExperimentalTestApi::class)
class ExercisePreviewRowCustomActionsTest {

    private val exercise = Exercise(
        id = 1L,
        name = "Barbell Squat",
        primaryMuscle = MuscleGroup.QUADS,
        equipment = Equipment.BARBELL,
    )

    private fun ComposeUiTest.showRow(onReplace: (ExerciseRemovalReason) -> Unit, moveActions: List<CustomAccessibilityAction>) {
        setContent {
            ExercisePreviewRow(
                planned = PlannedExercise(exercise = exercise, sessionWeight = 40f, sessionReps = 8),
                weightUnit = WeightUnit.KG,
                place = RowPlace.SOLO,
                sets = 3,
                dragHandleModifier = androidx.compose.ui.Modifier,
                suggestedWeight = 0f,
                onReplace = onReplace,
                onAdjustWeight = {},
                onRepsChange = {},
                onResetReps = {},
                onResetWeight = {},
                onTap = {},
                onSetsChange = {},
                flag = null,
                reportSwipeOffset = {},
                moveActions = moveActions,
            )
        }
    }

    private fun ComposeUiTest.rowCustomActions(): List<CustomAccessibilityAction> =
        onRoot().fetchSemanticsNode().findCustomActionsNode()
            ?.config?.get(SemanticsActions.CustomActions) ?: emptyList()

    @Test
    fun theCustomActionsNodeIsReachableByTalkBack() = runComposeUiTest {
        showRow(onReplace = {}, moveActions = emptyList())

        val node = assertNotNull(
            onRoot().fetchSemanticsNode().findCustomActionsNode(),
            "no node in the tree carries CustomActions",
        )
        assertTrue(
            node.isTalkBackFocusable(),
            "the customActions node has neither a content description, text, nor a click action",
        )
    }

    @Test
    fun offersOneActionPerRemovalReasonLabelledLikeTheActionRowButtons() = runComposeUiTest {
        val reasons = mutableListOf<ExerciseRemovalReason>()
        showRow(onReplace = { reasons.add(it) }, moveActions = emptyList())

        val actions = rowCustomActions()
        assertEquals(listOf("No gear", "Hate it", "Not today"), actions.map { it.label })

        actions.single { it.label == "No gear" }.action.invoke()
        actions.single { it.label == "Hate it" }.action.invoke()
        actions.single { it.label == "Not today" }.action.invoke()
        assertEquals(
            listOf(ExerciseRemovalReason.NO_EQUIPMENT, ExerciseRemovalReason.DISLIKE, ExerciseRemovalReason.SKIP_TODAY),
            reasons,
        )
    }

    @Test
    fun carriesTheMoveActionsItWasGivenAheadOfTheRemovalReasons() = runComposeUiTest {
        showRow(
            onReplace = {},
            moveActions = listOf(CustomAccessibilityAction("Move down") { true }),
        )

        val labels = rowCustomActions().map { it.label }
        assertEquals(listOf("Move down", "No gear", "Hate it", "Not today"), labels)
    }
}
