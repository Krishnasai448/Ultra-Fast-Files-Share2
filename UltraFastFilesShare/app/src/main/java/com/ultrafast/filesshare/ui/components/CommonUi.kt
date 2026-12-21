package com.ultrafast.filesshare.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ultrafast.filesshare.R
import com.ultrafast.filesshare.ui.theme.AccentAmber
import com.ultrafast.filesshare.ui.theme.AccentBlue
import com.ultrafast.filesshare.ui.theme.AccentGreen
import com.ultrafast.filesshare.ui.theme.AccentRed
import com.ultrafast.filesshare.ui.theme.AccentViolet
import com.ultrafast.filesshare.ui.theme.BrandGradientColors
import com.ultrafast.filesshare.utils.FileUtils
import com.ultrafast.filesshare.utils.NearbyPermissions
import java.util.Locale

fun brandGradientBrush(): Brush = Brush.linearGradient(BrandGradientColors)

/** Primary call-to-action with the brand gradient. */
@Composable
fun GradientButton(
    text: String,
    iconRes: Int? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val disabledVariant = MaterialTheme.colorScheme.surfaceVariant
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) brandGradientBrush() else Brush.linearGradient(listOf(disabledVariant, disabledVariant)))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = text,
                color = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp
            )
        }
    }
}

/** Quieter secondary action (cancel, clear, ...). */
@Composable
fun SecondaryButton(
    text: String,
    iconRes: Int? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
        }
    }
}

/** Rounded surface card used across every screen. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp), content = content)
    }
}

@Composable
fun ScreenTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_back),
                contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

@Composable
fun SectionTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun StatusPill(text: String, dotColor: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(dotColor.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = dotColor
        )
    }
}

/** Authentication-digits verification card shown on both phones before accepting. */
@Composable
fun DigitCodeCard(title: String, remoteName: String, digits: String, modifier: Modifier = Modifier) {
    AppCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_shield),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (remoteName.isBlank()) "Compare the digits on both phones."
                else "Compare with $remoteName",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = digits.ifBlank { "––––" }.chunked(2).joinToString(" "),
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Both phones must show the same digits. Only continue if they match.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Explains exactly which permissions are missing and why, before the system dialog. */
@Composable
fun PermissionCard(
    missingPermissions: List<String>,
    onGrantRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppCard(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_shield),
                contentDescription = null,
                tint = AccentAmber,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Permissions needed",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(10.dp))
        missingPermissions.forEach { permission ->
            Row(modifier = Modifier.padding(vertical = 2.dp)) {
                Text("•  ", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Text(
                    text = NearbyPermissions.descriptionFor(permission),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        GradientButton(text = "Grant permissions", iconRes = R.drawable.ic_check, onClick = onGrantRequest)
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
            Text("Open app settings", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Bluetooth/Wi-Fi (and on old Android, location) status with honest "we never toggle radios" copy. */
@Composable
fun RadioStatusCard(
    bluetoothAvailable: Boolean,
    bluetoothEnabled: Boolean,
    wifiEnabled: Boolean,
    showLocationRow: Boolean,
    locationEnabled: Boolean,
    onOpenBluetoothSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppCard(modifier = modifier.fillMaxWidth()) {
        SectionTitle(title = "Device radios", subtitle = "Nearby Connections needs these. The app never switches them on by itself.")
        Spacer(Modifier.height(12.dp))
        if (!bluetoothAvailable) {
            Text(
                text = "This device has no Bluetooth radio. Transfers need Bluetooth or Wi-Fi hardware.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        } else {
            RadioRow(
                iconRes = R.drawable.ic_bluetooth,
                title = "Bluetooth",
                isOn = bluetoothEnabled,
                statusText = if (bluetoothEnabled) "On" else "Off — required",
                actionLabel = "Turn on",
                onAction = onOpenBluetoothSettings
            )
        }
        Spacer(Modifier.height(8.dp))
        RadioRow(
            iconRes = R.drawable.ic_wifi,
            title = "Wi-Fi",
            isOn = wifiEnabled,
            statusText = if (wifiEnabled) "On — high-speed radio available" else "Off — recommended for high speed",
            actionLabel = "Turn on",
            onAction = onOpenWifiSettings
        )
        if (showLocationRow) {
            Spacer(Modifier.height(8.dp))
            RadioRow(
                iconRes = R.drawable.ic_info,
                title = "Location services",
                isOn = locationEnabled,
                statusText = if (locationEnabled) "On" else "Off — required on Android 10-11 (never used by the app)",
                actionLabel = "Turn on",
                onAction = onOpenLocationSettings
            )
        }
    }
}

@Composable
private fun RadioRow(
    iconRes: Int,
    title: String,
    isOn: Boolean,
    statusText: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (isOn) AccentGreen else AccentAmber,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(text = statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (isOn) {
            Icon(painter = painterResource(R.drawable.ic_check), contentDescription = "On", tint = AccentGreen, modifier = Modifier.size(22.dp))
        } else {
            TextButton(onClick = onAction) {
                Text(actionLabel, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Runs [onResume] once when attached and again whenever the screen resumes. */
@Composable
fun ObserveResume(onResume: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onResume()
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

/** Icon + tint for a file, chosen from its MIME type / extension. */
fun fileIconRes(mimeType: String, name: String): Int {
    val ext = FileUtils.extensionOf(name)
    return when {
        mimeType.startsWith("image/") -> R.drawable.ic_image
        mimeType.startsWith("video/") -> R.drawable.ic_video
        mimeType.startsWith("audio/") -> R.drawable.ic_audio
        ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") -> R.drawable.ic_archive
        else -> R.drawable.ic_file
    }
}

fun fileIconColor(mimeType: String, name: String): Color {
    val ext = FileUtils.extensionOf(name)
    return when {
        ext == "pdf" -> AccentRed
        ext == "apk" -> AccentGreen
        mimeType.startsWith("image/") -> AccentViolet
        mimeType.startsWith("video/") -> AccentBlue
        mimeType.startsWith("audio/") -> AccentGreen
        ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") -> AccentAmber
        ext in setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "odt", "csv") -> AccentBlue
        else -> AccentViolet
    }
}

@Composable
fun FileTile(name: String, mimeType: String, modifier: Modifier = Modifier, tileSize: Int = 46) {
    val color = fileIconColor(mimeType, name)
    Box(
        modifier = modifier
            .size(tileSize.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(fileIconRes(mimeType, name)),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(25.dp)
        )
    }
}

@Composable
fun ExtensionChip(name: String, modifier: Modifier = Modifier) {
    val ext = FileUtils.extensionOf(name).uppercase(Locale.US).ifBlank { "FILE" }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = ext,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun RoundIconButton(iconRes: Int, contentDescription: String?, tint: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(painter = painterResource(iconRes), contentDescription = contentDescription, tint = tint)
    }
}
