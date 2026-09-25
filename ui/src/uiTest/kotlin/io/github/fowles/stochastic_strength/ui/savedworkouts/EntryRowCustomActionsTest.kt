package io.github.fowles.stochastic_strength.ui.savedworkouts

import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.MuscleGroup
import io.github.fowles.stochastic_strength.domain.model.SavedWorkoutEntry
import io.github.fowles.stochastic_strength.ui.components.RowPlace
import io.github.fowles.stochastic_strength.ui.components.findCustomActionsNode
import io.github.fowles.stochastic_strength.ui.components.isTalkBackFocusable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * [EntryRow]'s TalkBack-accessible alternative to swipe-to-remove: a "Remove" custom action that
 * calls the same callback the swipe gesture does, alongside whatever move actions
 * [io.github.fowles.stochastic_strength.ui.components.CircuitBlockList] hands it (covered
 * generically in `CircuitBlockListCustomActionsTest`). Unlike the plan-preview row, this row has
 * no `.clickable` merging its descendants, so the node carrying the custom actions needs its own
 * content description to be a TalkBack stop at all — [carriesTheMoveActionsItWasGiven] et al.
 * would pass even if that node were unreachable, so
 * [theCustomActionsNodeIsReachableByTalkBack] asserts reachability directly.
 */
@OptIn(ExperimentalTestApi::class)
class EntryRowCustomActionsTest {

    private val exercise = Exercise(
        id = 1L,
        name = "Barbell Squat",
        primaryMuscle = MuscleGroup.QUADS,
        equipment = Equipment.BARBELL,
    )

    private fun ComposeUiTest.showRow(onRemove: () -> Unit, moveActions: List<CustomAccessibilityAction>) {
        setContent {
            EntryRow(
                entry = SavedWorkoutEntry(exercise = exercise, reps = 8),
                place = RowPlace.SOLO,
                sets = 3,
                dragHandleModifier = androidx.compose.ui.Modifier,
                suggester = null,
                weightUnit = null,
                onRemove = onRemove,
                onRepsChange = {},
                onWeightChange = {},
                onSetsChange = {},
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
        showRow(onRemove = {}, moveActions = emptyList())

        val node = assertNotNull(
            onRoot().fetchSemanticsNode().findCustomActionsNode(),
            "no node in the tree carries CustomActions",
        )
        assertTrue(
            node.isTalkBackFocusable(),
            "the customActions node has neither a content description, text, nor a click action " +
                "— it's in the semantics tree but TalkBack has nothing to stop on",
        )
    }

    @Test
    fun removeActionCallsTheSameCallbackAsTheSwipe() = runComposeUiTest {
        var removed = false
        showRow(onRemove = { removed = true }, moveActions = emptyList())

        val actions = rowCustomActions()
        val remove = actions.single { it.label == "Remove" }
        remove.action.invoke()

        assertTrue(removed)
    }

    @Test
    fun carriesTheMoveActionsItWasGiven() = runComposeUiTest {
        showRow(
            onRemove = {},
            moveActions = listOf(CustomAccessibilityAction("Move up") { true }),
        )

        val labels = rowCustomActions().map { it.label }
        assertEquals(listOf("Move up", "Remove"), labels)
    }
}
