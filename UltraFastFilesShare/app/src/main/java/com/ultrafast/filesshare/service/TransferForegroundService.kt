package com.ultrafast.filesshare.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.ultrafast.filesshare.MainActivity
import com.ultrafast.filesshare.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Latest status-line text shown in the persistent transfer notification. */
object TransferServiceState {
    val title = MutableStateFlow("Ultra Fast Files Share")
    val text = MutableStateFlow("Transfer in progress…")
}

/**
 * Foreground service that keeps long transfers alive when the user switches
 * apps or locks the screen, with an ongoing progress notification.
 *
 * Declared with type `connectedDevice` (Android 14+): Nearby Connections
 * transfers run over Bluetooth/Wi-Fi, and all prerequisite permissions are
 * granted before the service is started. If the platform still refuses to
 * start it, we stop quietly instead of crashing the transfer.
 *
 * Note on pause/resume: Nearby file payloads cannot be paused/resumed —
 * cancelling a file restarts that file from byte 0 on retry. The service
 * exists for process survival, not for resume semantics.
 */
class TransferForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification(TransferServiceState.text.value)
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed; continuing without the service", e)
            stopSelf()
            return START_NOT_STICKY
        }

        observeJob?.cancel()
        observeJob = scope.launch {
            TransferServiceState.text.collect { text ->
                try {
                    val manager = getSystemService(NotificationManager::class.java)
                    manager?.notify(NOTIFICATION_ID, buildNotification(text))
                } catch (e: Exception) {
                    // Notification updates are best-effort.
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        observeJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(text: String): Notification {
        val tapIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_transfer)
            .setContentTitle(TransferServiceState.title.value)
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.transfer_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = getString(R.string.transfer_channel_desc)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        private const val TAG = "TransferFGS"
        const val CHANNEL_ID = "file_transfers"
        private const val NOTIFICATION_ID = 4101

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, TransferForegroundService::class.java)
                )
            } catch (e: Exception) {
                // e.g. ForegroundServiceStartNotAllowedException if called from background.
                Log.w(TAG, "Could not start foreground service", e)
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, TransferForegroundService::class.java))
            } catch (e: Exception) {
                // ignore
            }
        }
    }
}
