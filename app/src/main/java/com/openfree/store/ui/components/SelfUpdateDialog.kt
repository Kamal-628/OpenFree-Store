package com.openfree.store.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfree.store.data.CatalogUtils
import com.openfree.store.data.DownloadInstaller
import com.openfree.store.model.CachedApkInfo
import com.openfree.store.model.DownloadState
import com.openfree.store.model.ReleaseInfo
import com.openfree.store.model.StoreApp
import com.openfree.store.ui.theme.LocalOpenFreeColors

@Composable
fun SelfUpdateDialog(
    selfApp: StoreApp,
    installedVersion: String,
    release: ReleaseInfo,
    cachedApk: CachedApkInfo?,
    onCachedUpdated: () -> Unit,
    onLater: () -> Unit,
    onSkipVersion: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalOpenFreeColors.current
    var downloadState by remember(release.tag) { mutableStateOf<DownloadState>(DownloadState.Idle) }
    val recAsset = release.recommendedAsset
    val hasCachedMatch = cachedApk != null && !CatalogUtils.isNewer(release.tag, cachedApk.tag)
    val isBusy = CatalogUtils.isDownloadActive(downloadState)
    val installedDebugSigned = remember { DownloadInstaller.isInstalledDebugSigned(context) }
    val notes = remember(release.body) { CatalogUtils.stripMarkdownLite(release.body).take(1200) }
    val dateLabel = remember(release.publishedAt) { CatalogUtils.formatShortDate(release.publishedAt) }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        containerColor = colors.surface,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadProgressRingFrame(
                    state = downloadState,
                    ringSize = 54.dp,
                    strokeWidth = 3.dp
                ) {
                    AppIcon(app = selfApp, size = 44.dp, cornerRadius = 12.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    PillBadge(
                        text = "UPDATE AVAILABLE",
                        containerColor = colors.accentTeal.copy(alpha = 0.2f),
                        contentColor = colors.accentTeal
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "OpenFree Store ${release.tag}",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary
                    )
                }
            }
        },
        text = {
            DialogEntrance {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = buildString {
                            append("Installed: $installedVersion → New: ${release.tag}")
                            if (dateLabel.isNotBlank()) append(" • $dateLabel")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted
                    )

                    if (installedDebugSigned) {
                        StatusBanner(
                            icon = Icons.Default.WarningAmber,
                            title = "One-time signing switch",
                            subtitle = "Your installed copy uses an old debug key. Download ${release.tag} in your browser first (uninstalling removes this app's cached copy), back up settings, uninstall once, then install the browser copy. Future updates install directly.",
                            tint = colors.warning,
                            containerColor = colors.warning.copy(alpha = 0.14f)
                        )
                    }

                    recAsset?.let { asset ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.surfaceElevated,
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = if (hasCachedMatch) "Already downloaded & ready" else asset.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (hasCachedMatch) colors.accentTeal else colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${CatalogUtils.abiBadgeLabel(asset.name)} • ${CatalogUtils.formatBytes(if (hasCachedMatch) cachedApk!!.sizeBytes else asset.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted
                                )
                            }
                        }
                    }

                    if (notes.isNotBlank()) {
                        Text("What's new", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                        Text(
                            text = notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            lineHeight = 18.sp
                        )
                    }

                    when (val st = downloadState) {
                        DownloadState.Idle -> Unit
                        is DownloadState.Resolving -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OpenFreeWaveLoader(height = 14.dp)
                                Text(st.message, style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
                            }
                        }
                        is DownloadState.Downloading -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val sizeLine = CatalogUtils.formatDownloadProgressLine(
                                    downloadedBytes = st.downloadedBytes,
                                    totalBytes = st.totalBytes,
                                    progressPercent = st.progressPercent,
                                    paused = st.paused
                                )
                                Text(sizeLine, style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
                                WavyProgressBar(
                                    progress = st.progressPercent?.let { it / 100f },
                                    paused = st.paused,
                                    height = 14.dp
                                )
                            }
                        }
                        is DownloadState.Verifying -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OpenFreeWaveLoader(height = 14.dp)
                                Text(
                                    text = "Verifying APK integrity...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.accentTeal,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        is DownloadState.ReadyToInstall -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AnimatedCompletionCheck(
                                    color = colors.accentTeal,
                                    size = 18.dp,
                                    strokeWidth = 2.4.dp
                                )
                                Text(
                                    text = "Ready! Opening Android installer for ${st.fileName}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.accentTeal,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        is DownloadState.NeedsPermission -> {
                            Text(st.message, style = MaterialTheme.typography.bodySmall, color = colors.warning)
                        }
                        is DownloadState.Failed -> {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(st.message, style = MaterialTheme.typography.bodySmall, color = colors.error)
                                val fb = st.fallbackUrl ?: release.pageUrl
                                if (com.openfree.store.data.CatalogUtils.isSafeHttpsUrl(fb)) {
                                    TextButton(
                                        onClick = { com.openfree.store.data.CatalogRepository.openUrl(context, fb) },
                                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                                    ) {
                                        Icon(Icons.Default.OpenInBrowser, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Download in browser instead", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                        DownloadState.Cancelled -> {
                            Text("Download cancelled.", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isBusy) {
                TextButton(
                    onClick = {
                        DownloadInstaller.cancelDownload(context, selfApp.packageName)
                        downloadState = DownloadState.Cancelled
                    }
                ) {
                    Text("Cancel", color = colors.error)
                }
            } else {
                val isRetry = downloadState is DownloadState.Failed || downloadState is DownloadState.Cancelled
                Button(
                    onClick = {
                        if (hasCachedMatch) {
                            DownloadInstaller.installCachedApk(context, selfApp, cachedApk) { st ->
                                downloadState = st
                                onCachedUpdated()
                            }
                        } else {
                            DownloadInstaller.downloadAndInstall(
                                context = context,
                                app = selfApp,
                                preferredAsset = recAsset,
                                knownReleaseTag = release.tag
                            ) { st ->
                                downloadState = st
                                if (st is DownloadState.ReadyToInstall) onCachedUpdated()
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accentTeal,
                        contentColor = if (colors.isDark) Color(0xFF04221D) else Color.White
                    )
                ) {
                    Icon(
                        when {
                            hasCachedMatch -> Icons.Default.InstallMobile
                            isRetry -> Icons.Default.Refresh
                            else -> Icons.Default.Download
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            hasCachedMatch -> "Install now"
                            isRetry -> "Retry"
                            else -> "Update now"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        dismissButton = {
            if (!isBusy) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = { onSkipVersion(release.tag) }) {
                        Text("Skip", color = colors.textMuted)
                    }
                    TextButton(onClick = onLater) {
                        Text("Later")
                    }
                }
            }
        }
    )
}
