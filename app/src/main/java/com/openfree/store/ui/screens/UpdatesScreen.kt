package com.openfree.store.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.sp
import com.openfree.store.data.CatalogRepository
import com.openfree.store.data.CatalogUtils
import com.openfree.store.model.CachedApkInfo
import com.openfree.store.model.DownloadState
import com.openfree.store.model.StoreApp
import com.openfree.store.model.UpdateHistoryEntry
import com.openfree.store.model.UpdateState
import com.openfree.store.ui.components.AppRow
import com.openfree.store.ui.components.EmptyState
import com.openfree.store.ui.components.SectionTitle
import com.openfree.store.ui.components.StatusBanner
import com.openfree.store.ui.theme.LocalOpenFreeColors
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatesScreen(
    apps: List<StoreApp>,
    installedMap: Map<String, String>,
    cachedApksMap: Map<String, CachedApkInfo>,
    downloadStates: Map<String, DownloadState>,
    favorites: Set<String>,
    updateStates: Map<String, UpdateState>,
    updateHistory: List<UpdateHistoryEntry>,
    checkingAll: Boolean,
    checkingSelfUpdate: Boolean,
    lastCheckedMillis: Long,
    autoCheckUpdates: Boolean,
    canInstallPackages: Boolean,
    refreshKey: Int,
    onCheckAll: () -> Unit,
    onCheckSelfUpdate: () -> Unit,
    onCheckSingle: (StoreApp) -> Unit,
    onToggleAutoCheck: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onBrowseHome: () -> Unit,
    onApp: (StoreApp) -> Unit,
    onPrimaryAction: (StoreApp) -> Unit
) {
    val context = LocalContext.current
    val colors = LocalOpenFreeColors.current
    var showHistory by remember { mutableStateOf(false) }
    var expandedChangelogs by remember { mutableStateOf<Set<String>>(emptySet()) }

    val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val installedApps = remember(apps, installedMap, updateStates) {
        apps.filter { it.packageName in installedMap }
            .sortedWith(
                compareByDescending<StoreApp> { updateStates[it.packageName] is UpdateState.UpdateAvailable }
                    .thenBy { it.name.lowercase(java.util.Locale.ROOT) }
            )
    }
    val readyToInstallApps = remember(apps, cachedApksMap, installedMap) {
        apps.filter { it.packageName in cachedApksMap && it.packageName !in installedMap }
    }

    val updatesAvailable = remember(installedApps, updateStates) {
        installedApps.count { updateStates[it.packageName] is UpdateState.UpdateAvailable }
    }
    val upToDateCount = remember(installedApps, updateStates) {
        installedApps.count { updateStates[it.packageName] is UpdateState.UpToDate }
    }
    val failedCount = remember(installedApps, updateStates) {
        installedApps.count { updateStates[it.packageName] is UpdateState.Failed }
    }

    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = checkingAll,
        onRefresh = onCheckAll,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
        ) {
            item {
                SectionTitle(
                    text = "Updates",
                    subtitle = "Pull down or tap Check to inspect latest official releases."
                )
                AnimatedVisibility(visible = checkingAll) {
                    com.openfree.store.ui.components.OpenFreeWaveLoader(
                        height = 16.dp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }

        if (!canInstallPackages) {
            item {
                StatusBanner(
                    icon = Icons.Default.Security,
                    title = "Install permission needed",
                    subtitle = "Allow OpenFree Store to install unknown apps to update apps directly.",
                    tint = colors.warning,
                    containerColor = colors.warning.copy(alpha = 0.12f),
                    actionLabel = "Grant",
                    onAction = { CatalogRepository.openInstallPermissionSettings(context) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SummaryStat(
                            value = installedApps.size.toString(),
                            label = "Installed",
                            tint = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryStat(
                            value = updatesAvailable.toString(),
                            label = "Updates",
                            tint = if (updatesAvailable > 0) colors.accentTeal else colors.textMuted,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryStat(
                            value = upToDateCount.toString(),
                            label = "Up to date",
                            tint = colors.textSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        if (failedCount > 0) {
                            SummaryStat(
                                value = failedCount.toString(),
                                label = "Errors",
                                tint = colors.error,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onCheckAll,
                        enabled = !checkingAll && installedApps.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                checkingAll -> "Checking official releases..."
                                installedApps.isEmpty() -> "No apps installed"
                                else -> "Check for updates"
                            }
                        )
                    }
                    if (checkingAll) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onCheckSelfUpdate,
                        enabled = !checkingSelfUpdate,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(44.dp)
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
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-check on launch", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Text(
                                text = if (lastCheckedMillis > 0L) {
                                    "Last checked: " + dateFormatter.format(Date(lastCheckedMillis))
                                } else {
                                    "Checks official release APIs (off by default to save quota)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted
                            )
                        }
                        Switch(
                            checked = autoCheckUpdates,
                            onCheckedChange = onToggleAutoCheck
                        )
                    }
                }
            }
        }

        // Update History Card
        if (updateHistory.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showHistory = !showHistory },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.History, null, tint = colors.accent, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Update check history", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                                Text(
                                    text = "${updateHistory.size} recent ${if (updateHistory.size == 1) "check" else "checks"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted
                                )
                            }
                            Icon(
                                if (showHistory) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (showHistory) "Hide history" else "Show history",
                                tint = colors.textMuted
                            )
                        }
                        AnimatedVisibility(visible = showHistory) {
                            Column(
                                modifier = Modifier.padding(top = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HorizontalDivider(color = colors.cardBorder)
                                updateHistory.take(8).forEach { entry ->
                                    val dateStr = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                        .format(Date(entry.timestampMillis))
                                    Column {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = entry.summary,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (entry.updatesFound > 0) colors.accentTeal else colors.textPrimary
                                            )
                                            Text(dateStr, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                                        }
                                        if (entry.updatedApps.isNotEmpty()) {
                                            Text(
                                                text = entry.updatedApps.joinToString(", "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textMuted
                                            )
                                        }
                                    }
                                }
                                TextButton(
                                    onClick = onClearHistory,
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                ) {
                                    Icon(Icons.Default.DeleteSweep, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Clear history", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Downloaded & Ready to Install section (only for apps not yet installed to avoid duplicate rows)
        if (readyToInstallApps.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                SectionTitle(
                    text = "Ready to install",
                    subtitle = "${readyToInstallApps.size} downloaded ${if (readyToInstallApps.size == 1) "APK" else "APKs"} cached locally"
                )
            }
            items(readyToInstallApps, key = { "cached_${it.packageName}" }) { app ->
                AppRow(
                    app = app,
                    installedVersion = installedMap[app.packageName],
                    isFavorite = app.packageName in favorites,
                    updateTag = (updateStates[app.packageName] as? UpdateState.UpdateAvailable)?.release?.tag,
                    knownLatestTag = CatalogRepository.getCachedRelease(app)?.tag,
                    cachedApk = cachedApksMap[app.packageName],
                    downloadState = downloadStates[app.packageName] ?: DownloadState.Idle,
                    refreshKey = refreshKey,
                    onToggleFavorite = { onToggleFavorite(app.packageName) },
                    onClick = { onApp(app) },
                    onCancelDownload = { onCancelDownload(app.packageName) },
                    onPrimaryAction = { onPrimaryAction(app) }
                )
            }
        }

        if (installedApps.isEmpty() && readyToInstallApps.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Default.SystemUpdate,
                    title = "No catalog apps installed yet",
                    subtitle = "Install an open-source app from Home and you can track its official updates here.",
                    actionLabel = "Browse Home",
                    onAction = onBrowseHome
                )
            }
        } else if (installedApps.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                SectionTitle(
                    text = "Installed apps",
                    subtitle = "${installedApps.size} tracked catalog ${if (installedApps.size == 1) "app" else "apps"}"
                )
            }
            items(installedApps, key = { it.packageName }) { app ->
                val state = updateStates[app.packageName] ?: UpdateState.Idle
                val installedVer = installedMap[app.packageName]
                val cachedTag = CatalogRepository.getCachedRelease(app)?.tag
                Column {
                    AppRow(
                        app = app,
                        installedVersion = installedVer,
                        isFavorite = app.packageName in favorites,
                        updateTag = (state as? UpdateState.UpdateAvailable)?.release?.tag,
                        knownLatestTag = cachedTag,
                        cachedApk = cachedApksMap[app.packageName],
                        downloadState = downloadStates[app.packageName] ?: DownloadState.Idle,
                        refreshKey = refreshKey,
                        onToggleFavorite = { onToggleFavorite(app.packageName) },
                        onClick = { onApp(app) },
                        onCancelDownload = { onCancelDownload(app.packageName) },
                        onPrimaryAction = { onPrimaryAction(app) }
                    )
                    when (state) {
                        is UpdateState.Checking -> {
                            Row(
                                modifier = Modifier.padding(horizontal = 28.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Checking latest release...", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                            }
                        }
                        is UpdateState.UpdateAvailable -> {
                            val isExpanded = app.packageName in expandedChangelogs
                            val notes = remember(state.release.body) {
                                CatalogUtils.stripMarkdownLite(state.release.body).take(700)
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.trustBg,
                                border = BorderStroke(1.dp, colors.trustBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 4.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Update available: ${state.installedVersion} → ${state.release.tag}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.accentTeal,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (notes.isNotBlank()) {
                                            TextButton(
                                                onClick = {
                                                    expandedChangelogs = if (isExpanded) {
                                                        expandedChangelogs - app.packageName
                                                    } else {
                                                        expandedChangelogs + app.packageName
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                            ) {
                                                Text(if (isExpanded) "Hide notes" else "What's new", fontSize = 12.sp)
                                            }
                                        }
                                    }
                                    state.release.recommendedAsset?.let { rec ->
                                        Text(
                                            text = "Recommended APK: ${rec.name} (${CatalogUtils.formatBytes(rec.sizeBytes)})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.trustSubtitle
                                        )
                                    }
                                    AnimatedVisibility(visible = isExpanded && notes.isNotBlank()) {
                                        Column(modifier = Modifier.padding(top = 8.dp)) {
                                            HorizontalDivider(color = colors.trustBorder)
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = notes,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.trustSubtitle,
                                                lineHeight = 18.sp
                                            )
                                            TextButton(
                                                onClick = { CatalogRepository.openUrl(context, state.release.pageUrl) },
                                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Full release notes on ${app.sourceLabel}", fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        is UpdateState.UpToDate -> {
                            Text(
                                text = "Up to date (${state.installedVersion}, latest ${state.latestTag})",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                                modifier = Modifier.padding(start = 28.dp, end = 16.dp, bottom = 6.dp)
                            )
                        }
                        is UpdateState.Failed -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 28.dp, end = 20.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.error,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { onCheckSingle(app) }) {
                                    Text("Retry", fontSize = 12.sp)
                                }
                            }
                        }
                        UpdateState.Idle -> {
                            if (!installedVer.isNullOrBlank()) {
                                Text(
                                    text = "Installed: $installedVer",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                    modifier = Modifier.padding(start = 28.dp, end = 16.dp, bottom = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SummaryStat(
    value: String,
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = tint)
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalOpenFreeColors.current.textMuted)
    }
}
