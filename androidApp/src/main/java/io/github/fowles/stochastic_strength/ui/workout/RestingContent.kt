package io.github.fowles.stochastic_strength.ui.workout

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.data.model.WeightUnit
import io.github.fowles.stochastic_strength.data.model.usesBarPlates
import io.github.fowles.stochastic_strength.domain.CircuitStructure
import io.github.fowles.stochastic_strength.domain.WorkoutProgress
import io.github.fowles.stochastic_strength.ui.components.RowPlace
import io.github.fowles.stochastic_strength.ui.components.rowPlace
import io.github.fowles.stochastic_strength.domain.DefaultProgressionEngine
import io.github.fowles.stochastic_strength.domain.WeightFormatter
import io.github.fowles.stochastic_strength.domain.WorkoutSequence
import io.github.fowles.stochastic_strength.domain.model.PlannedExercise
import kotlinx.coroutines.flow.first

@Composable
internal fun RestingContent(
    state: WorkoutState.Resting,
    weightUnit: WeightUnit,
    onSkipRest: () -> Unit,
    onUndo: () -> Unit,
    onReduceWeight: (Int) -> Unit,
) {
    val plan = state.plan
    val nextStep = WorkoutSequence.next(plan.exercises, state.done)

    val targetProgress = state.secondsRemaining / WorkoutSessionController.REST_SECONDS.toFloat()
    val animatedProgress = remember { Animatable(targetProgress) }
    LaunchedEffect(state.secondsRemaining) {
        animatedProgress.animateTo(
            targetValue = targetProgress,
            animationSpec = tween(durationMillis = 1000, easing = LinearEasing),
        )
    }

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val progressColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .weight(0.6f)
                .fillMaxWidth(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Rest", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                val subtitle = when (state.staged?.kind) {
                    StagedKind.STOP_WORKOUT -> "Finishing workout"
                    StagedKind.END_EXERCISE -> "Exercise stopped"
                    StagedKind.SWAP -> "Swapped exercise"
                    StagedKind.ADJUST_WEIGHT -> "Weight changed"
                    StagedKind.WARMUP_DONE -> "Warmup complete"
                    null -> {
                        val weighted = state.plan.exercises[state.exerciseIndex].isWeighted
                        "Logged: ${state.lastFeedback?.displayLabel(weighted) ?: ""}"
                    }
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(24.dp))
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(180.dp)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokeWidth = 12.dp.toPx()
                        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                        val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)
                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                            topLeft = topLeft,
                            size = arcSize,
                        )
                        drawArc(
                            color = progressColor,
                            startAngle = -90f + (1f - animatedProgress.value) * 360f,
                            sweepAngle = animatedProgress.value * 360f,
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                            topLeft = topLeft,
                            size = arcSize,
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${state.secondsRemaining}", style = MaterialTheme.typography.displayLarge)
                        Text("seconds", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onUndo) { Text("Undo") }
                    OutlinedButton(onClick = onSkipRest) { Text("Skip Rest") }
                }
                state.restQuip?.let { quip ->
                    Spacer(Modifier.height(16.dp))
                    Text(
                        quip,
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        // Card area — always 20% regardless of card visibility
        Box(
            modifier = Modifier
                .weight(0.2f)
                .fillMaxWidth(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val plannedExercise = state.plan.exercises[state.exerciseIndex]
            val moreSetsForThisExercise =
                (state.done[plannedExercise.exercise.id] ?: 0) < plannedExercise.sets
            val isWeighted = plannedExercise.isWeighted
            // In a circuit the next set usually belongs to a different exercise even with sets left here.
            val nextUp = nextStep?.takeIf { it.exerciseIndex != state.exerciseIndex }
                ?.let { it to plan.exercises[it.exerciseIndex] }
            val weightReduced = plannedExercise.sessionWeight != state.weightAtSetStart
            // The reduction only describes what's next when the next real set is this same
            // exercise (always true when solo); in a circuit the next set belongs to another
            // member, so the reduced-weight card would be naming the wrong exercise's weight.
            val reductionAppliesToNext = WorkoutSequence.isNextStepFor(nextStep, state.exerciseIndex)

            val staged = state.staged
            when {
                staged != null -> {
                    val commitTarget = staged.commitTarget
                    val up = commitTarget?.let { it.plan.exercises.getOrNull(it.exerciseIndex) }
                    if (up != null) {
                        val isWarmupDone = staged.kind == StagedKind.WARMUP_DONE
                        val warmup = if (isWarmupDone) null
                                     else commitTarget.warmupSetIndex?.let { up.warmupSets.getOrNull(it) }
                        // Same rule as the "Next up" branch below: a warmup set has no round, but
                        // any real set of a circuit member does, and the commit target can be one.
                        val roundLabel = if (warmup != null) null
                                         else WorkoutSequence.circuitRoundLabel(
                                             commitTarget.plan.exercises,
                                             WorkoutSequence.Step(commitTarget.exerciseIndex, commitTarget.setIndex),
                                         )
                        NextExerciseCard(
                            title = if (isWarmupDone) "First set"
                                    else if (warmup != null) "Warm up"
                                    else "Up next",
                            exerciseName = up.exercise.name,
                            roundLabel = roundLabel,
                            weight = warmup?.weight ?: up.sessionWeight,
                            usesBarPlates = up.exercise.usesBarPlates,
                            weightUnit = weightUnit,
                        )
                    }
                }
                state.lastFeedback == SetFeedback.TOO_HARD && !state.weightReductionApplied
                    && !plannedExercise.exercise.isTimed -> {
                    WeightReductionCard(
                        sessionReps = plannedExercise.sessionReps,
                        sessionWeight = plannedExercise.sessionWeight,
                        weightUnit = weightUnit,
                        applied = false,
                        showWeightDelta = moreSetsForThisExercise && isWeighted,
                        onRepsSelected = onReduceWeight,
                    )
                }
                state.lastFeedback == SetFeedback.TOO_HARD && state.weightReductionApplied
                    && moreSetsForThisExercise && weightReduced && reductionAppliesToNext -> {
                    NextExerciseCard(
                        title = "Reduced weight",
                        exerciseName = plannedExercise.exercise.name,
                        weight = plannedExercise.sessionWeight,
                        usesBarPlates = plannedExercise.exercise.usesBarPlates,
                        weightUnit = weightUnit,
                    )
                }
                nextUp != null -> {
                    val (step, nextExercise) = nextUp
                    val warmup = nextExercise.warmupSets.firstOrNull().takeIf { step.setIndex == 0 }
                    val roundLabel = if (warmup != null) null
                                      else WorkoutSequence.circuitRoundLabel(plan.exercises, step)
                    NextExerciseCard(
                        title = if (warmup != null) "Warm up" else "Next up",
                        exerciseName = nextExercise.exercise.name,
                        roundLabel = roundLabel,
                        weight = warmup?.weight ?: nextExercise.sessionWeight,
                        usesBarPlates = nextExercise.exercise.usesBarPlates,
                        weightUnit = weightUnit,
                    )
                }
            }
        }
        // Exercises — always 20%
        // For a staged action the rest precedes the commit-target exercise, so "in progress"
        // follows the commit target.
        val commitTarget = state.staged?.commitTarget
        RemainingExerciseList(
            exercises = (commitTarget?.plan ?: plan).exercises,
            done = state.done,
            currentExerciseIndex = commitTarget?.exerciseIndex ?: nextStep?.exerciseIndex ?: -1,
            modifier = Modifier.weight(0.2f),
        )
    }
}

@Composable
private fun WeightReductionCard(
    sessionReps: Int,
    sessionWeight: Float,
    weightUnit: WeightUnit,
    applied: Boolean,
    showWeightDelta: Boolean,
    onRepsSelected: (Int) -> Unit,
) {
    val errorColor = MaterialTheme.colorScheme.error
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (applied) 0f else 1f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "How many reps did you complete?",
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(sessionReps) { reps ->
                val newWeight = WeightFormatter.round(
                    maxOf(0.5f, DefaultProgressionEngine.scaleReps(sessionWeight, from = maxOf(1, reps), to = sessionReps)),
                    weightUnit,
                )
                val delta = sessionWeight - newWeight
                OutlinedButton(
                    onClick = { onRepsSelected(reps) },
                    enabled = !applied,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$reps", style = MaterialTheme.typography.labelLarge)
                        if (showWeightDelta && delta > 0f) {
                            Text(
                                "↓ ${WeightFormatter.format(delta, weightUnit)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = errorColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NextExerciseCard(
    title: String,
    exerciseName: String,
    weight: Float,
    usesBarPlates: Boolean,
    weightUnit: WeightUnit,
    roundLabel: String? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            buildString {
                append(title); append(": "); append(exerciseName)
                if (roundLabel != null) { append(" · "); append(roundLabel) }
            },
            style = MaterialTheme.typography.labelLarge,
        )
        if (weight > 0f) {
            val plates = if (usesBarPlates)
                WeightFormatter.platesPerSide(weight, weightUnit) else null
            val weightLine = buildString {
                append(WeightFormatter.format(weight, weightUnit))
                if (plates != null) append(" • $plates")
            }
            Text(
                weightLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RemainingExerciseList(
    exercises: List<PlannedExercise>,
    done: Map<Long, Int>,
    currentExerciseIndex: Int,
    modifier: Modifier = Modifier,
) {
    val inProgressIndex = currentExerciseIndex
    val listState = rememberLazyListState()
    LaunchedEffect(inProgressIndex) {
        if (inProgressIndex >= 0) {
            // +1 because item 0 is the sticky header; negative offset places item at ~1/3 from top
            val viewportHeight = snapshotFlow { listState.layoutInfo.viewportSize.height }
                .first { it > 0 }
            listState.scrollToItem(
                index = inProgressIndex + 1,
                scrollOffset = -(viewportHeight * 2 / 5),
            )
        }
    }
    val rows = remember(exercises, done, inProgressIndex) {
        WorkoutProgress.rows(exercises, done, inProgressIndex)
    }
    val blocks = remember(exercises) { CircuitStructure.blocks(exercises) }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Bottom,
    ) {
        stickyHeader(key = "header") {
            Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                Text(
                    "Exercises",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            }
        }
        // One item per exercise (not per block) so the scroll target above stays an exercise index.
        for (block in blocks) for (i in block.indices) {
            val planned = exercises[i]
            item(key = planned.exercise.id) {
                RemainingExerciseRow(name = planned.exercise.name, row = rows[i], place = rowPlace(block, i))
            }
        }
    }
}

@Composable
private fun RemainingExerciseRow(name: String, row: WorkoutProgress.Row, place: RowPlace) {
    val iconTint = when (row.status) {
        WorkoutProgress.Status.UP_NEXT -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val nameColor = when (row.status) {
        WorkoutProgress.Status.DONE -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    val railColor = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // The same rail as the plan rows: it joins a circuit's status icons, stopping short of
            // each icon so the glyph stays legible.
            .drawBehind {
                val x = RAIL_ICON_SIZE.toPx() / 2
                val gap = RAIL_ICON_SIZE.toPx() / 2 + 1.dp.toPx()
                val mid = size.height / 2
                fun rail(from: Float, to: Float) =
                    drawLine(railColor, Offset(x, from), Offset(x, to), strokeWidth = 2.dp.toPx())
                if (place == RowPlace.MIDDLE || place == RowPlace.LAST) rail(0f, mid - gap)
                if (place == RowPlace.FIRST || place == RowPlace.MIDDLE) rail(mid + gap, size.height)
            }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = when (row.status) {
                WorkoutProgress.Status.DONE, WorkoutProgress.Status.DONE_THIS_ROUND -> Icons.Filled.CheckCircle
                WorkoutProgress.Status.UP_NEXT -> Icons.Filled.PlayArrow
                WorkoutProgress.Status.PENDING -> Icons.Outlined.CheckCircle
            },
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(RAIL_ICON_SIZE),
        )
        Text(
            name,
            style = MaterialTheme.typography.bodyMedium,
            color = nameColor,
            modifier = Modifier.weight(1f),
        )
        row.label?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val RAIL_ICON_SIZE = 16.dp
