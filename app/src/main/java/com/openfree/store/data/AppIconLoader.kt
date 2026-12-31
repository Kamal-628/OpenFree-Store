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
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Multi-level app icon loader with bounded LRU memory cache + persistent disk cache:
 * 1. Own launcher icon for OpenFree Store itself
 * 2. Installed app launcher icon via PackageManager (safe intrinsic-dimension handling)
 * 3. Verified remote app icon (`iconUrl` from catalog.json)
 * 4. Verified GitHub owner avatar fallback (`avatarUrl` or github.com/<owner>.png)
 * 5. Returns null so UI draws the polished monogram tile (never blank or broken)
 */
object AppIconLoader {
    private const val DISK_CACHE_DIR = "app_icons"
    private const val MAX_MEM_BYTES = 20 * 1024 * 1024 // 20 MB bounded cache scales cleanly to 1,000+ apps
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 12_000
    private const val MIN_VALID_IMAGE_BYTES = 100
    private const val MAX_ICON_PX = 256

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEM_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1024)
    }
    private val failedUrls = ConcurrentHashMap.newKeySet<String>()
    private val inFlightCallbacks = ConcurrentHashMap<String, MutableList<(Bitmap?) -> Unit>>()
    private val executor = Executors.newFixedThreadPool(6)

    private fun hashKey(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    private fun cacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, DISK_CACHE_DIR).apply { if (!exists()) mkdirs() }

    private fun drawableToSafeBitmap(drawable: Drawable, targetPx: Int): Bitmap? {
        val size = targetPx.coerceIn(48, MAX_ICON_PX)
        return try {
            if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
                val bmp = drawable.bitmap
                if (bmp.width > 0 && bmp.height > 0) {
                    return if (bmp.width > size * 2 || bmp.height > size * 2) {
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

    /** Synchronously read an already-cached icon (self, installed, or memory cache). */
    fun getCachedBitmap(context: Context, app: StoreApp, sizePx: Int = 144): Bitmap? {
        // 1. Self launcher icon
        if (app.packageName == context.packageName) {
            val selfKey = "self:${app.packageName}"
            memoryCache.get(selfKey)?.let { return it }
            val selfBmp = try {
                context.getDrawable(R.mipmap.ic_launcher)?.let { drawableToSafeBitmap(it, sizePx) }
            } catch (_: Exception) {
                null
            }
            if (selfBmp != null) memoryCache.put(selfKey, selfBmp)
            return selfBmp
        }

        // 2. Installed launcher icon (checked safely via PackageManager)
        val installedKey = "installed:${app.packageName}"
        memoryCache.get(installedKey)?.let { return it }
        try {
            val d = context.packageManager.getApplicationIcon(app.packageName)
            val bmp = drawableToSafeBitmap(d, sizePx)
            if (bmp != null) {
                memoryCache.put(installedKey, bmp)
                return bmp
            }
        } catch (_: Exception) {
            // App not installed; continue to remote icon cache
        }

        // 3. Memory cache for primary or avatar remote URL
        candidateUrls(app).forEach { url ->
            memoryCache.get(url)?.let { return it }
        }
        return null
    }

    private fun candidateUrls(app: StoreApp): List<String> = buildList {
        val primary = app.iconUrl.trim()
        if (primary.startsWith("https://") || primary.startsWith("http://")) add(primary)
        val avatar = app.avatarUrl.trim()
        if ((avatar.startsWith("https://") || avatar.startsWith("http://")) && avatar != primary) {
            add(avatar)
        } else {
            val owner = app.repo.substringBefore('/').trim()
            if (owner.isNotBlank()) {
                val ghFallback = "https://github.com/$owner.png?size=160"
                if (ghFallback != primary) add(ghFallback)
            }
        }
    }

    /** Load icon asynchronously (disk cache -> network with redirects, dedup & fallback chain). */
    fun loadRemoteIconAsync(
        context: Context,
        app: StoreApp,
        onLoaded: (Bitmap?) -> Unit
    ) {
        val appContext = context.applicationContext
        val urls = candidateUrls(app)
        if (urls.isEmpty()) {
            onLoaded(null)
            return
        }
        val key = urls.first()
        var shouldStart = false
        synchronized(inFlightCallbacks) {
            val existing = inFlightCallbacks[key]
            if (existing != null) {
                existing.add(onLoaded)
            } else {
                inFlightCallbacks[key] = mutableListOf(onLoaded)
                shouldStart = true
            }
        }
        if (!shouldStart) return

        executor.execute {
            var resolved: Bitmap? = null
            for (url in urls) {
                val cached = memoryCache.get(url)
                if (cached != null) {
                    resolved = cached
                    break
                }
                val diskBmp = readFromDisk(appContext, url)
                if (diskBmp != null) {
                    memoryCache.put(url, diskBmp)
                    resolved = diskBmp
                    break
                }
                if (url in failedUrls) continue
                val fetched = downloadAndCache(appContext, url)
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
            callbacks.forEach { cb -> cb(resolved) }
        }
    }

    private fun readFromDisk(context: Context, url: String): Bitmap? {
        return try {
            val file = File(cacheDir(context), "${hashKey(url)}.img")
            if (!file.exists() || file.length() < MIN_VALID_IMAGE_BYTES) return null
            decodeDownsampled(file.readBytes())
        } catch (_: Exception) {
            null
        }
    }

    private fun downloadAndCache(context: Context, urlString: String): Bitmap? {
        var currentUrl = urlString
        var redirects = 0
        while (redirects <= 4) {
            val conn = try {
                (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "OpenFree-Store/1.4 (Android)")
                    setRequestProperty("Accept", "image/png,image/webp,image/jpeg,image/*;q=0.8")
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                }
            } catch (_: Exception) {
                return null
            }
            try {
                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location") ?: return null
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) return null
                val contentType = conn.contentType?.lowercase().orEmpty()
                if (contentType.isNotBlank() && !contentType.startsWith("image/")) return null
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.size < MIN_VALID_IMAGE_BYTES) return null
                val bitmap = decodeDownsampled(bytes) ?: return null
                try {
                    val file = File(cacheDir(context), "${hashKey(urlString)}.img")
                    file.writeBytes(bytes)
                } catch (_: Exception) {
                    // Non-fatal: still return decoded bitmap from memory
                }
                return bitmap
            } catch (_: Exception) {
                return null
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    private fun decodeDownsampled(bytes: ByteArray): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > MAX_ICON_PX * 2 || bounds.outHeight / sample > MAX_ICON_PX * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Exception) {
            null
        }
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
        val dir = File(context.applicationContext.cacheDir, DISK_CACHE_DIR)
        if (!dir.exists()) return 0
        var count = 0
        dir.listFiles()?.filter { it.isFile }?.forEach { if (it.delete()) count++ }
        return count
    }
}
