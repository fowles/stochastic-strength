package io.github.fowles.stochastic_strength.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.fowles.stochastic_strength.AppContainer
import io.github.fowles.stochastic_strength.data.model.Sex
import io.github.fowles.stochastic_strength.data.model.StrengthLevel
import io.github.fowles.stochastic_strength.data.model.WeightUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface HomeState {
    data object Loading : HomeState
    data object ProfileSetup : HomeState
    data object Ready : HomeState
}

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.workoutRepository

    private val _state = MutableStateFlow<HomeState>(HomeState.Loading)
    val state: StateFlow<HomeState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val profile = container.database.userProfileDao().getProfile()
            _state.value = if (profile == null) HomeState.ProfileSetup else HomeState.Ready
        }
    }

    fun submitProfile(sex: Sex, strengthLevel: StrengthLevel, weightUnit: WeightUnit) {
        viewModelScope.launch {
            repository.seedInitialWeights(sex, strengthLevel, weightUnit)
            container.seedDebugData()
            _state.value = HomeState.Ready
        }
    }
}
