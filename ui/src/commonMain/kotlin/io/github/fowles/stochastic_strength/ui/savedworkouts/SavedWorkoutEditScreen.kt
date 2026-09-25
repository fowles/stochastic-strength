package io.github.fowles.stochastic_strength.ui.savedworkouts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.WeightUnit
import io.github.fowles.stochastic_strength.domain.RowSuggester
import io.github.fowles.stochastic_strength.domain.WeightFormatter
import io.github.fowles.stochastic_strength.domain.WeightFormatter.formatQuantity
import io.github.fowles.stochastic_strength.domain.model.PlannedExercise.Companion.PINNED_REPS
import io.github.fowles.stochastic_strength.domain.model.SavedWorkoutEntry
import io.github.fowles.stochastic_strength.domain.model.SavedWorkoutNaming
import io.github.fowles.stochastic_strength.ui.components.BackTopAppBar
import io.github.fowles.stochastic_strength.ui.components.CircuitBlockList
import io.github.fowles.stochastic_strength.ui.components.ExercisePickerSheet
import io.github.fowles.stochastic_strength.ui.components.ExerciseRowBody
import io.github.fowles.stochastic_strength.ui.components.ExerciseRowScaffold
import io.github.fowles.stochastic_strength.ui.components.LoadingBox
import io.github.fowles.stochastic_strength.ui.components.RowPlace
import io.github.fowles.stochastic_strength.ui.components.SuggestionNote
import io.github.fowles.stochastic_strength.ui.components.ValueStepper
import io.github.fowles.stochastic_strength.ui.components.WeightOrBodyweightTrailing
import io.github.fowles.stochastic_strength.ui.containerViewModel
import io.github.fowles.stochastic_strength.ui.icons.AppIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedWorkoutEditScreen(
    workoutId: Long,
    onBack: () -> Unit,
    viewModel: SavedWorkoutEditViewModel = containerViewModel {
        SavedWorkoutEditViewModel(it, workoutId, savedStateHandle = createSavedStateHandle())
    },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val allExercises by viewModel.allExercises.collectAsStateWithLifecycle()
    val suggester by viewModel.suggester.collectAsStateWithLifecycle()
    val weightUnit by viewModel.weightUnit.collectAsStateWithLifecycle()
    var showPicker by rememberSaveable { mutableStateOf(false) }

    var showDiscard by rememberSaveable { mutableStateOf(false) }

    // Only Done saves. Back leaves without saving, asking first if that would lose edits.
    val leave = { if (viewModel.hasUnsavedChanges()) showDiscard = true else onBack() }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        onBackCompleted = leave,
    )

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Tap Done to keep them.") },
            confirmButton = { TextButton(onClick = { showDiscard = false; onBack() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { showDiscard = false }) { Text("Keep editing") } },
        )
    }

    val title = if (workoutId == SavedWorkoutEditViewModel.NEW_WORKOUT_ID) "New workout" else "Edit workout"
    Scaffold(topBar = { BackTopAppBar(title = title, onBack = leave) }) { paddingValues ->
        when (state.status) {
            LoadStatus.LOADING -> {
                LoadingBox(contentPadding = paddingValues)
                return@Scaffold
            }
            LoadStatus.MISSING -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(paddingValues),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("This workout no longer exists.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                return@Scaffold
            }
            LoadStatus.LOADED -> Unit
        }
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues).padding(16.dp)) {
            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::setName,
                // No label: M3 hides the placeholder behind an in-box label until first focus, and the
                // derived name must be visible (and track exercise edits) from the start.
                placeholder = { Text(SavedWorkoutNaming.defaultName(state.entries.map { it.exercise.name })) },
                supportingText = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Drag to reorder · swipe left to remove · dimmed numbers are suggestions",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            HorizontalDivider()
            CircuitBlockList(
                rows = state.entries,
                rowId = { it.exercise.id },
                onMove = viewModel::move,
                onLink = viewModel::link,
                onUnlink = viewModel::unlink,
                modifier = Modifier.weight(1f),
            ) { entry, place, rounds, dragHandle, reportSwipeOffset, moveActions ->
                EntryRow(
                    entry = entry,
                    place = place,
                    sets = rounds,
                    dragHandleModifier = dragHandle,
                    suggester = suggester,
                    weightUnit = weightUnit,
                    onRemove = { viewModel.removeExercise(entry.exercise.id) },
                    onRepsChange = { reps -> viewModel.setReps(entry.exercise.id, reps) },
                    onWeightChange = { weight -> viewModel.setWeight(entry.exercise.id, weight) },
                    onSetsChange = { sets -> viewModel.setSets(entry.exercise.id, sets) },
                    reportSwipeOffset = reportSwipeOffset,
                    moveActions = moveActions,
                )
            }
            OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text("Add exercise")
            }
            Button(
                onClick = { viewModel.save(); onBack() },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text("Done")
            }
        }
    }

    if (showPicker) {
        val excludeIds = remember(state.entries) { state.entries.map { it.exercise.id }.toSet() }
        ExercisePickerSheet(
            exercises = allExercises,
            excludeIds = excludeIds,
            onPick = { id -> showPicker = false; viewModel.addExercise(id) },
            onDismiss = { showPicker = false },
        )
    }
}

@Composable
internal fun EntryRow(
    entry: SavedWorkoutEntry,
    place: RowPlace,
    sets: Int,
    dragHandleModifier: Modifier,
    suggester: RowSuggester?,
    weightUnit: WeightUnit?,
    onRemove: () -> Unit,
    onRepsChange: (Int?) -> Unit,
    onWeightChange: (Float?) -> Unit,
    onSetsChange: (Int) -> Unit,
    reportSwipeOffset: (() -> Float) -> Unit,
    moveActions: List<CustomAccessibilityAction>,
) {
    val dismissState = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismissState) {
        snapshotFlow { dismissState.currentValue }
            .collect { if (it == SwipeToDismissBoxValue.EndToStart) onRemove() }
    }
    // The link node is a sibling of the swipe box, so it never sees that box's own translation;
    // report the live offset so the node slides away with the row instead of staying put.
    reportSwipeOffset {
        // requireOffset() throws until the swipe box's anchors have been initialized by its first
        // measurement, and this lambda can be read before then; 0 is the right offset until then.
        runCatching { dismissState.requireOffset() }.getOrDefault(0f)
    }
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.error),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    AppIcons.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onError,
                    modifier = Modifier.padding(end = 24.dp).size(36.dp),
                )
            }
        },
    ) {
        // Priced once per (suggester, exercise, reps) rather than on every recomposition: the
        // stepper reads this value, so it cannot be skipped the way Today's workout skips
        // unpinned rows. Keyed on the suggester itself, so a planner rebuild reprices.
        val suggested = remember(suggester, entry.exercise, entry.reps) {
            suggester?.weight(entry.exercise, entry.reps)
        }
        // Stored rows arrive raw (a backup import writes what it was given): a non-positive weight
        // is no pin at all, the same reading the planner takes.
        val pinnedWeight = entry.weight?.takeIf { it > 0f }
        // A pinned weight is the user's own number: it shows (and steps) with nothing but a unit,
        // even while the suggester is still building or has no estimate for this lift. Until the
        // unit itself is known there is no grid to show it on, so the row waits.
        val unit = suggester?.weightUnit ?: weightUnit
        val shownWeight = pinnedWeight ?: suggested ?: 0f
        // Whether the row carries a weight is the exercise's own property, never the stored value:
        // a hand-edited weight on a bodyweight row must not conjure a stepper the session ignores.
        // Until the suggester lands, only an existing pin on a plausibly loadable row shows one.
        val weightUnitOrNull = unit?.takeIf {
            suggester?.canCarryWeight(entry.exercise)
                ?: (pinnedWeight != null && !entry.exercise.isTimed &&
                    entry.exercise.equipment.canCarryWeight)
        }
        // Both slots are built inside this `if` so their non-null uses of weightUnitOrNull stay
        // smart-cast; WeightOrBodyweightTrailing itself only needs the boolean + the built slots.
        val weightStepper: @Composable ColumnScope.() -> Unit
        val weightNote: @Composable ColumnScope.() -> Unit
        if (weightUnitOrNull != null) {
            weightStepper = {
                ValueStepper(
                    text = WeightFormatter.format(shownWeight, weightUnitOrNull),
                    pinned = pinnedWeight != null,
                    unit = null,
                    onDecrement = { onWeightChange(WeightFormatter.step(shownWeight, -1, weightUnitOrNull)) },
                    onIncrement = { onWeightChange(WeightFormatter.step(shownWeight, +1, weightUnitOrNull)) },
                    onReset = { onWeightChange(null) },
                    fewerDescription = "Less weight",
                    moreDescription = "More weight",
                    canDecrement = !WeightFormatter.atFloor(shownWeight, weightUnitOrNull),
                )
            }
            weightNote = if (suggested != null) {
                { SuggestionNote(pinnedKg = pinnedWeight, suggestedKg = suggested, unit = weightUnitOrNull) }
            } else {
                {}
            }
        } else {
            weightStepper = {}
            weightNote = {}
        }
        // The accessible alternative to the swipe-to-remove gesture above: TalkBack reaches this
        // row's custom-action menu even though it never sees the swipe.
        val customActions = remember(moveActions, onRemove) {
            moveActions + CustomAccessibilityAction("Remove") { onRemove(); true }
        }
        ExerciseRowScaffold(
            place = place,
            sets = sets,
            onSetsChange = onSetsChange,
            dragHandleModifier = dragHandleModifier,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                // Unlike the plan-preview row, nothing here merges this row's descendants into one
                // TalkBack stop (no `.clickable` on this chain) — a bare `customActions` node has
                // no text/content description or click action of its own, and TalkBack only stops
                // exploring on a node that has one of those, so without a contentDescription this
                // menu would sit in the tree but be unreachable by swipe. The exercise name doubles
                // as that description: TalkBack reads it once here (this stop) and again when the
                // swipe reaches the row's own name Text further in — a small repeat, not a merge,
                // so it doesn't touch the steppers' or the drag handle's separate focus stops, and
                // it doesn't move where the [LinkNodeHost] boundary node above this row sits in
                // traversal order (that ordering comes from `traversalIndex`, untouched here).
                .semantics {
                    contentDescription = entry.exercise.name
                    this.customActions = customActions
                }
                .padding(vertical = 8.dp),
            trailing = {
                // The note sits under the weight, in the height the trailing column already has
                // spare (the body's name + reps stepper is taller than the stepper alone), so a
                // pinned weight never makes the row grow.
                WeightOrBodyweightTrailing(
                    showWeight = weightUnitOrNull != null,
                    isBodyweight = entry.exercise.equipment == Equipment.BODYWEIGHT,
                    stepper = weightStepper,
                    note = weightNote,
                )
            },
        ) {
            ExerciseRowBody(
                name = entry.exercise.name,
                timedText = if (entry.exercise.isTimed) formatQuantity(60, true) else null,
                reps = {
                    // Null while the suggester is still building: there is no number to step from yet.
                    val baseReps = entry.reps ?: suggester?.typicalReps
                    ValueStepper(
                        text = entry.reps?.toString() ?: suggester?.let { "${it.repMin}–${it.repMax}" } ?: "–",
                        pinned = entry.reps != null,
                        unit = "reps",
                        onDecrement = {
                            if (baseReps != null) onRepsChange((baseReps - 1).coerceIn(PINNED_REPS))
                        },
                        onIncrement = {
                            if (baseReps != null) onRepsChange((baseReps + 1).coerceIn(PINNED_REPS))
                        },
                        onReset = { onRepsChange(null) },
                        fewerDescription = "One rep fewer",
                        moreDescription = "One rep more",
                        canDecrement = baseReps != null && baseReps > PINNED_REPS.first,
                        canIncrement = baseReps != null && baseReps < PINNED_REPS.last,
                    )
                },
            )
        }
    }
}

