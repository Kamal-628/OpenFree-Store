package com.openfree.store.data

import com.openfree.store.model.CuratedCollection
import com.openfree.store.model.ReleaseInfo
import com.openfree.store.model.RepoHealth
import com.openfree.store.model.SubmissionCheckItem
import com.openfree.store.model.UpdateHistoryEntry
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object CatalogUtils {
    private const val MAX_HISTORY_ENTRIES = 25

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

    /** Curated themed collections referencing real entries from `assets/catalog.json`. */
    val curatedCollections: List<CuratedCollection> = listOf(
        CuratedCollection(
            id = "privacy",
            title = "Privacy Starter Pack",
            subtitle = "Encrypted chat, passwords, 2FA, VPNs & offline maps",
            colorStartHex = "#4B2CC9",
            colorEndHex = "#1A5F7A",
            packageNames = listOf(
                "org.thoughtcrime.securesms",
                "com.x8bit.bitwarden",
                "com.beemdevelopment.aegis",
                "ch.protonvpn.android",
                "net.mullvad.mullvadvpn",
                "app.organicmaps"
            )
        ),
        CuratedCollection(
            id = "media",
            title = "Ad-Free Media",
            subtitle = "Video, podcasts, downloads & universal playback",
            colorStartHex = "#B71C1C",
            colorEndHex = "#D84315",
            packageNames = listOf(
                "org.schabi.newpipe",
                "com.github.libretube",
                "de.danoeh.antennapod",
                "com.junkfood.seal",
                "org.videolan.vlc"
            )
        ),
        CuratedCollection(
            id = "sync",
            title = "Sync & Share",
            subtitle = "Local file sharing, desktop bridge, photos & notes",
            colorStartHex = "#00796B",
            colorEndHex = "#0277BD",
            packageNames = listOf(
                "org.localsend.localsend_app",
                "org.kde.kdeconnect_tp",
                "app.alextran.immich",
                "net.cozic.joplin",
                "com.standardnotes"
            )
        ),
        CuratedCollection(
            id = "power",
            title = "Power User Toolkit",
            subtitle = "Direct updaters, alt clients, vaults & email",
            colorStartHex = "#5E35B1",
            colorEndHex = "#00838F",
            packageNames = listOf(
                "dev.imranr.obtainium",
                "com.aurora.store",
                "net.thunderbird.android",
                "com.kunzisoft.keepass.free",
                "im.vector.app"
            )
        )
    )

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

    /** Short explanation for why the recommended build matches this device. */
    fun recommendationReason(fileName: String, primaryAbi: String): String {
        val abis = detectAbis(fileName)
        return when {
            primaryAbi in abis -> "Exact match for your $primaryAbi CPU"
            abis.isNotEmpty() -> "Compatible ABI build (${abis.joinToString()})"
            fileName.lowercase(Locale.ROOT).let {
                it.contains("universal") || it.contains("noarch") || allWordRegex.containsMatchIn(it)
            } -> "Universal APK compatible with all devices"
            else -> "Standard release APK for this repository"
        }
    }

    /** Evaluate real repository verification checks mirroring `scripts/verify_sources.py`. */
    fun evaluateSubmissionChecks(
        health: RepoHealth,
        release: ReleaseInfo?,
        releaseError: String? = null
    ): List<SubmissionCheckItem> {
        val publicCheck = SubmissionCheckItem(
            label = "Public repository",
            passed = !health.isPrivate,
            detail = if (!health.isPrivate) "github.com/${health.fullName}" else "Repository is private"
        )
        val activeCheck = SubmissionCheckItem(
            label = "Active (not archived)",
            passed = !health.isArchived,
            detail = if (!health.isArchived) {
                val age = formatRelativeAge(health.pushedAt)
                if (age.isNotBlank()) "Last updated $age" else "Repository is active"
            } else {
                "Repository is archived and read-only"
            }
        )
        val lic = health.licenseSpdx?.takeIf { it.isNotBlank() }
        val licenseCheck = SubmissionCheckItem(
            label = "License reported",
            passed = lic != null,
            detail = when (lic) {
                null -> "No LICENSE file detected by GitHub"
                "NOASSERTION" -> "Custom / multi-license detected (manual review)"
                else -> lic
            }
        )
        val recAsset = release?.recommendedAsset
        val apkCheck = SubmissionCheckItem(
            label = "APK in latest release",
            passed = recAsset != null,
            detail = when {
                recAsset != null -> "${release.tag}: ${recAsset.name} (${formatBytes(recAsset.sizeBytes)})"
                !releaseError.isNullOrBlank() -> releaseError
                release != null -> "Release ${release.tag} has no .apk asset"
                else -> "No published release with APK found"
            }
        )
        return listOf(publicCheck, activeCheck, licenseCheck, apkCheck)
    }

    /** Generate a properly escaped single-line catalog.json entry for PR submissions. */
    fun buildCatalogJsonEntry(
        name: String,
        packageName: String,
        repo: String,
        category: String,
        description: String,
        license: String,
        colorHex: String = "#7C4DFF"
    ): String {
        val obj = JSONObject()
            .put("name", name.trim())
            .put("packageName", packageName.trim().ifBlank { "com.example.app" })
            .put("repo", repo.trim())
            .put("category", category.trim())
            .put("description", description.trim())
            .put("license", license.trim().ifBlank { "Open source" })
            .put("featured", false)
            .put("color", colorHex.trim())
        return obj.toString()
    }

    /** Serialize update history entries into JSON (capped at MAX_HISTORY_ENTRIES). */
    fun serializeUpdateHistory(entries: List<UpdateHistoryEntry>): String {
        val arr = JSONArray()
        entries.take(MAX_HISTORY_ENTRIES).forEach { entry ->
            val obj = JSONObject()
                .put("timestampMillis", entry.timestampMillis)
                .put("checkedCount", entry.checkedCount)
                .put("updatesFound", entry.updatesFound)
                .put("failedCount", entry.failedCount)
                .put("summary", entry.summary)
                .put("updatedApps", JSONArray(entry.updatedApps))
            arr.put(obj)
        }
        return arr.toString()
    }

    /** Parse update history entries safely from stored JSON. */
    fun parseUpdateHistory(raw: String?): List<UpdateHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val appsArr = obj.optJSONArray("updatedApps") ?: JSONArray()
                val updatedApps = (0 until appsArr.length()).mapNotNull { j ->
                    appsArr.optString(j).takeIf { it.isNotBlank() }
                }
                UpdateHistoryEntry(
                    timestampMillis = obj.optLong("timestampMillis", 0L),
                    checkedCount = obj.optInt("checkedCount", 0),
                    updatesFound = obj.optInt("updatesFound", 0),
                    failedCount = obj.optInt("failedCount", 0),
                    summary = obj.optString("summary", ""),
                    updatedApps = updatedApps
                )
            }.take(MAX_HISTORY_ENTRIES)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Normalize a GitHub URL or slug into `owner/repo` format. */
    fun normalizeRepoInput(input: String): String =
        input.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .removeSuffix(".git")
            .trimEnd('/')

    /** Extract the host domain from a download URL for transparent source display. */
    fun extractDownloadHost(url: String): String = try {
        URI(url).host?.removePrefix("www.") ?: "github.com"
    } catch (_: Exception) {
        "github.com"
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

    /** Format an ISO-8601 timestamp as a compact relative age (e.g. "3d ago"). */
    fun formatRelativeAge(isoDate: String, nowMillis: Long = System.currentTimeMillis()): String {
        if (isoDate.isBlank()) return ""
        return try {
            val instant = Instant.parse(isoDate)
            val now = Instant.ofEpochMilli(nowMillis)
            val days = Duration.between(instant, now).toDays().coerceAtLeast(0)
            when {
                days == 0L -> "today"
                days == 1L -> "1d ago"
                days < 30L -> "${days}d ago"
                days < 365L -> "${days / 30}mo ago"
                else -> "${days / 365}y ago"
            }
        } catch (_: Exception) {
            isoDate.take(10)
        }
    }

    /** Format download/star counts compactly (e.g. 1.4k, 12.8k). */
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
