package io.github.fowles.stochastic_strength.ui.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.fowles.stochastic_strength.data.model.usesBarPlates
import io.github.fowles.stochastic_strength.domain.model.SavedWorkoutNaming
import io.github.fowles.stochastic_strength.ui.AppPermission
import io.github.fowles.stochastic_strength.ui.LocalUiPlatform
import io.github.fowles.stochastic_strength.ui.components.ExercisePickerSheet
import io.github.fowles.stochastic_strength.ui.containerViewModel
import io.github.fowles.stochastic_strength.ui.components.NameDialog
import io.github.fowles.stochastic_strength.ui.components.SavedWorkoutPickerDialog
import io.github.fowles.stochastic_strength.ui.strava.StravaExportState

@Composable
fun WorkoutScreen(
    onWorkoutDone: () -> Unit,
    onEditLocation: (locationId: Long) -> Unit,
    onExerciseTap: (exerciseId: Long) -> Unit,
    viewModel: WorkoutViewModel = run {
        val haptics = LocalUiPlatform.current.haptics
        containerViewModel { WorkoutViewModel(it, haptics) }
    },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val weightUnit by viewModel.weightUnit.collectAsStateWithLifecycle()
    val doneSummary by viewModel.doneSummary.collectAsStateWithLifecycle()
    val doneHighlight by viewModel.doneHighlight.collectAsStateWithLifecycle()
    val stravaState by viewModel.stravaState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val uiPlatform = LocalUiPlatform.current

    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = state is WorkoutState.ActiveSet || state is WorkoutState.Resting,
        onBackCompleted = { uiPlatform.sendToBackground() },
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onResumed()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val askWorkoutInBackground = uiPlatform.permissions.rememberRequest(AppPermission.WorkoutInBackground) {}

    LaunchedEffect(state is WorkoutState.PlanPreview) {
        if (state is WorkoutState.PlanPreview) {
            askWorkoutInBackground()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.navigationEvent.collect { onWorkoutDone() }
    }

    LaunchedEffect(stravaState) {
        when (val s = stravaState) {
            is StravaExportState.NeedsAuth -> {
                uriHandler.openUri(s.authUrl)
                viewModel.onStravaAuthUrlLaunched()
            }
            is StravaExportState.Error -> viewModel.onStravaMessageShown()
            else -> Unit
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    // Keyed on Unit: re-keying on the message would cancel the in-flight showSnackbar.
    LaunchedEffect(Unit) {
        viewModel.message.collect { m ->
            if (m != null) {
                viewModel.clearMessage()
                snackbarHostState.showSnackbar(m)
            }
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            when (val s = state) {
                WorkoutState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                is WorkoutState.PlanPreview -> {
                    val savedWorkouts by viewModel.savedWorkouts.collectAsStateWithLifecycle()
                    val allExercises by viewModel.allExercises.collectAsStateWithLifecycle()
                    var dialog by rememberSaveable { mutableStateOf<PreviewDialog?>(null) }
                    var pendingLoadId by rememberSaveable { mutableStateOf<Long?>(null) }
                    val plannedIds = remember(s.plan.exercises) {
                        s.plan.exercises.map { it.exercise.id }.toSet()
                    }
                    PlanPreviewContent(
                        state = s,
                        weightUnit = weightUnit,
                        onStart = viewModel::startFirstExercise,
                        onReplace = viewModel::replaceExercise,
                        onSetExerciseCount = viewModel::setExerciseCount,
                        onSetRepRange = viewModel::setRepRange,
                        onAdjustWeight = viewModel::adjustExerciseWeight,
                        onMove = viewModel::moveExercise,
                        onLink = viewModel::linkExercises,
                        onUnlink = viewModel::unlinkExercises,
                        onSetSets = viewModel::setExerciseSets,
                        onSetReps = viewModel::setExerciseReps,
                        onResetReps = viewModel::resetExerciseReps,
                        onResetWeight = viewModel::resetExerciseWeight,
                        suggestWeight = viewModel::suggestedWeight,
                        onEditLocation = { locationId ->
                            onEditLocation(locationId)
                        },
                        onExerciseTap = onExerciseTap,
                        hasSavedWorkouts = savedWorkouts?.isNotEmpty() != false,
                        onAddExercise = { dialog = PreviewDialog.ADD },
                        onLoadWorkout = { dialog = PreviewDialog.LOAD },
                        onAppendWorkout = { dialog = PreviewDialog.APPEND },
                        onSaveWorkout = { dialog = PreviewDialog.SAVE },
                        onRandomize = viewModel::randomizeWorkout,
                    )
                    when (dialog) {
                        PreviewDialog.ADD -> ExercisePickerSheet(
                            exercises = allExercises,
                            excludeIds = plannedIds,
                            onPick = { id -> dialog = null; viewModel.addExercise(id) },
                            onDismiss = { dialog = null },
                        )
                        PreviewDialog.LOAD -> SavedWorkoutPickerDialog(
                            title = "Load a workout",
                            workouts = savedWorkouts,
                            onPick = { id ->
                                if (s.edited) {
                                    pendingLoadId = id
                                    dialog = PreviewDialog.CONFIRM_LOAD
                                } else { dialog = null; viewModel.loadSavedWorkout(id) }
                            },
                            onDismiss = { dialog = null; pendingLoadId = null },
                        )
                        PreviewDialog.CONFIRM_LOAD -> AlertDialog(
                            onDismissRequest = { dialog = null; pendingLoadId = null },
                            title = { Text("Replace the current plan?") },
                            text = { Text("Your edits to this plan will be lost.") },
                            confirmButton = {
                                TextButton(onClick = {
                                    dialog = null
                                    pendingLoadId?.let(viewModel::loadSavedWorkout)
                                    pendingLoadId = null
                                }) { Text("Replace") }
                            },
                            dismissButton = {
                                TextButton(onClick = { dialog = null; pendingLoadId = null }) { Text("Cancel") }
                            },
                        )
                        PreviewDialog.APPEND -> SavedWorkoutPickerDialog(
                            title = "Append a workout",
                            workouts = savedWorkouts,
                            onPick = { id -> dialog = null; viewModel.appendSavedWorkout(id) },
                            onDismiss = { dialog = null },
                        )
                        PreviewDialog.SAVE -> NameDialog(
                            title = "Save as workout",
                            placeholder = SavedWorkoutNaming.defaultName(s.plan.exercises.map { it.exercise.name }),
                            onConfirm = { name -> dialog = null; viewModel.saveCurrentPlan(name) },
                            onDismiss = { dialog = null },
                        )
                        null -> Unit
                    }
                    s.detraining?.let { notice ->
                        val weeks = notice.weeksOff
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    "Welcome back — it's been $weeks weeks. " +
                                        "We've started you a little lighter; it'll climb back as you go.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = viewModel::dismissDetrainingNotice) { Text("Got it") }
                            }
                        }
                    }
                }
                is WorkoutState.ActiveSet -> {
                    var showWeightDialog by rememberSaveable(s.exerciseIndex, s.setIndex, s.warmupSetIndex) {
                        mutableStateOf(false)
                    }
                    var showEndDialog by remember { mutableStateOf(false) }
                    val planned = s.plannedExercise
                    val weightAdjustable = planned.sessionWeight > 0f && !planned.exercise.isTimed
                    val actions: @Composable () -> Unit = {
                        SetActionsMenu(
                            weightAdjustable = weightAdjustable,
                            onAdjustWeight = { showWeightDialog = true },
                            onSwapNoEquipment = { viewModel.swapCurrentExercise(ExerciseRemovalReason.NO_EQUIPMENT) },
                            onSwapDislike = { viewModel.swapCurrentExercise(ExerciseRemovalReason.DISLIKE) },
                            onEndExercise = { viewModel.endCurrentExercise() },
                            onEndWorkout = { showEndDialog = true },
                        )
                    }
                    if (showWeightDialog) {
                        WeightAdjustDialog(
                            exerciseName = planned.exercise.name,
                            startWeight = planned.sessionWeight,
                            usesBarPlates = planned.exercise.usesBarPlates,
                            weightUnit = weightUnit,
                            onConfirm = { newWeight ->
                                showWeightDialog = false
                                viewModel.setActiveSetWeight(newWeight)
                            },
                            onDismiss = { showWeightDialog = false },
                        )
                    }
                    if (showEndDialog) {
                        EndWorkoutDialog(
                            onSave = { showEndDialog = false; viewModel.stopWorkout() },
                            onDiscard = { showEndDialog = false; viewModel.discardWorkout() },
                            onDismiss = { showEndDialog = false },
                        )
                    }
                    if (s.warmupSetIndex != null) {
                        WarmupSetContent(
                            state = s,
                            weightUnit = weightUnit,
                            onDone = viewModel::completeWarmupSet,
                            actions = actions,
                        )
                    } else {
                        ActiveSetContent(
                            state = s,
                            weightUnit = weightUnit,
                            onFeedback = viewModel::recordFeedback,
                            onStartTimedSet = viewModel::startTimedSet,
                            actions = actions,
                        )
                    }
                }
                is WorkoutState.Resting -> RestingContent(
                    state = s,
                    weightUnit = weightUnit,
                    onSkipRest = viewModel::skipRest,
                    onUndo = viewModel::undoLastSet,
                    onReduceWeight = viewModel::reduceExerciseWeight,
                )
                is WorkoutState.Done -> DoneContent(
                    doneSummary = doneSummary,
                    highlight = doneHighlight,
                    stravaState = stravaState,
                    onExportToStrava = viewModel::onExportToStrava,
                    onDone = viewModel::completeWorkout,
                )
            }
        }
    }
}

private enum class PreviewDialog { ADD, LOAD, CONFIRM_LOAD, APPEND, SAVE }
