package com.openfree.store

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.openfree.store.data.CatalogRepository
import com.openfree.store.data.CatalogUtils
import com.openfree.store.model.AppSort
import com.openfree.store.model.StoreApp
import com.openfree.store.model.Tab
import com.openfree.store.model.ThemeMode
import com.openfree.store.model.UpdateHistoryEntry
import com.openfree.store.model.UpdateState
import com.openfree.store.ui.screens.*
import com.openfree.store.ui.theme.LocalOpenFreeColors
import com.openfree.store.ui.theme.OpenFreeTheme
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            var themeMode by remember { mutableStateOf(CatalogRepository.loadThemeMode(context)) }
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = when (themeMode) {
                ThemeMode.Dark -> true
                ThemeMode.Light -> false
                ThemeMode.System -> systemDark
            }

            DisposableEffect(effectiveDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (effectiveDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (effectiveDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
                onDispose {}
            }

            OpenFreeTheme(themeMode = themeMode) {
                val colors = LocalOpenFreeColors.current
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = colors.background
                ) {
                    OpenFreeApp(
                        themeMode = themeMode,
                        onThemeChange = { newMode ->
                            themeMode = newMode
                            CatalogRepository.saveThemeMode(context, newMode)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun OpenFreeApp(
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit
) {
    val context = LocalContext.current
    val colors = LocalOpenFreeColors.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val apps = remember { CatalogRepository.loadCatalog(context) }
    val appVersionName = remember { CatalogRepository.installedVersion(context, context.packageName) ?: "1.2.0" }

    var tab by remember { mutableStateOf(Tab.Home) }
    var selected by remember { mutableStateOf<StoreApp?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    var homeCategory by remember { mutableStateOf("All") }
    var homeSort by remember { mutableStateOf(AppSort.Featured) }
    var searchQuery by remember { mutableStateOf("") }

    var favorites by remember { mutableStateOf(CatalogRepository.loadFavorites(context)) }
    var autoCheckUpdates by remember { mutableStateOf(CatalogRepository.loadAutoCheckUpdates(context)) }
    var updateHistory by remember { mutableStateOf(CatalogRepository.loadUpdateHistory(context)) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var installedMap by remember {
        mutableStateOf(
            apps.mapNotNull { app ->
                CatalogRepository.installedVersion(context, app.packageName)?.let { app.packageName to it }
            }.toMap()
        )
    }
    var canInstallPackages by remember {
        mutableStateOf(context.packageManager.canRequestPackageInstalls())
    }

    var updateStates by remember { mutableStateOf<Map<String, UpdateState>>(emptyMap()) }
    var checkingAllUpdates by remember { mutableStateOf(false) }
    var lastCheckedMillis by remember { mutableLongStateOf(CatalogRepository.loadLastUpdateCheck(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                CatalogRepository.clearIconCache()
                installedMap = apps.mapNotNull { app ->
                    CatalogRepository.installedVersion(context, app.packageName)?.let { app.packageName to it }
                }.toMap()
                canInstallPackages = context.packageManager.canRequestPackageInstalls()
                refreshKey++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = selected != null || tab != Tab.Home) {
        if (selected != null) {
            selected = null
        } else {
            tab = Tab.Home
        }
    }

    fun toggleFavorite(packageName: String) {
        val next = if (packageName in favorites) favorites - packageName else favorites + packageName
        favorites = next
        CatalogRepository.saveFavorites(context, next)
    }

    fun setAutoCheck(enabled: Boolean) {
        autoCheckUpdates = enabled
        CatalogRepository.saveAutoCheckUpdates(context, enabled)
    }

    fun clearHistory() {
        CatalogRepository.clearUpdateHistory(context)
        updateHistory = emptyList()
    }

    fun launchOrOpenAppInfo(app: StoreApp) {
        if (!CatalogRepository.launchInstalledApp(context, app.packageName)) {
            Toast.makeText(context, "Opening app details...", Toast.LENGTH_SHORT).show()
            selected = app
        }
    }

    fun checkSingleUpdate(app: StoreApp, forceRefresh: Boolean = true, onDone: ((UpdateState?) -> Unit)? = null) {
        val installed = installedMap[app.packageName]
        if (installed == null) {
            onDone?.invoke(null)
            return
        }
        updateStates = updateStates + (app.packageName to UpdateState.Checking)
        thread(name = "openfree-upd-${app.packageName}") {
            val result = try {
                val rel = CatalogRepository.fetchLatestRelease(app.repo, forceRefresh = forceRefresh)
                if (CatalogUtils.isNewer(rel.tag, installed)) {
                    UpdateState.UpdateAvailable(installed, rel)
                } else {
                    UpdateState.UpToDate(installed, rel.tag)
                }
            } catch (e: Exception) {
                UpdateState.Failed(e.message ?: "Network error")
            }
            mainHandler.post {
                updateStates = updateStates + (app.packageName to result)
                onDone?.invoke(result)
            }
        }
    }

    fun checkAllUpdates(forceRefresh: Boolean = true) {
        val targets = apps.filter { it.packageName in installedMap }
        if (targets.isEmpty() || checkingAllUpdates) return
        checkingAllUpdates = true
        var remaining = targets.size
        val foundNames = mutableListOf<String>()
        var failCount = 0

        targets.forEach { app ->
            checkSingleUpdate(app, forceRefresh = forceRefresh) { state ->
                when (state) {
                    is UpdateState.UpdateAvailable -> foundNames += "${app.name} ${state.release.tag}"
                    is UpdateState.Failed -> failCount++
                    else -> Unit
                }
                remaining--
                if (remaining <= 0) {
                    checkingAllUpdates = false
                    val now = System.currentTimeMillis()
                    lastCheckedMillis = now
                    CatalogRepository.saveLastUpdateCheck(context, now)
                    val summary = when {
                        foundNames.isNotEmpty() -> "${foundNames.size} ${if (foundNames.size == 1) "update" else "updates"} found"
                        failCount == targets.size -> "Check failed ($failCount errors)"
                        failCount > 0 -> "Checked ${targets.size} ($failCount failed)"
                        else -> "All ${targets.size} installed apps up to date"
                    }
                    updateHistory = CatalogRepository.appendUpdateHistory(
                        context,
                        UpdateHistoryEntry(
                            timestampMillis = now,
                            checkedCount = targets.size,
                            updatesFound = foundNames.size,
                            failedCount = failCount,
                            summary = summary,
                            updatedApps = foundNames.toList()
                        )
                    )
                }
            }
        }
    }

    // Optional startup update check (off by default to preserve GitHub API quota)
    LaunchedEffect(Unit) {
        if (autoCheckUpdates && installedMap.isNotEmpty()) {
            checkAllUpdates(forceRefresh = false)
        }
    }

    val updatesCount = updateStates.count { (pkg, state) ->
        pkg in installedMap && state is UpdateState.UpdateAvailable
    }

    val sel = selected
    if (sel != null) {
        Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
            DetailScreen(
                app = sel,
                installedVersion = installedMap[sel.packageName],
                isFavorite = sel.packageName in favorites,
                refreshKey = refreshKey,
                onToggleFavorite = { toggleFavorite(sel.packageName) },
                onBack = { selected = null }
            )
        }
    } else {
        Scaffold(
            containerColor = colors.background,
            bottomBar = {
                NavigationBar(
                    containerColor = colors.navBar,
                    tonalElevation = 0.dp
                ) {
                    val icons = listOf(
                        Icons.Default.Home,
                        Icons.Default.GridView,
                        Icons.Default.Search,
                        Icons.Default.SystemUpdate,
                        Icons.Default.AddCircle
                    )
                    Tab.entries.forEachIndexed { index, t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = {
                                if (t == Tab.Updates && updatesCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(
                                                containerColor = colors.accentTeal,
                                                contentColor = Color(0xFF03231D)
                                            ) {
                                                Text(updatesCount.toString())
                                            }
                                        }
                                    ) {
                                        Icon(icons[index], contentDescription = t.label)
                                    }
                                } else {
                                    Icon(icons[index], contentDescription = t.label)
                                }
                            },
                            label = { Text(t.label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.accent,
                                selectedTextColor = colors.accent,
                                indicatorColor = colors.accent.copy(alpha = 0.16f),
                                unselectedIconColor = colors.textMuted,
                                unselectedTextColor = colors.textMuted
                            )
                        )
                    }
                }
            }
        ) { pad ->
            Box(
                modifier = Modifier
                    .padding(pad)
                    .fillMaxSize()
            ) {
                Crossfade(targetState = tab, label = "tabCrossfade") { currentTab ->
                    when (currentTab) {
                        Tab.Home -> HomeScreen(
                            apps = apps,
                            installedMap = installedMap,
                            favorites = favorites,
                            updateStates = updateStates,
                            updatesCount = updatesCount,
                            category = homeCategory,
                            sort = homeSort,
                            refreshKey = refreshKey,
                            onCategory = { homeCategory = it },
                            onSort = { homeSort = it },
                            onToggleFavorite = ::toggleFavorite,
                            onOpenSettings = { showSettings = true },
                            onOpenSearch = { tab = Tab.Search },
                            onOpenUpdates = { tab = Tab.Updates },
                            onApp = { selected = it },
                            onPrimaryAction = ::launchOrOpenAppInfo
                        )
                        Tab.Categories -> CategoriesScreen(
                            apps = apps,
                            installedMap = installedMap,
                            favorites = favorites,
                            updateStates = updateStates,
                            refreshKey = refreshKey,
                            onToggleFavorite = ::toggleFavorite,
                            onApp = { selected = it },
                            onPrimaryAction = ::launchOrOpenAppInfo
                        )
                        Tab.Search -> SearchScreen(
                            apps = apps,
                            query = searchQuery,
                            installedMap = installedMap,
                            favorites = favorites,
                            updateStates = updateStates,
                            refreshKey = refreshKey,
                            onQueryChange = { searchQuery = it },
                            onToggleFavorite = ::toggleFavorite,
                            onApp = { selected = it },
                            onPrimaryAction = ::launchOrOpenAppInfo
                        )
                        Tab.Updates -> UpdatesScreen(
                            apps = apps,
                            installedMap = installedMap,
                            favorites = favorites,
                            updateStates = updateStates,
                            updateHistory = updateHistory,
                            checkingAll = checkingAllUpdates,
                            lastCheckedMillis = lastCheckedMillis,
                            autoCheckUpdates = autoCheckUpdates,
                            canInstallPackages = canInstallPackages,
                            refreshKey = refreshKey,
                            onCheckAll = { checkAllUpdates(forceRefresh = true) },
                            onCheckSingle = { app -> checkSingleUpdate(app, forceRefresh = true) },
                            onToggleAutoCheck = ::setAutoCheck,
                            onClearHistory = ::clearHistory,
                            onToggleFavorite = ::toggleFavorite,
                            onBrowseHome = { tab = Tab.Home },
                            onApp = { selected = it },
                            onPrimaryAction = ::launchOrOpenAppInfo
                        )
                        Tab.Submit -> SubmitScreen()
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            themeMode = themeMode,
            autoCheckUpdates = autoCheckUpdates,
            canInstallPackages = canInstallPackages,
            appVersionName = appVersionName,
            favoritesCount = favorites.size,
            historyCount = updateHistory.size,
            onThemeChange = onThemeChange,
            onToggleAutoCheck = ::setAutoCheck,
            onClearHistory = ::clearHistory,
            onDismiss = { showSettings = false }
        )
    }
}
