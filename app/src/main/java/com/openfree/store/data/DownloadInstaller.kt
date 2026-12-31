package com.openfree.store.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import com.openfree.store.model.CachedApkInfo
import com.openfree.store.model.DownloadState
import com.openfree.store.model.ReleaseAsset
import com.openfree.store.model.StoreApp
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

object DownloadInstaller {
    private const val PREFS_NAME = "openfree_apk_cache"
    private const val KEY_CACHED_APKS = "cached_apks_json"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeDownloadIds = ConcurrentHashMap<String, Long>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    /** Optional app-wide observer keeping progress rings synchronized across every screen. */
    @Volatile
    var globalStateListener: ((packageName: String, state: DownloadState) -> Unit)? = null

    fun isUnmeteredNetwork(context: Context): Boolean {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Load persisted cached APK records, pruning any missing or zero-size files. */
    fun loadCachedApks(context: Context): Map<String, CachedApkInfo> {
        val stored = CatalogUtils.parseCachedApks(prefs(context).getString(KEY_CACHED_APKS, null))
        if (stored.isEmpty()) return emptyMap()
        val valid = linkedMapOf<String, CachedApkInfo>()
        var changed = false
        for ((pkg, info) in stored) {
            val file = File(info.filePath)
            if (file.exists() && file.isFile && file.length() > 0L) {
                valid[pkg] = if (file.length() != info.sizeBytes) info.copy(sizeBytes = file.length()) else info
            } else {
                changed = true
            }
        }
        if (changed) saveCachedApks(context, valid)
        return valid
    }

    private fun saveCachedApks(context: Context, entries: Map<String, CachedApkInfo>) {
        prefs(context).edit().putString(KEY_CACHED_APKS, CatalogUtils.serializeCachedApks(entries)).apply()
    }

    private fun recordCachedApk(context: Context, info: CachedApkInfo) {
        val current = loadCachedApks(context).toMutableMap()
        // If replacing an older cached APK for the same package with a different filename, remove the old file.
        val previous = current[info.packageName]
        if (previous != null && previous.filePath != info.filePath) {
            try { File(previous.filePath).delete() } catch (_: Exception) {}
        }
        current[info.packageName] = info
        saveCachedApks(context, current)
    }

    /**
     * Reconcile cached APKs on launch / resume:
     * - Drops records whose file is missing, corrupt, or zero-size.
     * - Automatically cleans up APKs once the app is installed at that version or newer.
     */
    fun reconcileCachedApks(
        context: Context,
        installedMap: Map<String, String>
    ): Map<String, CachedApkInfo> {
        val current = loadCachedApks(context).toMutableMap()
        var changed = false
        val iterator = current.entries.iterator()
        while (iterator.hasNext()) {
            val (pkg, info) = iterator.next()
            val file = File(info.filePath)
            val installedVer = installedMap[pkg]
            if (!file.exists() || !file.isFile || file.length() <= 0L) {
                iterator.remove()
                changed = true
            } else if (CatalogUtils.shouldCleanupCachedApk(installedVer, info.tag)) {
                try { file.delete() } catch (_: Exception) {}
                iterator.remove()
                changed = true
            }
        }
        if (changed) saveCachedApks(context, current)
        return current
    }

    /** Open the Android system installer directly for an already-downloaded cached APK (no re-download). */
    fun installCachedApk(
        context: Context,
        app: StoreApp,
        cached: CachedApkInfo,
        onState: (DownloadState) -> Unit
    ): Boolean {
        val appContext = context.applicationContext
        if (!appContext.packageManager.canRequestPackageInstalls()) {
            onState(
                DownloadState.NeedsPermission(
                    "Allow installing unknown apps for OpenFree Store, then tap Install again."
                )
            )
            CatalogRepository.openInstallPermissionSettings(appContext)
            return false
        }
        val file = File(cached.filePath)
        if (!file.exists() || !file.isFile || file.length() <= 0L) {
            deleteCachedApk(appContext, app.packageName)
            onState(DownloadState.Failed("Cached APK is missing or incomplete. Tap Download to fetch it again."))
            return false
        }
        return try {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file
            )
            onState(DownloadState.ReadyToInstall(cached.assetName, cached))
            val install = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(install)
            true
        } catch (e: Exception) {
            onState(DownloadState.Failed("Could not open installer: ${e.message ?: "unknown error"}"))
            false
        }
    }

    /** Delete the cached APK file and metadata for a single app. */
    fun deleteCachedApk(context: Context, packageName: String): Boolean {
        val current = loadCachedApks(context).toMutableMap()
        val removed = current.remove(packageName) ?: return false
        try { File(removed.filePath).delete() } catch (_: Exception) {}
        saveCachedApks(context, current)
        return true
    }

    /** Download either a caller-selected APK asset or the Recommended asset from latest release. */
    fun downloadAndInstall(
        context: Context,
        app: StoreApp,
        preferredAsset: ReleaseAsset? = null,
        knownReleaseTag: String? = null,
        onState: (DownloadState) -> Unit
    ) {
        val appContext = context.applicationContext
        fun emit(state: DownloadState) = mainHandler.post {
            globalStateListener?.invoke(app.packageName, state)
            onState(state)
        }

        if (!appContext.packageManager.canRequestPackageInstalls()) {
            emit(
                DownloadState.NeedsPermission(
                    "Allow installing unknown apps for OpenFree Store, then tap Download again."
                )
            )
            CatalogRepository.openInstallPermissionSettings(appContext)
            return
        }

        val wifiOnly = CatalogRepository.loadWifiOnlyDownloads(appContext)
        if (!CatalogUtils.canStartDownloadOnNetwork(wifiOnly, isUnmeteredNetwork(appContext))) {
            emit(
                DownloadState.Failed(
                    "Wi-Fi-only downloads is enabled. Connect to Wi-Fi or turn off Wi-Fi-only in Settings."
                )
            )
            return
        }

        if (activeDownloadIds.containsKey(app.packageName)) {
            emit(DownloadState.Resolving("Download already in progress for ${app.name}."))
            return
        }

        val cancelFlag = AtomicBoolean(false)
        cancelFlags[app.packageName] = cancelFlag

        emit(DownloadState.Resolving("Checking latest release of ${app.name}..."))
        thread(name = "openfree-dl-${app.packageName}") {
            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            var downloadId = -1L
            try {
                if (dm == null) throw IllegalStateException("System DownloadManager is unavailable.")
                val chosenAsset: ReleaseAsset
                val releaseTag: String
                val fallbackPage: String
                if (preferredAsset != null) {
                    chosenAsset = preferredAsset
                    releaseTag = knownReleaseTag?.takeIf { it.isNotBlank() }
                        ?: CatalogRepository.getCachedRelease(app)?.tag
                        ?: "latest"
                    fallbackPage = CatalogRepository.getCachedRelease(app)?.pageUrl
                        ?: "https://github.com/${app.repo}/releases/latest"
                } else {
                    val rel = CatalogRepository.fetchLatestRelease(app)
                    releaseTag = rel.tag
                    fallbackPage = rel.pageUrl
                    chosenAsset = rel.recommendedAsset ?: run {
                        emit(
                            DownloadState.Failed(
                                "No APK asset found in ${rel.tag} (${app.sourceLabel}).",
                                fallbackUrl = rel.pageUrl
                            )
                        )
                        return@thread
                    }
                }

                if (cancelFlag.get()) {
                    emit(DownloadState.Cancelled)
                    return@thread
                }

                val safeFileName = CatalogUtils.sanitizeApkFileName(chosenAsset.name, app.name)
                val downloadDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: throw IllegalStateException("Storage directory is unavailable.")
                if (!downloadDir.exists()) downloadDir.mkdirs()

                val targetFile = File(downloadDir, safeFileName)
                if (targetFile.exists()) targetFile.delete()

                val label = if (releaseTag.isNotBlank() && releaseTag != "latest") "${app.name} $releaseTag" else app.name
                val req = DownloadManager.Request(Uri.parse(chosenAsset.downloadUrl))
                    .setTitle(label)
                    .setDescription("Downloading from GitHub releases")
                    .setMimeType("application/vnd.android.package-archive")
                    .setAllowedOverMetered(!wifiOnly)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS, safeFileName)

                downloadId = dm.enqueue(req)
                activeDownloadIds[app.packageName] = downloadId

                emit(
                    DownloadState.Downloading(
                        fileName = safeFileName,
                        progressPercent = if (chosenAsset.sizeBytes > 0) 0 else null,
                        downloadedBytes = 0L,
                        totalBytes = chosenAsset.sizeBytes
                    )
                )

                var downloadedFile: File? = null
                var done = false
                while (!done) {
                    if (cancelFlag.get()) {
                        dm.remove(downloadId)
                        emit(DownloadState.Cancelled)
                        return@thread
                    }
                    Thread.sleep(450)
                    dm.query(DownloadManager.Query().setFilterById(downloadId))?.use { c ->
                        if (!c.moveToFirst()) {
                            emit(DownloadState.Cancelled)
                            return@thread
                        }
                        val statusIdx = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                        val totalIdx = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                        val soFarIdx = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                        val reasonIdx = c.getColumnIndex(DownloadManager.COLUMN_REASON)
                        val localUriIdx = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)

                        val status = if (statusIdx >= 0) c.getInt(statusIdx) else DownloadManager.STATUS_FAILED
                        val total = if (totalIdx >= 0) c.getLong(totalIdx) else -1L
                        val soFar = if (soFarIdx >= 0) c.getLong(soFarIdx) else 0L

                        when (status) {
                            DownloadManager.STATUS_SUCCESSFUL -> {
                                val localUriStr = if (localUriIdx >= 0) c.getString(localUriIdx) else null
                                val path = localUriStr?.let { Uri.parse(it).path }
                                downloadedFile = if (!path.isNullOrBlank()) File(path) else targetFile
                                done = true
                            }
                            DownloadManager.STATUS_FAILED -> {
                                val reason = if (reasonIdx >= 0) c.getInt(reasonIdx) else 0
                                throw IllegalStateException("Download failed (code $reason). Check connection and retry.")
                            }
                            DownloadManager.STATUS_PAUSED -> {
                                val effTotal = if (total > 0) total else chosenAsset.sizeBytes
                                val pct = CatalogUtils.computeDownloadProgressPercent(soFar, effTotal)
                                emit(
                                    DownloadState.Downloading(
                                        fileName = safeFileName,
                                        progressPercent = pct,
                                        downloadedBytes = soFar,
                                        totalBytes = effTotal,
                                        paused = true
                                    )
                                )
                            }
                            DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING -> {
                                val effTotal = if (total > 0) total else chosenAsset.sizeBytes
                                val pct = CatalogUtils.computeDownloadProgressPercent(soFar, effTotal)
                                emit(
                                    DownloadState.Downloading(
                                        fileName = safeFileName,
                                        progressPercent = pct,
                                        downloadedBytes = soFar,
                                        totalBytes = effTotal,
                                        paused = false
                                    )
                                )
                            }
                        }
                    } ?: run {
                        emit(DownloadState.Failed("Could not query download progress.", fallbackPage))
                        return@thread
                    }
                }

                val finalFile = downloadedFile ?: targetFile
                if (!finalFile.exists() || finalFile.length() <= 0L) {
                    throw IllegalStateException("Downloaded APK file is missing or empty.")
                }

                val cached = CachedApkInfo(
                    packageName = app.packageName,
                    tag = releaseTag,
                    assetName = safeFileName,
                    filePath = finalFile.absolutePath,
                    sizeBytes = finalFile.length(),
                    downloadedAtMillis = System.currentTimeMillis()
                )
                // Persist cached APK BEFORE opening installer so cancelling the installer keeps it ready!
                recordCachedApk(appContext, cached)

                val uri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    finalFile
                )
                emit(DownloadState.ReadyToInstall(safeFileName, cached))
                mainHandler.post {
                    try {
                        val install = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        appContext.startActivity(install)
                    } catch (e: Exception) {
                        onState(
                            DownloadState.Failed(
                                "Could not open package installer: ${e.message ?: "unknown error"}",
                                fallbackUrl = fallbackPage
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                if (downloadId >= 0L) {
                    try { dm?.remove(downloadId) } catch (_: Exception) {}
                }
                emit(
                    DownloadState.Failed(
                        e.message ?: "Network error while downloading.",
                        fallbackUrl = "https://github.com/${app.repo}/releases/latest"
                    )
                )
            } finally {
                activeDownloadIds.remove(app.packageName)
                cancelFlags.remove(app.packageName)
            }
        }
    }

    fun cancelDownload(context: Context, packageName: String) {
        cancelFlags[packageName]?.set(true)
        val id = activeDownloadIds.remove(packageName)
        if (id != null) {
            val dm = context.applicationContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            try { dm?.remove(id) } catch (_: Exception) {}
        }
        mainHandler.post {
            globalStateListener?.invoke(packageName, DownloadState.Cancelled)
        }
    }

    fun isDownloading(packageName: String): Boolean = activeDownloadIds.containsKey(packageName)

    fun downloadedApksSizeBytes(context: Context): Long {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return 0L
        if (!dir.exists()) return 0L
        return dir.listFiles()?.filter { it.isFile && it.name.endsWith(".apk", true) }
            ?.sumOf { it.length() } ?: 0L
    }

    fun clearDownloadedApks(context: Context): Int {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        var removed = 0
        if (dir != null && dir.exists()) {
            dir.listFiles()?.filter { it.isFile && it.name.endsWith(".apk", true) }?.forEach {
                if (it.delete()) removed++
            }
        }
        saveCachedApks(context, emptyMap())
        return removed
    }
}
