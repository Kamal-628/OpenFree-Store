package com.openfree.store.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfree.store.data.AppIconLoader
import com.openfree.store.data.CatalogUtils
import com.openfree.store.model.CachedApkInfo
import com.openfree.store.model.DownloadState
import com.openfree.store.model.InstallActionMode
import com.openfree.store.model.StoreApp
import com.openfree.store.ui.theme.LocalOpenFreeColors

private val brandColorCache = java.util.concurrent.ConcurrentHashMap<String, Color>()
private val RowShape = RoundedCornerShape(20.dp)
private val BadgeShape = RoundedCornerShape(8.dp)
private val ActionShape = RoundedCornerShape(12.dp)
private val IconBoxShapeCache = java.util.concurrent.ConcurrentHashMap<Int, RoundedCornerShape>()

private fun cachedIconShape(cornerRadius: Dp): RoundedCornerShape {
    val key = (cornerRadius.value * 10f).toInt()
    return IconBoxShapeCache.getOrPut(key) { RoundedCornerShape(cornerRadius) }
}

fun appBrandColor(app: StoreApp, fallback: Color): Color {
    val hex = app.color
    if (hex.isEmpty()) return fallback
    return brandColorCache.getOrPut(hex) {
        try {
            Color(android.graphics.Color.parseColor(hex))
        } catch (_: Exception) {
            fallback
        }
    }
}

fun categoryIcon(category: String): ImageVector = when (category.lowercase()) {
    "communication" -> Icons.Default.Forum
    "media" -> Icons.Default.PlayCircle
    "security" -> Icons.Default.Shield
    "productivity" -> Icons.Default.EditNote
    "travel" -> Icons.Default.Map
    "tools" -> Icons.Default.Build
    "social" -> Icons.Default.Groups
    "photos" -> Icons.Default.PhotoLibrary
    "browsers" -> Icons.Default.Language
    "reading" -> Icons.AutoMirrored.Filled.MenuBook
    "education" -> Icons.Default.School
    "health" -> Icons.Default.FitnessCenter
    "games" -> Icons.Default.SportsEsports
    "development" -> Icons.Default.Terminal
    else -> Icons.Default.Apps
}

private val sharedMainHandler = Handler(Looper.getMainLooper())

fun categoryColor(category: String, fallback: Color): Color = when (category.lowercase()) {
    "communication" -> Color(0xFF2C6BED)
    "media" -> Color(0xFFE53935)
    "security" -> Color(0xFF6D4AFF)
    "productivity" -> Color(0xFF1E88E5)
    "travel" -> Color(0xFF2E7D32)
    "tools" -> Color(0xFF00897B)
    "social" -> Color(0xFFEF6C00)
    "photos" -> Color(0xFF7B1FA2)
    "browsers" -> Color(0xFFDE5833)
    "reading" -> Color(0xFF6D4C41)
    "education" -> Color(0xFF1565C0)
    "health" -> Color(0xFF388E3C)
    "games" -> Color(0xFF5C6BC0)
    "development" -> Color(0xFF455A64)
    else -> fallback
}

@Composable
fun AppIcon(
    app: StoreApp,
    size: Dp = 56.dp,
    cornerRadius: Dp = (size * 0.28f).coerceAtLeast(10.dp),
    refreshKey: Int = 0
) {
    val context = LocalContext.current
    val colors = LocalOpenFreeColors.current
    val base = appBrandColor(app, colors.accent)
    val shape = cachedIconShape(cornerRadius)

    var bitmap by remember(app.packageName, refreshKey) {
        mutableStateOf(AppIconLoader.getCachedBitmap(context, app, sizePx = 160)?.asImageBitmap())
    }

    // Cancel off-screen loads immediately during fast flings; no per-row shimmer loop!
    DisposableEffect(app.packageName, refreshKey) {
        val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        if (bitmap == null) {
            AppIconLoader.loadRemoteIconAsync(context, app, cancelled) { loaded ->
                if (!cancelled.get() && loaded != null) {
                    val img = loaded.asImageBitmap()
                    sharedMainHandler.post {
                        if (!cancelled.get()) bitmap = img
                    }
                }
            }
        }
        onDispose { cancelled.set(true) }
    }

    val currentBmp = bitmap
    if (currentBmp != null) {
        Image(
            bitmap = currentBmp,
            contentDescription = "${app.name} icon",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(if (colors.isDark) Color(0xFF1F1F30) else Color(0xFFFFFFFF))
                .border(0.75.dp, colors.cardBorder, shape)
        )
    } else {
        // Static zero-allocation monogram placeholder (no infinite shimmer during scroll!)
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(base)
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), shape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = app.monogram,
                color = if (base.luminance() > 0.72f) Color(0xFF12121E) else Color.White,
                fontSize = (size.value * 0.44f).sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
fun AppRow(
    app: StoreApp,
    installedVersion: String?,
    isFavorite: Boolean,
    updateTag: String? = null,
    knownLatestTag: String? = null,
    cachedApk: CachedApkInfo? = null,
    downloadState: DownloadState = DownloadState.Idle,
    refreshKey: Int = 0,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
    onCancelDownload: (() -> Unit)? = null,
    onPrimaryAction: () -> Unit = onClick,
    modifier: Modifier = Modifier
) {
    val colors = LocalOpenFreeColors.current
    val effectiveLatest = updateTag ?: knownLatestTag
    val isDownloading = CatalogUtils.isDownloadActive(downloadState)
    val mode = CatalogUtils.resolveInstallActionMode(
        installedVersion = installedVersion,
        cachedTag = cachedApk?.tag,
        cachedFileValid = cachedApk != null,
        latestTag = effectiveLatest
    )
    val catTint = categoryColor(app.category, colors.accent)
    val isHighlighted = isDownloading ||
        mode == InstallActionMode.UpdateDownload ||
        mode == InstallActionMode.InstallCached ||
        mode == InstallActionMode.InstallCachedUpdate ||
        mode == InstallActionMode.InstallCachedOrUpdate

    Surface(
        onClick = onClick,
        shape = RowShape,
        color = colors.surface,
        border = BorderStroke(1.dp, if (isHighlighted) colors.accentTeal.copy(alpha = 0.6f) else colors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(62.dp),
                contentAlignment = Alignment.Center
            ) {
                DownloadProgressRingFrame(
                    state = downloadState,
                    ringSize = 62.dp,
                    strokeWidth = 3.dp
                ) {
                    AppIcon(
                        app = app,
                        size = if (isDownloading || downloadState is DownloadState.ReadyToInstall || downloadState is DownloadState.Failed) 50.dp else 54.dp,
                        refreshKey = refreshKey
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        imageVector = if (app.isPureFoss) Icons.Default.Verified else Icons.Default.VerifiedUser,
                        contentDescription = if (app.isPureFoss) {
                            "Verified source via ${app.sourceLabel} (${app.license})"
                        } else {
                            "Verified source via ${app.sourceLabel} (${app.license}); has labeled network anti-features"
                        },
                        tint = if (app.isPureFoss) colors.accentTeal else colors.warning,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(catTint)
                    )
                    Text(
                        text = if (app.isPureFoss) {
                            "${app.metaLine} • ${app.sourceLabel}"
                        } else {
                            "${app.metaLine} • ${app.sourceLabel} • Network note"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (app.shizukuMode != com.openfree.store.model.ShizukuMode.NONE) {
                    Spacer(Modifier.height(4.dp))
                    PillBadge(
                        text = if (app.shizukuMode == com.openfree.store.model.ShizukuMode.REQUIRED) {
                            "Requires Shizuku"
                        } else {
                            "Shizuku optional"
                        },
                        containerColor = colors.accent.copy(alpha = 0.14f),
                        contentColor = colors.accent
                    )
                }
                if (app.stars > 0 || app.effectiveDownloads > 0L) {
                    Spacer(Modifier.height(2.dp))
                    AppStatsRow(
                        stars = app.stars,
                        downloads = app.effectiveDownloads,
                        starsLabel = app.precomputedStarsLabel,
                        downloadsLabel = app.precomputedDownloadsLabel,
                        sourceLabel = app.sourceLabel
                    )
                }
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    when {
                        downloadState is DownloadState.Resolving -> {
                            PillBadge(
                                text = "Connecting...",
                                containerColor = colors.accent.copy(alpha = 0.2f),
                                contentColor = colors.accent
                            )
                        }
                        downloadState is DownloadState.Downloading -> {
                            val label = CatalogUtils.formatDownloadProgressLine(
                                downloadedBytes = downloadState.downloadedBytes,
                                totalBytes = downloadState.totalBytes,
                                progressPercent = downloadState.progressPercent,
                                paused = downloadState.paused
                            )
                            PillBadge(
                                text = label,
                                containerColor = if (downloadState.paused) colors.warning.copy(alpha = 0.2f) else colors.accentTeal.copy(alpha = 0.2f),
                                contentColor = if (downloadState.paused) colors.warning else colors.accentTeal
                            )
                        }
                        downloadState is DownloadState.Verifying -> {
                            PillBadge(
                                text = "Verifying...",
                                containerColor = colors.accentTeal.copy(alpha = 0.2f),
                                contentColor = colors.accentTeal
                            )
                        }
                        mode == InstallActionMode.InstallCached ||
                            mode == InstallActionMode.InstallCachedUpdate ||
                            mode == InstallActionMode.InstallCachedOrUpdate -> {
                            PillBadge(
                                text = "Downloaded ${cachedApk?.tag.orEmpty()} • ${CatalogUtils.formatBytes(cachedApk?.sizeBytes ?: 0L)}",
                                containerColor = colors.accentTeal.copy(alpha = 0.22f),
                                contentColor = colors.accentTeal
                            )
                        }
                        mode == InstallActionMode.UpdateDownload -> {
                            PillBadge(
                                text = "Update → ${effectiveLatest.orEmpty()}",
                                containerColor = colors.accentTeal.copy(alpha = 0.22f),
                                contentColor = colors.accentTeal
                            )
                        }
                        mode == InstallActionMode.OpenInstalled -> {
                            PillBadge(
                                text = "Installed ${installedVersion.orEmpty()}",
                                containerColor = colors.accentTeal.copy(alpha = 0.14f),
                                contentColor = colors.accentTeal
                            )
                        }
                        !effectiveLatest.isNullOrBlank() -> {
                            PillBadge(
                                text = "Recommended $effectiveLatest",
                                containerColor = colors.accent.copy(alpha = 0.16f),
                                contentColor = colors.accent
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = app.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                // Lightweight IconButton in scrolling rows (AnimatedHeartButton stays on DetailScreen)
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (isFavorite) "Remove ${app.name} from saved" else "Save ${app.name}",
                        tint = if (isFavorite) Color(0xFFFF5C8A) else colors.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.height(2.dp))
                if (isDownloading) {
                    OutlinedButton(
                        onClick = { onCancelDownload?.invoke() ?: onClick() },
                        shape = ActionShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        border = BorderStroke(1.dp, colors.accentTeal.copy(alpha = 0.55f)),
                        modifier = Modifier.heightIn(min = 36.dp)
                    ) {
                        CompactDownloadRing(
                            state = downloadState,
                            size = 16.dp,
                            strokeWidth = 2.dp,
                            activeColor = colors.accentTeal,
                            trackColor = colors.cardBorder
                        )
                        Spacer(Modifier.width(5.dp))
                        val pct = (downloadState as? DownloadState.Downloading)?.progressPercent
                        Text(
                            text = if (pct != null) "$pct%" else "×",
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = 12.sp,
                            color = colors.accentTeal,
                            modifier = Modifier.semantics {
                                contentDescription = if (pct != null) "Cancel download, $pct percent" else "Cancel download"
                            }
                        )
                    }
                } else {
                    val (actionText, actionBg, actionFg) = when (mode) {
                        InstallActionMode.InstallCached,
                        InstallActionMode.InstallCachedUpdate,
                        InstallActionMode.InstallCachedOrUpdate -> Triple(
                            "Install",
                            colors.accentTeal,
                            if (colors.isDark) Color(0xFF03231D) else Color.White
                        )
                        InstallActionMode.UpdateDownload -> Triple(
                            "Update",
                            colors.accentTeal,
                            if (colors.isDark) Color(0xFF03231D) else Color.White
                        )
                        InstallActionMode.OpenInstalled -> Triple(
                            "Open",
                            colors.surfaceElevated,
                            colors.textPrimary
                        )
                        InstallActionMode.Download -> Triple(
                            "Get",
                            colors.accent,
                            colors.onAccent
                        )
                    }
                    Button(
                        onClick = onPrimaryAction,
                        shape = ActionShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = actionBg, contentColor = actionFg),
                        border = if (mode == InstallActionMode.OpenInstalled) BorderStroke(1.dp, colors.cardBorder) else null,
                        modifier = Modifier.heightIn(min = 36.dp)
                    ) {
                        Text(actionText, style = MaterialTheme.typography.labelLarge, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun PillBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(BadgeShape)
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Compact inline stars & APK downloads indicator using crisp vector icons. Omits zero/unavailable values honestly. */
@Composable
fun AppStatsRow(
    stars: Int,
    downloads: Long,
    modifier: Modifier = Modifier,
    iconSize: Dp = 12.dp,
    fontSize: androidx.compose.ui.unit.TextUnit = 11.sp,
    textColor: Color = LocalOpenFreeColors.current.textMuted,
    starTint: Color = LocalOpenFreeColors.current.star,
    downloadTint: Color = LocalOpenFreeColors.current.accentTeal,
    starsLabel: String = "",
    downloadsLabel: String = "",
    sourceLabel: String = "repository"
) {
    if (stars <= 0 && downloads <= 0L) return
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (stars > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = "$sourceLabel stars",
                    tint = starTint,
                    modifier = Modifier.size(iconSize)
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = starsLabel.ifEmpty { CatalogUtils.formatCount(stars) },
                    fontSize = fontSize,
                    fontWeight = FontWeight.Medium,
                    color = textColor,
                    maxLines = 1
                )
            }
        }
        if (downloads > 0L) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "APK downloads",
                    tint = downloadTint,
                    modifier = Modifier.size(iconSize)
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = downloadsLabel.ifEmpty { CatalogUtils.formatCountLong(downloads) },
                    fontSize = fontSize,
                    fontWeight = FontWeight.Medium,
                    color = textColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun TrustBadge(
    modifier: Modifier = Modifier,
    expandable: Boolean = true
) {
    val colors = LocalOpenFreeColors.current
    var expanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.trustBg,
        border = BorderStroke(1.dp, colors.trustBorder),
        modifier = modifier
            .fillMaxWidth()
            .then(if (expandable) Modifier.clickable { expanded = !expanded } else Modifier)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.accentTeal.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = "Verified trust badge",
                        tint = colors.accentTeal,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verified open-source sources",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.trustTitle,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "Public repos & official signed channels (GitHub, F-Droid, IzzyOnDroid, Codeberg, GitLab) — no middleman.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.trustSubtitle
                    )
                }
                if (expandable) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Hide trust details" else "Show trust details",
                        tint = colors.trustSubtitle
                    )
                }
            }
            AnimatedVisibility(visible = expandable && expanded) {
                Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = colors.trustBorder)
                    Spacer(Modifier.height(2.dp))
                    TrustBullet("Verified at ingest/CI: public source repo, SPDX FOSS license, official APK asset, and live icon.")
                    TrustBullet("APKs download directly from official channels (GitHub, F-Droid, IzzyOnDroid, Codeberg, GitLab) — never repackaged.")
                    TrustBullet("F-Droid network anti-features (NonFreeNet / TetheredNet) are explicitly labeled; Tracking/Ads/NonFreeDep apps are excluded.")
                    TrustBullet("Not done here: OpenFree Store does not independently malware-audit APKs or verify reproducible builds. Android enforces signing-key matching on updates.")
                }
            }
        }
    }
}

@Composable
private fun TrustBullet(text: String) {
    val colors = LocalOpenFreeColors.current
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = colors.accentTeal,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(14.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.trustSubtitle
        )
    }
}

@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    val colors = LocalOpenFreeColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun StatusBanner(
    icon: ImageVector,
    title: String,
    tint: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = tint)
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = LocalOpenFreeColors.current.textSecondary)
                }
            }
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onAction) {
                    Text(actionLabel, color = tint, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = LocalOpenFreeColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AnimatedOrbHalo(tint = colors.accent, size = 96.dp) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(28.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textMuted,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(
                onClick = onAction,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}
