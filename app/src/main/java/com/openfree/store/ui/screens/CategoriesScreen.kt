package com.openfree.store.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfree.store.model.CachedApkInfo
import com.openfree.store.model.DownloadState
import com.openfree.store.model.StoreApp
import com.openfree.store.model.UpdateState
import com.openfree.store.ui.components.*
import com.openfree.store.ui.theme.LocalOpenFreeColors

@Composable
fun CategoriesScreen(
    apps: List<StoreApp>,
    installedMap: Map<String, String>,
    cachedApksMap: Map<String, CachedApkInfo>,
    downloadStates: Map<String, DownloadState>,
    favorites: Set<String>,
    updateStates: Map<String, UpdateState>,
    refreshKey: Int,
    onToggleFavorite: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onApp: (StoreApp) -> Unit,
    onPrimaryAction: (StoreApp) -> Unit
) {
    val colors = LocalOpenFreeColors.current
    val categories = remember(apps) { apps.map { it.category }.distinct().sorted() }
    val categoryCounts = remember(apps) { apps.groupingBy { it.category }.eachCount() }
    val installedByCat = remember(apps, installedMap) {
        apps.filter { it.packageName in installedMap }.groupingBy { it.category }.eachCount()
    }
    var selectedCategory by remember(categories) { mutableStateOf(categories.firstOrNull().orEmpty()) }
    val rows = remember(categories) { categories.chunked(2) }
    val shownApps = remember(apps, selectedCategory) {
        com.openfree.store.data.CatalogUtils.sortApps(
            apps.filter { it.category == selectedCategory },
            com.openfree.store.model.AppSort.Featured
        )
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var visibleCount by remember(selectedCategory) {
        mutableIntStateOf(com.openfree.store.data.CatalogUtils.CATALOG_PAGE_SIZE)
    }
    val pagedApps = remember(shownApps, visibleCount) {
        com.openfree.store.data.CatalogUtils.paginateWindow(shownApps, visibleCount)
    }
    val hasMore = pagedApps.size < shownApps.size

    LaunchedEffect(listState, shownApps.size, visibleCount) {
        if (visibleCount >= shownApps.size) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= info.totalItemsCount - 10
        }.collect { nearEnd ->
            if (nearEnd && visibleCount < shownApps.size) {
                visibleCount = (visibleCount + com.openfree.store.data.CatalogUtils.CATALOG_PAGE_SIZE)
                    .coerceAtMost(shownApps.size)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        item(key = "cat_title", contentType = "header") {
            SectionTitle(
                text = "Categories",
                subtitle = "${categories.size} curated categories • ${apps.size} apps"
            )
        }

        // Responsive 2-column grid rendered directly inside the unified LazyColumn (no nested fixed height)
        items(rows, key = { it.joinToString("|") }, contentType = { "cat_row" }) { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { cat ->
                    val count = categoryCounts[cat] ?: 0
                    val installedCount = installedByCat[cat] ?: 0
                    val isSelected = selectedCategory == cat
                    val tint = categoryColor(cat, colors.accent)
                    Surface(
                        onClick = { selectedCategory = cat },
                        shape = RoundedCornerShape(20.dp),
                        color = if (isSelected) tint else colors.surface,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) tint else colors.cardBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .semantics { selected = isSelected }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(if (isSelected) Color.White.copy(alpha = 0.22f) else tint.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = categoryIcon(cat),
                                    contentDescription = null,
                                    tint = if (isSelected) Color.White else tint,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cat,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (isSelected) Color.White else colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (installedCount > 0) "$count apps • $installedCount installed" else "$count ${if (count == 1) "app" else "apps"}",
                                    fontSize = 11.sp,
                                    color = if (isSelected) Color.White.copy(alpha = 0.88f) else colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        if (selectedCategory.isNotBlank()) {
            item(key = "cat_selected_header", contentType = "header") {
                Spacer(Modifier.height(10.dp))
                SectionTitle(
                    text = selectedCategory,
                    subtitle = "${shownApps.size} open-source ${if (shownApps.size == 1) "app" else "apps"}"
                )
            }
            items(pagedApps, key = { it.packageName }, contentType = { "app_row" }) { app ->
                val upd = updateStates[app.packageName] as? UpdateState.UpdateAvailable
                val knownLatestTag = com.openfree.store.data.CatalogRepository.getCachedRelease(app)?.tag
                AppRow(
                    app = app,
                    installedVersion = installedMap[app.packageName],
                    isFavorite = app.packageName in favorites,
                    updateTag = upd?.release?.tag,
                    knownLatestTag = knownLatestTag,
                    cachedApk = cachedApksMap[app.packageName],
                    downloadState = downloadStates[app.packageName] ?: DownloadState.Idle,
                    refreshKey = refreshKey,
                    onToggleFavorite = { onToggleFavorite(app.packageName) },
                    onClick = { onApp(app) },
                    onCancelDownload = { onCancelDownload(app.packageName) },
                    onPrimaryAction = { onPrimaryAction(app) }
                )
            }
            if (hasMore) {
                item(key = "cat_load_more", contentType = "footer") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        OutlinedButton(
                            onClick = {
                                visibleCount = (visibleCount + com.openfree.store.data.CatalogUtils.CATALOG_PAGE_SIZE)
                                    .coerceAtMost(shownApps.size)
                            }
                        ) {
                            Text("Show more (${shownApps.size - pagedApps.size} remaining)")
                        }
                    }
                }
            }
        }
    }
}
