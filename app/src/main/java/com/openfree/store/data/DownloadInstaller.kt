package com.openfree.store.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import com.openfree.store.model.DownloadState
import com.openfree.store.model.ReleaseAsset
import com.openfree.store.model.StoreApp
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

object DownloadInstaller {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeDownloadIds = ConcurrentHashMap<String, Long>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    /** Download either a caller-selected APK asset or the Recommended asset from latest release. */
    fun downloadAndInstall(
        context: Context,
        app: StoreApp,
        preferredAsset: ReleaseAsset? = null,
        onState: (DownloadState) -> Unit
    ) {
        val appContext = context.applicationContext
        fun emit(state: DownloadState) = mainHandler.post { onState(state) }

        if (!appContext.packageManager.canRequestPackageInstalls()) {
            emit(
                DownloadState.NeedsPermission(
                    "Allow installing unknown apps for OpenFree Store, then tap Download again."
                )
            )
            CatalogRepository.openInstallPermissionSettings(appContext)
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
                    releaseTag = ""
                    fallbackPage = "https://github.com/${app.repo}/releases/latest"
                } else {
                    val rel = CatalogRepository.fetchLatestRelease(app.repo)
                    releaseTag = rel.tag
                    fallbackPage = rel.pageUrl
                    chosenAsset = rel.recommendedAsset ?: run {
                        emit(
                            DownloadState.Failed(
                                "No APK asset found in ${rel.tag}. You can view the release on GitHub.",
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

                val label = if (releaseTag.isNotBlank()) "${app.name} $releaseTag" else app.name
                val req = DownloadManager.Request(Uri.parse(chosenAsset.downloadUrl))
                    .setTitle(label)
                    .setDescription("Downloading from GitHub releases")
                    .setMimeType("application/vnd.android.package-archive")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS, safeFileName)

                downloadId = dm.enqueue(req)
                activeDownloadIds[app.packageName] = downloadId

                emit(
                    DownloadState.Downloading(
                        fileName = safeFileName,
                        progressPercent = 0,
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
                    Thread.sleep(500)
                    dm.query(DownloadManager.Query().setFilterById(downloadId))?.use { c ->
                        if (!c.moveToFirst()) {
                            // User removed the download from notification shade or system cancelled it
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
                                val pct = if (total > 0) ((soFar * 100L) / total).toInt().coerceIn(0, 100) else null
                                emit(
                                    DownloadState.Downloading(
                                        fileName = safeFileName,
                                        progressPercent = pct,
                                        downloadedBytes = soFar,
                                        totalBytes = if (total > 0) total else chosenAsset.sizeBytes,
                                        paused = true
                                    )
                                )
                            }
                            DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING -> {
                                val effTotal = if (total > 0) total else chosenAsset.sizeBytes
                                val pct = if (effTotal > 0) ((soFar * 100L) / effTotal).toInt().coerceIn(0, 100) else null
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
                if (!finalFile.exists() || finalFile.length() == 0L) {
                    throw IllegalStateException("Downloaded APK file is missing or empty.")
                }

                val uri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    finalFile
                )
                emit(DownloadState.ReadyToInstall(safeFileName))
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
    }

    fun isDownloading(packageName: String): Boolean = activeDownloadIds.containsKey(packageName)

    fun downloadedApksSizeBytes(context: Context): Long {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return 0L
        if (!dir.exists()) return 0L
        return dir.listFiles()?.filter { it.isFile && it.name.endsWith(".apk", true) }
            ?.sumOf { it.length() } ?: 0L
    }

    fun clearDownloadedApks(context: Context): Int {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return 0
        if (!dir.exists()) return 0
        var removed = 0
        dir.listFiles()?.filter { it.isFile && it.name.endsWith(".apk", true) }?.forEach {
            if (it.delete()) removed++
        }
        return removed
    }
}
