package com.ultrafast.filesshare.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ultrafast.filesshare.AppContainer
import com.ultrafast.filesshare.ui.screens.HistoryScreen
import com.ultrafast.filesshare.ui.screens.HomeScreen
import com.ultrafast.filesshare.ui.screens.QrScannerScreen
import com.ultrafast.filesshare.ui.screens.ReceiveScreen
import com.ultrafast.filesshare.ui.screens.SendScreen
import com.ultrafast.filesshare.ui.screens.SettingsScreen
import com.ultrafast.filesshare.ui.theme.UltraFastTheme
import com.ultrafast.filesshare.viewmodel.ReceiveViewModel
import com.ultrafast.filesshare.viewmodel.SendViewModel
import com.ultrafast.filesshare.viewmodel.SettingsViewModel
import com.ultrafast.filesshare.viewmodel.singleViewModelFactory

/**
 * Root navigation. Deliberately a simple route state machine (home / send /
 * receive / history / settings / scanner) instead of a navigation library:
 * the app has five linear flows and this keeps the dependency surface small.
 *
 * Send/Receive ViewModels are created here (activity-scoped) so that the
 * system Back button can tear a session down exactly like the in-app back
 * button does. The screens obtain the very same instances via viewModel().
 */
@Composable
fun AppRoot(container: AppContainer) {
    val settingsVm: SettingsViewModel =
        viewModel(factory = singleViewModelFactory { SettingsViewModel(container) })
    val settings by settingsVm.settings.collectAsStateWithLifecycle()

    val sendVm: SendViewModel =
        viewModel(factory = singleViewModelFactory { SendViewModel(container) })
    val receiveVm: ReceiveViewModel =
        viewModel(factory = singleViewModelFactory { ReceiveViewModel(container) })

    var route by rememberSaveable { mutableStateOf("home") }
    var scanCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }

    UltraFastTheme(themeMode = settings.themeMode) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            when (route) {
                "send" -> {
                    BackHandler {
                        sendVm.leaveScreen()
                        route = "home"
                    }
                    SendScreen(
                        container = container,
                        onBack = { route = "home" },
                        onOpenScanner = { callback ->
                            scanCallback = callback
                            route = "scanner"
                        }
                    )
                }
                "receive" -> {
                    BackHandler {
                        receiveVm.cancelReceiving()
                        route = "home"
                    }
                    ReceiveScreen(container = container, onBack = { route = "home" })
                }
                "history" -> {
                    BackHandler { route = "home" }
                    HistoryScreen(container = container, onBack = { route = "home" })
                }
                "settings" -> {
                    BackHandler { route = "home" }
                    SettingsScreen(container = container, onBack = { route = "home" })
                }
                "scanner" -> {
                    BackHandler {
                        scanCallback = null
                        route = "send"
                    }
                    QrScannerScreen(
                        onCode = { code ->
                            val callback = scanCallback
                            scanCallback = null
                            route = "send"
                            callback?.invoke(code)
                        },
                        onCancel = {
                            scanCallback = null
                            route = "send"
                        }
                    )
                }
                else -> {
                    HomeScreen(container = container, navigate = { route = it })
                }
            }
        }
    }
}
