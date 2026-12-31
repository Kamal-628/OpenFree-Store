package com.openfree.store.data

import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object CatalogUtils {
    private val digitsRegex = Regex("\\d+")
    private val allWordRegex = Regex("(^|[^a-z0-9])all([^a-z0-9]|$)")
    private val x86OnlyRegex = Regex("(?<![a-z0-9])x86(?![_\\-]?64|[a-z0-9])")
    private val x64Regex = Regex("(?<![a-z0-9])(x86[_\\-]?64|amd64|x64)(?![a-z0-9])")
    private val arm64Regex = Regex("(?<![a-z0-9])(arm64[_\\-]?v8a?|arm64|aarch64)(?![a-z0-9])")
    private val arm32Regex = Regex("(?<![a-z0-9])(armeabi[_\\-]?v7a?|arm[_\\-]?v7a?|arm32v7|arm32)(?![a-z0-9])")
    private val apiHintRegex = Regex("(?:api|sdk|android)[-_ ]?(\\d{2})")
    private val repoSlugRegex = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")
    private val invalidFileCharsRegex = Regex("[^A-Za-z0-9._-]")
    private val markdownImageRegex = Regex("!\\[[^]]*]\\([^)]*\\)")
    private val markdownLinkRegex = Regex("\\[([^]]+)]\\([^)]*\\)")
    private val htmlCommentRegex = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val htmlTagRegex = Regex("<[^>]+>")
    private val multiBlankRegex = Regex("\\n{3,}")

    private val shortDateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

    /** Parse numeric version components safely using Long to prevent Int overflow on date-based tags. */
    fun versionParts(v: String): List<Long> =
        digitsRegex.findAll(v).mapNotNull { it.value.toLongOrNull() }.toList()

    /** Compare a GitHub release tag against an installed Android versionName. */
    fun isNewer(latest: String, installed: String): Boolean {
        val a = versionParts(latest)
        val b = versionParts(installed)
        if (a.isEmpty() || b.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0L }
            val y = b.getOrElse(i) { 0L }
            if (x != y) return x > y
        }
        return false
    }

    /** Detect which CPU ABIs are explicitly referenced by an APK filename. */
    fun detectAbis(fileName: String): Set<String> {
        val n = fileName.lowercase(Locale.ROOT)
        val found = linkedSetOf<String>()
        if (arm64Regex.containsMatchIn(n)) found += "arm64-v8a"
        if (arm32Regex.containsMatchIn(n)) found += "armeabi-v7a"
        if (x64Regex.containsMatchIn(n)) found += "x86_64"
        if (x86OnlyRegex.containsMatchIn(n)) found += "x86"
        return found
    }

    /**
     * Score an APK asset for the target device. Highest score is marked as Recommended:
     * exact primary CPU ABI first, then any supported ABI, then universal/architecture-agnostic,
     * while avoiding wrong-ABI, debug, pre-release, and incompatible-API builds.
     */
    fun apkScore(name: String, supportedAbis: List<String>, sdkInt: Int): Int {
        if (name.isBlank()) return -1000
        val n = name.lowercase(Locale.ROOT)
        val primaryAbi = supportedAbis.firstOrNull()
        val mentioned = detectAbis(n)
        var score = 0

        when {
            primaryAbi != null && primaryAbi in mentioned -> score += 100
            mentioned.any { it in supportedAbis } -> score += 60
            mentioned.isNotEmpty() -> score -= 80
            n.contains("universal") || n.contains("noarch") || n.contains("fat") || allWordRegex.containsMatchIn(n) -> score += 45
            else -> score += 30
        }

        if (n.contains("debug") || n.contains("unsigned") || n.contains("unaligned")) score -= 60
        if (
            n.contains("alpha") || n.contains("beta") || n.contains("-rc") || n.contains(".rc") ||
            n.contains("snapshot") || n.contains("nightly") || n.contains("canary") || n.contains("-dev")
        ) score -= 25

        if (n.contains("release") || n.contains("stable") || n.contains("final")) score += 10
        if (n.contains("foss") || n.contains("libre") || n.contains("fdroid")) score += 4
        if (n.contains("google-play") || n.contains("playstore")) score -= 5

        val apiHint = apiHintRegex.find(n)?.groupValues?.get(1)?.toIntOrNull()
        if (apiHint != null) {
            score += if (apiHint > sdkInt) -100 else 5
        }
        return score
    }

    /** Human-friendly label describing an APK's target architecture. */
    fun abiBadgeLabel(fileName: String): String {
        val abis = detectAbis(fileName)
        return when {
            abis.size > 1 -> "Multi-ABI"
            abis.singleOrNull() == "arm64-v8a" -> "arm64-v8a"
            abis.singleOrNull() == "armeabi-v7a" -> "armeabi-v7a"
            abis.singleOrNull() == "x86_64" -> "x86_64"
            abis.singleOrNull() == "x86" -> "x86"
            fileName.lowercase(Locale.ROOT).let {
                it.contains("universal") || it.contains("noarch") || allWordRegex.containsMatchIn(it)
            } -> "Universal"
            else -> "Universal / Standard"
        }
    }

    /** Strip path separators and unsafe characters from a remote asset filename. */
    fun sanitizeApkFileName(rawName: String?, fallbackName: String): String {
        val base = rawName?.substringAfterLast('/')?.substringAfterLast('\\').orEmpty()
        val cleaned = base.replace(invalidFileCharsRegex, "_").trim('_', '.')
        val candidate = if (cleaned.isNotBlank()) cleaned else {
            fallbackName.replace(invalidFileCharsRegex, "_").trim('_', '.').ifBlank { "app" }
        }
        val safe = candidate.replace("..", ".")
        return if (safe.lowercase(Locale.ROOT).endsWith(".apk")) safe else "$safe.apk"
    }

    /** Validate a GitHub repository slug in `owner/name` format. */
    fun validateRepoSlug(repo: String): Boolean = repoSlugRegex.matches(repo.trim())

    /** Format bytes into a concise human-readable file size. */
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    /** Format an ISO-8601 GitHub timestamp (e.g. 2026-12-30T10:15:00Z) cleanly. */
    fun formatShortDate(isoDate: String): String {
        if (isoDate.isBlank()) return ""
        return try {
            Instant.parse(isoDate).atZone(ZoneId.systemDefault()).format(shortDateFormatter)
        } catch (_: Exception) {
            isoDate.take(10)
        }
    }

    /** Format download counts compactly (e.g. 1.4k, 12.8k). */
    fun formatCount(count: Int): String = when {
        count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 1_000 -> String.format(Locale.US, "%.1fk", count / 1_000.0)
        else -> count.toString()
    }

    /** Clean common markdown noise for readable release notes previews. */
    fun stripMarkdownLite(body: String): String {
        if (body.isBlank()) return ""
        return body
            .replace(htmlCommentRegex, "")
            .replace(markdownImageRegex, "")
            .replace(markdownLinkRegex, "$1")
            .replace(htmlTagRegex, "")
            .lines()
            .joinToString("\n") { line ->
                line.trimStart().removePrefix("### ").removePrefix("## ").removePrefix("# ")
                    .replace("**", "")
                    .replace("`", "")
                    .trimEnd()
            }
            .replace(multiBlankRegex, "\n\n")
            .trim()
    }

    /** URL-encode query parameters using %20 for spaces. */
    fun encodeQueryParam(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}
