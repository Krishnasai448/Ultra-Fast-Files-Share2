package com.ultrafast.filesshare.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrafast.filesshare.AppContainer
import com.ultrafast.filesshare.data.AppSettings
import com.ultrafast.filesshare.data.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = container.settingsRepository.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        AppSettings(deviceName = container.settingsRepository.defaultDeviceName())
    )

    fun setDeviceName(name: String) {
        viewModelScope.launch { container.settingsRepository.setDeviceName(name) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.settingsRepository.setThemeMode(mode) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setNotificationsEnabled(enabled) }
    }

    fun setAutoAcceptConnections(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setAutoAcceptConnections(enabled) }
    }

    fun setDestinationTreeUri(uriString: String?) {
        viewModelScope.launch { container.settingsRepository.setDestinationTreeUri(uriString) }
    }

    fun clearHistory() {
        viewModelScope.launch { container.historyRepository.clear() }
    }

    fun folderLabel(treeUriString: String?): String =
        container.storageManager.folderLabel(treeUriString)
}
