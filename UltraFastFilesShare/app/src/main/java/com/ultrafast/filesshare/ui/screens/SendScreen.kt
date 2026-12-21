package com.ultrafast.filesshare.ui.screens

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ultrafast.filesshare.AppContainer
import com.ultrafast.filesshare.R
import com.ultrafast.filesshare.connection.ConnectionState
import com.ultrafast.filesshare.transfer.SelectedFile
import com.ultrafast.filesshare.transfer.TransferUiState
import com.ultrafast.filesshare.ui.components.AppCard
import com.ultrafast.filesshare.ui.components.DigitCodeCard
import com.ultrafast.filesshare.ui.components.ExtensionChip
import com.ultrafast.filesshare.ui.components.FileTile
import com.ultrafast.filesshare.ui.components.GradientButton
import com.ultrafast.filesshare.ui.components.ObserveResume
import com.ultrafast.filesshare.ui.components.PermissionCard
import com.ultrafast.filesshare.ui.components.RadioStatusCard
import com.ultrafast.filesshare.ui.components.ScreenTopBar
import com.ultrafast.filesshare.ui.components.SecondaryButton
import com.ultrafast.filesshare.ui.components.TransferProgressSection
import com.ultrafast.filesshare.utils.FileUtils
import com.ultrafast.filesshare.utils.NearbyPermissions
import com.ultrafast.filesshare.viewmodel.SendViewModel
import com.ultrafast.filesshare.viewmodel.singleViewModelFactory

@Composable
fun SendScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenScanner: ((String) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val vm: SendViewModel = viewModel(factory = singleViewModelFactory { SendViewModel(container) })
    val selectedFiles by vm.selectedFiles.collectAsStateWithLifecycle()
    val connectionState by vm.connectionState.collectAsStateWithLifecycle()
    val transferState by vm.transferState.collectAsStateWithLifecycle()
    val connectingTo by vm.connectingTo.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var missingPermissions by remember { mutableStateOf(NearbyPermissions.missingPermissions(context)) }
    var bluetoothOn by remember { mutableStateOf(NearbyPermissions.isBluetoothEnabled(context)) }
    var wifiOn by remember { mutableStateOf(NearbyPermissions.isWifiEnabled(context)) }
    var locationOn by remember { mutableStateOf(NearbyPermissions.isLocationEnabled(context)) }
    var showManualEntry by remember { mutableStateOf(false) }
    var manualCode by remember { mutableStateOf("") }
    var showCancelDialog by remember { mutableStateOf(false) }

    val showLocationRow = Build.VERSION.SDK_INT < Build.VERSION_CODES.S

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        missingPermissions = NearbyPermissions.missingPermissions(context)
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        vm.addFiles(uris)
    }

    fun pickFiles() {
        filePicker.launch(arrayOf("*/*"))
    }

    fun handleBack() {
        if (transferState.isTransferring) {
            showCancelDialog = true
        } else {
            vm.leaveScreen()
            onBack()
        }
    }

    ObserveResume {
        missingPermissions = NearbyPermissions.missingPermissions(context)
        bluetoothOn = NearbyPermissions.isBluetoothEnabled(context)
        wifiOn = NearbyPermissions.isWifiEnabled(context)
        locationOn = NearbyPermissions.isLocationEnabled(context)
    }

    DisposableEffect(Unit) {
        onDispose { vm.leaveScreen() }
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
            ScreenTopBar(title = "Send files", onBack = { handleBack() })
        }

        error?.let { errorText ->
            item { SendBanner(text = errorText, isError = true, onDismiss = { vm.clearMessages() }) }
        }
        message?.let { messageText ->
            item { SendBanner(text = messageText, isError = false, onDismiss = { vm.clearMessages() }) }
        }

        when {
            // ---- transfer session (running or finished) ----
            transferState.items.isNotEmpty() -> {
                item {
                    TransferProgressSection(state = transferState, onCancel = { vm.cancelTransfer() })
                }
                if (transferState.isFinished) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SecondaryButton(
                                text = "Send more",
                                iconRes = R.drawable.ic_add,
                                modifier = Modifier.weight(1f),
                                onClick = { vm.prepareSendMore() }
                            )
                            GradientButton(
                                text = "Done",
                                iconRes = R.drawable.ic_check,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    vm.finishAndDisconnect()
                                    onBack()
                                }
                            )
                        }
                    }
                }
            }

            // ---- connected, idle (sending more files) ----
            connectionState is ConnectionState.Connected -> {
                val connected = connectionState as ConnectionState.Connected
                item {
                    ConnectedHeaderCard(remoteName = connected.remoteName)
                }
                item {
                    SelectedFilesCard(
                        files = selectedFiles,
                        totalBytes = vm.totalSelectedBytes(),
                        hasUnknownSizes = vm.hasUnknownSizes(),
                        onAddFiles = { pickFiles() },
                        onRemoveFile = { vm.removeFile(it) },
                        onClearAll = { vm.clearSelectedFiles() }
                    )
                }
                item {
                    GradientButton(
                        text = if (selectedFiles.size == 1) "Send 1 file"
                        else "Send ${selectedFiles.size} files",
                        iconRes = R.drawable.ic_send,
                        enabled = selectedFiles.isNotEmpty()
                    ) { vm.sendNow() }
                    Spacer(Modifier.height(12.dp))
                    SecondaryButton(text = "Disconnect", iconRes = R.drawable.ic_close) {
                        vm.finishAndDisconnect()
                        onBack()
                    }
                }
            }

            // ---- verify authentication digits ----
            connectionState is ConnectionState.Connecting -> {
                val connecting = connectionState as ConnectionState.Connecting
                item {
                    DigitCodeCard(
                        title = "Verify the connection",
                        remoteName = connecting.remoteName,
                        digits = connecting.authenticationDigits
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
                            text = "Digits match",
                            iconRes = R.drawable.ic_check,
                            modifier = Modifier.weight(1f),
                            onClick = { vm.confirmDigitsMatch() }
                        )
                    }
                }
                item {
                    Text(
                        text = "Ask the receiver to read their digits aloud. Only continue if both phones show exactly the same digits.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ---- discovering the scanned receiver ----
            connectionState is ConnectionState.Discovering -> {
                val discovering = connectionState as ConnectionState.Discovering
                item {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Looking for ${discovering.remoteDeviceName}…",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Keep both phones close together with screens on. " +
                                        "${selectedFiles.size} file(s) ready to send.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                item {
                    SecondaryButton(text = "Cancel", iconRes = R.drawable.ic_close) {
                        vm.cancelDiscovery()
                    }
                }
            }

            // ---- idle: choose files, then connect ----
            else -> {
                if (missingPermissions.isNotEmpty()) {
                    item {
                        PermissionCard(
                            missingPermissions = missingPermissions,
                            onGrantRequest = {
                                permissionLauncher.launch(NearbyPermissions.requiredPermissions())
                            },
                            onOpenSettings = { NearbyPermissions.openAppSettings(context) }
                        )
                    }
                }
                item {
                    SelectedFilesCard(
                        files = selectedFiles,
                        totalBytes = vm.totalSelectedBytes(),
                        hasUnknownSizes = vm.hasUnknownSizes(),
                        onAddFiles = { pickFiles() },
                        onRemoveFile = { vm.removeFile(it) },
                        onClearAll = { vm.clearSelectedFiles() }
                    )
                }
                item {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column {
                            Text(
                                text = "2 • Connect to receiver",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Ask the receiver to tap “Receive files” and scan the QR code on their screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(14.dp))
                            GradientButton(
                                text = "Scan QR code",
                                iconRes = R.drawable.ic_camera,
                                enabled = selectedFiles.isNotEmpty()
                            ) {
                                onOpenScanner { raw -> vm.onQrScanned(raw) }
                            }
                            if (selectedFiles.isEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Select files first, then scan.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            SecondaryButton(
                                text = "Enter pairing code manually",
                                iconRes = R.drawable.ic_qr,
                                onClick = { showManualEntry = !showManualEntry }
                            )
                            if (showManualEntry) {
                                Spacer(Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = manualCode,
                                    onValueChange = { manualCode = it },
                                    label = { Text("Pairing code") },
                                    placeholder = { Text("Paste the code shown on the receiver") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = false,
                                    maxLines = 3
                                )
                                Spacer(Modifier.height(10.dp))
                                GradientButton(
                                    text = "Connect",
                                    iconRes = R.drawable.ic_send,
                                    enabled = manualCode.isNotBlank()
                                ) { vm.connectWithManualCode(manualCode) }
                            }
                            connectingTo?.let { code ->
                                Spacer(Modifier.height(12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_qr),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Receiver: ${code.deviceName.ifBlank { "Nearby device" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                if (missingPermissions.isEmpty() &&
                    (!bluetoothOn || !wifiOn || (showLocationRow && !locationOn))
                ) {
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
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }

    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text("Cancel transfer?") },
            text = { Text("The file currently being sent will be stopped and must be sent again from the beginning.") },
            confirmButton = {
                TextButton(onClick = {
                    showCancelDialog = false
                    vm.finishAndDisconnect()
                    onBack()
                }) { Text("Cancel transfer", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialog = false }) { Text("Keep sending") }
            }
        )
    }
}

@Composable
private fun ConnectedHeaderCard(remoteName: String) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(com.ultrafast.filesshare.ui.theme.AccentGreen.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = com.ultrafast.filesshare.ui.theme.AccentGreen,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = "Connected to ${remoteName.ifBlank { "receiver" }}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Pick more files and send them over the same connection.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SelectedFilesCard(
    files: List<SelectedFile>,
    totalBytes: Long,
    hasUnknownSizes: Boolean,
    onAddFiles: () -> Unit,
    onRemoveFile: (Uri) -> Unit,
    onClearAll: () -> Unit
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "1 • Choose files",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Photos, videos, documents, ZIPs, APKs — anything.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (files.isNotEmpty()) {
                TextButton(onClick = onClearAll) {
                    Text("Clear", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (files.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_folder),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "No files selected yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                files.forEach { file ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FileTile(name = file.name, mimeType = file.mimeType)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = file.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (file.sizeBytes >= 0) FileUtils.formatBytes(file.sizeBytes) else "Size unknown",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        ExtensionChip(name = file.name)
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Remove ${file.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(24.dp)
                                .clickable { onRemoveFile(file.uri) }
                                .padding(2.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${files.size} file(s) selected",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Total ${FileUtils.formatBytes(totalBytes)}" + if (hasUnknownSizes) "*" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (hasUnknownSizes) {
                Text(
                    text = "* Some sizes were not reported by the file provider; the exact total is calculated when sending starts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        GradientButton(text = "Add files", iconRes = R.drawable.ic_add, onClick = onAddFiles)
    }
}

@Composable
private fun SendBanner(text: String, isError: Boolean, onDismiss: () -> Unit) {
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
