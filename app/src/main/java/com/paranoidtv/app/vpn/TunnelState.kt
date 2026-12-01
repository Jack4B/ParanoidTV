package com.paranoidtv.app.vpn

import com.paranoidtv.app.model.MaskingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
    val pingMs: Int? = null,
    val uplinkBytes: Long = 0L,
    val downlinkBytes: Long = 0L,
    val errorMessage: String? = null,
    val alwaysOnLockdown: Boolean = false,
)

object TunnelStateHolder {
    private val _state = MutableStateFlow(TunnelState())
    val state: StateFlow<TunnelState> = _state.asStateFlow()

    val current: TunnelState get() = _state.value

    fun update(transform: (TunnelState) -> TunnelState) {
        _state.value = transform(_state.value)
    }
}
