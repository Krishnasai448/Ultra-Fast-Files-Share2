package com.ultrafast.filesshare.ui.screens

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ultrafast.filesshare.AppContainer
import com.ultrafast.filesshare.R
import com.ultrafast.filesshare.connection.ConnectionState
import com.ultrafast.filesshare.qr.rememberQrImageBitmap
import com.ultrafast.filesshare.ui.components.AppCard
import com.ultrafast.filesshare.ui.components.DigitCodeCard
import com.ultrafast.filesshare.ui.components.GradientButton
import com.ultrafast.filesshare.ui.components.ObserveResume
import com.ultrafast.filesshare.ui.components.PermissionCard
import com.ultrafast.filesshare.ui.components.RadioStatusCard
import com.ultrafast.filesshare.ui.components.ScreenTopBar
import com.ultrafast.filesshare.ui.components.SecondaryButton
import com.ultrafast.filesshare.ui.components.StatusPill
import com.ultrafast.filesshare.ui.components.TransferProgressSection
import com.ultrafast.filesshare.ui.theme.AccentGreen
import com.ultrafast.filesshare.utils.FileUtils
import com.ultrafast.filesshare.utils.NearbyPermissions
import com.ultrafast.filesshare.viewmodel.ReceiveViewModel
import com.ultrafast.filesshare.viewmodel.singleViewModelFactory
import kotlinx.coroutines.delay

@Composable
fun ReceiveScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: ReceiveViewModel = viewModel(factory = singleViewModelFactory { ReceiveViewModel(container) })
    val settings by vm.settings.collectAsStateWithLifecycle()
    val connectionState by vm.connectionState.collectAsStateWithLifecycle()
    val transferState by vm.transferState.collectAsStateWithLifecycle()
    val pairingCode by vm.pairingCode.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var missingPermissions by remember { mutableStateOf(NearbyPermissions.missingPermissions(context)) }
    var bluetoothOn by remember { mutableStateOf(NearbyPermissions.isBluetoothEnabled(context)) }
    var wifiOn by remember { mutableStateOf(NearbyPermissions.isWifiEnabled(context)) }
    var locationOn by remember { mutableStateOf(NearbyPermissions.isLocationEnabled(context)) }
    var showCancelDialog by remember { mutableStateOf(false) }

    val showLocationRow = Build.VERSION.SDK_INT < Build.VERSION_CODES.S

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        missingPermissions = NearbyPermissions.missingPermissions(context)
        if (result.values.all { it }) {
            vm.startAdvertisingIfNeeded()
        }
    }

    ObserveResume {
        missingPermissions = NearbyPermissions.missingPermissions(context)
        bluetoothOn = NearbyPermissions.isBluetoothEnabled(context)
        wifiOn = NearbyPermissions.isWifiEnabled(context)
        locationOn = NearbyPermissions.isLocationEnabled(context)
        vm.startAdvertisingIfNeeded()
    }

    // Pairing-code countdown; regenerates the QR when it expires.
    var remainingMs by remember(pairingCode) {
        mutableLongStateOf(pairingCode?.remainingMs() ?: 0L)
    }
    val codeSnapshot = pairingCode
    LaunchedEffect(codeSnapshot) {
        if (codeSnapshot == null) return@LaunchedEffect
        while (true) {
            val remaining = codeSnapshot.remainingMs()
            remainingMs = remaining
            if (remaining <= 0L) {
                vm.restartCode()
                break
            }
            delay(1000)
        }
    }

    fun handleBack() {
        if (transferState.isTransferring) {
            showCancelDialog = true
        } else {
            vm.cancelReceiving()
            onBack()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            ScreenTopBar(title = "Receive files", onBack = { handleBack() })
        }

        error?.let { errorText ->
            item {
                ReceiveBanner(
                    text = errorText,
                    isError = true,
                    onDismiss = { vm.clearMessages() }
                )
            }
        }
        message?.let { messageText ->
            item {
                ReceiveBanner(
                    text = messageText,
                    isError = false,
                    onDismiss = { vm.clearMessages() }
                )
            }
        }

        when {
            missingPermissions.isNotEmpty() -> {
                item {
                    PermissionCard(
                        missingPermissions = missingPermissions,
                        onGrantRequest = {
                            permissionLauncher.launch(NearbyPermissions.requiredPermissions())
                        },
                        onOpenSettings = { NearbyPermissions.openAppSettings(context) }
                    )
                }
                item {
                    RadioStatusCard(
                        bluetoothAvailable = NearbyPermissions.isBluetoothAvailable(context),
                        bluetoothEnabled = bluetoothOn,
                        wifiEnabled = wifiOn,
                        showLocationRow = showLocationRow,
                        locationEnabled = locationOn,
                        onOpenBluetoothSettings = { NearbyPermissions.openBluetoothSettings(context) },
                        onOpenWifiSettings = { NearbyPermissions.openWifiSettings(context) },
                        onOpenLocationSettings = { NearbyPermissions.openLocationSettings(context) }
                    )
                }
                item {
                    Text(
                        text = "Files you receive are saved to Downloads/UltraFastFilesShare (or the folder chosen in Settings).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            connectionState is ConnectionState.Incoming -> {
                val incoming = connectionState as ConnectionState.Incoming
                item {
                    DigitCodeCard(
                        title = "Connection request",
                        remoteName = incoming.remoteName,
                        digits = incoming.authenticationDigits
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SecondaryButton(
                            text = "Reject",
                            iconRes = R.drawable.ic_close,
                            modifier = Modifier.weight(1f),
                            onClick = { vm.rejectConnection() }
                        )
                        GradientButton(
                            text = "Accept",
                            iconRes = R.drawable.ic_check,
                            modifier = Modifier.weight(1f),
                            onClick = { vm.acceptConnection() }
                        )
                    }
                }
                item {
                    Text(
                        text = "Only accept if the sender is standing next to you and the digits on both phones match.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            transferState.items.isNotEmpty() || connectionState is ConnectionState.Connected -> {
                item {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.ic_smartphone),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = transferState.remoteDeviceName
                                        ?: (connectionState as? ConnectionState.Connected)?.remoteName
                                        ?: "Nearby device",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Connected",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(text = "Connected", dotColor = AccentGreen)
                        }
                    }
                }
                if (transferState.items.isNotEmpty()) {
                    item {
                        TransferProgressSection(
                            state = transferState,
                            onCancel = { vm.cancelTransfer() }
                        )
                    }
                    if (transferState.isFinished) {
                        item {
                            GradientButton(text = "Done", iconRes = R.drawable.ic_check) {
                                vm.finish()
                                onBack()
                            }
                        }
                    }
                } else {
                    item {
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(26.dp),
                                    strokeWidth = 3.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    text = "Connected — waiting for files…",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        SecondaryButton(text = "Cancel", iconRes = R.drawable.ic_close) {
                            vm.cancelReceiving()
                            onBack()
                        }
                    }
                }
            }

            pairingCode == null -> {
                item {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 3.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(
                                text = "Preparing secure pairing…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            else -> {
                val code = pairingCode!!
                item {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Let the sender scan this",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Waiting for sender…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color.White)
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = rememberQrImageBitmap(code.encode()),
                                    contentDescription = "Pairing QR code",
                                    modifier = Modifier.size(248.dp)
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Pairing code",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            SelectionContainer {
                                Text(
                                    text = code.pairingId,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Expires in ${FileUtils.formatDurationMs(remainingMs)} • This phone: ${settings.deviceName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                if (!bluetoothOn || !wifiOn || (showLocationRow && !locationOn)) {
                    item {
                        RadioStatusCard(
                            bluetoothAvailable = NearbyPermissions.isBluetoothAvailable(context),
                            bluetoothEnabled = bluetoothOn,
                            wifiEnabled = wifiOn,
                            showLocationRow = showLocationRow,
                            locationEnabled = locationOn,
                            onOpenBluetoothSettings = { NearbyPermissions.openBluetoothSettings(context) },
                            onOpenWifiSettings = { NearbyPermissions.openWifiSettings(context) },
                            onOpenLocationSettings = { NearbyPermissions.openLocationSettings(context) }
                        )
                    }
                }
                item {
                    SecondaryButton(text = "Cancel receiving", iconRes = R.drawable.ic_close) {
                        vm.cancelReceiving()
                        onBack()
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_shield),
                            contentDescription = null,
                            tint = AccentGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "The other person must compare the authentication digits before any file is sent.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }

    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text("Cancel transfer?") },
            text = { Text("The file currently being received will be discarded. Completed files stay saved.") },
            confirmButton = {
                TextButton(onClick = {
                    showCancelDialog = false
                    vm.cancelReceiving()
                    onBack()
                }) { Text("Cancel transfer", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialog = false }) { Text("Keep receiving") }
            }
        )
    }
}

@Composable
private fun ReceiveBanner(text: String, isError: Boolean, onDismiss: () -> Unit) {
    val iconRes = if (isError) R.drawable.ic_warning else R.drawable.ic_info
    val tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painter = painterResource(iconRes), contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = "Dismiss",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(22.dp)
                    .clickable(onClick = onDismiss)
            )
        }
    }
}
