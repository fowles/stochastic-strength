package io.github.fowles.stochastic_strength.ui.savedworkouts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.fowles.stochastic_strength.domain.WorkoutRepository
import io.github.fowles.stochastic_strength.domain.model.SavedWorkoutDetail
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SavedWorkoutsViewModel(private val repository: WorkoutRepository) : ViewModel() {
    val workouts: StateFlow<List<SavedWorkoutDetail>?> = repository.observeSavedWorkouts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // A new workout is not a row until the editor has something to save: see
    // SavedWorkoutEditViewModel.NEW_WORKOUT_ID.

    fun delete(id: Long) {
        viewModelScope.launch { repository.deleteSavedWorkout(id) }
    }
}
