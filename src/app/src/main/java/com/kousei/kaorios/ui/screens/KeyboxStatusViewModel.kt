package com.kousei.kaorios.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kousei.kaorios.data.KeyboxStatus
import com.kousei.kaorios.data.KeyboxStatusRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal sealed interface KeyboxStatusState {
    data object Loading : KeyboxStatusState
    data class Ready(val value: KeyboxStatus) : KeyboxStatusState
    data object Error : KeyboxStatusState
}

internal class KeyboxStatusViewModel : ViewModel() {
    var state: KeyboxStatusState by mutableStateOf(KeyboxStatusState.Loading)
        private set
    private var request: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        if (request?.isActive == true) return
        request = viewModelScope.launch {
            state = KeyboxStatusState.Loading
            try {
                state = KeyboxStatusState.Ready(KeyboxStatusRepository.fetch())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state = KeyboxStatusState.Error
            }
        }
    }
}
