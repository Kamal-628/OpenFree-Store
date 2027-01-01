package com.openfree.store.ui.screens

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfree.store.data.CatalogRepository
import com.openfree.store.data.CatalogUtils
import com.openfree.store.data.DownloadInstaller
import com.openfree.store.model.CachedApkInfo
import com.openfree.store.model.DownloadState
import com.openfree.store.model.InstallActionMode
import com.openfree.store.model.ReleaseAsset
import com.openfree.store.model.RepoHealth
import com.openfree.store.model.StoreApp
import com.openfree.store.ui.components.*
import com.openfree.store.ui.theme.LocalOpenFreeColors
import kotlin.concurrent.thread

@Composable
fun DetailScreen(
    app: StoreApp,
    allApps: List<StoreApp>,
    installedVersion: String?,
    cachedApk: CachedApkInfo?,
    externalDownloadState: DownloadState?,
    isFavorite: Boolean,
    refreshKey: Int,
    onCacheChanged: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenApp: (StoreApp) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalOpenFreeColors.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val brandColor = appBrandColor(app, colors.accent)

    var release by remember(app.releaseCacheKey) { mutableStateOf(CatalogRepository.getCachedRelease(app)) }
    var repoHealth by remember(app.repo) { mutableStateOf(CatalogRepository.getCachedRepoHealth(app.repo)) }
    var loadingRelease by remember(app.releaseCacheKey) { mutableStateOf(release == null) }
    var releaseError by remember(app.releaseCacheKey) { mutableStateOf<String?>(null) }
    var selectedAsset by remember(app.releaseCacheKey) { mutableStateOf(release?.recommendedAsset) }
    var showAllAssets by remember(app.packageName) { mutableStateOf(false) }
    var showNotes by remember(app.packageName) { mutableStateOf(false) }
    var localDownloadState by remember(app.packageName) { mutableStateOf<DownloadState>(DownloadState.Idle) }
    val downloadState = if (localDownloadState is DownloadState.Failed || localDownloadState is DownloadState.NeedsPermission) {
        localDownloadState
    } else {
        externalDownloadState ?: localDownloadState
    }
    val similarApps = remember(app.packageName, allApps) { CatalogUtils.findSimilarApps(app, allApps, limit = 6) }
    val shizukuListing = remember(allApps) { allApps.firstOrNull { it.packageName == "moe.shizuku.privileged.api" } }
    val fetchGen = remember(app.releaseCacheKey) { java.util.concurrent.atomic.AtomicInteger(0) }
    val scrollState = remember(app.packageName) { androidx.compose.foundation.ScrollState(0) }

    fun loadDetails(forceRefresh: Boolean) {
        val gen = fetchGen.incrementAndGet()
        loadingRelease = true
        releaseError = null
        thread(name = "openfree-rel-${app.packageName}") {
            try {
                val info = CatalogRepository.fetchLatestRelease(app, forceRefresh = forceRefresh)
                mainHandler.post {
                    if (fetchGen.get() != gen) return@post
                    release = info
                    selectedAsset = info.recommendedAsset
                    loadingRelease = false
                }
            } catch (e: Exception) {
                mainHandler.post {
                    if (fetchGen.get() != gen) return@post
                    releaseError = e.message ?: "Could not load release info."
                    loadingRelease = false
                }
            }
            // Fetch GitHub repo health facts only when the app's source repo is hosted on github.com
            if (app.isGithubHostedRepo && CatalogUtils.validateRepoSlug(app.repo)) {
                try {
                    val health = CatalogRepository.fetchRepoHealth(app.repo, forceRefresh = forceRefresh)
                    mainHandler.post {
                        if (fetchGen.get() == gen) repoHealth = health
                    }
                } catch (_: Exception) {
                    // Non-critical secondary metadata; ignore silently if rate-limited
                }
            }
        }
    }

    LaunchedEffect(app.releaseCacheKey) {
        loadDetails(forceRefresh = false)
    }

    val isInstalled = installedVersion != null
    val hasUpdate = release != null && installedVersion != null && CatalogUtils.isNewer(release!!.tag, installedVersion)
    val isBusy = CatalogUtils.isDownloadActive(downloadState)
    val activeAsset = selectedAsset ?: release?.recommendedAsset
    val downloadHost = activeAsset?.let { CatalogUtils.extractDownloadHost(it.downloadUrl) }
        ?: CatalogUtils.extractDownloadHost(app.releasePageFallbackUrl)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .navigationBarsPadding()
    ) {
        // Header Banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            brandColor.copy(alpha = if (colors.isDark) 0.78f else 0.94f),
                            if (colors.isDark) colors.background else brandColor.copy(alpha = 0.72f)
                        )
                    )
                )
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Row {
                        AnimatedHeartButton(
                            isFavorite = isFavorite,
                            label = if (isFavorite) "Remove from saved" else "Save app",
                            tintActive = Color(0xFFFF85A8),
                            tintInactive = Color.White,
                            size = 44.dp,
                            iconSize = 22.dp,
                            onClick = onToggleFavorite
                        )
                        IconButton(onClick = { CatalogRepository.shareApp(context, app) }) {
                            Icon(Icons.Default.Share, contentDescription = "Share ${app.name}", tint = Color.White)
                        }
                    }
                }
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DownloadProgressRingFrame(
                        state = downloadState,
                        ringSize = 94.dp,
                        strokeWidth = 4.dp
                    ) {
                        AppIcon(app = app, size = 80.dp, cornerRadius = 22.dp, refreshKey = refreshKey)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = app.name,
                                color = Color.White,
                                style = MaterialTheme.typography.headlineMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = if (app.isPureFoss) Icons.Default.Verified else Icons.Default.VerifiedUser,
                                contentDescription = if (app.isPureFoss) "Verified source via ${app.sourceLabel}" else "Verified source via ${app.sourceLabel}; labeled network anti-features",
                                tint = if (app.isPureFoss) Color(0xFF8FF5E4) else Color(0xFFFFCC80),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${app.category} • ${repoHealth?.licenseSpdx?.takeIf { it != "NOASSERTION" } ?: app.license}",
                            color = Color.White.copy(alpha = 0.88f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Code, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = app.repo,
                                color = Color.White.copy(alpha = 0.90f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (isInstalled) {
                                PillBadge(
                                    text = "Installed: $installedVersion",
                                    containerColor = Color.White.copy(alpha = 0.22f),
                                    contentColor = Color.White
                                )
                            }
                            if (release != null) {
                                PillBadge(
                                    text = "Latest: ${release!!.tag}",
                                    containerColor = if (hasUpdate) Color(0xFF00C2A8) else Color.White.copy(alpha = 0.18f),
                                    contentColor = if (hasUpdate) Color(0xFF03231D) else Color.White
                                )
                            } else if (app.version.isNotBlank()) {
                                PillBadge(
                                    text = "Snapshot: ${app.version}",
                                    containerColor = Color.White.copy(alpha = 0.18f),
                                    contentColor = Color.White
                                )
                            }
                            val displayStars = repoHealth?.stars?.takeIf { it > 0 } ?: app.stars
                            val liveLatestDownloads = release?.assets?.let { CatalogUtils.sumApkDownloadCounts(it) } ?: 0L
                            val displayDownloads = if (app.totalDownloads > 0L) maxOf(app.totalDownloads, liveLatestDownloads) else maxOf(liveLatestDownloads, app.latestDownloads.toLong())
                            if (displayStars > 0) {
                                PillBadge(
                                    text = "★ ${CatalogUtils.formatCount(displayStars)}",
                                    containerColor = Color.White.copy(alpha = 0.18f),
                                    contentColor = Color.White
                                )
                            }
                            if (displayDownloads > 0L) {
                                PillBadge(
                                    text = "↓ ${CatalogUtils.formatCountLong(displayDownloads)}",
                                    containerColor = Color.White.copy(alpha = 0.18f),
                                    contentColor = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            if (app.shizukuMode != com.openfree.store.model.ShizukuMode.NONE) {
                val requiresShizuku = app.shizukuMode == com.openfree.store.model.ShizukuMode.REQUIRED
                StatusBanner(
                    icon = Icons.Default.AdminPanelSettings,
                    title = if (requiresShizuku) "Requires Shizuku" else "Enhanced with Shizuku",
                    subtitle = if (requiresShizuku) {
                        "This app needs Shizuku access for its privileged features. Review the upstream project before granting access."
                    } else {
                        "Shizuku enables additional privileged features; the app may offer other operating modes too."
                    },
                    tint = colors.accent,
                    containerColor = colors.accent.copy(alpha = 0.12f),
                    actionLabel = if (shizukuListing != null) "View Shizuku" else null,
                    onAction = shizukuListing?.let { listing -> { onOpenApp(listing) } }
                )
                Spacer(Modifier.height(12.dp))
            }

            // F-Droid Anti-Feature Disclosure (honest labeling, never hidden)
            if (app.antiFeatures.isNotEmpty()) {
                val labels = app.antiFeatures.joinToString(" • ") { CatalogUtils.antiFeatureLabel(it) }
                StatusBanner(
                    icon = Icons.Default.Info,
                    title = "Network anti-feature note (${app.antiFeatures.joinToString(", ")})",
                    subtitle = "$labels. The app's own source code is FOSS, listed openly for transparency.",
                    tint = colors.warning,
                    containerColor = colors.warning.copy(alpha = 0.12f)
                )
                Spacer(Modifier.height(12.dp))
            }

            // Archived / Private Repo Safety Warning (only when live GitHub data indicates it)
            if (repoHealth?.isArchived == true || repoHealth?.isPrivate == true) {
                StatusBanner(
                    icon = Icons.Default.WarningAmber,
                    title = if (repoHealth?.isArchived == true) "Repository is archived" else "Repository is private",
                    subtitle = "This project may no longer receive security updates. Inspect the source repo before installing.",
                    tint = colors.warning,
                    containerColor = colors.warning.copy(alpha = 0.12f)
                )
                Spacer(Modifier.height(12.dp))
            }

            // Primary Actions
            if (isInstalled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            if (!CatalogRepository.launchInstalledApp(context, app.packageName)) {
                                Toast.makeText(context, "No launcher activity found; opening app info.", Toast.LENGTH_SHORT).show()
                                CatalogRepository.openAppInfo(context, app.packageName)
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (hasUpdate) colors.surfaceElevated else colors.accentTeal,
                            contentColor = if (hasUpdate) colors.textPrimary else if (colors.isDark) Color(0xFF04221D) else Color.White
                        ),
                        border = if (hasUpdate) BorderStroke(1.dp, colors.cardBorder) else null,
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Open app", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { CatalogRepository.openAppInfo(context, app.packageName) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = "App info and uninstall")
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            // Cached APK Ready to Install Card (no re-download!)
            val actionMode = CatalogUtils.resolveInstallActionMode(
                installedVersion = installedVersion,
                cachedTag = cachedApk?.tag,
                cachedFileValid = cachedApk != null,
                latestTag = release?.tag
            )
            if (cachedApk != null && (
                    actionMode == InstallActionMode.InstallCached ||
                        actionMode == InstallActionMode.InstallCachedUpdate ||
                        actionMode == InstallActionMode.InstallCachedOrUpdate
                    )
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.trustBg,
                    border = BorderStroke(1.5.dp, colors.accentTeal.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.InstallMobile, null, tint = colors.accentTeal, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Downloaded APK ready (${cachedApk.tag})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.trustTitle
                                )
                                Text(
                                    text = "${cachedApk.assetName} • ${CatalogUtils.formatBytes(cachedApk.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.trustSubtitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    DownloadInstaller.deleteCachedApk(context, app.packageName)
                                    onCacheChanged()
                                    Toast.makeText(context, "Cached APK deleted", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete cached APK", tint = colors.error)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                DownloadInstaller.installCachedApk(context, app, cachedApk) { st ->
                                    localDownloadState = st
                                    onCacheChanged()
                                }
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentTeal,
                                contentColor = if (colors.isDark) Color(0xFF04221D) else Color.White
                            ),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.InstallMobile, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Install downloaded APK (${cachedApk.tag})", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            val primaryDownloadLabel = when {
                isBusy -> "Downloading..."
                activeAsset != null && !activeAsset.isRecommended -> "Download selected APK"
                actionMode == InstallActionMode.InstallCachedOrUpdate && release != null ->
                    "Download newer ${release!!.tag} (Recommended)"
                hasUpdate -> "Update to ${release!!.tag} (Recommended)"
                cachedApk != null && release != null && !CatalogUtils.isNewer(release!!.tag, cachedApk.tag) ->
                    "Re-download ${release!!.tag}"
                isInstalled -> "Reinstall Recommended version"
                release != null -> "Download ${release!!.tag} (Recommended)"
                else -> "Download Recommended version"
            }
            if (cachedApk != null && actionMode != InstallActionMode.InstallCachedOrUpdate && !hasUpdate) {
                OutlinedButton(
                    onClick = {
                        DownloadInstaller.downloadAndInstall(
                            context = context,
                            app = app,
                            preferredAsset = activeAsset,
                            knownReleaseTag = release?.tag
                        ) { st ->
                            localDownloadState = st
                            if (st is DownloadState.ReadyToInstall) onCacheChanged()
                        }
                    },
                    enabled = !isBusy && (release == null || release!!.assets.isNotEmpty()),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(primaryDownloadLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                val dlInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                Button(
                    onClick = {
                        DownloadInstaller.downloadAndInstall(
                            context = context,
                            app = app,
                            preferredAsset = activeAsset,
                            knownReleaseTag = release?.tag
                        ) { st ->
                            localDownloadState = st
                            if (st is DownloadState.ReadyToInstall) onCacheChanged()
                        }
                    },
                    interactionSource = dlInteraction,
                    enabled = !isBusy && (release == null || release!!.assets.isNotEmpty()),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hasUpdate) colors.accentTeal else colors.accent,
                        contentColor = if (hasUpdate && colors.isDark) Color(0xFF04221D) else Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .pressScale(dlInteraction, pressedScale = 0.97f)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(primaryDownloadLabel, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            DownloadStatusSection(
                state = downloadState,
                sourceLabel = app.sourceLabel,
                onCancel = {
                    DownloadInstaller.cancelDownload(context, app.packageName)
                    localDownloadState = DownloadState.Cancelled
                },
                onRetry = {
                    DownloadInstaller.downloadAndInstall(
                        context = context,
                        app = app,
                        preferredAsset = activeAsset,
                        knownReleaseTag = release?.tag
                    ) { st ->
                        localDownloadState = st
                        if (st is DownloadState.ReadyToInstall) onCacheChanged()
                    }
                },
                onOpenFallback = { url -> CatalogRepository.openUrl(context, url) }
            )

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { loadDetails(forceRefresh = true) },
                    enabled = !loadingRelease,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Refresh")
                }
                OutlinedButton(
                    onClick = {
                        val url = release?.pageUrl ?: app.releasePageFallbackUrl
                        if (!CatalogRepository.openUrl(context, url)) {
                            Toast.makeText(context, "Could not open browser.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(app.sourceLabel)
                }
            }

            Spacer(Modifier.height(16.dp))

            // Recommended Version Highlight Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = BorderStroke(1.5.dp, colors.accentTeal.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PillBadge(
                            text = "RECOMMENDED FOR YOUR PHONE",
                            containerColor = colors.accentTeal.copy(alpha = 0.18f),
                            contentColor = colors.accentTeal
                        )
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.Default.PhoneAndroid, null, tint = colors.accentTeal, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(CatalogRepository.deviceLabel(), style = MaterialTheme.typography.bodySmall, color = colors.textMuted)

                    Spacer(Modifier.height(12.dp))
                    when {
                        loadingRelease -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OpenFreeWaveLoader(height = 18.dp)
                                ReleaseSkeletonCard()
                            }
                        }
                        releaseError != null -> {
                            StatusBanner(
                                icon = Icons.Default.WifiOff,
                                title = "Couldn't load release info",
                                subtitle = releaseError,
                                tint = colors.error,
                                containerColor = colors.errorBg,
                                actionLabel = "Retry",
                                onAction = { loadDetails(forceRefresh = true) }
                            )
                        }
                        release != null -> {
                            val rel = release!!
                            val dateLabel = CatalogUtils.formatShortDate(rel.publishedAt)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = rel.releaseName.ifBlank { rel.tag },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (dateLabel.isNotBlank()) {
                                    Text(dateLabel, style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                                }
                            }
                            Spacer(Modifier.height(8.dp))

                            if (rel.assets.isEmpty()) {
                                Text(
                                    text = "No APK assets attached to this release. Open ${app.sourceLabel} to inspect.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.warning
                                )
                            } else {
                                val current = activeAsset ?: rel.recommendedAsset!!
                                Text(
                                    text = CatalogUtils.recommendationReason(current.name, CatalogRepository.deviceAbi()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.accentTeal,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(8.dp))
                                AssetOptionRow(
                                    asset = current,
                                    selected = true,
                                    onClick = { if (rel.assets.size > 1) showAllAssets = !showAllAssets }
                                )
                                if (rel.assets.size > 1) {
                                    Spacer(Modifier.height(6.dp))
                                    TextButton(
                                        onClick = { showAllAssets = !showAllAssets },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (showAllAssets) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (showAllAssets) "Hide other APKs" else "Choose another APK (${rel.assets.size} available)")
                                    }
                                    AnimatedVisibility(visible = showAllAssets) {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            rel.assets.forEach { asset ->
                                                AssetOptionRow(
                                                    asset = asset,
                                                    selected = asset.name == current.name,
                                                    onClick = { selectedAsset = asset }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (rel.body.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                HorizontalDivider(color = colors.cardBorder)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showNotes = !showNotes }
                                        .padding(top = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Release notes", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                                    Icon(
                                        if (showNotes) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = if (showNotes) "Hide release notes" else "Show release notes",
                                        tint = colors.textMuted
                                    )
                                }
                                AnimatedVisibility(visible = showNotes) {
                                    Text(
                                        text = CatalogUtils.stripMarkdownLite(rel.body).take(1600),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary,
                                        lineHeight = 19.sp,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionTitle("About this app", modifier = Modifier.padding(horizontal = 0.dp))
            Text(
                text = app.description,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textSecondary
            )

            if (app.screenshots.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                ScreenshotGallery(app = app)
            }

            Spacer(Modifier.height(14.dp))
            // Source Transparency & Safety Card
            SectionTitle(
                text = "Source transparency",
                subtitle = "Verifiable repository facts — zero repackaging",
                modifier = Modifier.padding(horizontal = 0.dp)
            )
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    InfoRow(
                        Icons.Default.VerifiedUser,
                        "Verification scope",
                        when {
                            repoHealth == null -> "Verified at ingest/CI: public repo, SPDX license, official APK & icon. Not independently malware-audited or reproducible-build verified."
                            repoHealth!!.isArchived -> "Archived (read-only) — may no longer receive security updates."
                            repoHealth!!.isPrivate -> "Private repository — verify manually before installing."
                            else -> "Public & active${CatalogUtils.formatRelativeAge(repoHealth!!.pushedAt).takeIf { it.isNotBlank() }?.let { " • pushed $it" }.orEmpty()} • Not independently malware-audited or reproducible-build verified."
                        }
                    )
                    InfoRow(
                        Icons.Default.Security,
                        "License",
                        when (val spdx = repoHealth?.licenseSpdx) {
                            null -> if (app.isPureFoss) app.license else "${app.license} (with labeled anti-features)"
                            "NOASSERTION" -> "${app.license} (custom/multi-license on GitHub)${if (app.isPureFoss) "" else " • labeled anti-features"}"
                            else -> "$spdx (confirmed on GitHub)${if (app.isPureFoss) "" else " • labeled anti-features"}"
                        }
                    )
                    val exactStars = repoHealth?.stars?.takeIf { it > 0 } ?: app.stars
                    val liveLatestDl = release?.assets?.let { CatalogUtils.sumApkDownloadCounts(it) } ?: 0L
                    val hasTotalDl = app.totalDownloads > 0L
                    val exactDownloads = if (hasTotalDl) maxOf(app.totalDownloads, liveLatestDl) else maxOf(liveLatestDl, app.latestDownloads.toLong())
                    val statsTimestamp = when {
                        repoHealth != null -> "checked ${CatalogUtils.formatRelativeAge(java.time.Instant.ofEpochMilli(repoHealth!!.fetchedAtMillis).toString())}"
                        app.statsFetchedAt.isNotBlank() -> "snapshot ${CatalogUtils.formatShortDate(app.statsFetchedAt)}"
                        else -> ""
                    }
                    val parts = buildList {
                        if (exactStars > 0) add("${CatalogUtils.formatExactCount(exactStars.toLong())} ${if (app.isGithubHostedRepo) "GitHub " else ""}stars")
                        else add("Stars: unknown")
                        if (exactDownloads > 0L) {
                            val scope = if (hasTotalDl) "total across recent releases" else "latest release"
                            add("${CatalogUtils.formatExactCount(exactDownloads)} APK downloads ($scope)")
                        } else {
                            add("Downloads: unknown on ${app.sourceLabel}")
                        }
                        repoHealth?.let { h ->
                            if (h.openIssues > 0) add("${CatalogUtils.formatExactCount(h.openIssues.toLong())} open issues")
                        }
                        if (statsTimestamp.isNotBlank()) add(statsTimestamp)
                    }
                    InfoRow(
                        Icons.Default.Star,
                        "Community signals",
                        parts.joinToString(" • ")
                    )
                    InfoRow(
                        icon = Icons.Default.Code,
                        label = "Source repository",
                        value = app.sourceRepoDisplay,
                        onCopy = {
                            CatalogRepository.copyToClipboard(context, "Repository URL", app.sourceRepoWebUrl)
                            Toast.makeText(context, "Repository URL copied", Toast.LENGTH_SHORT).show()
                        }
                    )
                    InfoRow(
                        icon = Icons.Default.Android,
                        label = "Package name",
                        value = app.packageName,
                        onCopy = {
                            CatalogRepository.copyToClipboard(context, "Package name", app.packageName)
                            Toast.makeText(context, "Package name copied", Toast.LENGTH_SHORT).show()
                        }
                    )
                    InfoRow(
                        icon = Icons.Default.Download,
                        label = "Download source",
                        value = "Via ${app.sourceLabel} ($downloadHost) • Android checks signing key on update"
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            TrustBadge()

            if (similarApps.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                SectionTitle(
                    text = "Similar apps",
                    subtitle = "More verified open-source apps you might like",
                    modifier = Modifier.padding(horizontal = 0.dp)
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(similarApps, key = { "sim_${it.packageName}" }) { sim ->
                        Surface(
                            onClick = { onOpenApp(sim) },
                            shape = RoundedCornerShape(18.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier.width(136.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                AppIcon(app = sim, size = 48.dp, cornerRadius = 14.dp, refreshKey = refreshKey)
                                Spacer(Modifier.height(8.dp))
                                Text(sim.name, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(sim.category, style = MaterialTheme.typography.labelSmall, color = colors.textMuted, maxLines = 1)
                                if (sim.stars > 0 || sim.effectiveDownloads > 0L) {
                                    Spacer(Modifier.height(4.dp))
                                    AppStatsRow(
                                        stars = sim.stars,
                                        downloads = sim.effectiveDownloads,
                                        starsLabel = sim.precomputedStarsLabel,
                                        downloadsLabel = sim.precomputedDownloadsLabel,
                                        iconSize = 11.dp,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun DownloadStatusSection(
    state: DownloadState,
    sourceLabel: String = "source",
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpenFallback: (String) -> Unit
) {
    val colors = LocalOpenFreeColors.current
    when (state) {
        DownloadState.Idle -> Unit
        is DownloadState.Resolving -> {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceElevated,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CompactDownloadRing(state = state, size = 18.dp, strokeWidth = 2.5.dp, activeColor = colors.accent, trackColor = colors.cardBorder)
                    Spacer(Modifier.width(10.dp))
                    Text(state.message, style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
                }
            }
        }
        is DownloadState.Downloading -> {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.accentTeal.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CompactDownloadRing(state = state, size = 24.dp, strokeWidth = 3.dp, activeColor = if (state.paused) colors.warning else colors.accentTeal, trackColor = colors.cardBorder)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.paused) "Download paused" else "Downloading ${state.fileName}",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sizeLine = CatalogUtils.formatDownloadProgressLine(
                                downloadedBytes = state.downloadedBytes,
                                totalBytes = state.totalBytes,
                                progressPercent = state.progressPercent,
                                paused = state.paused
                            )
                            Text(sizeLine, style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                        }
                        TextButton(onClick = onCancel) {
                            Text("Cancel", color = colors.error)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    WavyProgressBar(
                        progress = state.progressPercent?.let { it / 100f },
                        paused = state.paused,
                        height = 14.dp
                    )
                }
            }
        }
        is DownloadState.Verifying -> {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceElevated,
                border = BorderStroke(1.dp, colors.accentTeal.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OpenFreeWaveLoader(height = 14.dp)
                    Text(
                        "Verifying APK integrity (${state.fileName})...",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accentTeal,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        is DownloadState.ReadyToInstall -> {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.trustBg,
                border = BorderStroke(1.dp, colors.accentTeal.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(colors.accentTeal),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedCompletionCheck(
                            color = if (colors.isDark) Color(0xFF03231D) else Color.White,
                            size = 16.dp,
                            strokeWidth = 2.4.dp
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Download complete", style = MaterialTheme.typography.labelLarge, color = colors.accentTeal)
                        Text(
                            "Opening Android installer for ${state.fileName}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }
        is DownloadState.NeedsPermission -> {
            Spacer(Modifier.height(10.dp))
            StatusBanner(
                icon = Icons.Default.Security,
                title = "Permission required",
                subtitle = state.message,
                tint = colors.warning,
                containerColor = colors.warning.copy(alpha = 0.12f)
            )
        }
        is DownloadState.Failed -> {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.errorBg,
                border = BorderStroke(1.dp, colors.error.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ErrorOutline, null, tint = colors.error, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(state.message, style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onRetry) { Text("Retry") }
                        state.fallbackUrl?.let { url ->
                            TextButton(onClick = { onOpenFallback(url) }) { Text("Open on $sourceLabel") }
                        }
                    }
                }
            }
        }
        DownloadState.Cancelled -> {
            Spacer(Modifier.height(10.dp))
            StatusBanner(
                icon = Icons.Default.Cancel,
                title = "Download cancelled",
                tint = colors.textMuted,
                containerColor = colors.surfaceElevated
            )
        }
    }
}

@Composable
private fun AssetOptionRow(
    asset: ReleaseAsset,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalOpenFreeColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.accent.copy(alpha = 0.14f) else colors.surfaceElevated,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) colors.accent else colors.cardBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (selected) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) colors.accent else colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = asset.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (asset.isRecommended) {
                        PillBadge(
                            text = "Recommended",
                            containerColor = colors.accentTeal.copy(alpha = 0.2f),
                            contentColor = colors.accentTeal
                        )
                    }
                    PillBadge(
                        text = CatalogUtils.abiBadgeLabel(asset.name),
                        containerColor = colors.surface,
                        contentColor = colors.textSecondary
                    )
                    Text(
                        text = CatalogUtils.formatBytes(asset.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted
                    )
                    if (asset.downloadCount > 0) {
                        Text(
                            text = "• ${CatalogUtils.formatCount(asset.downloadCount)} dl",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    onCopy: (() -> Unit)? = null
) {
    val colors = LocalOpenFreeColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
        }
        if (onCopy != null) {
            IconButton(onClick = onCopy, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label", tint = colors.textMuted, modifier = Modifier.size(17.dp))
            }
        }
    }
}
