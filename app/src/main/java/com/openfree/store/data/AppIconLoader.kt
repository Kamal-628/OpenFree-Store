package com.openfree.store.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.openfree.store.R
import com.openfree.store.model.StoreApp
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Scroll-tuned multi-level app icon loader:
 * 1. Own launcher icon for OpenFree Store itself
 * 2. Installed app launcher icon via PackageManager (negative-cached so non-installed apps NEVER trigger Binder IPC on scroll)
 * 3. Memory LRU cache (16 MB bounded) decoded down to display resolution (<=160px)
 * 4. Disk cache with in-memory file index (zero redundant File.exists() calls on scroll)
 * 5. Cancellable network requests so off-screen rows flung past during fast scroll don't waste bandwidth or decode CPU
 */
object AppIconLoader {
    private const val DISK_CACHE_DIR = "app_icons"
    private const val MAX_MEM_BYTES = 16 * 1024 * 1024 // 16 MB (~160px ARGB_8888 = ~100 KB each => ~160+ icons hot in RAM)
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000
    private const val MIN_VALID_IMAGE_BYTES = 100
    private const val MAX_ICON_PX = 160 // Crisp for 54dp at 3x density (162px) without decoding 512px-1024px bitmaps

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEM_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1024)
    }
    private val failedUrls = ConcurrentHashMap.newKeySet<String>()
    private val notInstalledPackages = ConcurrentHashMap.newKeySet<String>()
    private val diskKeyIndex = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var diskIndexInitialized = false
    private val keyCache = ConcurrentHashMap<String, String>()
    private val inFlightCallbacks = ConcurrentHashMap<String, MutableList<Pair<AtomicBoolean, (Bitmap?) -> Unit>>>()
    private val executor = Executors.newFixedThreadPool(4)

    /** Fast deterministic 64-bit hex filename hash (avoids MessageDigest + String.format allocations per scroll). */
    private fun hashKey(value: String): String = keyCache.getOrPut(value) {
        var h1 = -0x340d631b7bdddcdbL
        var h2 = 0x100000001b3L
        for (i in value.indices) {
            val c = value[i].code.toLong()
            h1 = (h1 xor c) * 0x100000001b3L
            h2 = (h2 xor (c * 31L + i)) * -0x340d631b7bdddcdbL
        }
        java.lang.Long.toHexString(h1) + java.lang.Long.toHexString(h2)
    }

    private fun cacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, DISK_CACHE_DIR).apply { if (!exists()) mkdirs() }

    private fun ensureDiskIndex(context: Context) {
        if (diskIndexInitialized) return
        synchronized(diskKeyIndex) {
            if (diskIndexInitialized) return
            try {
                val dir = cacheDir(context)
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.length() >= MIN_VALID_IMAGE_BYTES && f.name.endsWith(".img")) {
                        diskKeyIndex.add(f.name.removeSuffix(".img"))
                    }
                }
            } catch (_: Exception) {
                // Non-fatal
            }
            diskIndexInitialized = true
        }
    }

    /** Seed the set of known non-installed packages after background package scan to eliminate scroll-time IPC. */
    fun setInstalledPackages(installed: Set<String>, catalogPackages: List<String>) {
        notInstalledPackages.clear()
        catalogPackages.forEach { pkg ->
            if (pkg !in installed) notInstalledPackages.add(pkg)
        }
    }

    private fun drawableToSafeBitmap(drawable: Drawable, targetPx: Int): Bitmap? {
        val size = targetPx.coerceIn(48, MAX_ICON_PX)
        return try {
            if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
                val bmp = drawable.bitmap
                if (bmp.width > 0 && bmp.height > 0) {
                    return if (bmp.width > size || bmp.height > size) {
                        Bitmap.createScaledBitmap(bmp, size, size, true)
                    } else {
                        bmp
                    }
                }
            }
            val w = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth.coerceAtMost(size) else size
            val h = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight.coerceAtMost(size) else size
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    /** Synchronously read an already-cached icon (self, installed, or memory LRU cache). Never touches disk or network. */
    fun getCachedBitmap(context: Context, app: StoreApp, sizePx: Int = MAX_ICON_PX): Bitmap? {
        val clampedPx = sizePx.coerceIn(48, MAX_ICON_PX)
        // 1. Self launcher icon
        if (app.packageName == context.packageName) {
            val selfKey = "self:${app.packageName}"
            memoryCache.get(selfKey)?.let { return it }
            val selfBmp = try {
                context.getDrawable(R.mipmap.ic_launcher)?.let { drawableToSafeBitmap(it, clampedPx) }
            } catch (_: Exception) {
                null
            }
            if (selfBmp != null) memoryCache.put(selfKey, selfBmp)
            return selfBmp
        }

        // 2. Installed launcher icon (skipped instantaneously if known NOT installed!)
        if (app.packageName !in notInstalledPackages) {
            val installedKey = "installed:${app.packageName}"
            memoryCache.get(installedKey)?.let { return it }
            try {
                val d = context.packageManager.getApplicationIcon(app.packageName)
                val bmp = drawableToSafeBitmap(d, clampedPx)
                if (bmp != null) {
                    memoryCache.put(installedKey, bmp)
                    return bmp
                }
            } catch (_: Exception) {
                notInstalledPackages.add(app.packageName)
            }
        }

        // 3. Memory cache lookup (zero allocation path)
        val primary = app.iconUrl
        if (primary.isNotEmpty()) {
            memoryCache.get(primary)?.let { return it }
        }
        val avatar = app.avatarUrl
        if (avatar.isNotEmpty()) {
            memoryCache.get(avatar)?.let { return it }
        }
        return null
    }

    private fun candidateUrls(app: StoreApp): List<String> = buildList(2) {
        val primary = app.iconUrl.trim()
        if (primary.startsWith("https://", ignoreCase = true)) add(primary)
        val avatar = app.avatarUrl.trim()
        if (avatar.startsWith("https://", ignoreCase = true) && avatar != primary) {
            add(avatar)
        } else if (isEmpty() && app.isGithubHostedRepo) {
            val owner = app.repo.substringBefore('/').trim()
            if (owner.isNotBlank()) add("https://github.com/$owner.png?size=160")
        }
    }

    /** Load icon asynchronously with cancellation token so fast-scrolling off-screen rows skip unnecessary work. */
    fun loadRemoteIconAsync(
        context: Context,
        app: StoreApp,
        cancelled: AtomicBoolean = AtomicBoolean(false),
        onLoaded: (Bitmap?) -> Unit
    ) {
        val appContext = context.applicationContext
        val urls = candidateUrls(app)
        if (urls.isEmpty() || cancelled.get()) {
            onLoaded(null)
            return
        }
        val key = urls.first()
        var shouldStart = false
        synchronized(inFlightCallbacks) {
            val existing = inFlightCallbacks[key]
            if (existing != null) {
                existing.add(cancelled to onLoaded)
            } else {
                inFlightCallbacks[key] = mutableListOf(cancelled to onLoaded)
                shouldStart = true
            }
        }
        if (!shouldStart) return

        executor.execute {
            ensureDiskIndex(appContext)
            // Skip work immediately if every subscriber already scrolled off-screen
            val stillWanted = synchronized(inFlightCallbacks) {
                inFlightCallbacks[key]?.any { !it.first.get() } ?: false
            }
            if (!stillWanted) {
                synchronized(inFlightCallbacks) { inFlightCallbacks.remove(key) }
                return@execute
            }

            var resolved: Bitmap? = null
            for (url in urls) {
                val cached = memoryCache.get(url)
                if (cached != null) {
                    resolved = cached
                    break
                }
                val hKey = hashKey(url)
                if (hKey in diskKeyIndex) {
                    val diskBmp = readFromDisk(appContext, hKey)
                    if (diskBmp != null) {
                        memoryCache.put(url, diskBmp)
                        resolved = diskBmp
                        break
                    } else {
                        diskKeyIndex.remove(hKey)
                    }
                }
                if (url in failedUrls) continue
                val fetched = downloadAndCache(appContext, url, hKey)
                if (fetched != null) {
                    memoryCache.put(url, fetched)
                    resolved = fetched
                    break
                } else {
                    failedUrls.add(url)
                }
            }
            val callbacks = synchronized(inFlightCallbacks) {
                inFlightCallbacks.remove(key) ?: emptyList()
            }
            callbacks.forEach { (isCancelled, cb) ->
                if (!isCancelled.get()) cb(resolved)
            }
        }
    }

    private const val MAX_ICON_BYTES = 2 * 1024 * 1024 // 2 MB cap to prevent OOM

    private fun readBoundedBytes(input: java.io.InputStream, maxBytes: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n == -1) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun readFromDisk(context: Context, hKey: String): Bitmap? {
        return try {
            val file = File(cacheDir(context), "$hKey.img")
            if (!file.exists() || file.length() < MIN_VALID_IMAGE_BYTES || file.length() > MAX_ICON_BYTES) return null
            val bytes = file.inputStream().use { readBoundedBytes(it, MAX_ICON_BYTES) } ?: return null
            decodeDownsampled(bytes, MAX_ICON_PX)
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            memoryCache.evictAll()
            null
        }
    }

    private fun downloadAndCache(context: Context, urlString: String, hKey: String): Bitmap? {
        var currentUrl = urlString
        var redirects = 0
        while (redirects <= 4) {
            if (!currentUrl.startsWith("https://", ignoreCase = true)) return null
            val conn = try {
                (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "OpenFree-Store/1.5.0 (Android)")
                    setRequestProperty("Accept", "image/png,image/webp,image/jpeg,image/*;q=0.8")
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                }
            } catch (_: Exception) {
                return null
            }
            try {
                val code = conn.responseCode
                if (CatalogUtils.isRedirectStatus(code)) {
                    val loc = conn.getHeaderField("Location")
                    currentUrl = CatalogUtils.resolveHttpRedirect(currentUrl, loc) ?: return null
                    redirects++
                    continue
                }
                if (code !in 200..299) return null
                val contentType = conn.contentType?.lowercase().orEmpty()
                if (contentType.isNotBlank() && !contentType.startsWith("image/")) return null
                if (conn.contentLengthLong > MAX_ICON_BYTES) return null
                val bytes = conn.inputStream.use { readBoundedBytes(it, MAX_ICON_BYTES) } ?: return null
                if (bytes.size < MIN_VALID_IMAGE_BYTES) return null
                val bitmap = decodeDownsampled(bytes, MAX_ICON_PX) ?: return null
                try {
                    val file = File(cacheDir(context), "$hKey.img")
                    file.writeBytes(bytes)
                    diskKeyIndex.add(hKey)
                } catch (_: Exception) {
                    // Non-fatal: still return decoded bitmap from memory
                }
                return bitmap
            } catch (_: Exception) {
                return null
            } catch (_: OutOfMemoryError) {
                memoryCache.evictAll()
                return null
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    private fun decodeDownsampled(bytes: ByteArray, targetPx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            if (raw.width > targetPx || raw.height > targetPx) {
                val scale = targetPx.toFloat() / maxOf(raw.width, raw.height).toFloat()
                val nw = (raw.width * scale).toInt().coerceAtLeast(1)
                val nh = (raw.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(raw, nw, nh, true)
                if (scaled !== raw) raw.recycle()
                scaled
            } else {
                raw
            }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            memoryCache.evictAll()
            null
        }
    }

    fun clearMemoryCache() {
        memoryCache.evictAll()
        failedUrls.clear()
        // Keep notInstalledPackages negative cache intact to avoid synchronous Binder IPC storm on recompose
    }

    fun diskCacheSizeBytes(context: Context): Long {
        val dir = File(context.applicationContext.cacheDir, DISK_CACHE_DIR)
        if (!dir.exists()) return 0L
        return dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
    }

    fun clearDiskCache(context: Context): Int {
        clearMemoryCache()
        diskKeyIndex.clear()
        val dir = File(context.applicationContext.cacheDir, DISK_CACHE_DIR)
        if (!dir.exists()) return 0
        var count = 0
        dir.listFiles()?.filter { it.isFile }?.forEach { if (it.delete()) count++ }
        return count
    }
}
