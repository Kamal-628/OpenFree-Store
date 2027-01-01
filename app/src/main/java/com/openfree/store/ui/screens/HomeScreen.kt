package com.openfree.store.ui.screens

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfree.store.data.CatalogRepository
import com.openfree.store.data.CatalogUtils
import com.openfree.store.model.AppSort
import com.openfree.store.model.CachedApkInfo
import com.openfree.store.model.CuratedCollection
import com.openfree.store.model.DownloadState
import com.openfree.store.model.StoreApp
import com.openfree.store.model.ShizukuMode
import com.openfree.store.model.UpdateState
import com.openfree.store.ui.components.*
import com.openfree.store.ui.theme.LocalOpenFreeColors

private val collectionColorCache = java.util.concurrent.ConcurrentHashMap<String, Color>()

private fun parseHex(hex: String, fallback: Color): Color {
    if (hex.isEmpty()) return fallback
    return collectionColorCache.getOrPut(hex) {
        try {
            Color(android.graphics.Color.parseColor(hex))
        } catch (_: Exception) {
            fallback
        }
    }
}

@Composable
fun HomeScreen(
    apps: List<StoreApp>,
    installedMap: Map<String, String>,
    cachedApksMap: Map<String, CachedApkInfo>,
    downloadStates: Map<String, DownloadState>,
    recentlyViewed: List<String>,
    favorites: Set<String>,
    updateStates: Map<String, UpdateState>,
    updatesCount: Int,
    category: String,
    sort: AppSort,
    refreshKey: Int,
    onCategory: (String) -> Unit,
    onSort: (AppSort) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenUpdates: () -> Unit,
    onCancelDownload: (String) -> Unit,
    onApp: (StoreApp) -> Unit,
    onPrimaryAction: (StoreApp) -> Unit,
    catalogLoaded: Boolean = true
) {
    val colors = LocalOpenFreeColors.current
    val baseCategories = remember(apps) { apps.map { it.category }.distinct().sorted() }
    val collections = remember { CatalogUtils.curatedCollections }
    val appsByPkg = remember(apps) { apps.associateBy { it.packageName } }
    val collectionCounts = remember(appsByPkg, collections) {
        collections.associate { col -> col.id to col.packageNames.count { it in appsByPkg } }
    }
    val shizukuApps = remember(apps) { CatalogUtils.filterShizukuApps(apps) }
    var shizukuModeFilter by remember { mutableStateOf("All") }
    val collectionStars = remember(appsByPkg, collections) {
        collections.associate { col -> col.id to col.packageNames.sumOf { appsByPkg[it]?.stars ?: 0 } }
    }
    var activeCollection by remember { mutableStateOf<CuratedCollection?>(null) }

    val chipItems = remember(baseCategories, favorites, installedMap, cachedApksMap) {
        buildList {
            add("All")
            if (cachedApksMap.isNotEmpty()) add("Downloaded")
            if (favorites.isNotEmpty()) add("Saved")
            if (installedMap.isNotEmpty()) add("Installed")
            add("Shizuku Apps")
            addAll(baseCategories)
        }
    }
    val effectiveCategory = if (category in chipItems) category else "All"

    val filtered = remember(apps, effectiveCategory, activeCollection, favorites, installedMap, cachedApksMap, sort, shizukuModeFilter) {
        val base = if (activeCollection != null) {
            val allowed = activeCollection!!.packageNames.toSet()
            apps.filter { it.packageName in allowed }
        } else {
            when (effectiveCategory) {
                "All" -> apps
                "Downloaded" -> apps.filter { it.packageName in cachedApksMap }
                "Saved" -> apps.filter { it.packageName in favorites }
                "Installed" -> apps.filter { it.packageName in installedMap }
                "Shizuku Apps" -> shizukuApps.filter {
                    shizukuModeFilter == "All" ||
                        (shizukuModeFilter == "Required" && it.shizukuMode == ShizukuMode.REQUIRED) ||
                        (shizukuModeFilter == "Optional" && it.shizukuMode == ShizukuMode.OPTIONAL)
                }
                else -> apps.filter { it.category == effectiveCategory }
            }
        }
        CatalogUtils.sortApps(base, sort)
    }

    // Windowed pagination keeps LazyColumn light across the full catalog while keeping true counts/search/sort
    var visibleCount by remember(effectiveCategory, activeCollection, sort, shizukuModeFilter) {
        mutableIntStateOf(CatalogUtils.CATALOG_PAGE_SIZE)
    }
    val pagedApps = remember(filtered, visibleCount) {
        CatalogUtils.paginateWindow(filtered, visibleCount)
    }
    val hasMore = pagedApps.size < filtered.size

    val featured = remember(apps) {
        apps.filter { it.featured }.sortedByDescending { it.stars }.take(12)
    }
    val recentApps = remember(appsByPkg, recentlyViewed) {
        if (recentlyViewed.isEmpty()) emptyList()
        else recentlyViewed.mapNotNull { appsByPkg[it] }
    }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val isScrolling by remember { derivedStateOf { listState.isScrollInProgress } }

    LaunchedEffect(effectiveCategory, activeCollection, sort, shizukuModeFilter) {
        if (listState.firstVisibleItemIndex > 12) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(listState, filtered.size, visibleCount) {
        if (visibleCount >= filtered.size) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= info.totalItemsCount - 10
        }.collect { nearEnd ->
            if (nearEnd && visibleCount < filtered.size) {
                visibleCount = (visibleCount + CatalogUtils.CATALOG_PAGE_SIZE).coerceAtMost(filtered.size)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Top Brand Bar
        item(key = "home_topbar", contentType = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(colors.accent, colors.accentTeal))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Storefront,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "OpenFree Store",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onOpenSearch) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search apps",
                        tint = colors.textSecondary
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = colors.textSecondary
                    )
                }
            }
        }

        // Update Prompt Banner (shown whenever updates are detected)
        if (updatesCount > 0) {
            item(key = "home_update_banner", contentType = "banner") {
                StatusBanner(
                    icon = Icons.Default.SystemUpdate,
                    title = "$updatesCount ${if (updatesCount == 1) "update" else "updates"} available",
                    subtitle = "New official releases are ready for your installed apps.",
                    tint = colors.accentTeal,
                    containerColor = colors.trustBg,
                    actionLabel = "View",
                    onAction = onOpenUpdates,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }

        // Hero Banner — pauses aurora drift animation while scrolling or on reduced-motion/low-RAM devices
        item(key = "home_hero", contentType = "hero") {
            val animationsOn = rememberDecorativeMotionEnabled()
            val runAurora = animationsOn && !isScrolling
            val heroShift = if (runAurora) {
                val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "heroAurora")
                val v by inf.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                        animation = androidx.compose.animation.core.tween(7000, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                        repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
                    ),
                    label = "auroraShift"
                )
                v
            } else 0.5f

            val heroBrush = remember(colors.heroStart, colors.heroEnd, heroShift) {
                Brush.linearGradient(
                    colors = listOf(colors.heroStart, Color(0xFF2835B8), colors.heroEnd),
                    start = androidx.compose.ui.geometry.Offset(0f, heroShift * 120f),
                    end = androidx.compose.ui.geometry.Offset(900f, 360f - heroShift * 120f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(heroBrush)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .graphicsLayer {
                            translationX = (24f + heroShift * 16f) * density
                            translationY = (-26f - heroShift * 8f) * density
                        }
                        .size(145.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF3CE6FF).copy(alpha = 0.14f))
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .graphicsLayer {
                            translationX = (-24f + heroShift * 10f) * density
                            translationY = 32f * density
                        }
                        .size(110.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                )
                val ribbonPath = remember { androidx.compose.ui.graphics.Path() }
                val ribbonAlpha = CatalogUtils.computeAuroraRibbonAlpha(heroShift)
                androidx.compose.foundation.Canvas(
                    modifier = Modifier.matchParentSize()
                ) {
                    val w = size.width
                    val h = size.height
                    val phase = heroShift * (2.0 * kotlin.math.PI).toFloat()
                    val baseY = h * 0.72f
                    val amp = h * 0.08f
                    ribbonPath.reset()
                    ribbonPath.moveTo(0f, h)
                    val steps = 24
                    for (i in 0..steps) {
                        val nx = i.toFloat() / steps
                        val y = baseY + CatalogUtils.computeWaveY(nx, phase, amp, cycles = 1.6f)
                        ribbonPath.lineTo(nx * w, y)
                    }
                    ribbonPath.lineTo(w, h)
                    ribbonPath.close()
                    drawPath(ribbonPath, color = Color(0xFF4BF0D2).copy(alpha = ribbonAlpha))
                }
                Column(modifier = Modifier.padding(22.dp)) {
                    Surface(
                        color = Color.White.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.PhoneAndroid, null, tint = Color.White, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Auto-picks ${CatalogRepository.deviceAbi()} • API ${android.os.Build.VERSION.SDK_INT}",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Verified open-source Android apps",
                        color = colors.heroText,
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Direct from GitHub, F-Droid, IzzyOnDroid, Codeberg & GitLab. No ads, no tracking, recommended APK auto-pick.",
                        color = colors.heroSubtext,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroStatPill(
                            count = apps.size,
                            suffix = " apps",
                            icon = Icons.Default.Apps,
                            onClick = { activeCollection = null; onCategory("All") }
                        )
                        HeroStatPill(
                            count = installedMap.size,
                            suffix = " installed",
                            icon = Icons.Default.CheckCircle,
                            onClick = {
                                if (installedMap.isNotEmpty()) {
                                    activeCollection = null
                                    onCategory("Installed")
                                }
                            }
                        )
                        if (favorites.isNotEmpty()) {
                            HeroStatPill(
                                count = favorites.size,
                                suffix = " saved",
                                icon = Icons.Default.Favorite,
                                onClick = { activeCollection = null; onCategory("Saved") }
                            )
                        }
                    }
                }
            }
        }

        // Expandable Trust Badge
        item {
            TrustBadge(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }

        // Recently Viewed Strip
        if (recentApps.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                SectionTitle(text = "Recently viewed")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(recentApps, key = { "recent_${it.packageName}" }) { app ->
                        Surface(
                            onClick = { onApp(app) },
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier.width(86.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                DownloadProgressRingFrame(
                                    state = downloadStates[app.packageName] ?: DownloadState.Idle,
                                    ringSize = 56.dp,
                                    strokeWidth = 2.5.dp
                                ) {
                                    AppIcon(app = app, size = 44.dp, cornerRadius = 12.dp, refreshKey = refreshKey)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = app.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (app.stars > 0) {
                                    Spacer(Modifier.height(2.dp))
                                    AppStatsRow(
                                        stars = app.stars,
                                        downloads = 0L,
                                        starsLabel = app.precomputedStarsLabel,
                                        iconSize = 10.dp,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Curated Collections
        item(key = "home_collections_title", contentType = "header") {
            Spacer(Modifier.height(8.dp))
            SectionTitle(
                text = "Curated collections",
                subtitle = "Hand-picked packs to discover great FOSS apps"
            )
        }
        item(key = "home_collections_row", contentType = "rail") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "shizuku_collection") {
                    val isSelected = activeCollection == null && effectiveCategory == "Shizuku Apps"
                    Surface(
                        onClick = {
                            activeCollection = null
                            shizukuModeFilter = "All"
                            onCategory("Shizuku Apps")
                        },
                        shape = RoundedCornerShape(22.dp),
                        border = if (isSelected) BorderStroke(2.dp, Color.White) else null,
                        color = Color.Transparent,
                        modifier = Modifier.width(220.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .background(Brush.linearGradient(listOf(Color(0xFF315B9A), Color(0xFF4A3B8C))))
                                .padding(16.dp)
                        ) {
                            PillBadge(
                                text = "${shizukuApps.size} apps",
                                containerColor = Color.White.copy(alpha = 0.22f),
                                contentColor = Color.White
                            )
                            Spacer(Modifier.height(10.dp))
                            Text("Shizuku Apps", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "Apps with documented Shizuku support; requirements vary by app.",
                                color = Color.White.copy(alpha = 0.88f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                items(collections, key = { it.id }) { col ->
                    val isSelected = activeCollection?.id == col.id
                    val count = collectionCounts[col.id] ?: 0
                    val packStars = collectionStars[col.id] ?: 0
                    val cStart = parseHex(col.colorStartHex, colors.accent)
                    val cEnd = parseHex(col.colorEndHex, colors.accentTeal)
                    val packBrush = remember(cStart, cEnd) { Brush.linearGradient(listOf(cStart, cEnd)) }
                    val packStarsLabel = remember(packStars) {
                        if (packStars > 0) "★ ${CatalogUtils.formatCount(packStars)}" else ""
                    }
                    Surface(
                        onClick = {
                            activeCollection = if (isSelected) null else col
                        },
                        shape = RoundedCornerShape(22.dp),
                        border = if (isSelected) BorderStroke(2.dp, Color.White) else null,
                        color = Color.Transparent,
                        modifier = Modifier.width(220.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .background(packBrush)
                                .padding(16.dp)
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        PillBadge(
                                            text = "$count apps",
                                            containerColor = Color.White.copy(alpha = 0.22f),
                                            contentColor = Color.White
                                        )
                                        if (packStarsLabel.isNotEmpty()) {
                                            PillBadge(
                                                text = packStarsLabel,
                                                containerColor = Color.White.copy(alpha = 0.16f),
                                                contentColor = Color.White
                                            )
                                        }
                                    }
                                    if (isSelected) {
                                        Icon(Icons.Default.CheckCircle, "Selected", tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = col.title,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = col.subtitle,
                                    color = Color.White.copy(alpha = 0.88f),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Featured Spotlight Carousel (auto-advances gently when idle; pauses on drag/scroll)
        if (featured.isNotEmpty()) {
            item(key = "home_featured_title", contentType = "header") {
                Spacer(Modifier.height(10.dp))
                SectionTitle(
                    text = "Featured spotlight",
                    subtitle = "Editor's picks from verified open-source repos"
                )
            }
            item(key = "home_featured_row", contentType = "rail") {
                val featListState = rememberLazyListState()
                val animationsOn = rememberAnimationsEnabled()
                LaunchedEffect(featured.size, animationsOn, isScrolling) {
                    if (!animationsOn || isScrolling || featured.size <= 1) return@LaunchedEffect
                    var idx = featListState.firstVisibleItemIndex
                    while (true) {
                        kotlinx.coroutines.delay(4500L)
                        if (!featListState.isScrollInProgress) {
                            idx = (idx + 1) % featured.size
                            featListState.animateScrollToItem(idx)
                        }
                    }
                }
                LazyRow(
                    state = featListState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(featured, key = { "feat_${it.packageName}" }) { app ->
                        val isFav = app.packageName in favorites
                        val isInstalled = app.packageName in installedMap
                        val cachedTag = CatalogRepository.getCachedRelease(app)?.tag
                        val itemKey = "feat_${app.packageName}"
                        Surface(
                            onClick = { onApp(app) },
                            shape = RoundedCornerShape(22.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier
                                .width(172.dp)
                                .graphicsLayer {
                                    if (!animationsOn || isScrolling) return@graphicsLayer
                                    val info = featListState.layoutInfo
                                    val item = info.visibleItemsInfo.firstOrNull { it.key == itemKey } ?: return@graphicsLayer
                                    val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                                    val itemCenter = item.offset + item.size / 2f
                                    val halfW = (info.viewportEndOffset - info.viewportStartOffset) / 2f
                                    val scale = CatalogUtils.computeCarouselScale(itemCenter - viewportCenter, halfW)
                                    val alphaVal = CatalogUtils.computeCarouselAlpha(itemCenter - viewportCenter, halfW)
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = alphaVal
                                }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    AppIcon(app = app, size = 56.dp, refreshKey = refreshKey)
                                    IconButton(
                                        onClick = { onToggleFavorite(app.packageName) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isFav) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                                            contentDescription = if (isFav) "Remove ${app.name} from saved" else "Save ${app.name}",
                                            tint = if (isFav) Color(0xFFFF5C8A) else colors.textMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = app.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.metaLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (app.stars > 0 || app.effectiveDownloads > 0L) {
                                    Spacer(Modifier.height(5.dp))
                                    AppStatsRow(
                                        stars = app.stars,
                                        downloads = app.effectiveDownloads,
                                        starsLabel = app.precomputedStarsLabel,
                                        downloadsLabel = app.precomputedDownloadsLabel,
                                        iconSize = 12.dp,
                                        fontSize = 11.sp
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                when {
                                    isInstalled -> PillBadge(
                                        text = "Installed",
                                        containerColor = colors.accentTeal.copy(alpha = 0.16f),
                                        contentColor = colors.accentTeal
                                    )
                                    !cachedTag.isNullOrBlank() -> PillBadge(
                                        text = "Latest $cachedTag",
                                        containerColor = colors.accent.copy(alpha = 0.16f),
                                        contentColor = colors.accent
                                    )
                                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Star, null, tint = colors.star, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Editor's choice", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Category Filter Chips
        item {
            Spacer(Modifier.height(10.dp))
            SectionTitle(text = "Browse catalog")
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                chipItems.forEach { c ->
                    val isSelected = activeCollection == null && effectiveCategory == c
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            activeCollection = null
                            onCategory(c)
                        },
                        label = { Text(c) },
                        leadingIcon = when (c) {
                            "Saved" -> ({ Icon(Icons.Default.Favorite, null, Modifier.size(16.dp)) })
                            "Installed" -> ({ Icon(Icons.Default.CheckCircle, null, Modifier.size(16.dp)) })
                            "Downloaded" -> ({ Icon(Icons.Default.Download, null, Modifier.size(16.dp)) })
                            "All" -> ({ Icon(Icons.Default.Apps, null, Modifier.size(16.dp)) })
                            else -> ({ Icon(categoryIcon(c), null, Modifier.size(16.dp)) })
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            }
        }

        if (effectiveCategory == "Shizuku Apps" && activeCollection == null) {
            item(key = "shizuku_mode_filters") {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("All", "Required", "Optional").forEach { mode ->
                        FilterChip(
                            selected = shizukuModeFilter == mode,
                            onClick = { shizukuModeFilter = mode },
                            label = { Text(mode) },
                            shape = RoundedCornerShape(14.dp)
                        )
                    }
                }
            }
        }

        // Active Collection Banner / List Header
        item {
            Spacer(Modifier.height(4.dp))
            SectionTitle(
                text = activeCollection?.title ?: when (effectiveCategory) {
                    "All" -> "All apps"
                    "Saved" -> "Saved apps"
                    "Installed" -> "Installed apps"
                    "Shizuku Apps" -> "Shizuku Apps"
                    else -> effectiveCategory
                },
                subtitle = activeCollection?.subtitle ?: if (effectiveCategory == "Shizuku Apps") {
                    "${filtered.size} apps • Community metadata; not a safety certification"
                } else {
                    "${filtered.size} ${if (filtered.size == 1) "app" else "apps"}"
                },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (activeCollection != null) {
                            TextButton(onClick = { activeCollection = null }) {
                                Text("Clear", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Box {
                            TextButton(onClick = { sortMenuExpanded = true }) {
                                Icon(Icons.AutoMirrored.Filled.Sort, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(sort.label, style = MaterialTheme.typography.labelLarge)
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                AppSort.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option.label) },
                                        leadingIcon = {
                                            if (sort == option) Icon(Icons.Default.Check, null)
                                        },
                                        onClick = {
                                            onSort(option)
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            )
        }

        // App Rows or Loading / Empty State
        if (!catalogLoaded) {
            item(key = "home_loading", contentType = "loading") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    OpenFreeWaveLoader(
                        height = 22.dp,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                    )
                    Text(
                        text = "Loading open-source catalog...",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    repeat(3) {
                        AppRowSkeleton()
                    }
                }
            }
        } else if (apps.isEmpty()) {
            item(key = "home_empty_catalog", contentType = "empty") {
                EmptyState(
                    icon = Icons.Default.Inventory2,
                    title = "Catalog unavailable",
                    subtitle = "Could not load the built-in app catalog. Try restarting the app."
                )
            }
        } else if (filtered.isEmpty()) {
            item(key = "home_empty_filter", contentType = "empty") {
                EmptyState(
                    icon = if (effectiveCategory == "Saved") Icons.Outlined.FavoriteBorder else Icons.Default.Apps,
                    title = "No apps here yet",
                    subtitle = when (effectiveCategory) {
                        "Saved" -> "Tap the heart icon on any app to save it for later."
                        "Installed" -> "Install an open-source app from the catalog to track it here."
                        "Downloaded" -> "Downloaded APKs ready to install will appear here."
                        else -> "No apps match the current filter."
                    },
                    actionLabel = "Show all apps",
                    onAction = { activeCollection = null; onCategory("All") }
                )
            }
        } else {
            items(pagedApps, key = { it.packageName }, contentType = { "app_row" }) { app ->
                val upd = updateStates[app.packageName] as? UpdateState.UpdateAvailable
                val knownLatestTag = CatalogRepository.getCachedRelease(app)?.tag
                val cachedApk = cachedApksMap[app.packageName]
                AppRow(
                    app = app,
                    installedVersion = installedMap[app.packageName],
                    isFavorite = app.packageName in favorites,
                    updateTag = upd?.release?.tag,
                    knownLatestTag = knownLatestTag,
                    cachedApk = cachedApk,
                    downloadState = downloadStates[app.packageName] ?: DownloadState.Idle,
                    refreshKey = refreshKey,
                    onToggleFavorite = { onToggleFavorite(app.packageName) },
                    onClick = { onApp(app) },
                    onCancelDownload = { onCancelDownload(app.packageName) },
                    onPrimaryAction = { onPrimaryAction(app) }
                )
            }
            if (hasMore) {
                item(key = "home_load_more", contentType = "footer") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        OutlinedButton(
                            onClick = {
                                visibleCount = (visibleCount + CatalogUtils.CATALOG_PAGE_SIZE)
                                    .coerceAtMost(filtered.size)
                            }
                        ) {
                            Text("Show more (${filtered.size - pagedApps.size} remaining)")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStatPill(
    count: Int,
    suffix: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = Color.White.copy(alpha = 0.16f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            AnimatedCounterText(
                count = count,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
            Text(suffix, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
