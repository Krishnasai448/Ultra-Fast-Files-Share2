package com.ultrafast.filesshare.utils

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Runtime-permission and radio handling for Nearby Connections.
 *
 * Only the permissions Nearby actually needs on the running Android version are
 * requested. Location is requested *only* on Android 10-11 (API 29-30), where
 * the platform requires it for BLE/Wi-Fi discovery; it is never used, stored,
 * or uploaded. The app never switches Bluetooth/Wi-Fi on by itself — it shows
 * the user a button that opens the system settings instead.
 */
object NearbyPermissions {

    /** Permissions that must be granted at runtime before advertising/discovering/connecting. */
    fun requiredPermissions(): Array<String> {
        val sdk = Build.VERSION.SDK_INT
        val permissions = mutableListOf<String>()
        if (sdk >= Build.VERSION_CODES.S) {
            permissions += Manifest.permission.BLUETOOTH_SCAN
            permissions += Manifest.permission.BLUETOOTH_ADVERTISE
            permissions += Manifest.permission.BLUETOOTH_CONNECT
        } else {
            // API 29-30: discovery requires location permission on the platform.
            permissions += Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (sdk >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.NEARBY_WIFI_DEVICES
        }
        return permissions.toTypedArray()
    }

    fun missingPermissions(context: Context): List<String> =
        requiredPermissions().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }

    fun hasAll(context: Context): Boolean = missingPermissions(context).isEmpty()

    fun isMissing(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED

    /** Short, honest explanation shown before the system permission dialog. */
    fun descriptionFor(permission: String): String = when (permission) {
        Manifest.permission.BLUETOOTH_SCAN ->
            "Find the other phone nearby (Bluetooth scan). Nothing is tracked."
        Manifest.permission.BLUETOOTH_ADVERTISE ->
            "Announce this phone so the other device can find it."
        Manifest.permission.BLUETOOTH_CONNECT ->
            "Connect to the other phone for the transfer."
        Manifest.permission.NEARBY_WIFI_DEVICES ->
            "Use the fast local Wi-Fi radio for high-speed peer-to-peer transfer."
        Manifest.permission.ACCESS_FINE_LOCATION ->
            "Required by Android 10-11 to discover nearby devices. Your location is never used, stored or shared."
        Manifest.permission.CAMERA ->
            "Scan the receiver's QR code to connect to the right phone."
        Manifest.permission.POST_NOTIFICATIONS ->
            "Show the ongoing transfer notification while files are being sent."
        else -> permission.substringAfterLast('.')
    }

    // ---------- radio state (read-only; we never toggle radios ourselves) ----------

    fun isBluetoothAvailable(context: Context): Boolean =
        try {
            context.getSystemService(BluetoothManager::class.java)?.adapter != null
        } catch (e: Exception) {
            false
        }

    fun isBluetoothEnabled(context: Context): Boolean =
        try {
            val adapter: BluetoothAdapter? =
                context.getSystemService(BluetoothManager::class.java)?.adapter
            adapter?.isEnabled ?: false
        } catch (e: Exception) {
            false
        }

    fun isWifiEnabled(context: Context): Boolean =
        try {
            val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
            wifi?.isWifiEnabled ?: false
        } catch (e: Exception) {
            false
        }

    fun openBluetoothSettings(context: Context) {
        openSettings(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    fun openWifiSettings(context: Context) {
        openSettings(context, Intent(Settings.ACTION_WIFI_SETTINGS))
    }

    /**
     * On Android 10-11 (API 29-30) Nearby discovery additionally requires
     * Location services to be switched ON at the system level.
     */
    fun isLocationEnabled(context: Context): Boolean =
        try {
            val manager = context.getSystemService(android.location.LocationManager::class.java)
            manager?.isLocationEnabled ?: false
        } catch (e: Exception) {
            false
        }

    fun openLocationSettings(context: Context) {
        openSettings(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
    }

    fun openAppSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
        openSettings(context, intent)
    }

    private fun openSettings(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (ignored: Exception) {
                // Nothing more we can do.
            }
        }
    }
}
