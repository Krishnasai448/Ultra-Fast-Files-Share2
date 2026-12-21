package com.ultrafast.filesshare.ui.screens

import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ultrafast.filesshare.AppContainer
import com.ultrafast.filesshare.R
import com.ultrafast.filesshare.data.ThemeMode
import com.ultrafast.filesshare.ui.components.AppCard
import com.ultrafast.filesshare.ui.components.GradientButton
import com.ultrafast.filesshare.ui.components.ScreenTopBar
import com.ultrafast.filesshare.ui.components.SectionTitle
import com.ultrafast.filesshare.ui.theme.AccentAmber
import com.ultrafast.filesshare.ui.theme.AccentGreen
import com.ultrafast.filesshare.viewmodel.SettingsViewModel
import com.ultrafast.filesshare.viewmodel.singleViewModelFactory

@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: SettingsViewModel = viewModel(factory = singleViewModelFactory { SettingsViewModel(container) })
    val settings by vm.settings.collectAsStateWithLifecycle()

    var nameText by remember { mutableStateOf("") }
    var nameInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(settings.deviceName) {
        if (!nameInitialized) {
            nameText = settings.deviceName
            nameInitialized = true
        }
    }

    var showAutoAcceptWarning by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                vm.setDestinationTreeUri(uri.toString())
                Toast.makeText(context, "Folder selected for received files.", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Could not access that folder. Try again.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val appVersion = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
        } catch (e: Exception) {
            "1.0.0"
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
            ScreenTopBar(title = "Settings", onBack = onBack)
        }

        // ----- device -----
        item {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                SectionTitle(
                    title = "This device",
                    subtitle = "Name shown to the other phone during pairing"
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text("Device name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "You can rename this phone anytime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { vm.setDeviceName(nameText) },
                        enabled = nameText.trim().isNotBlank() && nameText.trim() != settings.deviceName
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // ----- destination folder -----
        item {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_folder),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Download folder",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = vm.folderLabel(settings.destinationTreeUri),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (settings.destinationTreeUri.isNullOrBlank()) {
                        "Received files are saved to Downloads/UltraFastFilesShare. " +
                            "You can choose another folder instead — Android keeps the permission scoped to that folder only."
                    } else {
                        "Received files go to the custom folder you selected. If access is ever revoked, pick it again or switch back to the default."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                GradientButton(text = "Choose folder", iconRes = R.drawable.ic_folder) {
                    folderPicker.launch(null)
                }
                if (!settings.destinationTreeUri.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = { vm.setDestinationTreeUri(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Use default (Downloads/UltraFastFilesShare)",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // ----- appearance & behaviour -----
        item {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                SectionTitle(title = "Appearance & behaviour")
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Theme",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = settings.themeMode == mode
                        val label = when (mode) {
                            ThemeMode.SYSTEM -> "System"
                            ThemeMode.DARK -> "Dark"
                            ThemeMode.LIGHT -> "Light"
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .clickable { vm.setThemeMode(mode) }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (selected) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Spacer(Modifier.height(6.dp))

                SwitchRow(
                    title = "Transfer notifications",
                    subtitle = "Ongoing notification while a transfer is running",
                    checked = settings.notificationsEnabled,
                    onCheckedChange = { vm.setNotificationsEnabled(it) }
                )
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Spacer(Modifier.height(6.dp))
                SwitchRow(
                    title = "Auto-accept connections",
                    subtitle = "Accept nearby senders without comparing digits (risky)",
                    checked = settings.autoAcceptConnections,
                    onCheckedChange = { enabled ->
                        if (enabled) showAutoAcceptWarning = true
                        else vm.setAutoAcceptConnections(false)
                    }
                )
            }
        }

        // ----- privacy -----
        item {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_shield),
                        contentDescription = null,
                        tint = AccentGreen,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Privacy",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.height(10.dp))
                PrivacyBullet("No account, login or registration is ever needed.")
                PrivacyBullet("No cloud uploads: file bytes travel directly between the two phones over a peer-to-peer Nearby Connections link.")
                PrivacyBullet("No advertisements, analytics or trackers.")
                PrivacyBullet("Bluetooth/Wi-Fi permissions are used only to find and connect to the other phone. On Android 10-11 the system also requires location permission for discovery; your location is never used, stored or shared, and the permission is never requested on newer Android versions.")
                PrivacyBullet("Received files are verified (size + SHA-256) before being saved, and transfer history stays only on this device.")
            }
        }

        // ----- history -----
        item {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                SectionTitle(title = "Transfer history", subtitle = "Clearing removes the list only — files stay where they are.")
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { showClearDialog = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Clear transfer history", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // ----- about -----
        item {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                SectionTitle(title = "About")
                Spacer(Modifier.height(12.dp))
                AboutRow("App", "Ultra Fast Files Share")
                AboutRow("Version", appVersion)
                AboutRow("Requires", "Android 10 (API 29) or newer")
                AboutRow("Transport", "Google Nearby Connections — point-to-point")
                AboutRow("Internet", "Not used for transfers (no cloud)")
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Made for fast, direct phone-to-phone sharing.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showAutoAcceptWarning) {
        AlertDialog(
            onDismissRequest = { showAutoAcceptWarning = false },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_warning),
                    contentDescription = null,
                    tint = AccentAmber,
                    modifier = Modifier.size(30.dp)
                )
            },
            title = { Text("Security warning") },
            text = {
                Text(
                    "Auto-accept connects to any nearby device that scans your pairing code, without you comparing authentication digits. " +
                        "Someone nearby could send you unwanted files. Only turn this on if you understand the risk."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showAutoAcceptWarning = false
                    vm.setAutoAcceptConnections(true)
                }) { Text("I understand — turn on", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showAutoAcceptWarning = false }) { Text("Keep it off") }
            }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear transfer history?") },
            text = { Text("This removes the list only. Files already sent or received are not deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    vm.clearHistory()
                }) { Text("Clear history", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PrivacyBullet(text: String) {
    Row(modifier = Modifier.padding(vertical = 3.dp)) {
        Icon(
            painter = painterResource(R.drawable.ic_check),
            contentDescription = null,
            tint = AccentGreen,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
