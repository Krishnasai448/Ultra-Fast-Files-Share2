package com.ultrafast.filesshare.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ultrafast.filesshare.R
import com.ultrafast.filesshare.transfer.FileStatus
import com.ultrafast.filesshare.transfer.FileTransferItem
import com.ultrafast.filesshare.transfer.TransferDirection
import com.ultrafast.filesshare.transfer.TransferUiState
import com.ultrafast.filesshare.ui.theme.AccentAmber
import com.ultrafast.filesshare.ui.theme.AccentGreen
import com.ultrafast.filesshare.utils.FileUtils

@Composable
fun GradientProgressBar(progress: Float, height: Dp = 10.dp, modifier: Modifier = Modifier) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 250),
        label = "transferProgress"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (animated > 0.002f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animated)
                    .background(brandGradientBrush())
            )
        }
    }
}

/**
 * Full transfer session UI: overall progress/speed/ETA card, one row per file,
 * and (while active) a cancel button with an honest no-resume note.
 */
@Composable
fun TransferProgressSection(
    state: TransferUiState,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val elapsedMs = remember(state.sessionStartedAtMs, state.isFinished) {
        val start = state.sessionStartedAtMs ?: return@remember null
        (System.currentTimeMillis() - start).coerceAtLeast(0)
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            state.isFinished -> "Transfer finished"
                            state.direction == TransferDirection.SEND -> "Sending…"
                            state.direction == TransferDirection.RECEIVE -> "Receiving…"
                            else -> "Transferring…"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${state.completedCount} of ${state.items.size} files complete" +
                            (state.remoteDeviceName?.let { " • $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_speed),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            GradientProgressBar(progress = state.overallProgress, height = 12.dp)
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${FileUtils.formatBytes(state.transferredBytes)} of ${FileUtils.formatBytes(state.totalBytes)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = FileUtils.formatSpeed(state.overallSpeedBytesPerSec),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (state.isFinished) "Elapsed" else "Estimated remaining",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (state.isFinished) elapsedMs?.let { FileUtils.formatDurationMs(it) } ?: "--:--"
                    else FileUtils.formatEta(state.etaSeconds),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        state.items.forEach { item ->
            FileTransferRow(item)
        }

        if (state.isTransferring) {
            SecondaryButton(text = "Cancel transfer", iconRes = R.drawable.ic_close, onClick = onCancel)
            Text(
                text = "Cancelling restarts the current file from the beginning — Nearby Connections cannot pause or resume a file.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
fun FileTransferRow(item: FileTransferItem) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileTile(name = item.name, mimeType = item.mimeType)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = FileUtils.formatBytes(item.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FileStatusIndicator(item)
        }
        when (item.status) {
            FileStatus.TRANSFERRING -> {
                Spacer(Modifier.height(10.dp))
                GradientProgressBar(progress = item.progress, height = 8.dp)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${FileUtils.formatBytes(item.transferredBytes)} / ${FileUtils.formatBytes(item.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${FileUtils.formatSpeed(item.speedBytesPerSec)} • ${(item.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            FileStatus.VERIFYING -> {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = AccentAmber,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Verifying integrity (SHA-256)…",
                    style = MaterialTheme.typography.bodySmall,
                    color = AccentAmber
                )
            }
            FileStatus.PREPARING -> {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Preparing…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FileStatus.FAILED -> {
                item.errorMessage?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun FileStatusIndicator(item: FileTransferItem) {
    when (item.status) {
        FileStatus.COMPLETED -> Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(AccentGreen.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = "Completed",
                tint = AccentGreen,
                modifier = Modifier.size(18.dp)
            )
        }
        FileStatus.FAILED -> Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = "Failed",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(17.dp)
            )
        }
        FileStatus.CANCELLED -> Icon(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = "Cancelled",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        FileStatus.VERIFYING -> CircularProgressIndicator(
            modifier = Modifier.size(26.dp),
            strokeWidth = 3.dp,
            color = AccentAmber
        )
        FileStatus.TRANSFERRING, FileStatus.PREPARING -> CircularProgressIndicator(
            modifier = Modifier.size(26.dp),
            strokeWidth = 3.dp,
            color = MaterialTheme.colorScheme.primary
        )
        FileStatus.QUEUED -> Icon(
            painter = painterResource(R.drawable.ic_history),
            contentDescription = "Queued",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
    }
}

/** Small colored status text used in history rows. */
fun statusColor(status: String): Color = when (status) {
    "SUCCESS" -> AccentGreen
    "FAILED" -> AccentRedColor
    else -> AccentAmber
}

private val AccentRedColor = Color(0xFFFF6B6B)
