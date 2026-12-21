package com.ultrafast.filesshare.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrafast.filesshare.AppContainer
import kotlinx.coroutines.launch

class HistoryViewModel(private val container: AppContainer) : ViewModel() {
    val records = container.historyRepository.records

    fun clearHistory() {
        viewModelScope.launch {
            container.historyRepository.clear()
        }
    }
}
