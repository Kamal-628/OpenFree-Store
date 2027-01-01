package com.openfree.store.data

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import com.openfree.store.model.CachedApkInfo
import com.openfree.store.model.DownloadState
import com.openfree.store.model.ReleaseAsset
import com.openfree.store.model.StoreApp
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Direct HTTPS streaming APK downloader & verifier.
 * Replaces Android's DownloadManager to eliminate OEM/Android 16 stalls in STATUS_PENDING,
 * dropped User-Agent headers across GitHub -> release-assets redirects, missing Content-Length
 * bugs, and opaque failure codes.
 */
object DownloadInstaller {
    private const val PREFS_NAME = "openfree_apk_cache"
    private const val KEY_CACHED_APKS = "cached_apks_json"
    private const val USER_AGENT = "OpenFree-Store/1.5.0 (Android)"
    private const val ACCEPT_APK = "application/octet-stream, application/vnd.android.package-archive, */*"
    private const val MAX_REDIRECTS = 8
    private const val CONNECT_TIMEOUT_MS = 20_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val PROGRESS_THROTTLE_MS = 180L

    private class ActiveDownload(val cancelFlag: AtomicBoolean) {
        @Volatile
        var connection: HttpURLConnection? = null
        @Volatile
        var activeFileName: String = ""
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeDownloads = ConcurrentHashMap<String, ActiveDownload>()

    /** Optional app-wide observer keeping progress rings synchronized across every screen. */
    @Volatile
    var globalStateListener: ((packageName: String, state: DownloadState) -> Unit)? = null

    private val cacheLock = Any()

    fun isUnmeteredNetwork(context: Context): Boolean {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun apkStorageDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "apks")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** Load persisted cached APK records, pruning any missing or zero-size files. */
    fun loadCachedApks(context: Context): Map<String, CachedApkInfo> = synchronized(cacheLock) {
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

    private fun saveCachedApks(context: Context, entries: Map<String, CachedApkInfo>) = synchronized(cacheLock) {
        prefs(context).edit().putString(KEY_CACHED_APKS, CatalogUtils.serializeCachedApks(entries)).apply()
    }

    private fun recordCachedApk(context: Context, info: CachedApkInfo) = synchronized(cacheLock) {
        val current = loadCachedApks(context).toMutableMap()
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
     * - Removes stale (>7 day) orphaned `.apk` / `.part` files not belonging to active downloads.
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
        cleanupStaleTempFiles(context, current)
        return current
    }

    private fun cleanupStaleTempFiles(context: Context, validCache: Map<String, CachedApkInfo>) {
        try {
            val dir = apkStorageDir(context)
            if (!dir.exists()) return
            val referenced = validCache.values.map { File(it.filePath).name }.toSet()
            val active = activeDownloads.values.flatMap { h ->
                val fn = h.activeFileName
                if (fn.isEmpty()) emptyList() else listOf(fn, "$fn.part")
            }.toSet()
            val now = System.currentTimeMillis()
            dir.listFiles()?.forEach { file ->
                if (file.isFile && CatalogUtils.isStaleTempFile(
                        fileName = file.name,
                        lastModifiedMs = file.lastModified(),
                        nowMs = now,
                        referencedFileNames = referenced,
                        activeFileNames = active
                    )
                ) {
                    try { file.delete() } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {
            // Non-fatal cleanup
        }
    }

    @Suppress("DEPRECATION")
    private fun certSha256Set(pkgInfo: android.content.pm.PackageInfo?): Set<String> {
        if (pkgInfo == null) return emptySet()
        val sigs = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            val si = pkgInfo.signingInfo ?: return emptySet()
            if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        } else {
            pkgInfo.signatures
        } ?: return emptySet()
        return sigs.mapNotNull { sig ->
            try {
                val md = MessageDigest.getInstance("SHA-256")
                md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            } catch (_: Exception) {
                null
            }
        }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun verifyApkSigningIdentity(
        appContext: Context,
        packageName: String,
        expectedCertSha256: String?,
        apkFile: File
    ): Boolean {
        return try {
            val pm = appContext.packageManager
            val flags = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                android.content.pm.PackageManager.GET_SIGNATURES
            }
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return false
            val installedInfo = try {
                pm.getPackageInfo(packageName, flags)
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                null
            }
            CatalogUtils.verifyApkIdentity(
                expectedPackageName = packageName,
                archivePackageName = archiveInfo.packageName,
                archiveCertSha256s = certSha256Set(archiveInfo),
                expectedCertSha256 = expectedCertSha256,
                installedCertSha256s = installedInfo?.let(::certSha256Set)
            )
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun verifySelfUpdatePinnedCert(appContext: Context, apkFile: File): Boolean {
        return try {
            val pm = appContext.packageManager
            val flags = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                android.content.pm.PackageManager.GET_SIGNATURES
            }
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return false
            val archiveCerts = certSha256Set(archiveInfo)
            archiveCerts.isNotEmpty() && CatalogUtils.PINNED_RELEASE_CERT_SHA256 in archiveCerts
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Returns true when `packageName` is currently installed with an Android Debug certificate
     * (so updating to the permanent RSA 4096 release-signed build requires one-time uninstall + reinstall).
     */
    @Suppress("DEPRECATION")
    fun isInstalledDebugSigned(context: Context, packageName: String = context.packageName): Boolean {
        return try {
            val pm = context.applicationContext.packageManager
            val flags = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                android.content.pm.PackageManager.GET_SIGNATURES
            }
            val pkgInfo = pm.getPackageInfo(packageName, flags)
            val sigs = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                val si = pkgInfo.signingInfo ?: return false
                if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
            } else {
                pkgInfo.signatures
            } ?: return false
            val cf = java.security.cert.CertificateFactory.getInstance("X.509")
            sigs.any { sig ->
                val cert = cf.generateCertificate(java.io.ByteArrayInputStream(sig.toByteArray())) as? java.security.cert.X509Certificate
                CatalogUtils.isDebugSigningDn(cert?.subjectX500Principal?.name)
            }
        } catch (_: Exception) {
            false
        }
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
            onState(DownloadState.Failed("Cached APK is missing or incomplete. Tap Download to fetch it again.", fallbackUrl = app.releasePageFallbackUrl))
            return false
        }
        val header = ByteArray(4)
        val read = try { FileInputStream(file).use { it.read(header) } } catch (_: Exception) { 0 }
        val (basicsOk, basicsErr) = CatalogUtils.verifyApkFileBasics(
            fileSize = file.length(),
            expectedSize = 0L,
            firstBytes = if (read > 0) header.copyOf(read) else ByteArray(0)
        )
        if (!basicsOk) {
            deleteCachedApk(appContext, app.packageName)
            onState(DownloadState.Failed(basicsErr ?: "Cached APK is corrupted.", fallbackUrl = app.releasePageFallbackUrl))
            return false
        }
        return launchInstallIntent(
            appContext, app.packageName, file, cached.assetName, cached,
            app.releasePageFallbackUrl, app.signingCertSha256, onState
        )
    }

    private fun launchInstallIntent(
        appContext: Context,
        packageName: String,
        file: File,
        displayName: String,
        cached: CachedApkInfo,
        fallbackUrl: String?,
        expectedCertSha256: String?,
        onState: (DownloadState) -> Unit
    ): Boolean {
        // Verify self-updates match OpenFree Store's permanent RSA 4096 release certificate
        if (packageName == appContext.packageName && !verifySelfUpdatePinnedCert(appContext, file)) {
            try { file.delete() } catch (_: Exception) {}
            onState(
                DownloadState.Failed(
                    "Self-update signing certificate does not match OpenFree Store's pinned release key. Download blocked for safety.",
                    fallbackUrl = fallbackUrl
                )
            )
            return false
        }
        if (!verifyApkSigningIdentity(appContext, packageName, expectedCertSha256, file)) {
            val message = if (packageName == appContext.packageName) {
                "APK package or signing certificate could not be verified. Download blocked for safety."
            } else {
                "APK package or signing certificate does not match the catalog or installed app. Download blocked for safety."
            }
            onState(DownloadState.Failed(message, fallbackUrl = fallbackUrl))
            return false
        }
        return try {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file
            )
            onState(DownloadState.ReadyToInstall(displayName, cached))
            val install = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = android.content.ClipData.newRawUri("APK", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(install)
            true
        } catch (e: Exception) {
            try {
                appContext.revokeUriPermission(
                    FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            onState(
                DownloadState.Failed(
                    "Could not open Android installer: ${e.message ?: "unknown error"}",
                    fallbackUrl = fallbackUrl
                )
            )
            false
        }
    }

    /** Delete the cached APK file and metadata for a single app. */
    fun deleteCachedApk(context: Context, packageName: String): Boolean = synchronized(cacheLock) {
        val current = loadCachedApks(context).toMutableMap()
        val removed = current.remove(packageName) ?: return false
        try { File(removed.filePath).delete() } catch (_: Exception) {}
        try { File(removed.filePath + ".part").delete() } catch (_: Exception) {}
        saveCachedApks(context, current)
        return true
    }

    /**
     * Download either a caller-selected APK asset or the Recommended asset from latest release.
     * Supports HTTPS cross-origin redirects, HTTP Range resume, API size fallback when
     * Content-Length is missing/-1, ZIP header validation, and SHA-256 verification.
     */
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

        val handle = ActiveDownload(AtomicBoolean(false))
        if (activeDownloads.putIfAbsent(app.packageName, handle) != null) {
            emit(DownloadState.Resolving("Download already in progress for ${app.name}."))
            return
        }

        emit(DownloadState.Resolving("Connecting to ${app.sourceLabel}..."))
        thread(name = "openfree-dl-${app.packageName}") {
            var fallbackPage = CatalogRepository.getCachedRelease(app)?.pageUrl
                ?: app.releasePageFallbackUrl
            var partFile: File? = null
            var deletePartOnError = false

            try {
                val chosenAsset: ReleaseAsset
                val releaseTag: String
                if (preferredAsset != null) {
                    chosenAsset = preferredAsset
                    releaseTag = knownReleaseTag?.takeIf { it.isNotBlank() }
                        ?: CatalogRepository.getCachedRelease(app)?.tag
                        ?: "latest"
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

                if (handle.cancelFlag.get()) {
                    emit(DownloadState.Cancelled)
                    return@thread
                }

                val safeFileName = CatalogUtils.buildUniqueApkFileName(
                    packageName = app.packageName,
                    releaseTag = releaseTag,
                    rawName = chosenAsset.name,
                    fallbackName = app.name
                )
                handle.activeFileName = safeFileName
                if (chosenAsset.sha256.isNotBlank() &&
                    CatalogUtils.parseSha256Digest(chosenAsset.sha256).isEmpty()
                ) {
                    throw IOException("The release supplied an invalid SHA-256 digest; download blocked.")
                }
                val downloadDir = apkStorageDir(appContext)
                val targetFile = File(downloadDir, safeFileName)
                val tempFile = File(downloadDir, "$safeFileName.part")
                partFile = tempFile

                // Resume partial download if valid and smaller than expected asset size
                var resumeOffset = 0L
                if (tempFile.exists() && tempFile.isFile) {
                    val existing = tempFile.length()
                    if (existing > 0L && (chosenAsset.sizeBytes <= 0L || existing < chosenAsset.sizeBytes)) {
                        resumeOffset = existing
                    } else if (existing > 0L && chosenAsset.sizeBytes > 0L && existing == chosenAsset.sizeBytes) {
                        // Already completely downloaded in .part — jump straight to verification!
                        resumeOffset = existing
                    } else {
                        tempFile.delete()
                    }
                }

                val expectedApiSize = chosenAsset.sizeBytes.coerceAtLeast(0L)
                val alreadyComplete = expectedApiSize > 0L && resumeOffset == expectedApiSize
                if (!alreadyComplete) {
                    var (conn, code) = openFollowingRedirects(
                        initialUrl = chosenAsset.downloadUrl,
                        resumeOffset = resumeOffset,
                        handle = handle
                    )

                    // If Range was rejected (416), cleanly restart from byte 0
                    if (code == 416 && resumeOffset > 0L) {
                        conn.disconnect()
                        tempFile.delete()
                        resumeOffset = 0L
                        val retry = openFollowingRedirects(
                            initialUrl = chosenAsset.downloadUrl,
                            resumeOffset = 0L,
                            handle = handle
                        )
                        conn = retry.first
                        code = retry.second
                    }

                    try {
                        if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                            val message = buildHttpErrorMessage(code, conn)
                            throw IOException(message)
                        }

                        val contentRangeValid = CatalogUtils.isValidContentRange(
                            conn.getHeaderField("Content-Range"),
                            resumeOffset
                        )
                        val isPartial = code == HttpURLConnection.HTTP_PARTIAL && resumeOffset > 0L && contentRangeValid
                        if (!isPartial && resumeOffset > 0L) {
                            // Server ignored Range or returned a mismatched Content-Range — restart cleanly
                            tempFile.delete()
                            resumeOffset = 0L
                        }

                        val rawContentLength = conn.contentLengthLong
                        val httpTotalBytes = when {
                            rawContentLength > 0L && isPartial -> resumeOffset + rawContentLength
                            rawContentLength > 0L -> rawContentLength
                            else -> -1L
                        }
                        val effectiveTotal = CatalogUtils.effectiveTotalBytes(httpTotalBytes, expectedApiSize)
                        var downloaded = resumeOffset
                        var lastEmitMs = 0L
                        var lastPercent = -2

                        fun emitProgress(force: Boolean) {
                            val now = System.currentTimeMillis()
                            val pct = CatalogUtils.computeDownloadProgressPercent(downloaded, effectiveTotal)
                            if (force || now - lastEmitMs >= PROGRESS_THROTTLE_MS || (pct != null && pct != lastPercent)) {
                                lastEmitMs = now
                                lastPercent = pct ?: -1
                                emit(
                                    DownloadState.Downloading(
                                        fileName = safeFileName,
                                        progressPercent = pct,
                                        downloadedBytes = downloaded,
                                        totalBytes = effectiveTotal,
                                        paused = false
                                    )
                                )
                            }
                        }

                        emitProgress(force = true)

                        BufferedInputStream(conn.inputStream, 32 * 1024).use { input ->
                            FileOutputStream(tempFile, isPartial).use { output ->
                                val buffer = ByteArray(16 * 1024)
                                var sawFirstByte = false
                                while (true) {
                                    if (handle.cancelFlag.get()) {
                                        emit(DownloadState.Cancelled)
                                        return@thread
                                    }
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    downloaded += read
                                    if (!sawFirstByte) {
                                        sawFirstByte = true
                                        emitProgress(force = true)
                                    } else {
                                        emitProgress(force = false)
                                    }
                                }
                                output.flush()
                            }
                        }
                    } finally {
                        handle.connection = null
                        conn.disconnect()
                    }
                }

                if (handle.cancelFlag.get()) {
                    emit(DownloadState.Cancelled)
                    return@thread
                }

                // Verify APK integrity before moving .part -> final .apk
                emit(DownloadState.Verifying(safeFileName))
                val fileSize = tempFile.length()
                val header = ByteArray(4)
                val headerRead = FileInputStream(tempFile).use { it.read(header) }
                val headerSlice = if (headerRead > 0) header.copyOf(headerRead) else ByteArray(0)
                val (basicsOk, basicsErr) = CatalogUtils.verifyApkFileBasics(
                    fileSize = fileSize,
                    expectedSize = expectedApiSize,
                    firstBytes = headerSlice
                )
                if (!basicsOk) {
                    deletePartOnError = true
                    throw IOException(basicsErr ?: "Downloaded APK verification failed.")
                }

                val expectedSha = CatalogUtils.parseSha256Digest(chosenAsset.sha256)
                if (expectedSha.isNotEmpty()) {
                    val actualSha = computeSha256Hex(tempFile)
                    if (!CatalogUtils.verifySha256Match(actualSha, expectedSha)) {
                        deletePartOnError = true
                        throw IOException("APK checksum mismatch (SHA-256 verification failed). Tap Retry to download cleanly.")
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                partFile = null

                val cached = CachedApkInfo(
                    packageName = app.packageName,
                    tag = releaseTag,
                    assetName = safeFileName,
                    filePath = targetFile.absolutePath,
                    sizeBytes = targetFile.length(),
                    downloadedAtMillis = System.currentTimeMillis()
                )
                // Persist cached APK BEFORE opening installer so cancelling the installer keeps it ready!
                recordCachedApk(appContext, cached)

                mainHandler.post {
                    launchInstallIntent(
                        appContext = appContext,
                        packageName = app.packageName,
                        file = targetFile,
                        displayName = safeFileName,
                        cached = cached,
                        fallbackUrl = fallbackPage,
                        expectedCertSha256 = app.signingCertSha256,
                        onState = { st ->
                            globalStateListener?.invoke(app.packageName, st)
                            onState(st)
                        }
                    )
                }
            } catch (e: UnknownHostException) {
                if (!handle.cancelFlag.get()) {
                    emit(DownloadState.Failed("No internet connection. Check your network and retry.", fallbackPage))
                }
            } catch (e: SocketTimeoutException) {
                if (!handle.cancelFlag.get()) {
                    emit(DownloadState.Failed("Connection timed out. Tap Retry to resume.", fallbackPage))
                }
            } catch (e: Exception) {
                if (deletePartOnError) {
                    try { partFile?.delete() } catch (_: Exception) {}
                }
                if (handle.cancelFlag.get()) {
                    emit(DownloadState.Cancelled)
                } else {
                    emit(
                        DownloadState.Failed(
                            e.message ?: "Network error while downloading.",
                            fallbackUrl = fallbackPage
                        )
                    )
                }
            } finally {
                handle.connection?.disconnect()
                handle.connection = null
                activeDownloads.remove(app.packageName, handle)
            }
        }
    }

    private fun openFollowingRedirects(
        initialUrl: String,
        resumeOffset: Long,
        handle: ActiveDownload
    ): Pair<HttpURLConnection, Int> {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            if (handle.cancelFlag.get()) {
                throw IOException("Download cancelled.")
            }
            if (!CatalogUtils.isSafeHttpsUrl(currentUrl)) {
                throw IOException("Blocked non-HTTPS download URL.")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false // Handle manually so headers survive cross-origin hops
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", ACCEPT_APK)
                setRequestProperty("Accept-Encoding", "identity") // Avoid gzip hiding Content-Length
                if (resumeOffset > 0L) {
                    setRequestProperty("Range", "bytes=$resumeOffset-")
                }
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
            }
            handle.connection = conn
            val code = conn.responseCode
            if (CatalogUtils.isRedirectStatus(code)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                handle.connection = null
                val nextUrl = CatalogUtils.resolveHttpRedirect(currentUrl, location)
                    ?: throw IOException("Invalid or insecure redirect from server (HTTP $code).")
                currentUrl = nextUrl
                continue
            }
            return conn to code
        }
        throw IOException("Too many redirects while downloading APK.")
    }

    private fun buildHttpErrorMessage(code: Int, conn: HttpURLConnection): String {
        return when (code) {
            403, 429 -> {
                val waitSec = CatalogUtils.parseRetryAfterSeconds(
                    retryAfterHeader = conn.getHeaderField("Retry-After"),
                    resetEpochHeader = conn.getHeaderField("X-RateLimit-Reset"),
                    nowMillis = System.currentTimeMillis()
                )
                if (waitSec != null) {
                    "Rate limited (HTTP $code). Wait ~${waitSec}s and tap Retry."
                } else {
                    "Rate limited (HTTP $code). Please wait a minute and tap Retry."
                }
            }
            404 -> "APK asset not found on server (HTTP 404). Try refreshing release info."
            in 500..599 -> "Server error (HTTP $code). Tap Retry in a moment."
            else -> "Download failed (HTTP $code). Tap Retry."
        }
    }

    private fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                digest.update(buf, 0, n)
            }
        }
        val bytes = digest.digest()
        val chars = CharArray(bytes.size * 2)
        val hex = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }

    fun cancelDownload(context: Context, packageName: String) {
        val handle = activeDownloads[packageName]
        if (handle != null && handle.cancelFlag.compareAndSet(false, true)) {
            thread(name = "openfree-cancel-$packageName") {
                try { handle.connection?.disconnect() } catch (_: Exception) {}
            }
            mainHandler.post {
                globalStateListener?.invoke(packageName, DownloadState.Cancelled)
            }
        }
    }

    fun isDownloading(packageName: String): Boolean = activeDownloads.containsKey(packageName)

    fun downloadedApksSizeBytes(context: Context): Long {
        val dir = apkStorageDir(context)
        if (!dir.exists()) return 0L
        return dir.listFiles()?.filter { it.isFile && (it.name.endsWith(".apk", true) || it.name.endsWith(".part", true)) }
            ?.sumOf { it.length() } ?: 0L
    }

    fun clearDownloadedApks(context: Context): Int {
        val dir = apkStorageDir(context)
        var removed = 0
        if (dir.exists()) {
            dir.listFiles()?.filter { it.isFile && (it.name.endsWith(".apk", true) || it.name.endsWith(".part", true)) }?.forEach {
                if (it.delete()) removed++
            }
        }
        saveCachedApks(context, emptyMap())
        return removed
    }
}
