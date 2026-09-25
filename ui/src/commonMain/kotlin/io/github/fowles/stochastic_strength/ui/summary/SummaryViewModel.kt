package io.github.fowles.stochastic_strength.ui.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.fowles.stochastic_strength.AppContainer
import io.github.fowles.stochastic_strength.data.model.WeightUnit
import io.github.fowles.stochastic_strength.ui.WorkoutSummaryData
import io.github.fowles.stochastic_strength.ui.loadWorkoutSummary
import io.github.fowles.stochastic_strength.ui.strava.StravaExportController
import io.github.fowles.stochastic_strength.ui.strava.StravaExportState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch


class SummaryViewModel(
    private val container: AppContainer,
    private val sessionId: Long,
) : ViewModel() {
    val summary: StateFlow<WorkoutSummaryData?> = flow {
        emit(loadWorkoutSummary(container.database, sessionId))
    }.stateIn(viewModelScope, SharingStarted.Lazily, null)

    private val stravaController =
        StravaExportController(container.stravaExporter, container.database, container.applicationScope, container.logger)
    val stravaState: StateFlow<StravaExportState> = stravaController.state

    init {
        viewModelScope.launch {
            val session = container.database.workoutSessionDao().getById(sessionId)
            val activityId = session?.stravaActivityId
            if (activityId != null) {
                stravaController.setState(StravaExportState.Success(activityId))
            }
        }
    }

    fun onExportToStrava() {
        val weightUnit = summary.value?.weightUnit ?: WeightUnit.KG
        stravaController.export(sessionId, weightUnit)
    }

    fun onReexportToStrava() {
        val weightUnit = summary.value?.weightUnit ?: WeightUnit.KG
        stravaController.reexport(sessionId, weightUnit)
    }

    fun onStravaAuthUrlLaunched() = stravaController.onAuthUrlLaunched()

    fun onResumed() {
        val weightUnit = summary.value?.weightUnit ?: WeightUnit.KG
        stravaController.onResumedWaitingForAuth(sessionId, weightUnit)
    }

    fun onStravaMessageShown() = stravaController.onMessageShown()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }

    fun saveAsWorkout(name: String) {
        viewModelScope.launch {
            val id = container.workoutRepository.saveSessionAsWorkout(sessionId, name)
            val shownAs = container.workoutRepository.getSavedWorkout(id)?.displayName ?: name
            _message.value = "Saved \"$shownAs\""
        }
    }
}
