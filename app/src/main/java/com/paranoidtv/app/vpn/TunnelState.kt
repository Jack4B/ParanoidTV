package com.paranoidtv.app.vpn

import com.paranoidtv.app.model.MaskingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class TunnelStatus {
    STOPPED,
    STARTING,
    STARTED,
    STOPPING,
    KILL_SWITCH_BLOCKED,
}

data class TunnelState(
    val status: TunnelStatus = TunnelStatus.STOPPED,
    val activeProfileName: String? = null,
    val activeMode: MaskingMode? = null,
    val activeEndpoint: String? = null,
    val tunIp: String? = null,
    val pingMs: Int? = null,
    val connectedAtElapsedMs: Long? = null,
    val uplinkBytes: Long = 0L,
    val downlinkBytes: Long = 0L,
    val uplinkSpeedBps: Long = 0L,
    val downlinkSpeedBps: Long = 0L,
    val downlinkHistory: List<Long> = emptyList(),
    val uplinkHistory: List<Long> = emptyList(),
    val errorMessage: String? = null,
    val alwaysOnLockdown: Boolean = false,
) {
    companion object {
        const val MAX_HISTORY_SAMPLES = 28
    }
}

object TunnelStateHolder {
    private val _state = MutableStateFlow(TunnelState())
    val state: StateFlow<TunnelState> = _state.asStateFlow()

    val current: TunnelState get() = _state.value

    fun update(transform: (TunnelState) -> TunnelState) {
        _state.update(transform)
    }

    fun recordTrafficSample(upTotal: Long, downTotal: Long, upBps: Long, downBps: Long) {
        update { prev ->
            val nextDown = (prev.downlinkHistory + downBps).takeLast(TunnelState.MAX_HISTORY_SAMPLES)
            val nextUp = (prev.uplinkHistory + upBps).takeLast(TunnelState.MAX_HISTORY_SAMPLES)
            prev.copy(
                uplinkBytes = upTotal,
                downlinkBytes = downTotal,
                uplinkSpeedBps = upBps,
                downlinkSpeedBps = downBps,
                downlinkHistory = nextDown,
                uplinkHistory = nextUp,
            )
        }
    }
}
