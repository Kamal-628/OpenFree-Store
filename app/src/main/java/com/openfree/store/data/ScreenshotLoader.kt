package com.openfree.store.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dedicated lazy-loaded screenshot fetcher & bounded cache (used ONLY on DetailScreen, never list rows).
 * - Separate 12 MB LRU memory cache so browsing galleries never evicts list app icons.
 * - Separate 50 MB bounded disk cache with oldest-file pruning.
 * - Strict HTTPS-only + manual HTTPS-only redirects + 4 MB read cap + OOM guards.
 * - Downsamples to target display width/height (e.g. 720px carousel, 1280px fullscreen).
 */
object ScreenshotLoader {
    private const val DISK_CACHE_DIR = "app_screenshots"
    private const val MAX_MEM_BYTES = 12 * 1024 * 1024 // 12 MB
    private const val MAX_DISK_BYTES = 50L * 1024 * 1024 // 50 MB
    private const val MAX_DOWNLOAD_BYTES = 4 * 1024 * 1024 // 4 MB cap per screenshot
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MIN_VALID_IMAGE_BYTES = 256
    const val PREVIEW_MAX_PX = 720
    const val FULLSCREEN_MAX_PX = 1280

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEM_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1024)
    }
    private val failedUrls = ConcurrentHashMap.newKeySet<String>()
    private val diskKeyIndex = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var diskIndexInitialized = false
    private val inFlight = ConcurrentHashMap<String, MutableList<Pair<AtomicBoolean, (Bitmap?) -> Unit>>>()
    private val executor = Executors.newFixedThreadPool(3)

    private fun hashKey(value: String): String {
        var h1 = -0x340d631b7bdddcdbL
        var h2 = 0x100000001b3L
        for (i in value.indices) {
            val c = value[i].code.toLong()
            h1 = (h1 xor c) * 0x100000001b3L
            h2 = (h2 xor (c * 31L + i)) * -0x340d631b7bdddcdbL
        }
        return java.lang.Long.toHexString(h1) + java.lang.Long.toHexString(h2)
    }

    private fun cacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, DISK_CACHE_DIR).apply { if (!exists()) mkdirs() }

    private fun ensureDiskIndex(context: Context) {
        if (diskIndexInitialized) return
        synchronized(diskKeyIndex) {
            if (diskIndexInitialized) return
            try {
                cacheDir(context).listFiles()?.forEach { f ->
                    if (f.isFile && f.length() >= MIN_VALID_IMAGE_BYTES && f.name.endsWith(".img")) {
                        diskKeyIndex.add(f.name.removeSuffix(".img"))
                    }
                }
            } catch (_: Exception) {}
            diskIndexInitialized = true
        }
    }

    private fun pruneDiskCacheIfNeeded(context: Context) {
        try {
            val dir = cacheDir(context)
            val files = dir.listFiles()?.filter { it.isFile } ?: return
            var total = files.sumOf { it.length() }
            if (total <= MAX_DISK_BYTES) return
            val sorted = files.sortedBy { it.lastModified() }
            for (f in sorted) {
                if (total <= (MAX_DISK_BYTES * 0.8).toLong()) break
                val len = f.length()
                if (f.delete()) {
                    total -= len
                    diskKeyIndex.remove(f.name.removeSuffix(".img"))
                }
            }
        } catch (_: Exception) {}
    }

    private fun memKey(url: String, maxPx: Int): String = "$url#$maxPx"

    fun getCachedBitmap(url: String, maxPx: Int = PREVIEW_MAX_PX): Bitmap? =
        if (url.isBlank()) null else memoryCache.get(memKey(url, maxPx))

    fun loadScreenshotAsync(
        context: Context,
        url: String,
        maxPx: Int = PREVIEW_MAX_PX,
        cancelled: AtomicBoolean = AtomicBoolean(false),
        onLoaded: (Bitmap?) -> Unit
    ) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("https://", ignoreCase = true) || cancelled.get()) {
            onLoaded(null)
            return
        }
        val mKey = memKey(cleanUrl, maxPx)
        memoryCache.get(mKey)?.let {
            onLoaded(it)
            return
        }
        if (cleanUrl in failedUrls) {
            onLoaded(null)
            return
        }
        var shouldStart = false
        synchronized(inFlight) {
            val list = inFlight[mKey]
            if (list != null) {
                list.add(cancelled to onLoaded)
            } else {
                inFlight[mKey] = mutableListOf(cancelled to onLoaded)
                shouldStart = true
            }
        }
        if (!shouldStart) return

        val appContext = context.applicationContext
        executor.execute {
            ensureDiskIndex(appContext)
            val stillWanted = synchronized(inFlight) {
                inFlight[mKey]?.any { !it.first.get() } ?: false
            }
            if (!stillWanted) {
                synchronized(inFlight) { inFlight.remove(mKey) }
                return@execute
            }

            val hKey = hashKey(cleanUrl)
            var resolved: Bitmap? = null
            if (hKey in diskKeyIndex) {
                resolved = readFromDisk(appContext, hKey, maxPx)
                if (resolved == null) diskKeyIndex.remove(hKey)
            }
            if (resolved == null && cleanUrl !in failedUrls) {
                val bytes = downloadBytes(cleanUrl)
                if (bytes != null) {
                    resolved = decodeDownsampled(bytes, maxPx)
                    if (resolved != null) {
                        try {
                            val file = File(cacheDir(appContext), "$hKey.img")
                            file.writeBytes(bytes)
                            diskKeyIndex.add(hKey)
                            pruneDiskCacheIfNeeded(appContext)
                        } catch (_: Exception) {}
                    } else {
                        failedUrls.add(cleanUrl)
                    }
                } else {
                    failedUrls.add(cleanUrl)
                }
            }
            if (resolved != null) memoryCache.put(mKey, resolved)

            val callbacks = synchronized(inFlight) { inFlight.remove(mKey) ?: emptyList() }
            callbacks.forEach { (isCancelled, cb) ->
                if (!isCancelled.get()) cb(resolved)
            }
        }
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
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

    private fun readFromDisk(context: Context, hKey: String, maxPx: Int): Bitmap? = try {
        val file = File(cacheDir(context), "$hKey.img")
        if (!file.exists() || file.length() < MIN_VALID_IMAGE_BYTES || file.length() > MAX_DOWNLOAD_BYTES) null
        else {
            val bytes = file.inputStream().use { readBoundedBytes(it, MAX_DOWNLOAD_BYTES) }
            if (bytes != null) decodeDownsampled(bytes, maxPx) else null
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        memoryCache.evictAll()
        null
    }

    private fun downloadBytes(urlString: String): ByteArray? {
        var currentUrl = urlString
        for (hop in 0..4) {
            if (!currentUrl.startsWith("https://", ignoreCase = true)) return null
            val conn = try {
                (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "OpenFree-Store/1.5.0 (Android)")
                    setRequestProperty("Accept", "image/webp,image/jpeg,image/png,image/*;q=0.8")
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
                    continue
                }
                if (code !in 200..299) return null
                val ct = conn.contentType?.lowercase().orEmpty()
                if (ct.isNotBlank() && !ct.startsWith("image/")) return null
                if (conn.contentLengthLong > MAX_DOWNLOAD_BYTES) return null
                val bytes = conn.inputStream.use { readBoundedBytes(it, MAX_DOWNLOAD_BYTES) } ?: return null
                return if (bytes.size >= MIN_VALID_IMAGE_BYTES) bytes else null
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

    private fun decodeDownsampled(bytes: ByteArray, maxPx: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null
        else {
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxPx || bounds.outHeight / (sample * 2) >= maxPx) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            val longest = maxOf(raw.width, raw.height)
            if (longest > maxPx) {
                val scale = maxPx.toFloat() / longest.toFloat()
                val nw = (raw.width * scale).toInt().coerceAtLeast(1)
                val nh = (raw.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(raw, nw, nh, true)
                if (scaled !== raw) raw.recycle()
                scaled
            } else {
                raw
            }
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        memoryCache.evictAll()
        null
    }

    fun clearMemoryCache() {
        memoryCache.evictAll()
        failedUrls.clear()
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
