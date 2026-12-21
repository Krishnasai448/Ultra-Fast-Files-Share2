package com.ultrafast.filesshare.ui.screens

import android.net.Uri
import android.widget.Toast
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.ultrafast.filesshare.data.TransferRecord
import com.ultrafast.filesshare.ui.components.AppCard
import com.ultrafast.filesshare.ui.components.FileTile
import com.ultrafast.filesshare.ui.components.ScreenTopBar
import com.ultrafast.filesshare.ui.components.StatusPill
import com.ultrafast.filesshare.ui.components.statusColor
import com.ultrafast.filesshare.ui.theme.AccentBlue
import com.ultrafast.filesshare.ui.theme.AccentGreen
import com.ultrafast.filesshare.utils.FileUtils
import com.ultrafast.filesshare.viewmodel.HistoryViewModel
import com.ultrafast.filesshare.viewmodel.singleViewModelFactory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: HistoryViewModel = viewModel(factory = singleViewModelFactory { HistoryViewModel(container) })
    val records by vm.records.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            ScreenTopBar(
                title = "Transfer history",
                onBack = onBack,
                trailing = {
                    if (records.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { showClearDialog = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = "Clear history",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            )
        }

        if (records.isEmpty()) {
            item {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_history),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "No transfers yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Sent and received files will be listed here. History never leaves this phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(records, key = { it.id }) { record ->
                HistoryRow(
                    record = record,
                    onOpen = {
                        val uriString = record.localUri
                        if (uriString != null) {
                            val opened = FileUtils.openFile(context, Uri.parse(uriString), record.mimeType)
                            if (!opened) {
                                Toast.makeText(
                                    context,
                                    "No app can open this file, or it no longer exists.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onShare = {
                        val uriString = record.localUri
                        if (uriString != null) {
                            FileUtils.shareFile(context, Uri.parse(uriString), record.mimeType)
                        }
                    }
                )
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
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
private fun HistoryRow(record: TransferRecord, onOpen: () -> Unit, onShare: () -> Unit) {
    val isSend = record.direction == "SEND"
    val dateText = remember(record.timestampMs) {
        SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(record.timestampMs))
    }
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (isSend) AccentGreen.copy(alpha = 0.16f) else AccentBlue.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(if (isSend) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down),
                    contentDescription = if (isSend) "Sent" else "Received",
                    tint = if (isSend) AccentGreen else AccentBlue,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.fileName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${FileUtils.formatBytes(record.sizeBytes)} • $dateText" +
                        (record.remoteDeviceName?.let { " • $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StatusPill(text = record.status, dotColor = statusColor(record.status))
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileTile(name = record.fileName, mimeType = record.mimeType, tileSize = 34)
            Spacer(Modifier.width(10.dp))
            if (record.localUri != null && record.status == "SUCCESS") {
                TextButton(onClick = onOpen) {
                    Icon(
                        painter = painterResource(R.drawable.ic_file),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Open", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = onShare) {
                    Icon(
                        painter = painterResource(R.drawable.ic_share),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Share", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            } else if (record.localUri == null) {
                Text(
                    text = "Not saved on this device",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "File may no longer be available",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            record.durationMs?.let { duration ->
                Spacer(Modifier.weight(1f))
                Text(
                    text = FileUtils.formatDurationMs(duration),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
