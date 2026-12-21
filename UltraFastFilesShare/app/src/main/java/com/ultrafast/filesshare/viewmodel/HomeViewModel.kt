package com.ultrafast.filesshare.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrafast.filesshare.AppContainer
import com.ultrafast.filesshare.data.AppSettings
import com.ultrafast.filesshare.utils.NearbyPermissions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** Snapshot of the radios Nearby Connections needs. Refreshed on every screen resume. */
data class RadioUiState(
    val bluetoothAvailable: Boolean = true,
    val bluetoothEnabled: Boolean = false,
    val wifiEnabled: Boolean = false,
    /** Only meaningful below Android 12 (API 31); true otherwise. */
    val locationEnabled: Boolean = true
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = container.settingsRepository.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        AppSettings(deviceName = container.settingsRepository.defaultDeviceName())
    )

    val history = container.historyRepository.records
    val connectionState = container.connectionManager.state
    val transferState = container.transferManager.state

    private val _radios = MutableStateFlow(RadioUiState())
    val radios: StateFlow<RadioUiState> = _radios

    fun refreshRadios() {
        val ctx = container.appContext
        _radios.value = RadioUiState(
            bluetoothAvailable = NearbyPermissions.isBluetoothAvailable(ctx),
            bluetoothEnabled = NearbyPermissions.isBluetoothEnabled(ctx),
            wifiEnabled = NearbyPermissions.isWifiEnabled(ctx),
            locationEnabled = NearbyPermissions.isLocationEnabled(ctx)
        )
    }
}
