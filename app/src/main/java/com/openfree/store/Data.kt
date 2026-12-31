package com.openfree.store

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

data class StoreApp(
    val name: String, val packageName: String, val repo: String,
    val category: String, val description: String, val license: String,
    val featured: Boolean, val color: String
)

data class ReleaseInfo(val tag: String, val apkUrl: String?, val apkName: String?, val pageUrl: String)

fun loadCatalog(context: Context): List<StoreApp> = try {
    val text = context.assets.open("catalog.json").bufferedReader().use { it.readText() }
    val arr = JSONArray(text)
    (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        StoreApp(o.getString("name"), o.getString("packageName"), o.getString("repo"),
            o.getString("category"), o.getString("description"), o.optString("license", "Open source"),
            o.optBoolean("featured", false), o.optString("color", "#7C4DFF"))
    }
} catch (e: Exception) { emptyList() }

fun installedVersion(context: Context, pkg: String): String? = try {
    context.packageManager.getPackageInfo(pkg, 0).versionName
} catch (e: Exception) { null }

private fun versionParts(v: String): List<Int> =
    Regex("\\d+").findAll(v).map { it.value.toInt() }.toList()

fun isNewer(latest: String, installed: String): Boolean {
    val a = versionParts(latest); val b = versionParts(installed)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}

/** Fetch the latest GitHub release for owner/repo. Runs on a background thread. */
fun fetchLatestRelease(repo: String): ReleaseInfo {
    val conn = URL("https://api.github.com/repos/$repo/releases/latest")
        .openConnection() as HttpURLConnection
    conn.setRequestProperty("Accept", "application/vnd.github+json")
    conn.setRequestProperty("User-Agent", "OpenFree-Store")
    conn.connectTimeout = 15000; conn.readTimeout = 15000
    if (conn.responseCode !in 200..299) throw RuntimeException("GitHub returned ${conn.responseCode}")
    val json = JSONObject(conn.inputStream.bufferedReader().readText())
    val assets = json.optJSONArray("assets") ?: JSONArray()
    var apkUrl: String? = null; var apkName: String? = null
    for (i in 0 until assets.length()) {
        val a = assets.getJSONObject(i); val n = a.getString("name")
        if (n.endsWith(".apk", true)) {
            if (apkUrl == null || apkScore(n) > apkScore(apkName ?: "")) {
                apkUrl = a.getString("browser_download_url"); apkName = n
            }
            // scan every APK asset; apkScore picks the Recommended build for this device
        }
    }
    return ReleaseInfo(json.optString("tag_name", "latest"), apkUrl, apkName,
        json.optString("html_url", "https://github.com/$repo/releases"))
}

fun openUrl(context: Context, url: String) {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Download the latest APK from GitHub releases, then fire the system install intent. */
fun downloadAndInstall(context: Context, app: StoreApp, onStatus: (String) -> Unit) {
    val main = Handler(Looper.getMainLooper())
    fun status(s: String) = main.post { onStatus(s) }
    if (!context.packageManager.canRequestPackageInstalls()) {
        status("Allow installs from OpenFree Store, then tap Download again.")
        val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i); return
    }
    status("Checking latest release of ${app.name}...")
    thread {
        try {
            val rel = fetchLatestRelease(app.repo)
            if (rel.apkUrl == null) {
                status("No APK asset in ${rel.tag}. Opening the releases page.")
                main.post { openUrl(context, rel.pageUrl) }; return@thread
            }
            val fileName = rel.apkName ?: "${app.name}.apk"
            status("Recommended for your device: $fileName (${deviceLabel()}). Downloading ${app.name} ${rel.tag}...")
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(rel.apkUrl))
                .setTitle("${app.name} ${rel.tag}")
                .setDescription("Downloading from GitHub releases")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
            val id = dm.enqueue(req)
            var done = false
            while (!done) {
                Thread.sleep(1200)
                dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
                    if (c.moveToFirst()) {
                        when (c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                            DownloadManager.STATUS_SUCCESSFUL -> done = true
                            DownloadManager.STATUS_FAILED -> throw RuntimeException("Download failed")
                            DownloadManager.STATUS_RUNNING -> {
                                val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                                val soFar = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                                if (total > 0) status("Downloading ${app.name}... ${soFar * 100 / total}%")
                            }
                        }
                    }
                }
            }
            val file = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            status("Download complete. Opening installer...")
            main.post {
                val install = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(install)
            }
        } catch (e: Exception) {
            status("Could not download: ${e.message ?: "network error"}. Opening GitHub releases.")
            main.post { openUrl(context, "https://github.com/${app.repo}/releases/latest") }
        }
    }
}

/** Compare installed version with the latest GitHub release tag. */
fun checkUpdate(context: Context, app: StoreApp, onResult: (String) -> Unit) {
    val main = Handler(Looper.getMainLooper())
    val installed = installedVersion(context, app.packageName)
    if (installed == null) { onResult("Not installed"); return }
    thread {
        val msg = try {
            val rel = fetchLatestRelease(app.repo)
            if (isNewer(rel.tag, installed)) "Update available: $installed -> ${rel.tag}"
            else "Up to date ($installed, latest ${rel.tag})"
        } catch (e: Exception) { "Check failed: ${e.message ?: "network error"}" }
        main.post { onResult(msg) }
    }
}

/** This phone's CPU architecture (primary ABI), e.g. arm64-v8a. */
fun deviceAbi(): String = android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"

/** Human label shown in the UI so there is no confusion about which build is picked. */
fun deviceLabel(): String =
    "Your device: ${deviceAbi()} - Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})"

private fun abiTokens(abi: String): List<String> = when (abi) {
    "arm64-v8a" -> listOf("arm64-v8a", "arm64", "aarch64")
    "armeabi-v7a" -> listOf("armeabi-v7a", "armeabi", "arm-v7", "arm32")
    "x86_64" -> listOf("x86_64", "x86-64", "amd64")
    "x86" -> listOf("x86")
    else -> listOf(abi)
}

/**
 * Score an APK asset for THIS device. The highest score is the Recommended
 * version and is selected by default: exact CPU architecture first, then any
 * supported architecture, then universal builds. Wrong-architecture, debug,
 * pre-release and too-new-Android builds are pushed down.
 */
fun apkScore(name: String): Int {
    if (name.isEmpty()) return -1000
    val n = name.lowercase()
    val supported = android.os.Build.SUPPORTED_ABIS.toList()
    var score = 0
    val allAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    val mentioned = allAbis.filter { abi -> abiTokens(abi).any { n.contains(it) } }
    when {
        mentioned.any { it == supported.firstOrNull() } -> score += 100
        mentioned.any { it in supported } -> score += 60
        mentioned.isNotEmpty() -> score -= 80
        n.contains("universal") || n.contains("noarch") || n.contains("all") -> score += 40
        else -> score += 30
    }
    if (n.contains("debug")) score -= 50
    if (n.contains("alpha") || n.contains("beta") || n.contains("-rc") || n.contains("snapshot") || n.contains("nightly")) score -= 20
    if (n.contains("release") || n.contains("stable") || n.contains("final")) score += 10
    val apiHint = Regex("(?:api|sdk|android)[-_ ]?(\\d{2})").find(n)?.groupValues?.get(1)?.toIntOrNull()
    if (apiHint != null) score += if (apiHint > android.os.Build.VERSION.SDK_INT) -100 else 5
    return score
}
