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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.openfree.store.data.AppIconLoader
import com.openfree.store.data.CatalogRepository
import com.openfree.store.data.CatalogUtils
import com.openfree.store.data.DownloadInstaller
import com.openfree.store.model.AppSort
import com.openfree.store.model.DownloadState
import com.openfree.store.model.InstallActionMode
import com.openfree.store.model.ReleaseInfo
import com.openfree.store.model.SelfUpdateDecision
import com.openfree.store.model.StoreApp
import com.openfree.store.model.Tab
import com.openfree.store.model.ThemeMode
import com.openfree.store.model.UpdateHistoryEntry
import com.openfree.store.model.UpdateState
import com.openfree.store.ui.components.PopInBadge
import com.openfree.store.ui.components.SelfUpdateDialog
import com.openfree.store.ui.components.WhatsNewDialog
import com.openfree.store.ui.components.rememberAnimationsEnabled
import com.openfree.store.ui.screens.*
import com.openfree.store.ui.theme.LocalOpenFreeColors
import com.openfree.store.ui.theme.OpenFreeTheme
import kotlin.concurrent.thread

private const val SELF_REPO = "Kamal-628/OpenFree-Store"
private const val SNOOZE_DURATION_MS = 24L * 60 * 60 * 1000L // 24 hours

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CatalogRepository.initDiskCache(this)
        com.openfree.store.ui.components.MotionPrefs.init(this)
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
    val animationsEnabled = rememberAnimationsEnabled()

    var apps by remember { mutableStateOf<List<StoreApp>>(emptyList()) }
    var catalogLoaded by remember { mutableStateOf(false) }
    val appVersionName = remember { CatalogRepository.installedVersion(context, context.packageName) ?: "1.5.0" }
    val appVersionCode = remember {
        try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            PackageInfoCompat.getLongVersionCode(info).toInt()
        } catch (_: Exception) {
            8
        }
    }

    val selfApp = remember(apps) {
        apps.firstOrNull { it.packageName == context.packageName } ?: StoreApp(
            name = "OpenFree Store",
            packageName = context.packageName,
            repo = SELF_REPO,
            category = "Tools",
            description = "Open-source Android app store powered by GitHub releases.",
            license = "MIT",
            featured = true,
            color = "#7C4DFF"
        )
    }

    var tab by remember { mutableStateOf(Tab.Home) }
    var selected by remember { mutableStateOf<StoreApp?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showWhatsNew by remember { mutableStateOf(false) }

    var homeCategory by remember { mutableStateOf("All") }
    var homeSort by remember { mutableStateOf(AppSort.Featured) }
    var searchQuery by remember { mutableStateOf("") }

    var favorites by remember { mutableStateOf(CatalogRepository.loadFavorites(context)) }
    var autoCheckUpdates by remember { mutableStateOf(CatalogRepository.loadAutoCheckUpdates(context)) }
    var wifiOnlyDownloads by remember { mutableStateOf(CatalogRepository.loadWifiOnlyDownloads(context)) }
    var searchHistory by remember { mutableStateOf(CatalogRepository.loadSearchHistory(context)) }
    var recentlyViewed by remember { mutableStateOf(CatalogRepository.loadRecentlyViewed(context)) }
    var updateHistory by remember { mutableStateOf(CatalogRepository.loadUpdateHistory(context)) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var installedMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var cachedApksMap by remember { mutableStateOf<Map<String, com.openfree.store.model.CachedApkInfo>>(emptyMap()) }
    var downloadStates by remember { mutableStateOf<Map<String, DownloadState>>(emptyMap()) }
    var canInstallPackages by remember {
        mutableStateOf(context.packageManager.canRequestPackageInstalls())
    }

    var updateStates by remember { mutableStateOf<Map<String, UpdateState>>(emptyMap()) }
    var checkingAllUpdates by remember { mutableStateOf(false) }
    var lastCheckedMillis by remember { mutableLongStateOf(CatalogRepository.loadLastUpdateCheck(context)) }

    var checkingSelfUpdate by remember { mutableStateOf(false) }
    var selfUpdateRelease by remember { mutableStateOf<ReleaseInfo?>(null) }

    val appContext = remember(context) { context.applicationContext }

    // Initial catalog load + single-IPC installed-package scan off the main thread
    LaunchedEffect(Unit) {
        thread(name = "openfree-startup-load") {
            val loaded = CatalogRepository.loadCatalog(appContext)
            val scanned = CatalogRepository.scanInstalledCatalogPackages(appContext, loaded)
            val cached = DownloadInstaller.reconcileCachedApks(appContext, scanned)
            mainHandler.post {
                apps = loaded
                installedMap = scanned
                cachedApksMap = cached
                catalogLoaded = true
            }
        }
    }

    fun refreshCachedApks() {
        val snapshotInstalled = installedMap
        thread(name = "openfree-apk-reconcile") {
            val reconciled = DownloadInstaller.reconcileCachedApks(appContext, snapshotInstalled)
            mainHandler.post {
                cachedApksMap = reconciled
            }
        }
    }

    fun refreshLocalState() {
        com.openfree.store.ui.components.MotionPrefs.refresh()
        val snapshotApps = apps
        if (snapshotApps.isEmpty()) return
        thread(name = "openfree-resume-scan") {
            val freshInstalled = CatalogRepository.scanInstalledCatalogPackages(appContext, snapshotApps)
            val freshCached = DownloadInstaller.reconcileCachedApks(appContext, freshInstalled)
            val canInstall = appContext.packageManager.canRequestPackageInstalls()
            mainHandler.post {
                val changed = freshInstalled != installedMap || freshCached != cachedApksMap || canInstall != canInstallPackages
                installedMap = freshInstalled
                cachedApksMap = freshCached
                canInstallPackages = canInstall
                if (changed) refreshKey++
            }
        }
    }

    fun openAppDetail(app: StoreApp) {
        selected = app
        val updated = CatalogUtils.addRecentlyViewed(recentlyViewed, app.packageName)
        recentlyViewed = updated
        CatalogRepository.saveRecentlyViewed(context, updated)
    }

    fun saveSearch(query: String) {
        val updated = CatalogUtils.addSearchHistoryItem(searchHistory, query)
        if (updated != searchHistory) {
            searchHistory = updated
            CatalogRepository.saveSearchHistory(context, updated)
        }
    }

    fun clearSearchHistory() {
        searchHistory = emptyList()
        CatalogRepository.saveSearchHistory(context, emptyList())
    }

    fun reloadFromBackup() {
        onThemeChange(CatalogRepository.loadThemeMode(context))
        favorites = CatalogRepository.loadFavorites(context)
        autoCheckUpdates = CatalogRepository.loadAutoCheckUpdates(context)
        wifiOnlyDownloads = CatalogRepository.loadWifiOnlyDownloads(context)
        searchHistory = CatalogRepository.loadSearchHistory(context)
        recentlyViewed = CatalogRepository.loadRecentlyViewed(context)
        updateHistory = CatalogRepository.loadUpdateHistory(context)
    }

    // Keep download progress rings synchronized across Home, Categories, Search, Updates, and Detail
    DisposableEffect(Unit) {
        val listener: (String, DownloadState) -> Unit = { pkg, state ->
            downloadStates = downloadStates + (pkg to state)
            if (state is DownloadState.ReadyToInstall) {
                refreshCachedApks()
            }
        }
        DownloadInstaller.globalStateListener = listener
        onDispose {
            if (DownloadInstaller.globalStateListener === listener) {
                DownloadInstaller.globalStateListener = null
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshLocalState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Show "What's new" once when upgrading from a previous versionCode
    LaunchedEffect(appVersionCode) {
        val lastSeen = CatalogRepository.loadLastSeenVersionCode(context)
        if (lastSeen in 1 until appVersionCode) {
            showWhatsNew = true
        }
        CatalogRepository.saveLastSeenVersionCode(context, appVersionCode)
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

    fun setWifiOnly(enabled: Boolean) {
        wifiOnlyDownloads = enabled
        CatalogRepository.saveWifiOnlyDownloads(context, enabled)
    }

    fun clearHistory() {
        CatalogRepository.clearUpdateHistory(context)
        updateHistory = emptyList()
    }

    fun cancelDownload(packageName: String) {
        DownloadInstaller.cancelDownload(context, packageName)
        downloadStates = downloadStates + (packageName to DownloadState.Cancelled)
    }

    fun handlePrimaryAction(app: StoreApp) {
        val installedVer = installedMap[app.packageName]
        val cached = cachedApksMap[app.packageName]
        val upd = updateStates[app.packageName] as? UpdateState.UpdateAvailable
        val latestTag = upd?.release?.tag ?: CatalogRepository.getCachedRelease(app)?.tag
        val mode = CatalogUtils.resolveInstallActionMode(
            installedVersion = installedVer,
            cachedTag = cached?.tag,
            cachedFileValid = cached != null,
            latestTag = latestTag
        )
        when (mode) {
            InstallActionMode.InstallCached,
            InstallActionMode.InstallCachedUpdate,
            InstallActionMode.InstallCachedOrUpdate -> {
                if (cached != null) {
                    DownloadInstaller.installCachedApk(context, app, cached) { st ->
                        if (st is DownloadState.Failed) {
                            Toast.makeText(context, st.message, Toast.LENGTH_LONG).show()
                        }
                        refreshCachedApks()
                    }
                } else {
                    openAppDetail(app)
                }
            }
            InstallActionMode.OpenInstalled -> {
                if (!CatalogRepository.launchInstalledApp(context, app.packageName)) {
                    Toast.makeText(context, "Opening app details...", Toast.LENGTH_SHORT).show()
                    openAppDetail(app)
                }
            }
            InstallActionMode.UpdateDownload,
            InstallActionMode.Download -> openAppDetail(app)
        }
    }

    fun checkSelfUpdate(isManual: Boolean) {
        if (checkingSelfUpdate) return
        val now = System.currentTimeMillis()
        if (!isManual) {
            val preCheck = CatalogUtils.decideSelfUpdate(
                installedVersion = appVersionName,
                release = null,
                skippedVersion = CatalogRepository.loadSkippedSelfUpdateVersion(context),
                snoozedUntilMillis = CatalogRepository.loadSnoozedSelfUpdateUntil(context),
                lastCheckedMillis = CatalogRepository.loadLastSelfUpdateCheck(context),
                nowMillis = now,
                autoCheckEnabled = autoCheckUpdates,
                isManual = false
            )
            if (preCheck is SelfUpdateDecision.Disabled || preCheck is SelfUpdateDecision.Throttled) return
        }

        checkingSelfUpdate = true
        thread(name = "openfree-self-update") {
            val result = try {
                val rel = CatalogRepository.fetchLatestRelease(SELF_REPO, forceRefresh = isManual)
                CatalogRepository.saveLastSelfUpdateCheck(context, System.currentTimeMillis())
                val decision = CatalogUtils.decideSelfUpdate(
                    installedVersion = appVersionName,
                    release = rel,
                    skippedVersion = CatalogRepository.loadSkippedSelfUpdateVersion(context),
                    snoozedUntilMillis = CatalogRepository.loadSnoozedSelfUpdateUntil(context),
                    lastCheckedMillis = 0L,
                    nowMillis = System.currentTimeMillis(),
                    autoCheckEnabled = autoCheckUpdates,
                    isManual = isManual
                )
                decision to null
            } catch (e: Exception) {
                null to (e.message ?: "Could not check for updates.")
            }
            mainHandler.post {
                checkingSelfUpdate = false
                val (decision, err) = result
                when (decision) {
                    is SelfUpdateDecision.ShowPrompt -> {
                        selfUpdateRelease = decision.release
                    }
                    is SelfUpdateDecision.UpToDate -> {
                        if (isManual) {
                            Toast.makeText(
                                context,
                                "You're up to date (v${decision.installedVersion})",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    is SelfUpdateDecision.NoApkAsset -> {
                        if (isManual) {
                            Toast.makeText(
                                context,
                                "Release ${decision.latestTag} has no APK asset yet.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    else -> {
                        if (isManual && err != null) {
                            Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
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
                val rel = CatalogRepository.fetchLatestRelease(app, forceRefresh = forceRefresh)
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
        val total = targets.size
        val foundNames = java.util.Collections.synchronizedList(mutableListOf<String>())
        val remaining = java.util.concurrent.atomic.AtomicInteger(total)
        val failCount = java.util.concurrent.atomic.AtomicInteger(0)

        thread(name = "openfree-update-all") {
            val pool = java.util.concurrent.Executors.newFixedThreadPool(4.coerceAtMost(total))
            try {
                targets.forEach { app ->
                    val installed = installedMap[app.packageName]
                    if (installed == null) {
                        remaining.decrementAndGet()
                        return@forEach
                    }
                    pool.execute {
                        mainHandler.post {
                            updateStates = updateStates + (app.packageName to UpdateState.Checking)
                        }
                        val result = try {
                            val rel = CatalogRepository.fetchLatestRelease(app, forceRefresh = forceRefresh)
                            if (CatalogUtils.isNewer(rel.tag, installed)) {
                                foundNames.add("${app.name} ${rel.tag}")
                                UpdateState.UpdateAvailable(installed, rel)
                            } else {
                                UpdateState.UpToDate(installed, rel.tag)
                            }
                        } catch (e: Exception) {
                            failCount.incrementAndGet()
                            UpdateState.Failed(e.message ?: "Network error")
                        }
                        val left = remaining.decrementAndGet()
                        mainHandler.post {
                            updateStates = updateStates + (app.packageName to result)
                            if (left <= 0) {
                                checkingAllUpdates = false
                                val now = System.currentTimeMillis()
                                lastCheckedMillis = now
                                CatalogRepository.saveLastUpdateCheck(appContext, now)
                                val fc = failCount.get()
                                val foundCopy = synchronized(foundNames) { foundNames.toList() }
                                val summary = when {
                                    foundCopy.isNotEmpty() -> "${foundCopy.size} ${if (foundCopy.size == 1) "update" else "updates"} found"
                                    fc == total -> "Check failed ($fc errors)"
                                    fc > 0 -> "Checked $total ($fc failed)"
                                    else -> "All $total installed apps up to date"
                                }
                                updateHistory = CatalogRepository.appendUpdateHistory(
                                    appContext,
                                    UpdateHistoryEntry(
                                        timestampMillis = now,
                                        checkedCount = total,
                                        updatesFound = foundCopy.size,
                                        failedCount = fc,
                                        summary = summary,
                                        updatedApps = foundCopy
                                    )
                                )
                            }
                        }
                    }
                }
            } finally {
                pool.shutdown()
            }
        }
    }

    LaunchedEffect(catalogLoaded) {
        if (catalogLoaded && autoCheckUpdates) {
            checkSelfUpdate(isManual = false)
            if (installedMap.isNotEmpty()) {
                checkAllUpdates(forceRefresh = false)
            }
        }
    }

    val updatesCount = updateStates.count { (pkg, state) ->
        pkg in installedMap && state is UpdateState.UpdateAvailable
    }

    AnimatedContent(
        targetState = selected,
        transitionSpec = {
            if (!animationsEnabled) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else if (targetState != null) {
                (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 6 } +
                    scaleIn(tween(280, easing = FastOutSlowInEasing), initialScale = 0.96f) +
                    fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -it / 10 } +
                        scaleOut(tween(220, easing = FastOutSlowInEasing), targetScale = 0.985f) +
                        fadeOut(tween(170)))
            } else {
                (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 10 } +
                    scaleIn(tween(240, easing = FastOutSlowInEasing), initialScale = 0.985f) +
                    fadeIn(tween(200))) togetherWith
                    (slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 6 } +
                        scaleOut(tween(240, easing = FastOutSlowInEasing), targetScale = 0.96f) +
                        fadeOut(tween(180)))
            }
        },
        label = "detailTransition"
    ) { sel ->
        if (sel != null) {
            Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
                DetailScreen(
                    app = sel,
                    allApps = apps,
                    installedVersion = installedMap[sel.packageName],
                    cachedApk = cachedApksMap[sel.packageName],
                    externalDownloadState = downloadStates[sel.packageName],
                    isFavorite = sel.packageName in favorites,
                    refreshKey = refreshKey,
                    onCacheChanged = ::refreshCachedApks,
                    onToggleFavorite = { toggleFavorite(sel.packageName) },
                    onOpenApp = ::openAppDetail,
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
                                    if (t == Tab.Updates) {
                                        BadgedBox(
                                            badge = {
                                                PopInBadge(visible = updatesCount > 0) {
                                                    Badge(
                                                        containerColor = colors.accentTeal,
                                                        contentColor = Color(0xFF03231D)
                                                    ) {
                                                        Text(updatesCount.toString())
                                                    }
                                                }
                                            }
                                        ) {
                                            Icon(icons[index], contentDescription = null)
                                        }
                                    } else {
                                        Icon(icons[index], contentDescription = null)
                                    }
                                },
                                label = { Text(t.label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = colors.accent,
                                    selectedTextColor = colors.accent,
                                    indicatorColor = colors.accent.copy(alpha = 0.18f),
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
                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            if (!animationsEnabled) {
                                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                            } else {
                                val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                                (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { dir * it / 11 } +
                                    scaleIn(tween(240, easing = FastOutSlowInEasing), initialScale = 0.985f) +
                                    fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(190, easing = FastOutSlowInEasing)) { -dir * it / 11 } +
                                        fadeOut(tween(150)))
                            }
                        },
                        label = "tabTransition"
                    ) { currentTab ->
                        when (currentTab) {
                            Tab.Home -> HomeScreen(
                                apps = apps,
                                catalogLoaded = catalogLoaded,
                                installedMap = installedMap,
                                cachedApksMap = cachedApksMap,
                                downloadStates = downloadStates,
                                recentlyViewed = recentlyViewed,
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
                                onCancelDownload = ::cancelDownload,
                                onApp = ::openAppDetail,
                                onPrimaryAction = ::handlePrimaryAction
                            )
                            Tab.Categories -> CategoriesScreen(
                                apps = apps,
                                installedMap = installedMap,
                                cachedApksMap = cachedApksMap,
                                downloadStates = downloadStates,
                                favorites = favorites,
                                updateStates = updateStates,
                                refreshKey = refreshKey,
                                onToggleFavorite = ::toggleFavorite,
                                onCancelDownload = ::cancelDownload,
                                onApp = ::openAppDetail,
                                onPrimaryAction = ::handlePrimaryAction
                            )
                            Tab.Search -> SearchScreen(
                                apps = apps,
                                query = searchQuery,
                                installedMap = installedMap,
                                cachedApksMap = cachedApksMap,
                                downloadStates = downloadStates,
                                searchHistory = searchHistory,
                                favorites = favorites,
                                updateStates = updateStates,
                                refreshKey = refreshKey,
                                onQueryChange = { searchQuery = it },
                                onSaveSearch = ::saveSearch,
                                onClearSearchHistory = ::clearSearchHistory,
                                onToggleFavorite = ::toggleFavorite,
                                onCancelDownload = ::cancelDownload,
                                onApp = ::openAppDetail,
                                onPrimaryAction = ::handlePrimaryAction
                            )
                            Tab.Updates -> UpdatesScreen(
                                apps = apps,
                                installedMap = installedMap,
                                cachedApksMap = cachedApksMap,
                                downloadStates = downloadStates,
                                favorites = favorites,
                                updateStates = updateStates,
                                updateHistory = updateHistory,
                                checkingAll = checkingAllUpdates,
                                checkingSelfUpdate = checkingSelfUpdate,
                                lastCheckedMillis = lastCheckedMillis,
                                autoCheckUpdates = autoCheckUpdates,
                                canInstallPackages = canInstallPackages,
                                refreshKey = refreshKey,
                                onCheckAll = { checkAllUpdates(forceRefresh = true) },
                                onCheckSelfUpdate = { checkSelfUpdate(isManual = true) },
                                onCheckSingle = { app -> checkSingleUpdate(app, forceRefresh = true) },
                                onToggleAutoCheck = ::setAutoCheck,
                                onClearHistory = ::clearHistory,
                                onToggleFavorite = ::toggleFavorite,
                                onCancelDownload = ::cancelDownload,
                                onBrowseHome = { tab = Tab.Home },
                                onApp = ::openAppDetail,
                                onPrimaryAction = ::handlePrimaryAction
                            )
                            Tab.Submit -> SubmitScreen()
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            themeMode = themeMode,
            autoCheckUpdates = autoCheckUpdates,
            wifiOnlyDownloads = wifiOnlyDownloads,
            checkingSelfUpdate = checkingSelfUpdate,
            canInstallPackages = canInstallPackages,
            appVersionName = appVersionName,
            favoritesCount = favorites.size,
            cachedApksCount = cachedApksMap.size,
            historyCount = updateHistory.size,
            onThemeChange = onThemeChange,
            onToggleAutoCheck = ::setAutoCheck,
            onToggleWifiOnly = ::setWifiOnly,
            onCheckSelfUpdate = { checkSelfUpdate(isManual = true) },
            onOpenWhatsNew = { showSettings = false; showWhatsNew = true },
            onBackupRestored = ::reloadFromBackup,
            onApksCleared = ::refreshCachedApks,
            onClearHistory = ::clearHistory,
            onIconsCleared = { refreshKey++ },
            onDismiss = { showSettings = false }
        )
    }

    if (showWhatsNew) {
        WhatsNewDialog(
            versionName = appVersionName,
            onDismiss = { showWhatsNew = false }
        )
    }

    val pendingSelfUpdate = selfUpdateRelease
    if (pendingSelfUpdate != null) {
        SelfUpdateDialog(
            selfApp = selfApp,
            installedVersion = appVersionName,
            release = pendingSelfUpdate,
            cachedApk = cachedApksMap[selfApp.packageName],
            onCachedUpdated = ::refreshCachedApks,
            onLater = {
                CatalogRepository.saveSnoozedSelfUpdateUntil(context, System.currentTimeMillis() + SNOOZE_DURATION_MS)
                selfUpdateRelease = null
            },
            onSkipVersion = { tag ->
                CatalogRepository.saveSkippedSelfUpdateVersion(context, tag)
                selfUpdateRelease = null
            },
            onDismiss = { selfUpdateRelease = null }
        )
    }
}
