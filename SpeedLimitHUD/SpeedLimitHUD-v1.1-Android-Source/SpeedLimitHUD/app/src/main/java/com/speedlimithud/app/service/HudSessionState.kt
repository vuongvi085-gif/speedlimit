package com.speedlimithud.app.service

import com.speedlimithud.app.domain.model.HudUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object HudSessionState {
    private val _state = MutableStateFlow(HudUiState())
    val state: StateFlow<HudUiState> = _state.asStateFlow()

    fun update(transform: (HudUiState) -> HudUiState) {
        _state.value = transform(_state.value)
    }

    fun resetServiceFlags() {
        _state.value = _state.value.copy(
            isServiceRunning = false,
            isHudVisible = false,
            gpsStatusText = "Đã tắt HUD"
        )
    }
}
