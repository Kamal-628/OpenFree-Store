package com.openfree.store.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.openfree.store.model.ReleaseAsset
import com.openfree.store.model.ReleaseInfo
import com.openfree.store.model.RepoHealth
import com.openfree.store.model.StoreApp
import com.openfree.store.model.SubmissionCheckResult
import com.openfree.store.model.ThemeMode
import com.openfree.store.model.UpdateHistoryEntry
import com.openfree.store.model.UserBackupData
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

object CatalogRepository {
    private const val RELEASE_CACHE_TTL_MS = 10 * 60 * 1000L // 10 minutes
    private const val REPO_CACHE_TTL_MS = 30 * 60 * 1000L // 30 minutes
    private const val PREFS_NAME = "openfree_store_prefs"
    private const val RELEASE_CACHE_FILE = "release_cache.json"
    private const val KEY_FAVORITES = "favorite_packages"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_LAST_UPDATE_CHECK = "last_update_check_ms"
    private const val KEY_UPDATE_HISTORY = "update_history_json"
    private const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates"
    private const val KEY_SKIPPED_SELF_UPDATE = "skipped_self_update_tag"
    private const val KEY_SNOOZED_SELF_UPDATE_UNTIL = "snoozed_self_update_until_ms"
    private const val KEY_LAST_SELF_CHECK_MS = "last_self_update_check_ms"
    private const val KEY_WIFI_ONLY = "wifi_only_downloads"
    private const val KEY_SEARCH_HISTORY = "search_history_json"
    private const val KEY_RECENTLY_VIEWED = "recently_viewed_json"
    private const val KEY_LAST_SEEN_VERSION_CODE = "last_seen_version_code"

    private val releaseCache = ConcurrentHashMap<String, ReleaseInfo>()
    private val repoHealthCache = ConcurrentHashMap<String, RepoHealth>()
    @Volatile private var diskCacheLoaded = false
    @Volatile private var appCacheDir: File? = null

    fun initDiskCache(context: Context) {
        val dir = context.applicationContext.cacheDir
        appCacheDir = dir
        if (!diskCacheLoaded) {
            diskCacheLoaded = true
            try {
                val file = File(dir, RELEASE_CACHE_FILE)
                if (file.exists()) {
                    val parsed = CatalogUtils.parseReleaseCache(file.readText())
                    releaseCache.putAll(parsed)
                }
            } catch (_: Exception) {
                // Ignore corrupt cache file
            }
        }
    }

    private fun persistReleaseCache() {
        val dir = appCacheDir ?: return
        try {
            File(dir, RELEASE_CACHE_FILE).writeText(CatalogUtils.serializeReleaseCache(releaseCache))
        } catch (_: Exception) {
            // Non-fatal
        }
    }

    fun loadCatalog(context: Context): List<StoreApp> = try {
        val text = context.assets.open("catalog.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim()
            val pkg = o.optString("packageName").trim()
            val repo = o.optString("repo").trim()
            if (name.isEmpty() || pkg.isEmpty() || repo.isEmpty()) return@mapNotNull null
            val category = o.optString("category", "Tools").trim()
            val license = o.optString("license", "Open source").trim()
            val stars = o.optInt("stars", 0).coerceAtLeast(0)
            val latestDownloads = o.optInt("latestDownloads", 0).coerceAtLeast(0)
            val totalDownloads = o.optLong("totalDownloads", 0L).coerceAtLeast(0L)
            val effectiveDl = if (totalDownloads > 0L) totalDownloads else latestDownloads.toLong()
            StoreApp(
                name = name,
                packageName = pkg,
                repo = repo,
                category = category,
                description = o.optString("description", "").trim(),
                license = license,
                featured = o.optBoolean("featured", false),
                color = o.optString("color", "#7C4DFF").trim(),
                iconUrl = o.optString("iconUrl", "").trim(),
                avatarUrl = o.optString("avatarUrl", "").trim(),
                stars = stars,
                latestDownloads = latestDownloads,
                sourceType = o.optString("sourceType", "github").trim().ifBlank { "github" },
                sourceUrl = o.optString("sourceUrl", "").trim(),
                totalDownloads = totalDownloads,
                statsFetchedAt = o.optString("statsFetchedAt", "").trim(),
                precomputedMetaLine = "$category • $license",
                precomputedStarsLabel = if (stars > 0) CatalogUtils.formatCount(stars) else "",
                precomputedDownloadsLabel = if (effectiveDl > 0L) CatalogUtils.formatCountLong(effectiveDl) else "",
                precomputedMonogram = name.take(1).uppercase()
            )
        }
    } catch (_: Exception) {
        emptyList()
    }

    /** Scan installed catalog apps with a single PackageManager Binder call (instead of 1,295 calls!). */
    fun scanInstalledCatalogPackages(context: Context, catalog: List<StoreApp>): Map<String, String> {
        val catalogPkgs = catalog.map { it.packageName }.toSet()
        val result = HashMap<String, String>()
        try {
            val installed = context.packageManager.getInstalledPackages(0)
            installed.forEach { info ->
                val pkg = info.packageName
                if (pkg in catalogPkgs) {
                    result[pkg] = info.versionName ?: ""
                }
            }
        } catch (_: Exception) {
            // Fallback per-app only if getInstalledPackages fails unexpectedly
            catalog.forEach { app ->
                installedVersion(context, app.packageName)?.let { result[app.packageName] = it }
            }
        }
        AppIconLoader.setInstalledPackages(result.keys, catalog.map { it.packageName })
        return result
    }

    fun installedVersion(context: Context, pkg: String): String? = try {
        context.packageManager.getPackageInfo(pkg, 0).versionName
    } catch (_: Exception) {
        null
    }

    fun clearIconCache() {
        AppIconLoader.clearMemoryCache()
    }

    fun supportedAbis(): List<String> = Build.SUPPORTED_ABIS?.toList().orEmpty()

    fun deviceAbi(): String = supportedAbis().firstOrNull() ?: "unknown"

    fun deviceLabel(): String =
        "${deviceAbi()} • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    fun apkScoreForDevice(name: String): Int =
        CatalogUtils.apkScore(name, supportedAbis(), Build.VERSION.SDK_INT)

    fun getCachedRelease(repo: String): ReleaseInfo? = releaseCache[repo]

    fun getCachedRelease(app: StoreApp): ReleaseInfo? =
        releaseCache[app.releaseCacheKey] ?: releaseCache[app.repo]

    fun getCachedRepoHealth(repo: String): RepoHealth? = repoHealthCache[repo]

    @Volatile private var githubRateLimitedUntilMs = 0L
    private val etagCache = ConcurrentHashMap<String, String>()
    private val etagBodyCache = ConcurrentHashMap<String, String>()

    private fun httpGet(url: String, accept: String = "application/json"): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "OpenFree-Store/1.4.2 (Android)")
            etagCache[url]?.let { setRequestProperty("If-None-Match", it) }
            connectTimeout = 15_000
            readTimeout = 15_000
        }
        try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                etagBodyCache[url]?.let { return it }
            }
            if (code !in 200..299) {
                if ((code == 403 || code == 429) && url.contains("api.github.com")) {
                    val resetEpoch = conn.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()
                    val retryAfter = conn.getHeaderField("Retry-After")?.toLongOrNull()
                    val now = System.currentTimeMillis()
                    githubRateLimitedUntilMs = when {
                        retryAfter != null && retryAfter > 0 -> now + (retryAfter * 1000L).coerceAtMost(10 * 60_000L)
                        resetEpoch != null && resetEpoch * 1000L > now -> (resetEpoch * 1000L).coerceAtMost(now + 10 * 60_000L)
                        else -> now + 2 * 60_000L
                    }
                }
                val friendly = when (code) {
                    403, 429 -> "Rate limit reached. Using cached data if available; try again in a few minutes."
                    404 -> "Repository or release not found."
                    in 500..599 -> "Server is temporarily unavailable (HTTP $code)."
                    else -> "Server returned HTTP $code."
                }
                throw IOException(friendly)
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.getHeaderField("ETag")?.takeIf { it.isNotBlank() }?.let { etag ->
                etagCache[url] = etag
                etagBodyCache[url] = body
            }
            return body
        } catch (e: UnknownHostException) {
            throw IOException("No internet connection. Check your network and retry.", e)
        } catch (e: SocketTimeoutException) {
            throw IOException("Connection timed out.", e)
        } finally {
            conn.disconnect()
        }
    }

    private fun githubGet(url: String): String {
        if (System.currentTimeMillis() < githubRateLimitedUntilMs) {
            throw IOException("GitHub rate limit cooldown active. Please try again in a few minutes.")
        }
        return httpGet(url, accept = "application/vnd.github+json")
    }

    /** Fetch real public GitHub repository metadata (stars, license, archival status, activity). */
    fun fetchRepoHealth(repo: String, forceRefresh: Boolean = false): RepoHealth {
        if (!forceRefresh) {
            val cached = repoHealthCache[repo]
            if (cached != null && System.currentTimeMillis() - cached.fetchedAtMillis < REPO_CACHE_TTL_MS) {
                return cached
            }
        }
        val json = JSONObject(githubGet("https://api.github.com/repos/$repo"))
        val licObj = json.optJSONObject("license")
        val spdx = licObj?.optString("spdx_id")?.takeIf { it.isNotBlank() && it != "null" }
        val health = RepoHealth(
            fullName = json.optString("full_name", repo),
            description = json.optString("description", "").takeIf { it != "null" }.orEmpty().trim(),
            stars = json.optInt("stargazers_count", 0),
            openIssues = json.optInt("open_issues_count", 0),
            licenseSpdx = spdx,
            isPrivate = json.optBoolean("private", false),
            isArchived = json.optBoolean("archived", false),
            pushedAt = json.optString("pushed_at", "").trim(),
            htmlUrl = json.optString("html_url", "https://github.com/$repo"),
            defaultBranch = json.optString("default_branch", "main"),
            fetchedAtMillis = System.currentTimeMillis()
        )
        repoHealthCache[repo] = health
        return health
    }

    /** Fetch the latest GitHub release for `owner/repo` with short in-memory caching. */
    fun fetchLatestRelease(repo: String, forceRefresh: Boolean = false): ReleaseInfo {
        if (!forceRefresh) {
            val cached = releaseCache[repo]
            if (cached != null && System.currentTimeMillis() - cached.fetchedAtMillis < RELEASE_CACHE_TTL_MS) {
                return cached
            }
        }
        val json = try {
            JSONObject(githubGet("https://api.github.com/repos/$repo/releases/latest"))
        } catch (e: Exception) {
            val stale = releaseCache[repo]
            if (!forceRefresh && stale != null) return stale
            throw e
        }
        val assetsArr = json.optJSONArray("assets") ?: JSONArray()
        val rawAssets = mutableListOf<ReleaseAsset>()
        for (i in 0 until assetsArr.length()) {
            val a = assetsArr.optJSONObject(i) ?: continue
            val n = a.optString("name").trim()
            val url = a.optString("browser_download_url").trim()
            if (n.endsWith(".apk", ignoreCase = true) && url.isNotEmpty()) {
                val rawDigest = if (a.isNull("digest")) "" else a.optString("digest", "")
                rawAssets += ReleaseAsset(
                    name = n,
                    downloadUrl = url,
                    sizeBytes = a.optLong("size", 0L),
                    downloadCount = a.optInt("download_count", 0),
                    score = apkScoreForDevice(n),
                    isRecommended = false,
                    sha256 = CatalogUtils.parseSha256Digest(rawDigest)
                )
            }
        }
        val sorted = rawAssets.sortedWith(compareByDescending<ReleaseAsset> { it.score }.thenBy { it.name })
        val scoredAssets = sorted.mapIndexed { idx, asset ->
            asset.copy(isRecommended = idx == 0)
        }
        val info = ReleaseInfo(
            tag = json.optString("tag_name", "latest").ifBlank { "latest" },
            releaseName = json.optString("name", "").trim(),
            body = json.optString("body", "").trim(),
            publishedAt = json.optString("published_at", "").trim(),
            pageUrl = json.optString("html_url", "https://github.com/$repo/releases")
                .ifBlank { "https://github.com/$repo/releases" },
            assets = scoredAssets,
            fetchedAtMillis = System.currentTimeMillis()
        )
        releaseCache[repo] = info
        persistReleaseCache()
        return info
    }

    /** Multi-source release fetcher supporting GitHub, F-Droid, IzzyOnDroid, GitLab, Codeberg, and official direct APKs. */
    fun fetchLatestRelease(app: StoreApp, forceRefresh: Boolean = false): ReleaseInfo {
        if (app.sourceType.equals("github", ignoreCase = true)) {
            return fetchLatestRelease(app.repo, forceRefresh = forceRefresh)
        }
        val key = app.releaseCacheKey
        if (!forceRefresh) {
            val cached = releaseCache[key]
            if (cached != null && System.currentTimeMillis() - cached.fetchedAtMillis < RELEASE_CACHE_TTL_MS) {
                return cached
            }
        }
        val info = try {
            when (app.sourceType.lowercase()) {
                "fdroid" -> fetchFdroidRelease(
                    apiUrl = "https://f-droid.org/api/v1/packages/${Uri.encode(app.packageName)}",
                    repoBase = "https://f-droid.org/repo",
                    pageUrl = "https://f-droid.org/packages/${app.packageName}/",
                    packageName = app.packageName,
                    channelLabel = "F-Droid official signed repository"
                )
                "izzyondroid" -> fetchFdroidRelease(
                    apiUrl = "https://apt.izzysoft.de/fdroid/api/v1/packages/${Uri.encode(app.packageName)}",
                    repoBase = "https://apt.izzysoft.de/fdroid/repo",
                    pageUrl = "https://apt.izzysoft.de/fdroid/index/apk/${app.packageName}",
                    packageName = app.packageName,
                    channelLabel = "IzzyOnDroid official F-Droid repository"
                )
                "gitlab" -> fetchGitlabRelease(app)
                "codeberg" -> fetchCodebergRelease(app)
                "direct" -> fetchDirectRelease(app)
                else -> fetchLatestRelease(app.repo, forceRefresh = forceRefresh)
            }
        } catch (e: Exception) {
            val stale = releaseCache[key]
            if (!forceRefresh && stale != null) return stale
            throw e
        }
        releaseCache[key] = info
        persistReleaseCache()
        return info
    }

    private fun fetchFdroidRelease(
        apiUrl: String,
        repoBase: String,
        pageUrl: String,
        packageName: String,
        channelLabel: String
    ): ReleaseInfo {
        val json = JSONObject(httpGet(apiUrl))
        val pkgs = json.optJSONArray("packages") ?: JSONArray()
        if (pkgs.length() == 0) throw IOException("No published builds found on $channelLabel.")
        val latest = pkgs.getJSONObject(0)
        val vc = latest.optLong("versionCode", 0L)
        val vn = latest.optString("versionName", vc.toString()).ifBlank { vc.toString() }
        val addedMs = latest.optLong("added", 0L)
        val publishedAt = if (addedMs > 0L) {
            java.time.Instant.ofEpochMilli(addedMs).toString()
        } else ""
        val apkName = "${packageName}_${vc}.apk"
        val apkUrl = "$repoBase/$apkName"
        val asset = ReleaseAsset(
            name = apkName,
            downloadUrl = apkUrl,
            sizeBytes = 0L,
            downloadCount = 0,
            score = apkScoreForDevice(apkName),
            isRecommended = true
        )
        return ReleaseInfo(
            tag = vn,
            releaseName = "$vn ($channelLabel)",
            body = "Published via $channelLabel (versionCode $vc). Package ID: $packageName.",
            publishedAt = publishedAt,
            pageUrl = pageUrl,
            assets = listOf(asset),
            fetchedAtMillis = System.currentTimeMillis()
        )
    }

    private fun fetchGitlabRelease(app: StoreApp): ReleaseInfo {
        val slug = app.sourceUrl
            .ifBlank { app.repo }
            .removePrefix("https://gitlab.com/")
            .removePrefix("http://gitlab.com/")
            .trim('/')
        val encoded = java.net.URLEncoder.encode(slug, "UTF-8")
        val arr = JSONArray(httpGet("https://gitlab.com/api/v4/projects/$encoded/releases?per_page=5"))
        for (i in 0 until arr.length()) {
            val rel = arr.optJSONObject(i) ?: continue
            val links = rel.optJSONObject("assets")?.optJSONArray("links") ?: JSONArray()
            val rawAssets = mutableListOf<ReleaseAsset>()
            for (j in 0 until links.length()) {
                val l = links.optJSONObject(j) ?: continue
                val url = l.optString("direct_asset_url").ifBlank { l.optString("url") }.trim()
                val name = l.optString("name").ifBlank { url.substringAfterLast('/') }.trim()
                if ((name.endsWith(".apk", ignoreCase = true) || url.endsWith(".apk", ignoreCase = true)) && url.startsWith("https://")) {
                    val finalName = if (name.endsWith(".apk", ignoreCase = true)) name else "$name.apk"
                    rawAssets += ReleaseAsset(
                        name = finalName,
                        downloadUrl = url,
                        sizeBytes = 0L,
                        downloadCount = 0,
                        score = apkScoreForDevice(finalName),
                        isRecommended = false
                    )
                }
            }
            if (rawAssets.isNotEmpty()) {
                val scored = rawAssets.sortedWith(compareByDescending<ReleaseAsset> { it.score }.thenBy { it.name })
                    .mapIndexed { idx, a -> a.copy(isRecommended = idx == 0) }
                val tag = rel.optString("tag_name", "latest").ifBlank { "latest" }
                return ReleaseInfo(
                    tag = tag,
                    releaseName = rel.optString("name", tag).trim(),
                    body = rel.optString("description", "").trim(),
                    publishedAt = rel.optString("released_at", "").trim(),
                    pageUrl = rel.optJSONObject("_links")?.optString("self")
                        ?.takeIf { it.startsWith("https://") }
                        ?: "https://gitlab.com/$slug/-/releases",
                    assets = scored,
                    fetchedAtMillis = System.currentTimeMillis()
                )
            }
        }
        throw IOException("No APK release found on GitLab for $slug.")
    }

    private fun fetchCodebergRelease(app: StoreApp): ReleaseInfo {
        val slug = app.sourceUrl
            .ifBlank { app.repo }
            .removePrefix("https://codeberg.org/")
            .removePrefix("http://codeberg.org/")
            .trim('/')
        val json = JSONObject(httpGet("https://codeberg.org/api/v1/repos/$slug/releases/latest"))
        val assetsArr = json.optJSONArray("assets") ?: JSONArray()
        val rawAssets = mutableListOf<ReleaseAsset>()
        for (i in 0 until assetsArr.length()) {
            val a = assetsArr.optJSONObject(i) ?: continue
            val n = a.optString("name").trim()
            val url = a.optString("browser_download_url").trim()
            if (n.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                rawAssets += ReleaseAsset(
                    name = n,
                    downloadUrl = url,
                    sizeBytes = a.optLong("size", 0L),
                    downloadCount = a.optInt("download_count", 0),
                    score = apkScoreForDevice(n),
                    isRecommended = false
                )
            }
        }
        val scored = rawAssets.sortedWith(compareByDescending<ReleaseAsset> { it.score }.thenBy { it.name })
            .mapIndexed { idx, a -> a.copy(isRecommended = idx == 0) }
        return ReleaseInfo(
            tag = json.optString("tag_name", "latest").ifBlank { "latest" },
            releaseName = json.optString("name", "").trim(),
            body = json.optString("body", "").trim(),
            publishedAt = json.optString("published_at", "").trim(),
            pageUrl = json.optString("html_url", "https://codeberg.org/$slug/releases"),
            assets = scored,
            fetchedAtMillis = System.currentTimeMillis()
        )
    }

    private fun fetchDirectRelease(app: StoreApp): ReleaseInfo {
        val url = app.sourceUrl.trim()
        if (!url.startsWith("https://")) throw IOException("No valid HTTPS download URL configured.")
        val fileName = CatalogUtils.sanitizeApkFileName(url.substringAfterLast('/'), app.packageName)
        return ReleaseInfo(
            tag = "latest",
            releaseName = "${app.name} (Official site)",
            body = "Direct HTTPS APK from the project's official distribution channel.",
            publishedAt = "",
            pageUrl = url,
            assets = listOf(
                ReleaseAsset(
                    name = fileName,
                    downloadUrl = url,
                    sizeBytes = 0L,
                    downloadCount = 0,
                    score = apkScoreForDevice(fileName),
                    isRecommended = true
                )
            ),
            fetchedAtMillis = System.currentTimeMillis()
        )
    }

    /** Run live trust & release verification for an app submission candidate. */
    fun verifySubmissionRepo(repoSlug: String): SubmissionCheckResult {
        val health = fetchRepoHealth(repoSlug, forceRefresh = true)
        var release: ReleaseInfo? = null
        var releaseError: String? = null
        try {
            release = fetchLatestRelease(repoSlug, forceRefresh = true)
        } catch (e: Exception) {
            releaseError = e.message ?: "Could not fetch latest release"
        }
        val checks = CatalogUtils.evaluateSubmissionChecks(health, release, releaseError)
        return SubmissionCheckResult(
            repoHealth = health,
            latestRelease = release,
            releaseError = releaseError,
            checks = checks
        )
    }

    fun clearReleaseCache() {
        releaseCache.clear()
        repoHealthCache.clear()
        etagCache.clear()
        etagBodyCache.clear()
        try {
            appCacheDir?.let { File(it, RELEASE_CACHE_FILE).delete() }
        } catch (_: Exception) {}
    }

    fun openUrl(context: Context, url: String): Boolean = try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }

    fun launchInstalledApp(context: Context, packageName: String): Boolean = try {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }

    fun openAppInfo(context: Context, packageName: String): Boolean = try {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$packageName")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }

    fun openInstallPermissionSettings(context: Context): Boolean = try {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }

    fun shareApp(context: Context, app: StoreApp) {
        val text = buildString {
            append("${app.name} (${app.license})\n")
            append("${app.description}\n")
            append("Source: https://github.com/${app.repo}")
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${app.name} on OpenFree Store")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            context.startActivity(
                Intent.createChooser(intent, "Share ${app.name}")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            // No share targets available
        }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadFavorites(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()

    fun saveFavorites(context: Context, favorites: Set<String>) {
        prefs(context).edit().putStringSet(KEY_FAVORITES, favorites).apply()
    }

    fun loadThemeMode(context: Context): ThemeMode {
        val raw = prefs(context).getString(KEY_THEME_MODE, ThemeMode.Dark.name)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.Dark
    }

    fun saveThemeMode(context: Context, mode: ThemeMode) {
        prefs(context).edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun loadLastUpdateCheck(context: Context): Long =
        prefs(context).getLong(KEY_LAST_UPDATE_CHECK, 0L)

    fun saveLastUpdateCheck(context: Context, millis: Long) {
        prefs(context).edit().putLong(KEY_LAST_UPDATE_CHECK, millis).apply()
    }

    fun loadAutoCheckUpdates(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_CHECK_UPDATES, false)

    fun saveAutoCheckUpdates(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_CHECK_UPDATES, enabled).apply()
    }

    fun loadUpdateHistory(context: Context): List<UpdateHistoryEntry> =
        CatalogUtils.parseUpdateHistory(prefs(context).getString(KEY_UPDATE_HISTORY, null))

    fun appendUpdateHistory(context: Context, entry: UpdateHistoryEntry): List<UpdateHistoryEntry> {
        val updated = (listOf(entry) + loadUpdateHistory(context)).take(25)
        prefs(context).edit().putString(KEY_UPDATE_HISTORY, CatalogUtils.serializeUpdateHistory(updated)).apply()
        return updated
    }

    fun clearUpdateHistory(context: Context) {
        prefs(context).edit().remove(KEY_UPDATE_HISTORY).apply()
    }

    fun loadSkippedSelfUpdateVersion(context: Context): String? =
        prefs(context).getString(KEY_SKIPPED_SELF_UPDATE, null)?.takeIf { it.isNotBlank() }

    fun saveSkippedSelfUpdateVersion(context: Context, tag: String?) {
        prefs(context).edit().putString(KEY_SKIPPED_SELF_UPDATE, tag).apply()
    }

    fun loadSnoozedSelfUpdateUntil(context: Context): Long =
        prefs(context).getLong(KEY_SNOOZED_SELF_UPDATE_UNTIL, 0L)

    fun saveSnoozedSelfUpdateUntil(context: Context, untilMillis: Long) {
        prefs(context).edit().putLong(KEY_SNOOZED_SELF_UPDATE_UNTIL, untilMillis).apply()
    }

    fun loadLastSelfUpdateCheck(context: Context): Long =
        prefs(context).getLong(KEY_LAST_SELF_CHECK_MS, 0L)

    fun saveLastSelfUpdateCheck(context: Context, millis: Long) {
        prefs(context).edit().putLong(KEY_LAST_SELF_CHECK_MS, millis).apply()
    }

    fun loadWifiOnlyDownloads(context: Context): Boolean =
        prefs(context).getBoolean(KEY_WIFI_ONLY, false)

    fun saveWifiOnlyDownloads(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_WIFI_ONLY, enabled).apply()
    }

    fun loadSearchHistory(context: Context): List<String> =
        CatalogUtils.parseStringList(prefs(context).getString(KEY_SEARCH_HISTORY, null), maxItems = 10)

    fun saveSearchHistory(context: Context, items: List<String>) {
        prefs(context).edit().putString(KEY_SEARCH_HISTORY, CatalogUtils.serializeStringList(items)).apply()
    }

    fun loadRecentlyViewed(context: Context): List<String> =
        CatalogUtils.parseStringList(prefs(context).getString(KEY_RECENTLY_VIEWED, null), maxItems = 8)

    fun saveRecentlyViewed(context: Context, items: List<String>) {
        prefs(context).edit().putString(KEY_RECENTLY_VIEWED, CatalogUtils.serializeStringList(items)).apply()
    }

    fun loadLastSeenVersionCode(context: Context): Int =
        prefs(context).getInt(KEY_LAST_SEEN_VERSION_CODE, 0)

    fun saveLastSeenVersionCode(context: Context, code: Int) {
        prefs(context).edit().putInt(KEY_LAST_SEEN_VERSION_CODE, code).apply()
    }

    fun buildBackupJson(context: Context): String = CatalogUtils.exportUserBackupJson(
        UserBackupData(
            favorites = loadFavorites(context),
            themeMode = loadThemeMode(context),
            autoCheckUpdates = loadAutoCheckUpdates(context),
            wifiOnlyDownloads = loadWifiOnlyDownloads(context),
            searchHistory = loadSearchHistory(context),
            recentlyViewed = loadRecentlyViewed(context),
            updateHistory = loadUpdateHistory(context)
        )
    )

    fun restoreBackupJson(context: Context, raw: String): UserBackupData? {
        val parsed = CatalogUtils.parseUserBackupJson(raw) ?: return null
        prefs(context).edit()
            .putStringSet(KEY_FAVORITES, parsed.favorites)
            .putString(KEY_THEME_MODE, parsed.themeMode.name)
            .putBoolean(KEY_AUTO_CHECK_UPDATES, parsed.autoCheckUpdates)
            .putBoolean(KEY_WIFI_ONLY, parsed.wifiOnlyDownloads)
            .putString(KEY_SEARCH_HISTORY, CatalogUtils.serializeStringList(parsed.searchHistory))
            .putString(KEY_RECENTLY_VIEWED, CatalogUtils.serializeStringList(parsed.recentlyViewed))
            .putString(KEY_UPDATE_HISTORY, CatalogUtils.serializeUpdateHistory(parsed.updateHistory))
            .apply()
        return parsed
    }
}
