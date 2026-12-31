package com.openfree.store.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.openfree.store.model.ReleaseAsset
import com.openfree.store.model.ReleaseInfo
import com.openfree.store.model.StoreApp
import com.openfree.store.model.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

object CatalogRepository {
    private const val RELEASE_CACHE_TTL_MS = 10 * 60 * 1000L // 10 minutes
    private const val PREFS_NAME = "openfree_store_prefs"
    private const val KEY_FAVORITES = "favorite_packages"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_LAST_UPDATE_CHECK = "last_update_check_ms"

    private val releaseCache = ConcurrentHashMap<String, ReleaseInfo>()
    private val appIconCache = ConcurrentHashMap<String, Drawable>()

    fun loadCatalog(context: Context): List<StoreApp> = try {
        val text = context.assets.open("catalog.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim()
            val pkg = o.optString("packageName").trim()
            val repo = o.optString("repo").trim()
            if (name.isEmpty() || pkg.isEmpty() || repo.isEmpty()) return@mapNotNull null
            StoreApp(
                name = name,
                packageName = pkg,
                repo = repo,
                category = o.optString("category", "Tools").trim(),
                description = o.optString("description", "").trim(),
                license = o.optString("license", "Open source").trim(),
                featured = o.optBoolean("featured", false),
                color = o.optString("color", "#7C4DFF").trim()
            )
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun installedVersion(context: Context, pkg: String): String? = try {
        context.packageManager.getPackageInfo(pkg, 0).versionName
    } catch (_: Exception) {
        null
    }

    fun installedAppIcon(context: Context, pkg: String): Drawable? {
        appIconCache[pkg]?.let { return it }
        return try {
            val drawable = context.packageManager.getApplicationIcon(pkg)
            appIconCache[pkg] = drawable
            drawable
        } catch (_: Exception) {
            appIconCache.remove(pkg)
            null
        }
    }

    fun clearIconCache() {
        appIconCache.clear()
    }

    fun supportedAbis(): List<String> = Build.SUPPORTED_ABIS?.toList().orEmpty()

    fun deviceAbi(): String = supportedAbis().firstOrNull() ?: "unknown"

    fun deviceLabel(): String =
        "${deviceAbi()} • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    fun apkScoreForDevice(name: String): Int =
        CatalogUtils.apkScore(name, supportedAbis(), Build.VERSION.SDK_INT)

    /** Fetch the latest GitHub release for `owner/repo` with short in-memory caching. */
    fun fetchLatestRelease(repo: String, forceRefresh: Boolean = false): ReleaseInfo {
        if (!forceRefresh) {
            val cached = releaseCache[repo]
            if (cached != null && System.currentTimeMillis() - cached.fetchedAtMillis < RELEASE_CACHE_TTL_MS) {
                return cached
            }
        }
        val conn = (URL("https://api.github.com/repos/$repo/releases/latest")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "OpenFree-Store")
            connectTimeout = 15_000
            readTimeout = 15_000
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val friendly = when (code) {
                    403, 429 -> "GitHub rate limit reached. Please try again in a few minutes."
                    404 -> "No published release found for this repository."
                    in 500..599 -> "GitHub is temporarily unavailable (HTTP $code)."
                    else -> "GitHub returned HTTP $code."
                }
                throw IOException(friendly)
            }
            val bodyText = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(bodyText)
            val assetsArr = json.optJSONArray("assets") ?: JSONArray()
            val rawAssets = mutableListOf<ReleaseAsset>()
            for (i in 0 until assetsArr.length()) {
                val a = assetsArr.optJSONObject(i) ?: continue
                val n = a.optString("name").trim()
                val url = a.optString("browser_download_url").trim()
                if (n.endsWith(".apk", ignoreCase = true) && url.isNotEmpty()) {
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
            return info
        } catch (e: UnknownHostException) {
            throw IOException("No internet connection. Check your network and retry.", e)
        } catch (e: SocketTimeoutException) {
            throw IOException("Connection timed out while contacting GitHub.", e)
        } finally {
            conn.disconnect()
        }
    }

    fun clearReleaseCache() {
        releaseCache.clear()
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
}
