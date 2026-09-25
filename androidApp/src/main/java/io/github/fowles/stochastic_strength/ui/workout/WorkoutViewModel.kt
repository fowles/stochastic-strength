package io.github.fowles.stochastic_strength.ui.workout

import android.app.Application
import android.content.Intent
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.fowles.stochastic_strength.StochasticStrengthApp
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.data.model.WeightUnit
import io.github.fowles.stochastic_strength.domain.RepRangePicker
import io.github.fowles.stochastic_strength.domain.WorkoutGenerator
import io.github.fowles.stochastic_strength.domain.model.PlannedExercise
import io.github.fowles.stochastic_strength.domain.model.SavedWorkoutDetail
import io.github.fowles.stochastic_strength.notification.WorkoutNotificationService
import io.github.fowles.stochastic_strength.ui.WorkoutSummaryData
import io.github.fowles.stochastic_strength.ui.loadWorkoutSummary
import io.github.fowles.stochastic_strength.ui.strava.StravaExportController
import io.github.fowles.stochastic_strength.ui.strava.StravaExportState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

class WorkoutViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as StochasticStrengthApp

    private val controller = WorkoutSessionController(
        database = app.database,
        repository = app.workoutRepository,
        bus = app.workoutSessionBus,
        scope = viewModelScope,
        onVibrate = ::vibrate,
    )

    val state: StateFlow<WorkoutState> = controller.state
    val navigationEvent: Flow<NavigationEvent> = controller.navigationEvent

    private val _weightUnit = MutableStateFlow(WeightUnit.KG)
    val weightUnit: StateFlow<WeightUnit> = _weightUnit.asStateFlow()

    private val _doneSummary = MutableStateFlow<WorkoutSummaryData?>(null)
    val doneSummary: StateFlow<WorkoutSummaryData?> = _doneSummary.asStateFlow()

    private val _doneHighlight = MutableStateFlow<String?>(null)
    val doneHighlight: StateFlow<String?> = _doneHighlight.asStateFlow()

    /** Null until the first emission arrives, so the UI can tell "unknown" from "empty". */
    val savedWorkouts: StateFlow<List<SavedWorkoutDetail>?> = app.workoutRepository.observeSavedWorkouts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val allExercises: StateFlow<List<Exercise>> = app.workoutRepository.observeAllExercises()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val stravaController = StravaExportController(app.stravaExporter, app.database, app.applicationScope)
    val stravaState: StateFlow<StravaExportState> = stravaController.state

    private var preferredExerciseCount: Int = WorkoutGenerator.DEFAULT_EXERCISE_COUNT
    private var preferredRepMin: Int = DEFAULT_REP_MIN
    private var preferredRepMax: Int = DEFAULT_REP_MAX

    init {
        viewModelScope.launch {
            val profile = app.database.userProfileDao().getProfile()
            _weightUnit.value = profile?.weightUnit ?: WeightUnit.KG
            preferredExerciseCount = profile?.preferredExerciseCount ?: WorkoutGenerator.DEFAULT_EXERCISE_COUNT
            preferredRepMin = profile?.preferredRepMin ?: DEFAULT_REP_MIN
            preferredRepMax = profile?.preferredRepMax ?: DEFAULT_REP_MAX
            // A workout the last process was killed in: pick it up where it stopped instead of planning anew.
            app.container.takeResumableSessionId()?.let { id ->
                if (controller.resumeSession(id, _weightUnit.value)) return@launch
            }
            val resolved = app.container.locationResolver.resolve()
            val routine = controller.initializeSession(
                locationId = resolved.locationId,
                locationName = resolved.locationName,
                preferredExerciseCount = preferredExerciseCount,
                preferredRepMin = preferredRepMin,
                preferredRepMax = preferredRepMax,
                weightUnit = _weightUnit.value,
            )
            // The routine heuristic acted on the user's behalf, so say so — and transiently, since
            // there is nothing here for them to decide.
            if (routine != null) _message.value = "Loaded \"${routine.displayName}\""
            // Reverse geocoding only supplies the display name, never the equipment filter, so it
            // must never hold up the workout: fill the name in later.
            resolved.pendingGeocode?.let { pending ->
                launch {
                    app.container.locationResolver.nameFromGeocode(pending)?.let { controller.updateLocationName(it) }
                }
            }
        }
        viewModelScope.launch {
            app.workoutSessionBus.commandFlow.collect { command ->
                when (command) {
                    is WorkoutCommand.RecordFeedback -> controller.recordFeedback(command.feedback)
                    WorkoutCommand.SkipRest -> controller.skipRest()
                    WorkoutCommand.CompleteWarmupSet -> controller.completeWarmupSet()
                    WorkoutCommand.StartTimedSet -> controller.startTimedSet()
                }
            }
        }
        viewModelScope.launch {
            var serviceStarted = false
            app.workoutSessionBus.notificationState.collect { s ->
                if (!serviceStarted && s != null) {
                    serviceStarted = true
                    app.startForegroundService(Intent(app, WorkoutNotificationService::class.java))
                }
            }
        }
        viewModelScope.launch {
            controller.state.collect { s ->
                when {
                    s is WorkoutState.Done && _doneSummary.value == null -> {
                        _doneSummary.value = loadWorkoutSummary(app.database, s.sessionId)
                        _doneHighlight.value = withContext(Dispatchers.Default) {
                            app.workoutRepository.buildSessionHighlight(
                                sessionId = s.sessionId,
                                weightUnit = _weightUnit.value,
                                nowMs = System.currentTimeMillis(),
                                random = Random(s.sessionId),
                            )
                        }
                    }
                    s !is WorkoutState.Done -> {
                        _doneSummary.value = null
                        _doneHighlight.value = null
                    }
                }
            }
        }
    }

    fun setExerciseCount(targetCount: Int) {
        controller.adjustExerciseCount(targetCount)
        if (targetCount != preferredExerciseCount) {
            preferredExerciseCount = targetCount
            viewModelScope.launch {
                val profile = app.database.userProfileDao().getProfile() ?: return@launch
                app.database.userProfileDao().insert(profile.copy(preferredExerciseCount = targetCount))
            }
        }
    }

    fun setRepRange(repMin: Int, repMax: Int) {
        controller.setRepRange(repMin, repMax)
        if (repMin != preferredRepMin || repMax != preferredRepMax) {
            preferredRepMin = repMin
            preferredRepMax = repMax
            viewModelScope.launch {
                val profile = app.database.userProfileDao().getProfile() ?: return@launch
                app.database.userProfileDao().insert(
                    profile.copy(preferredRepMin = repMin, preferredRepMax = repMax)
                )
            }
        }
    }

    fun clearMessage() { _message.value = null }

    fun addExercise(exerciseId: Long) = controller.addExercise(exerciseId)
    fun loadSavedWorkout(id: Long) = controller.loadSavedWorkout(id)
    fun randomizeWorkout() = controller.randomizeWorkout()
    fun appendSavedWorkout(id: Long) = controller.appendSavedWorkout(id)

    fun saveCurrentPlan(name: String) {
        viewModelScope.launch {
            val saved = controller.saveCurrentPlan(name)
            _message.value = if (saved != null) "Saved \"${saved.displayName}\"" else "Nothing to save"
        }
    }

    fun dismissDetrainingNotice() = controller.dismissDetrainingNotice()
    fun startFirstExercise() = controller.startFirstExercise()
    fun replaceExercise(exerciseId: Long, reason: ExerciseRemovalReason) = controller.replaceExercise(exerciseId, reason)
    fun adjustExerciseWeight(exerciseId: Long, steps: Int) = controller.adjustExerciseWeight(exerciseId, steps)
    fun suggestedWeight(pe: PlannedExercise): Float = controller.suggestedWeight(pe)
    fun setExerciseReps(exerciseId: Long, reps: Int) = controller.setExerciseReps(exerciseId, reps)
    fun resetExerciseReps(exerciseId: Long) = controller.resetExerciseReps(exerciseId)
    fun resetExerciseWeight(exerciseId: Long) = controller.resetExerciseWeight(exerciseId)
    fun moveExercise(from: Int, to: Int) = controller.moveExercise(from, to)
    fun linkExercises(rowIndex: Int) = controller.linkExercises(rowIndex)
    fun unlinkExercises(rowIndex: Int) = controller.unlinkExercises(rowIndex)
    fun setExerciseSets(exerciseId: Long, sets: Int) = controller.setExerciseSets(exerciseId, sets)
    fun completeWarmupSet() = controller.completeWarmupSet()
    fun startTimedSet() = controller.startTimedSet()
    fun recordFeedback(feedback: SetFeedback) = controller.recordFeedback(feedback)
    fun undoLastSet() = controller.undoLastSet()
    fun skipRest() = controller.skipRest()
    fun reduceExerciseWeight(completedReps: Int) = controller.reduceExerciseWeight(completedReps)
    fun completeWorkout() = controller.completeWorkout()
    fun setActiveSetWeight(newWeight: Float) = controller.setActiveSetWeight(newWeight)
    fun swapCurrentExercise(reason: ExerciseRemovalReason) = controller.swapCurrentExercise(reason)
    fun stopWorkout() = controller.stopWorkout()
    fun discardWorkout() = controller.discardWorkout()
    fun endCurrentExercise() = controller.endCurrentExercise()

    fun onResumed() {
        if (controller.state.value is WorkoutState.PlanPreview) {
            controller.onLocationRefreshed()
        }
        val done = controller.state.value as? WorkoutState.Done
        if (done != null) stravaController.onResumedWaitingForAuth(done.sessionId, _weightUnit.value)
    }

    fun onExportToStrava() {
        val done = controller.state.value as? WorkoutState.Done ?: return
        stravaController.export(done.sessionId, _weightUnit.value)
    }

    fun onStravaAuthUrlLaunched() = stravaController.onAuthUrlLaunched()
    fun onStravaMessageShown() = stravaController.onMessageShown()

    private fun vibrate() {
        val vibrator = app.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
        val effect = VibrationEffect.startComposition()
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD)
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 80)
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 80)
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 80)
            .compose()
        vibrator.vibrate(effect)
    }

    companion object {
        const val DEFAULT_REP_MIN = RepRangePicker.DEFAULT_MIN
        const val DEFAULT_REP_MAX = RepRangePicker.DEFAULT_MAX
    }
}
