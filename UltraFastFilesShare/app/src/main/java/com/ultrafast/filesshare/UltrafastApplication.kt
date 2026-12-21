package com.ultrafast.filesshare

import android.app.Application
import android.content.Context
import com.ultrafast.filesshare.connection.NearbyConnectionManager
import com.ultrafast.filesshare.data.SettingsRepository
import com.ultrafast.filesshare.data.TransferHistoryRepository
import com.ultrafast.filesshare.storage.FileStorageManager
import com.ultrafast.filesshare.transfer.FileTransferManager

/**
 * Application entry point. Owns the [AppContainer] with process-wide singletons
 * (connection manager, transfer manager, repositories) so that transfers keep
 * running independently of any single screen/activity lifecycle.
 */
class UltrafastApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Simple manual dependency container (no DI framework needed at this size). */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val settingsRepository = SettingsRepository(appContext)
    val historyRepository = TransferHistoryRepository(appContext)
    val storageManager = FileStorageManager(appContext, settingsRepository)
    val connectionManager = NearbyConnectionManager(appContext)
    val transferManager = FileTransferManager(
        appContext,
        connectionManager,
        storageManager,
        historyRepository
    )
}
