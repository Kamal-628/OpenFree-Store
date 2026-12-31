package com.openfree.store.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openfree.store.data.CatalogRepository
import com.openfree.store.data.CatalogUtils
import com.openfree.store.data.DownloadInstaller
import com.openfree.store.model.ThemeMode
import com.openfree.store.ui.theme.LocalOpenFreeColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    themeMode: ThemeMode,
    autoCheckUpdates: Boolean,
    canInstallPackages: Boolean,
    appVersionName: String,
    favoritesCount: Int,
    historyCount: Int,
    onThemeChange: (ThemeMode) -> Unit,
    onToggleAutoCheck: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalOpenFreeColors.current
    var apkCacheBytes by remember { mutableLongStateOf(DownloadInstaller.downloadedApksSizeBytes(context)) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, color = colors.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text("Customize appearance, update behavior, device compatibility, and downloads.", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)

            Spacer(Modifier.height(18.dp))
            Text("Appearance", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    val selected = themeMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { onThemeChange(mode) },
                        label = { Text(mode.label) },
                        leadingIcon = {
                            Icon(
                                imageVector = when (mode) {
                                    ThemeMode.Dark -> Icons.Default.DarkMode
                                    ThemeMode.Light -> Icons.Default.LightMode
                                    ThemeMode.System -> Icons.Default.BrightnessAuto
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("Updates & Device", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Update, null, tint = colors.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Check updates on launch", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Optional GitHub release check for installed apps", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                        }
                        Switch(checked = autoCheckUpdates, onCheckedChange = onToggleAutoCheck)
                    }
                    HorizontalDivider(color = colors.cardBorder)
                    SettingRow(
                        icon = Icons.Default.PhoneAndroid,
                        title = "Detected device",
                        subtitle = CatalogRepository.deviceLabel()
                    )
                    HorizontalDivider(color = colors.cardBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (canInstallPackages) Icons.Default.CheckCircle else Icons.Default.Security,
                            contentDescription = null,
                            tint = if (canInstallPackages) colors.accentTeal else colors.warning,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Unknown apps permission", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (canInstallPackages) "Allowed" else "Not granted yet",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted
                            )
                        }
                        if (!canInstallPackages) {
                            TextButton(onClick = { CatalogRepository.openInstallPermissionSettings(context) }) {
                                Text("Enable")
                            }
                        }
                    }
                    HorizontalDivider(color = colors.cardBorder)
                    SettingRow(
                        icon = Icons.Default.Favorite,
                        title = "Saved apps",
                        subtitle = "$favoritesCount bookmarked locally on this device"
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("Storage & Cache", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val removed = DownloadInstaller.clearDownloadedApks(context)
                        apkCacheBytes = DownloadInstaller.downloadedApksSizeBytes(context)
                        Toast.makeText(
                            context,
                            if (removed > 0) "Removed $removed downloaded APK(s)" else "No cached APKs to remove",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.DeleteSweep, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("APKs (${CatalogUtils.formatBytes(apkCacheBytes).replace("Unknown size", "0 B")})", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        CatalogRepository.clearReleaseCache()
                        Toast.makeText(context, "Release & repo cache cleared", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Cached, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear cache", maxLines = 1)
                }
            }
            if (historyCount > 0) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        onClearHistory()
                        Toast.makeText(context, "Update history cleared", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.History, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear update history ($historyCount)")
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("About OpenFree Store", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingRow(
                        icon = Icons.Default.Info,
                        title = "Version $appVersionName",
                        subtitle = "MIT License • No ads, no tracking, no telemetry"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { CatalogRepository.openUrl(context, "https://github.com/Kamal-628/OpenFree-Store") }) {
                            Icon(Icons.Default.Code, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Source code")
                        }
                        TextButton(onClick = { CatalogRepository.openUrl(context, "https://github.com/Kamal-628/OpenFree-Store/releases/latest") }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Releases")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    val colors = LocalOpenFreeColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
        }
    }
}
