package com.openfree.store.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.openfree.store.model.AppSort
import com.openfree.store.model.CachedApkInfo
import com.openfree.store.model.DownloadState
import com.openfree.store.model.StoreApp
import com.openfree.store.model.UpdateState
import com.openfree.store.ui.components.AppRow
import com.openfree.store.ui.components.EmptyState
import com.openfree.store.ui.components.SectionTitle
import com.openfree.store.ui.theme.LocalOpenFreeColors

private val suggestedQueries = listOf("VPN", "YouTube", "Password", "Maps", "Notes", "Email", "Files")

@Composable
fun SearchScreen(
    apps: List<StoreApp>,
    query: String,
    installedMap: Map<String, String>,
    cachedApksMap: Map<String, CachedApkInfo>,
    downloadStates: Map<String, DownloadState>,
    searchHistory: List<String>,
    favorites: Set<String>,
    updateStates: Map<String, UpdateState>,
    refreshKey: Int,
    onQueryChange: (String) -> Unit,
    onSaveSearch: (String) -> Unit,
    onClearSearchHistory: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onApp: (StoreApp) -> Unit,
    onPrimaryAction: (StoreApp) -> Unit
) {
    val colors = LocalOpenFreeColors.current
    var filterMode by remember { mutableStateOf("All") } // All, Downloaded, Installed, Saved
    var licenseFilter by remember { mutableStateOf("All") }
    var sort by remember { mutableStateOf(AppSort.Featured) }

    val licenses = remember(apps) { listOf("All") + apps.map { it.license }.distinct().sorted() }

    val results = remember(apps, query, filterMode, licenseFilter, sort, installedMap, cachedApksMap, favorites) {
        val q = query.trim()
        val matched = apps.filter { app ->
            val matchesQuery = q.isEmpty() ||
                app.name.contains(q, ignoreCase = true) ||
                app.category.contains(q, ignoreCase = true) ||
                app.description.contains(q, ignoreCase = true) ||
                app.repo.contains(q, ignoreCase = true) ||
                app.packageName.contains(q, ignoreCase = true) ||
                app.license.contains(q, ignoreCase = true)
            val matchesFilter = when (filterMode) {
                "Downloaded" -> app.packageName in cachedApksMap
                "Installed" -> app.packageName in installedMap
                "Saved" -> app.packageName in favorites
                else -> true
            }
            val matchesLicense = licenseFilter == "All" || app.license == licenseFilter
            matchesQuery && matchesFilter && matchesLicense
        }
        com.openfree.store.data.CatalogUtils.sortApps(matched, sort)
    }

    var visibleCount by remember(query, filterMode, licenseFilter, sort) {
        mutableIntStateOf(com.openfree.store.data.CatalogUtils.CATALOG_PAGE_SIZE)
    }
    val pagedResults = remember(results, visibleCount) {
        com.openfree.store.data.CatalogUtils.paginateWindow(results, visibleCount)
    }
    val hasMore = pagedResults.size < results.size
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    LaunchedEffect(listState, results.size, visibleCount) {
        if (visibleCount >= results.size) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= info.totalItemsCount - 10
        }.collect { nearEnd ->
            if (nearEnd && visibleCount < results.size) {
                visibleCount = (visibleCount + com.openfree.store.data.CatalogUtils.CATALOG_PAGE_SIZE)
                    .coerceAtMost(results.size)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        item(key = "search_header", contentType = "header") {
            SectionTitle(text = "Search", subtitle = "Search by name, category, license, package, or GitHub repo")
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                placeholder = { Text("Search open-source apps...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.surface,
                    unfocusedContainerColor = colors.surface,
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.cardBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
        }

        if (query.isBlank() && searchHistory.isNotEmpty()) {
            item {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Recent searches", style = MaterialTheme.typography.labelLarge, color = colors.textMuted)
                    TextButton(
                        onClick = onClearSearchHistory,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("Clear", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    searchHistory.forEach { term ->
                        AssistChip(
                            onClick = { onQueryChange(term) },
                            label = { Text(term) },
                            leadingIcon = { Icon(Icons.Default.History, null, modifier = Modifier.size(16.dp)) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }
        }

        if (query.isBlank()) {
            item {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    suggestedQueries.forEach { suggestion ->
                        SuggestionChip(
                            onClick = {
                                onQueryChange(suggestion)
                                onSaveSearch(suggestion)
                            },
                            label = { Text(suggestion) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("All", "Downloaded", "Installed", "Saved").forEach { mode ->
                    FilterChip(
                        selected = filterMode == mode,
                        onClick = { filterMode = mode },
                        label = { Text(mode) },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
                VerticalDivider(modifier = Modifier.height(22.dp), color = colors.cardBorder)
                licenses.forEach { lic ->
                    FilterChip(
                        selected = licenseFilter == lic,
                        onClick = { licenseFilter = lic },
                        label = { Text(if (lic == "All") "Any license" else lic) },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${results.size} ${if (results.size == 1) "result" else "results"}",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textMuted
                )
                var expanded by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { expanded = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(sort.label, style = MaterialTheme.typography.labelLarge)
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        AppSort.entries.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt.label) },
                                leadingIcon = { if (sort == opt) Icon(Icons.Default.Check, null) },
                                onClick = { sort = opt; expanded = false }
                            )
                        }
                    }
                }
            }
        }

        if (results.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Default.SearchOff,
                    title = "No matching apps",
                    subtitle = "Try a different keyword or clear your active filters.",
                    actionLabel = "Clear filters",
                    onAction = {
                        onQueryChange("")
                        filterMode = "All"
                        licenseFilter = "All"
                    }
                )
            }
        } else {
            items(pagedResults, key = { it.packageName }, contentType = { "app_row" }) { app ->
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
                    onClick = {
                        if (query.trim().length >= 2) onSaveSearch(query)
                        onApp(app)
                    },
                    onCancelDownload = { onCancelDownload(app.packageName) },
                    onPrimaryAction = {
                        if (query.trim().length >= 2) onSaveSearch(query)
                        onPrimaryAction(app)
                    }
                )
            }
            if (hasMore) {
                item(key = "search_load_more", contentType = "footer") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        OutlinedButton(
                            onClick = {
                                visibleCount = (visibleCount + com.openfree.store.data.CatalogUtils.CATALOG_PAGE_SIZE)
                                    .coerceAtMost(results.size)
                            }
                        ) {
                            Text("Show more (${results.size - pagedResults.size} remaining)")
                        }
                    }
                }
            }
        }
    }
}
