package io.github.fowles.stochastic_strength.ui.locations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.fowles.stochastic_strength.AppContainer
import io.github.fowles.stochastic_strength.data.model.KnownLocation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface LocationsState {
    data object Loading : LocationsState
    data class Loaded(val locations: List<KnownLocation>) : LocationsState
}

class LocationsViewModel(container: AppContainer) : ViewModel() {
    private val repository = container.workoutRepository

    private val _state = MutableStateFlow<LocationsState>(LocationsState.Loading)
    val state: StateFlow<LocationsState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeLocations().collect { locations ->
                _state.value = LocationsState.Loaded(locations)
            }
        }
    }
}
