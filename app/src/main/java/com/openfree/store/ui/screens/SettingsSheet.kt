package com.openfree.store.ui.screens

import android.content.Intent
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
import com.openfree.store.data.AppIconLoader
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
    wifiOnlyDownloads: Boolean,
    checkingSelfUpdate: Boolean,
    canInstallPackages: Boolean,
    appVersionName: String,
    favoritesCount: Int,
    cachedApksCount: Int,
    historyCount: Int,
    onThemeChange: (ThemeMode) -> Unit,
    onToggleAutoCheck: (Boolean) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onCheckSelfUpdate: () -> Unit,
    onOpenWhatsNew: () -> Unit,
    onBackupRestored: () -> Unit,
    onApksCleared: () -> Unit,
    onClearHistory: () -> Unit,
    onIconsCleared: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalOpenFreeColors.current
    val appContext = remember(context) { context.applicationContext }
    var apkCacheBytes by remember { mutableLongStateOf(0L) }
    var iconCacheBytes by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val a = DownloadInstaller.downloadedApksSizeBytes(appContext)
            val i = AppIconLoader.diskCacheSizeBytes(appContext) +
                com.openfree.store.data.ScreenshotLoader.diskCacheSizeBytes(appContext)
            apkCacheBytes = a
            iconCacheBytes = i
        }
    }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }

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
            Text("Appearance, updates, data saver, backup/restore, and local storage.", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)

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
            Text("Updates & Downloads", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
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
                            Text("Includes OpenFree Store self-update popup (throttled)", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                        }
                        Switch(checked = autoCheckUpdates, onCheckedChange = onToggleAutoCheck)
                    }
                    HorizontalDivider(color = colors.cardBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Wifi, null, tint = colors.accentTeal, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wi-Fi-only downloads", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Pause/block APK downloads on metered mobile data", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                        }
                        Switch(checked = wifiOnlyDownloads, onCheckedChange = onToggleWifiOnly)
                    }
                    FilledTonalButton(
                        onClick = onCheckSelfUpdate,
                        enabled = !checkingSelfUpdate,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (checkingSelfUpdate) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Checking OpenFree Store...")
                        } else {
                            Icon(Icons.Default.SystemUpdate, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Check for OpenFree Store update")
                        }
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
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("Backup & Restore", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val json = CatalogRepository.buildBackupJson(context)
                        CatalogRepository.copyToClipboard(context, "OpenFree Store backup", json)
                        try {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "OpenFree Store backup")
                                putExtra(Intent.EXTRA_TEXT, json)
                            }
                            context.startActivity(Intent.createChooser(share, "Export backup").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Exception) {
                            // Clipboard copy already succeeded
                        }
                        Toast.makeText(context, "Backup JSON copied ($favoritesCount saved apps)", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.FileUpload, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export JSON")
                }
                OutlinedButton(
                    onClick = { importText = ""; showImportDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.FileDownload, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import JSON")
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
                        kotlin.concurrent.thread(name = "openfree-clear-apks") {
                            val removed = DownloadInstaller.clearDownloadedApks(appContext)
                            val newBytes = DownloadInstaller.downloadedApksSizeBytes(appContext)
                            mainHandler.post {
                                apkCacheBytes = newBytes
                                onApksCleared()
                                Toast.makeText(
                                    context,
                                    if (removed > 0) "Removed $removed cached APK(s)" else "No cached APKs to remove",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.DeleteSweep, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    val sizeLabel = CatalogUtils.formatBytes(apkCacheBytes).replace("Unknown size", "0 B")
                    Text("APKs ($cachedApksCount • $sizeLabel)", maxLines = 1)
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
                    Text("Metadata", maxLines = 1)
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    kotlin.concurrent.thread(name = "openfree-clear-icons") {
                        val removed = AppIconLoader.clearDiskCache(appContext) +
                            com.openfree.store.data.ScreenshotLoader.clearDiskCache(appContext)
                        val newBytes = AppIconLoader.diskCacheSizeBytes(appContext) +
                            com.openfree.store.data.ScreenshotLoader.diskCacheSizeBytes(appContext)
                        mainHandler.post {
                            iconCacheBytes = newBytes
                            onIconsCleared()
                            Toast.makeText(
                                context,
                                if (removed > 0) "Cleared $removed cached image(s)" else "Image cache already empty",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Image, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                val iconSize = CatalogUtils.formatBytes(iconCacheBytes).replace("Unknown size", "0 B")
                Text("Clear icon & screenshot cache ($iconSize)")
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
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = onOpenWhatsNew) {
                            Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("What's new")
                        }
                        TextButton(onClick = { CatalogRepository.openUrl(context, "https://github.com/Kamal-628/OpenFree-Store") }) {
                            Icon(Icons.Default.Code, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Source")
                        }
                        TextButton(onClick = { CatalogRepository.openUrl(context, "https://github.com/Kamal-628/OpenFree-Store/releases/latest") }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Releases")
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = colors.surface,
            title = { Text("Import backup JSON") },
            text = {
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    placeholder = { Text("Paste exported OpenFree Store JSON...") },
                    minLines = 5,
                    maxLines = 9,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val restored = CatalogRepository.restoreBackupJson(context, importText)
                        if (restored != null) {
                            showImportDialog = false
                            onBackupRestored()
                            Toast.makeText(
                                context,
                                "Restored ${restored.favorites.size} saved apps & settings",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(context, "Invalid backup JSON format", Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = importText.isNotBlank()
                ) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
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
