package com.openfree.store.data

import com.openfree.store.model.AppSort
import com.openfree.store.model.CachedApkInfo
import com.openfree.store.model.CuratedCollection
import com.openfree.store.model.DownloadState
import com.openfree.store.model.InstallActionMode
import com.openfree.store.model.ReleaseInfo
import com.openfree.store.model.RepoHealth
import com.openfree.store.model.SelfUpdateDecision
import com.openfree.store.model.ShizukuMode
import com.openfree.store.model.StoreApp
import com.openfree.store.model.SubmissionCheckItem
import com.openfree.store.model.ThemeMode
import com.openfree.store.model.UpdateHistoryEntry
import com.openfree.store.model.UserBackupData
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
    const val MAX_CATALOG_APPS = 10_000
    const val MAX_CATALOG_STRING_CHARS = 8_192
    const val MAX_CATALOG_NAME_CHARS = 160
    const val MAX_CATALOG_DESCRIPTION_CHARS = 4_000
    const val MAX_CATALOG_URL_CHARS = 2_048
    private const val MAX_CATALOG_BYTES = 16L * 1024 * 1024

    private val digitsRegex = Regex("\\d+")
    private val packageNameRegex = Regex("^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+$")
    private val ipLikeHostnameRegex = Regex("(?i)^(?:0x[0-9a-f]+|[0-9]+)(?:\\.(?:0x[0-9a-f]+|[0-9]+))*$")
    private const val VERIFIED_IDN_REPOSITORY_HOST = "git.fabian.xn--laptre-kxa.eu"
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
            id = "by-kamal",
            title = "Built by Kamal",
            subtitle = "OpenFree Store, VAULTX & Mitra by Kamal-628",
            colorStartHex = "#7C4DFF",
            colorEndHex = "#00C2A8",
            packageNames = listOf(
                "com.openfree.store",
                "com.vaultx.app",
                "com.midoreigh.mitra"
            )
        ),
        CuratedCollection(
            id = "privacy",
            title = "Privacy Starter Pack",
            subtitle = "Encrypted chat, firewalls, passwords, 2FA & VPNs",
            colorStartHex = "#4B2CC9",
            colorEndHex = "#1A5F7A",
            packageNames = listOf(
                "org.thoughtcrime.securesms",
                "chat.simplex.app",
                "com.x8bit.bitwarden",
                "com.beemdevelopment.aegis",
                "com.celzero.bravedns",
                "ch.protonvpn.android",
                "net.mullvad.mullvadvpn",
                "de.seemoo.at_tracking_detection"
            )
        ),
        CuratedCollection(
            id = "media",
            title = "Media & Audio",
            subtitle = "Video, music, podcasts, Jellyfin & downloads",
            colorStartHex = "#B71C1C",
            colorEndHex = "#D84315",
            packageNames = listOf(
                "org.schabi.newpipe",
                "com.github.libretube",
                "dev.anilbeesetti.nextplayer",
                "code.name.monkey.retromusic",
                "org.akanework.gramophone",
                "au.com.shiftyjelly.pocketcasts",
                "com.fredrikburmester.streamyfin",
                "com.junkfood.seal"
            )
        ),
        CuratedCollection(
            id = "reading",
            title = "Readers & Learners",
            subtitle = "Ebooks, RSS, flashcards, audiobooks & chess",
            colorStartHex = "#4E342E",
            colorEndHex = "#1565C0",
            packageNames = listOf(
                "com.ichi2.anki",
                "com.bilingify.readest",
                "com.anxcye.anx_reader",
                "ua.acclorite.book_story",
                "me.ash.reader",
                "com.nononsenseapps.feeder",
                "de.ph1b.audiobook",
                "org.nsh07.wikireader",
                "org.lichess.mobileV2"
            )
        ),
        CuratedCollection(
            id = "fossify",
            title = "Fossify Essentials",
            subtitle = "Clean, ad-free everyday replacements for phone apps",
            colorStartHex = "#2E7D32",
            colorEndHex = "#00897B",
            packageNames = listOf(
                "org.fossify.gallery",
                "org.fossify.camera",
                "org.fossify.filemanager",
                "org.fossify.calendar",
                "org.fossify.messages",
                "org.fossify.phone",
                "org.fossify.contacts",
                "org.fossify.notes",
                "org.fossify.clock",
                "org.fossify.calculator",
                "org.fossify.musicplayer",
                "org.fossify.voicerecorder"
            )
        ),
        CuratedCollection(
            id = "sync",
            title = "Sync, Photos & Cloud",
            subtitle = "Local sharing, photo backup, notes & self-hosting",
            colorStartHex = "#00796B",
            colorEndHex = "#0277BD",
            packageNames = listOf(
                "org.localsend.localsend_app",
                "app.alextran.immich",
                "io.ente.photos.independent",
                "deckers.thibault.aves",
                "com.logseq.app",
                "com.ismartcoding.plain",
                "dev.spiegl.flyingcarpet"
            )
        ),
        CuratedCollection(
            id = "power",
            title = "Power User Toolkit",
            subtitle = "Browsers, code editor, launchers, AI & utilities",
            colorStartHex = "#5E35B1",
            colorEndHex = "#00838F",
            packageNames = listOf(
                "dev.imranr.obtainium",
                "com.duckduckgo.mobile.android",
                "org.cromite.cromite",
                "helium314.keyboard",
                "com.foxdebug.acode",
                "org.breezyweather",
                "eu.darken.sdmse",
                "io.github.sds100.keymapper",
                "com.pocketpalai"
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
        val exclusionReason = checkHardExclusion(
            packageName = "",
            name = health.fullName.substringAfter('/'),
            repo = health.fullName,
            sourceUrl = health.htmlUrl,
            description = health.description
        )
        val policyCheck = SubmissionCheckItem(
            label = "Legal & safety policy",
            passed = exclusionReason == null,
            detail = exclusionReason?.let { "Excluded ($it)" } ?: "No blocked patterns matched"
        )
        return listOf(publicCheck, activeCheck, licenseCheck, apkCheck, policyCheck)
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

    /** Format download/star counts compactly (e.g. 1.4k, 12.8k, 3.4M). */
    fun formatCount(count: Int): String = formatCountLong(count.toLong())

    /** Format Long download/star counts compactly (e.g. 950, 1.2k, 3.4M, 1.1B). */
    fun formatCountLong(count: Long): String = when {
        count >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", count / 1_000_000_000.0)
        count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 1_000L -> String.format(Locale.US, "%.1fk", count / 1_000.0)
        else -> count.coerceAtLeast(0L).toString()
    }

    /** Format an exact integer count with US grouping separators (e.g. 19,000,622). */
    fun formatExactCount(count: Long): String =
        String.format(Locale.US, "%,d", count.coerceAtLeast(0L))

    /** Sum download counts across `.apk` release assets only, ignoring checksums/signatures/metadata. */
    fun sumApkDownloadCounts(assets: List<com.openfree.store.model.ReleaseAsset>): Long =
        assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
            .sumOf { it.downloadCount.toLong().coerceAtLeast(0L) }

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

    /**
     * Pure decision function for the in-app self-update dialog.
     * Respects auto-check setting, throttle window, 24h snooze ("Later"), and persisted skip.
     * Manual checks bypass auto-check, throttle, snooze, and skip so users can always inspect.
     */
    fun decideSelfUpdate(
        installedVersion: String,
        release: ReleaseInfo?,
        skippedVersion: String?,
        snoozedUntilMillis: Long,
        lastCheckedMillis: Long,
        nowMillis: Long,
        autoCheckEnabled: Boolean,
        isManual: Boolean,
        throttleMillis: Long = 6L * 60 * 60 * 1000L
    ): SelfUpdateDecision {
        if (!isManual) {
            if (!autoCheckEnabled) return SelfUpdateDecision.Disabled
            if (lastCheckedMillis > 0L && nowMillis - lastCheckedMillis < throttleMillis) {
                return SelfUpdateDecision.Throttled
            }
        }
        val rel = release ?: return SelfUpdateDecision.UpToDate(installedVersion, installedVersion)
        if (!isNewer(rel.tag, installedVersion)) {
            return SelfUpdateDecision.UpToDate(installedVersion, rel.tag)
        }
        if (rel.recommendedAsset == null) {
            return SelfUpdateDecision.NoApkAsset(rel.tag)
        }
        if (!isManual) {
            if (!skippedVersion.isNullOrBlank() && skippedVersion == rel.tag) {
                return SelfUpdateDecision.Skipped(rel.tag)
            }
            if (snoozedUntilMillis > nowMillis) {
                return SelfUpdateDecision.Snoozed(rel.tag)
            }
        }
        return SelfUpdateDecision.ShowPrompt(rel)
    }

    /** Determine the primary action button & state given installed version, cached APK, and latest known release. */
    fun resolveInstallActionMode(
        installedVersion: String?,
        cachedTag: String?,
        cachedFileValid: Boolean,
        latestTag: String?
    ): InstallActionMode {
        val validCache = cachedFileValid && !cachedTag.isNullOrBlank()
        val isInstalled = !installedVersion.isNullOrBlank()
        val hasLatest = !latestTag.isNullOrBlank()

        return if (!isInstalled) {
            when {
                validCache && hasLatest && isNewer(latestTag!!, cachedTag!!) ->
                    InstallActionMode.InstallCachedOrUpdate
                validCache ->
                    InstallActionMode.InstallCached
                else ->
                    InstallActionMode.Download
            }
        } else {
            when {
                validCache && isNewer(cachedTag!!, installedVersion!!) ->
                    InstallActionMode.InstallCachedUpdate
                hasLatest && isNewer(latestTag!!, installedVersion!!) ->
                    InstallActionMode.UpdateDownload
                else ->
                    InstallActionMode.OpenInstalled
            }
        }
    }

    /** Returns true once the installed app version matches or exceeds the cached APK tag. */
    fun shouldCleanupCachedApk(installedVersion: String?, cachedTag: String): Boolean {
        if (installedVersion.isNullOrBlank()) return false
        return !isNewer(cachedTag, installedVersion)
    }

    /** Serialize cached APK metadata map to JSON for SharedPreferences persistence. */
    fun serializeCachedApks(entries: Map<String, CachedApkInfo>): String {
        val arr = JSONArray()
        entries.values.forEach { info ->
            arr.put(
                JSONObject()
                    .put("packageName", info.packageName)
                    .put("tag", info.tag)
                    .put("assetName", info.assetName)
                    .put("filePath", info.filePath)
                    .put("sizeBytes", info.sizeBytes)
                    .put("downloadedAtMillis", info.downloadedAtMillis)
            )
        }
        return arr.toString()
    }

    /** Parse cached APK metadata safely from persisted JSON. */
    fun parseCachedApks(raw: String?): Map<String, CachedApkInfo> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val arr = JSONArray(raw)
            val result = linkedMapOf<String, CachedApkInfo>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val pkg = obj.optString("packageName").trim()
                val path = obj.optString("filePath").trim()
                val tag = obj.optString("tag").trim()
                if (pkg.isEmpty() || path.isEmpty() || tag.isEmpty()) continue
                result[pkg] = CachedApkInfo(
                    packageName = pkg,
                    tag = tag,
                    assetName = obj.optString("assetName", "$pkg.apk"),
                    filePath = path,
                    sizeBytes = obj.optLong("sizeBytes", 0L),
                    downloadedAtMillis = obj.optLong("downloadedAtMillis", 0L)
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** Returns true if a download is permitted under the Wi-Fi-only preference. */
    fun canStartDownloadOnNetwork(wifiOnly: Boolean, isUnmeteredNetwork: Boolean): Boolean =
        !wifiOnly || isUnmeteredNetwork

    /** Add a query to search history (case-insensitive dedup, newest first, capped). */
    fun addSearchHistoryItem(existing: List<String>, rawQuery: String, maxItems: Int = 10): List<String> {
        val cleaned = rawQuery.trim()
        if (cleaned.length < 2) return existing
        return (listOf(cleaned) + existing.filterNot { it.equals(cleaned, ignoreCase = true) }).take(maxItems)
    }

    /** Add a package to recently viewed list (dedup, newest first, capped). */
    fun addRecentlyViewed(existing: List<String>, packageName: String, maxItems: Int = 8): List<String> {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return existing
        return (listOf(pkg) + existing.filterNot { it == pkg }).take(maxItems)
    }

    fun serializeStringList(items: List<String>): String = JSONArray(items).toString()

    fun parseStringList(raw: String?, maxItems: Int = 20): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optString(i).trim().takeIf { it.isNotEmpty() } }.take(maxItems)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Deterministically find real similar apps by category first, then license, ranked by featured and stars. */
    fun findSimilarApps(target: StoreApp, catalog: List<StoreApp>, limit: Int = 5): List<StoreApp> {
        val others = catalog.filterNot { it.packageName == target.packageName }
        val ranking = compareByDescending<StoreApp> { it.featured }
            .thenByDescending { it.stars }
            .thenBy { it.name.lowercase(Locale.ROOT) }
        val sameCategory = others.filter { it.category.equals(target.category, ignoreCase = true) }
            .sortedWith(ranking)
        if (sameCategory.size >= limit) return sameCategory.take(limit)
        val sameCategoryPkgs = sameCategory.map { it.packageName }.toSet()
        val sameLicense = others.filter {
            it.packageName !in sameCategoryPkgs && it.license.equals(target.license, ignoreCase = true)
        }.sortedWith(ranking)
        return (sameCategory + sameLicense).take(limit)
    }

    /** Serialize a ReleaseInfo map for offline disk caching. */
    fun serializeReleaseCache(cache: Map<String, ReleaseInfo>): String {
        val root = JSONObject()
        cache.forEach { (repo, rel) ->
            val assetsArr = JSONArray()
            rel.assets.forEach { a ->
                assetsArr.put(
                    JSONObject()
                        .put("name", a.name)
                        .put("downloadUrl", a.downloadUrl)
                        .put("sizeBytes", a.sizeBytes)
                        .put("downloadCount", a.downloadCount)
                        .put("score", a.score)
                        .put("isRecommended", a.isRecommended)
                        .put("sha256", a.sha256)
                )
            }
            root.put(
                repo,
                JSONObject()
                    .put("tag", rel.tag)
                    .put("releaseName", rel.releaseName)
                    .put("body", rel.body.take(4000))
                    .put("publishedAt", rel.publishedAt)
                    .put("pageUrl", rel.pageUrl)
                    .put("fetchedAtMillis", rel.fetchedAtMillis)
                    .put("assets", assetsArr)
            )
        }
        return root.toString()
    }

    /** Parse offline disk-cached ReleaseInfo map safely. */
    fun parseReleaseCache(raw: String?): Map<String, ReleaseInfo> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val root = JSONObject(raw)
            val result = linkedMapOf<String, ReleaseInfo>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val repo = keys.next()
                val obj = root.optJSONObject(repo) ?: continue
                val assetsArr = obj.optJSONArray("assets") ?: JSONArray()
                val assets = (0 until assetsArr.length()).mapNotNull { i ->
                    val a = assetsArr.optJSONObject(i) ?: return@mapNotNull null
                    val name = a.optString("name").trim()
                    val url = a.optString("downloadUrl").trim()
                    if (name.isEmpty() || url.isEmpty()) return@mapNotNull null
                    com.openfree.store.model.ReleaseAsset(
                        name = name,
                        downloadUrl = url,
                        sizeBytes = a.optLong("sizeBytes", 0L),
                        downloadCount = a.optInt("downloadCount", 0),
                        score = a.optInt("score", 0),
                        isRecommended = a.optBoolean("isRecommended", false),
                        sha256 = parseSha256Digest(a.optString("sha256", ""))
                    )
                }
                val tag = obj.optString("tag").trim()
                if (tag.isEmpty()) continue
                result[repo] = ReleaseInfo(
                    tag = tag,
                    releaseName = obj.optString("releaseName", "").trim(),
                    body = obj.optString("body", "").trim(),
                    publishedAt = obj.optString("publishedAt", "").trim(),
                    pageUrl = obj.optString("pageUrl", "https://github.com/$repo/releases"),
                    assets = assets,
                    fetchedAtMillis = obj.optLong("fetchedAtMillis", 0L)
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** Export user preferences, favorites, histories, and recently viewed to a versioned JSON backup. */
    fun exportUserBackupJson(data: UserBackupData): String {
        return JSONObject()
            .put("app", "OpenFree Store")
            .put("backupVersion", data.version)
            .put("favorites", JSONArray(data.favorites.toList().sorted()))
            .put("themeMode", data.themeMode.name)
            .put("autoCheckUpdates", data.autoCheckUpdates)
            .put("wifiOnlyDownloads", data.wifiOnlyDownloads)
            .put("searchHistory", JSONArray(data.searchHistory))
            .put("recentlyViewed", JSONArray(data.recentlyViewed))
            .put("updateHistory", JSONArray(serializeUpdateHistory(data.updateHistory)))
            .toString(2)
    }

    /** Parse and validate a user JSON backup safely; returns null on invalid JSON/schema. */
    fun parseUserBackupJson(raw: String?): UserBackupData? {
        if (raw.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(raw)
            val hasRecognizedKey = obj.has("favorites") || obj.has("themeMode") ||
                obj.has("autoCheckUpdates") || obj.has("wifiOnlyDownloads") ||
                obj.has("searchHistory") || obj.has("recentlyViewed") || obj.has("updateHistory")
            if (!hasRecognizedKey) return null

            val favArr = obj.optJSONArray("favorites") ?: JSONArray()
            val favorites = (0 until favArr.length()).mapNotNull { i ->
                favArr.optString(i).trim().takeIf { it.isNotEmpty() }
            }.toSet()

            val themeRaw = obj.optString("themeMode", ThemeMode.Dark.name)
            val theme = ThemeMode.entries.firstOrNull { it.name == themeRaw } ?: ThemeMode.Dark

            val sh = parseStringList(obj.optJSONArray("searchHistory")?.toString(), maxItems = 10)
            val rv = parseStringList(obj.optJSONArray("recentlyViewed")?.toString(), maxItems = 8)
            val uh = parseUpdateHistory(obj.optJSONArray("updateHistory")?.toString())

            UserBackupData(
                version = obj.optInt("backupVersion", 1),
                favorites = favorites,
                themeMode = theme,
                autoCheckUpdates = obj.optBoolean("autoCheckUpdates", false),
                wifiOnlyDownloads = obj.optBoolean("wifiOnlyDownloads", false),
                searchHistory = sh,
                recentlyViewed = rv,
                updateHistory = uh
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Compute clamped download percent (0..100), or null when total size is unknown/zero. */
    fun computeDownloadProgressPercent(downloadedBytes: Long, totalBytes: Long): Int? {
        if (totalBytes <= 0L) return null
        val safeDownloaded = downloadedBytes.coerceAtLeast(0L)
        return ((safeDownloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
    }

    /** Returns true while a download is actively resolving, transferring bytes, or verifying integrity. */
    fun isDownloadActive(state: DownloadState): Boolean =
        state is DownloadState.Resolving ||
            state is DownloadState.Downloading ||
            state is DownloadState.Verifying

    /** Returns true when starting or retrying a download from `current` state is allowed. */
    fun canStartOrRetryDownload(current: DownloadState): Boolean = !isDownloadActive(current)

    /** Parse GitHub API asset digest strings (e.g. "sha256:abcdef...") into lowercase 64-char hex, or "". */
    fun parseSha256Digest(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val stripped = raw.trim().lowercase(Locale.ROOT).removePrefix("sha256:")
        return if (stripped.length == 64 && stripped.all { it in '0'..'9' || it in 'a'..'f' }) stripped else ""
    }

    /** Pick the best total byte count: HTTP Content-Length if > 0, else API asset size if > 0, else 0. */
    fun effectiveTotalBytes(contentLength: Long, apiAssetSize: Long): Long = when {
        contentLength > 0L -> contentLength
        apiAssetSize > 0L -> apiAssetSize
        else -> 0L
    }

    /** Format bytes downloaded so 0 never shows "Unknown size" (returns "0 B"). */
    fun formatDownloadedBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return if (safe == 0L) "0 B" else formatBytes(safe)
    }

    /** Format human-readable live download progress line (e.g. "42% • 6.5 MB / 15.6 MB" or "3.2 MB"). */
    fun formatDownloadProgressLine(
        downloadedBytes: Long,
        totalBytes: Long,
        progressPercent: Int?,
        paused: Boolean = false
    ): String = buildString {
        if (paused) append("Paused • ")
        if (progressPercent != null) append("${progressPercent.coerceIn(0, 100)}% • ")
        append(formatDownloadedBytes(downloadedBytes))
        if (totalBytes > 0L) append(" / ${formatBytes(totalBytes)}")
    }

    /** HTTP redirect status codes handled explicitly so User-Agent/Accept headers survive cross-origin hops. */
    fun isRedirectStatus(code: Int): Boolean =
        code == 301 || code == 302 || code == 303 || code == 307 || code == 308

    /** Accept only well-formed HTTPS URLs with public-looking hostnames and no URL credentials. */
    fun isSafeHttpsUrl(raw: String): Boolean {
        if (raw.isBlank() || raw.length > MAX_CATALOG_URL_CHARS || raw.any { it.isWhitespace() || it.isISOControl() }) {
            return false
        }
        return try {
            val uri = URI(raw)
            if (!uri.isAbsolute || !uri.scheme.equals("https", ignoreCase = true) || uri.rawUserInfo != null) {
                return false
            }
            val host = uri.host?.removeSurrounding("[", "]")?.trimEnd('.')?.lowercase(Locale.ROOT)
                ?: return false
            if (host.isBlank() ||
                (':' !in host && !isValidDnsHostname(host)) ||
                (host.contains("xn--") && host != VERIFIED_IDN_REPOSITORY_HOST) ||
                isLocalHostname(host) || isPrivateIpLiteral(host)
            ) {
                return false
            }
            uri.port == -1 || uri.port in 1..65535
        } catch (_: Exception) {
            false
        }
    }

    private fun isValidDnsHostname(host: String): Boolean {
        if (!host.contains('.') || host.length > 253) return false
        return host.split('.').all { label ->
            label.isNotEmpty() && label.length <= 63 &&
                label.first() != '-' && label.last() != '-' &&
                label.all { it.isLetterOrDigit() || it == '-' }
        }
    }

    private fun isLocalHostname(host: String): Boolean =
        host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host.endsWith(".test") ||
            host.endsWith(".invalid") ||
            host == "localtest.me" ||
            host.endsWith(".localtest.me") ||
            host == "nip.io" ||
            host.endsWith(".nip.io") ||
            host == "sslip.io" ||
            host.endsWith(".sslip.io") ||
            host == "lvh.me" ||
            host.endsWith(".lvh.me")

    private fun isPrivateIpLiteral(host: String): Boolean {
        if (host.contains(':')) {
            val address = try {
                java.net.InetAddress.getByName(host)
            } catch (_: Exception) {
                return true
            }
            val bytes = address.address
            val ipv4Mapped = bytes.size == 16 &&
                bytes.take(10).all { it == 0.toByte() } &&
                bytes[10] == 0xff.toByte() && bytes[11] == 0xff.toByte()
            return if (ipv4Mapped) isPrivateIpv4(bytes.takeLast(4).map { it.toInt() and 0xff }) else {
                address.isAnyLocalAddress || address.isLoopbackAddress ||
                    address.isLinkLocalAddress || address.isSiteLocalAddress ||
                    address.isMulticastAddress || (bytes[0].toInt() and 0xfe) == 0xfc
            }
        }
        if (!ipLikeHostnameRegex.matches(host)) return false
        val rawOctets = host.split('.')
        if (rawOctets.size != 4 || rawOctets.any { it.startsWith("0x", ignoreCase = true) }) return true
        if (rawOctets.any { it.length > 1 && it.startsWith('0') }) return true
        val octets = rawOctets.mapNotNull { it.toIntOrNull() }
        return octets.size != 4 || octets.any { it !in 0..255 } || isPrivateIpv4(octets)
    }

    private fun isPrivateIpv4(octets: List<Int>): Boolean {
        if (octets.size != 4) return true
        val (a, b) = octets
        return a == 0 || a == 10 || a == 127 || a >= 224 ||
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 100 && b in 64..127) ||
            (a == 192 && (
                b == 168 ||
                    (b == 0 && octets[2] in setOf(0, 2)) ||
                    (b == 88 && octets[2] == 99)
                )) ||
            (a == 198 && (b in 18..19 || (b == 51 && octets[2] == 100))) ||
            (a == 203 && b == 0 && octets[2] == 113)
    }

    fun isValidCatalogRecord(
        name: String,
        packageName: String,
        repo: String,
        sourceType: String,
        description: String,
        iconUrl: String,
        avatarUrl: String,
        sourceUrl: String,
        repoUrl: String,
        screenshots: List<String>
    ): Boolean {
        if (name.isBlank() || name.length > MAX_CATALOG_NAME_CHARS ||
            description.isBlank() || description.length > MAX_CATALOG_DESCRIPTION_CHARS ||
            packageName.length > 255 || !packageNameRegex.matches(packageName) ||
            repo.isBlank() || repo.length > 200 ||
            sourceUrl.length > MAX_CATALOG_URL_CHARS || repoUrl.length > MAX_CATALOG_URL_CHARS ||
            iconUrl.length > MAX_CATALOG_URL_CHARS || avatarUrl.length > MAX_CATALOG_URL_CHARS ||
            screenshots.size > MAX_SCREENSHOTS_PER_APP ||
            screenshots.any { it.length > MAX_CATALOG_URL_CHARS }
        ) return false
        val source = sourceType.lowercase(Locale.ROOT)
        if (source !in setOf("github", "fdroid", "izzyondroid", "codeberg", "gitlab", "direct")) return false
        if (source == "github") {
            if (!validateRepoSlug(repo)) return false
        } else if (!validateSourceRepoSlug(repo)) {
            return false
        }
        val sourceReferenceValid = when (source) {
            "fdroid", "izzyondroid" -> sourceUrl.isEmpty() || sourceUrl == packageName
            "codeberg", "gitlab" -> sourceUrl.isEmpty() || sourceUrl == repo ||
                (isSafeHttpsUrl(sourceUrl) &&
                    hasUrlHost(sourceUrl, if (source == "codeberg") "codeberg.org" else "gitlab.com"))
            "github" -> sourceUrl.isEmpty() ||
                (isSafeHttpsUrl(sourceUrl) && hasUrlHost(sourceUrl, "github.com"))
            else -> sourceUrl.isEmpty() || isSafeHttpsUrl(sourceUrl)
        }
        val repoUrlValid = repoUrl.isEmpty() ||
            (isSafeHttpsUrl(repoUrl) &&
                (source == "direct" ||
                    hasUrlHost(repoUrl, if (source == "codeberg") "codeberg.org" else if (source == "gitlab") "gitlab.com" else "github.com") ||
                    (source == "github" && hasUrlHost(repoUrl, VERIFIED_IDN_REPOSITORY_HOST))))
        return isSafeHttpsUrl(iconUrl) &&
            isSafeHttpsUrl(avatarUrl) &&
            sourceReferenceValid &&
            repoUrlValid &&
            screenshots.all(::isSafeHttpsUrl)
    }

    private fun hasUrlHost(url: String, expectedHost: String): Boolean =
        try {
            URI(url).host?.equals(expectedHost, ignoreCase = true) == true
        } catch (_: Exception) {
            false
        }

    /** A parse failure or unavailable signer is never treated as a successful APK identity check. */
    fun verifyApkIdentity(
        expectedPackageName: String,
        archivePackageName: String?,
        archiveCertSha256s: Set<String>,
        expectedCertSha256: String?,
        installedCertSha256s: Set<String>? = null
    ): Boolean {
        if (expectedPackageName.isBlank() || archivePackageName != expectedPackageName ||
            archiveCertSha256s.isEmpty()
        ) return false
        val archiveCerts = archiveCertSha256s.map { it.lowercase(Locale.ROOT) }.toSet()
        val rawExpectedCert = expectedCertSha256?.takeIf { it.isNotBlank() }
        val expectedCert = rawExpectedCert?.let(::parseSha256Digest).orEmpty()
        if (rawExpectedCert != null && expectedCert.isEmpty()) return false
        if (expectedCert.isNotEmpty() && expectedCert !in archiveCerts) return false
        if (installedCertSha256s != null &&
            signingCertsMatch(installedCertSha256s, archiveCerts) != true
        ) return false
        return true
    }

    /** Resolve absolute or relative Location header safely, allowing HTTPS targets only. */
    fun resolveHttpRedirect(currentUrl: String, locationHeader: String?): String? {
        if (locationHeader.isNullOrBlank()) return null
        return try {
            val resolved = java.net.URI(currentUrl).resolve(locationHeader.trim()).toString()
            resolved.takeIf(::isSafeHttpsUrl)
        } catch (_: Exception) {
            null
        }
    }

    /** Parse Retry-After or X-RateLimit-Reset header into a bounded wait time in seconds. */
    fun parseRetryAfterSeconds(
        retryAfterHeader: String?,
        resetEpochHeader: String?,
        nowMillis: Long
    ): Long? {
        val retrySec = retryAfterHeader?.trim()?.toLongOrNull()
        if (retrySec != null && retrySec > 0L) return retrySec.coerceAtMost(3600L)
        val resetEpoch = resetEpochHeader?.trim()?.toLongOrNull()
        if (resetEpoch != null && resetEpoch * 1000L > nowMillis) {
            return ((resetEpoch * 1000L - nowMillis) / 1000L).coerceIn(1L, 3600L)
        }
        return null
    }

    /** Verify basic APK integrity: non-empty, ZIP magic header (PK\x03\x04), and expected size when known. */
    fun verifyApkFileBasics(
        fileSize: Long,
        expectedSize: Long,
        firstBytes: ByteArray
    ): Pair<Boolean, String?> {
        if (fileSize <= 0L) return false to "Downloaded APK file is empty."
        val isZipHeader = firstBytes.size >= 4 &&
            firstBytes[0] == 0x50.toByte() &&
            firstBytes[1] == 0x4B.toByte() &&
            firstBytes[2] == 0x03.toByte() &&
            firstBytes[3] == 0x04.toByte()
        if (!isZipHeader) {
            return false to "Downloaded file is not a valid APK archive (possible error or captive-portal page)."
        }
        if (expectedSize > 0L && fileSize != expectedSize) {
            return false to "Incomplete APK download (${formatBytes(fileSize)} of ${formatBytes(expectedSize)})."
        }
        return true to null
    }

    /** Verify a supplied SHA-256 digest; no digest is tolerated, but a malformed supplied digest fails closed. */
    fun verifySha256Match(actualHex: String, expectedDigest: String): Boolean {
        if (expectedDigest.isNotBlank() && parseSha256Digest(expectedDigest).isEmpty()) return false
        val expected = parseSha256Digest(expectedDigest)
        if (expected.isEmpty()) return true
        return parseSha256Digest(actualHex) == expected
    }

    const val STALE_TEMP_FILE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000L

    /** Returns true when a `.part` or orphaned `.apk` file is safe to delete during startup cleanup. */
    fun isStaleTempFile(
        fileName: String,
        lastModifiedMs: Long,
        nowMs: Long,
        referencedFileNames: Set<String>,
        activeFileNames: Set<String>,
        maxAgeMs: Long = STALE_TEMP_FILE_MAX_AGE_MS
    ): Boolean {
        if (fileName in activeFileNames) return false
        val isPart = fileName.endsWith(".part", ignoreCase = true)
        val isApk = fileName.endsWith(".apk", ignoreCase = true)
        if (!isPart && !isApk) return false
        if (isApk && fileName in referencedFileNames) return false
        val age = (nowMs - lastModifiedMs).coerceAtLeast(0L)
        return age >= maxAgeMs
    }

    /**
     * Compare signing certificate SHA-256 sets for an installed app vs a downloaded APK.
     * Returns null when either side is unavailable/not installed, true if compatible, false on mismatch
     * (which would trigger INSTALL_FAILED_UPDATE_INCOMPATIBLE on Android).
     */
    fun signingCertsMatch(
        installedCertSha256s: Set<String>,
        archiveCertSha256s: Set<String>
    ): Boolean? {
        if (installedCertSha256s.isEmpty() || archiveCertSha256s.isEmpty()) return null
        val normInstalled = installedCertSha256s.map { it.lowercase(Locale.ROOT) }.toSet()
        val normArchive = archiveCertSha256s.map { it.lowercase(Locale.ROOT) }.toSet()
        return normInstalled.intersect(normArchive).isNotEmpty()
    }

    /** Public SHA-256 fingerprint of OpenFree Store's permanent RSA 4096 release signing key (v1.4.2+). */
    const val PINNED_RELEASE_CERT_SHA256 =
        "444326a2d9d3c2ef302f50a72b5d0da9004c8881d6dfe8b6958cafed440d6c9b"

    /** Returns true if an X.509 certificate subject DN looks like an Android debug keystore. */
    fun isDebugSigningDn(subjectDn: String?): Boolean {
        if (subjectDn.isNullOrBlank()) return false
        return subjectDn.contains("CN=Android Debug", ignoreCase = true)
    }

    /** Sort a catalog list consistently across Home and Search screens. */
    fun sortApps(apps: List<StoreApp>, sort: AppSort): List<StoreApp> = when (sort) {
        AppSort.Featured -> apps.sortedWith(
            compareByDescending<StoreApp> { it.featured }
                .thenByDescending { it.stars }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
        AppSort.MostStarred -> apps.sortedWith(
            compareByDescending<StoreApp> { it.stars }
                .thenByDescending { it.effectiveDownloads }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
        AppSort.MostDownloaded -> apps.sortedWith(
            compareByDescending<StoreApp> { it.effectiveDownloads }
                .thenByDescending { it.stars }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
        AppSort.NameAsc -> apps.sortedBy { it.name.lowercase(Locale.ROOT) }
        AppSort.NameDesc -> apps.sortedByDescending { it.name.lowercase(Locale.ROOT) }
        AppSort.Category -> apps.sortedWith(
            compareBy<StoreApp> { it.category.lowercase(Locale.ROOT) }
                .thenByDescending { it.stars }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }

    /** Compute subtle spotlight carousel scale (0.93..1.0) from distance to viewport center. */
    fun computeCarouselScale(distanceFromCenterPx: Float, viewportHalfWidthPx: Float): Float {
        if (viewportHalfWidthPx <= 0f) return 1f
        val fraction = (kotlin.math.abs(distanceFromCenterPx) / viewportHalfWidthPx).coerceIn(0f, 1f)
        return 1f - (fraction * 0.07f)
    }

    /** Compute subtle spotlight carousel alpha (0.82..1.0) from distance to viewport center. */
    fun computeCarouselAlpha(distanceFromCenterPx: Float, viewportHalfWidthPx: Float): Float {
        if (viewportHalfWidthPx <= 0f) return 1f
        val fraction = (kotlin.math.abs(distanceFromCenterPx) / viewportHalfWidthPx).coerceIn(0f, 1f)
        return 1f - (fraction * 0.18f)
    }

    const val CATALOG_PAGE_SIZE = 60

    /** Return a windowed slice of `items` up to `visibleCount`, keeping full list intact for counts/search/sort. */
    fun <T> paginateWindow(items: List<T>, visibleCount: Int): List<T> {
        val safeCount = visibleCount.coerceAtLeast(0)
        return if (items.size <= safeCount) items else items.subList(0, safeCount)
    }

    /** Pure sinusoidal displacement for OpenFree's original Canvas wave loader and wavy progress bar. */
    fun computeWaveY(
        normalizedX: Float,
        phaseRadians: Float,
        amplitudePx: Float,
        cycles: Float = 2f
    ): Float {
        if (amplitudePx <= 0f || cycles <= 0f) return 0f
        val x = normalizedX.coerceIn(0f, 1f)
        val angle = (x * cycles * (2.0 * kotlin.math.PI)).toFloat() + phaseRadians
        return kotlin.math.sin(angle.toDouble()).toFloat() * amplitudePx
    }

    /** Pure subtle breathing opacity (0.06..0.18) for the hero aurora ribbon overlay. */
    fun computeAuroraRibbonAlpha(phase: Float): Float {
        val p = phase.coerceIn(0f, 1f)
        return 0.06f + (0.12f * p)
    }

    /** Ease-out cubic trim progress (0..1) for download-completion checkmark draw-in. */
    fun computeCheckmarkProgress(rawProgress: Float): Float {
        val t = rawProgress.coerceIn(0f, 1f)
        val inv = 1f - t
        return 1f - (inv * inv * inv)
    }

    private val sourceRepoSlugRegex = Regex("^[A-Za-z0-9._~-]+/[A-Za-z0-9._~/-]+$")

    /** Validate non-GitHub source repository slugs (allows GitLab subgroups and SourceHut ~user/repo, rejects '..'). */
    fun validateSourceRepoSlug(repo: String): Boolean {
        val trimmed = repo.trim()
        return !trimmed.contains("..") && !trimmed.contains("//") && !trimmed.endsWith("/") &&
            sourceRepoSlugRegex.matches(trimmed)
    }

    /** Generate a collision-free APK filename scoped by packageName + releaseTag so apps with app-release.apk never clash. */
    fun buildUniqueApkFileName(packageName: String, releaseTag: String, rawName: String?, fallbackName: String): String {
        val pkgSafe = packageName.lowercase(Locale.ROOT).replace(invalidFileCharsRegex, "_").trim('_').take(48)
        val tagSafe = releaseTag.replace(invalidFileCharsRegex, "_").trim('_', '.').take(24)
        val base = sanitizeApkFileName(rawName, fallbackName)
        return buildString {
            if (pkgSafe.isNotEmpty()) append(pkgSafe).append("__")
            if (tagSafe.isNotEmpty()) append(tagSafe).append("__")
            append(base)
        }
    }

    /** Verify an HTTP 206 Content-Range header starts exactly at the requested resume offset. */
    fun isValidContentRange(contentRangeHeader: String?, expectedOffset: Long): Boolean {
        if (expectedOffset <= 0L) return true
        if (contentRangeHeader.isNullOrBlank()) return false
        val trimmed = contentRangeHeader.trim().lowercase(Locale.ROOT)
        return trimmed.startsWith("bytes $expectedOffset-")
    }

    /** F-Droid anti-features that disqualify an app from OpenFree Store. */
    val EXCLUDED_ANTI_FEATURES: Set<String> = setOf(
        "Tracking", "Ads", "NonFreeComp", "NonFreeDep", "NonFreeAdd", "NonFreeAssets",
        "UpstreamNonFree", "NoSourceSince", "SourceArchived", "KnownVuln",
        "DisabledAlgorithm", "NSFW", "ApplicationDebuggable"
    )

    /** Informational network anti-features allowed only when explicitly labeled to users. */
    val ALLOWED_LABELED_ANTI_FEATURES: Set<String> = setOf("NonFreeNet", "TetheredNet")

    /** Plain-English honest explanation for a labeled F-Droid anti-feature code. */
    fun antiFeatureLabel(code: String): String = when (code) {
        "NonFreeNet" -> "Connects to a non-free network service"
        "TetheredNet" -> "Depends on a specific central server/service"
        else -> code
    }

    /** Hard-excluded package IDs (legal safety: Morphe/ReVanced/modded/piracy/gambling). */
    val HARD_EXCLUDED_PACKAGES: Set<String> = setOf(
        "com.mgoogle.android.gms",
        "app.morphe.manager",
        "app.revanced.manager",
        "app.revanced.android.gms",
        "bluepie.ad_silence",
        "com.nikhil.yt",
        "jp.nonbili.noutube",
        "ru.ra66it.updaterforspotify",
        "dev.sumanth.spd",
        "net.yolosec.routerkeygen2",
        "com.example.flut_crack",
        "com.google.android.projection.gearhead.xunlocked",
        "com.thermatk.android.xf.fakegapps",
        "inc.whew.android.fakegapps",
        "eu.rafareborn.biometricbypass",
        "com.dd3boh.outertune",
        "com.zionhuang.music",
        "com.malopieds.innertune",
        "com.maxrave.simpmusic",
        "com.metrolist.music",
        "com.maloy.muzza",
        "com.kuromusic",
        "com.sakayori.music",
        "dev.skye.intertune",
        "fr.lulu.unison",
        "me.knighthat.kreate",
        "net.m4j.vimusic",
        "ca.ilianokokoro.umihi.music",
        "com.vivi.vivimusic",
        "moe.koiverse.archivetune",
        "oss.krtirtho.spotube",
        "com.mediasave",
        "com.rjnsdev.linklift.app",
        "com.tharunbirla.fetchit",
        "com.vakarux.instadownload",
        "net.schueller.instarepost",
        "com.prajwalch.torrentsearch",
        "org.transdroid.search",
        "webtor.app",
        "ru.yourok.torrserve",
        "io.github.landwarderer.futon",
        "com.samyak.iptvminepro",
        "org.knightstalker.app",
        "com.broscr.iptvplayer",
        "com.example.forgottenumbrella.cardboardmuseum",
        "com.github.saikcaskey.pokertracker",
        "com.huntercoles.pokerpayout",
        "com.vectorlogic.blackjackcounter",
        "crypto.o0o0o0o0o.games.blackjack",
        "eu.veldsoft.tuty.fruty.slot",
        "eu.veldsoft.vitosha.blackjack",
        "eu.veldsoft.vitosha.poker.odds",
        "org.golden_ticket.golden_ticket",
        // Post-audit v1.5.0 legal/safety/duplicate exclusions
        "com.noaisu.lolisnatcher",
        "com.yosefario.nclientv3",
        "dev.wath.openlibextended",
        "com.utazukin.ichaival",
        "com.github.raoxwup.haka_comic",
        "top.fumiama.copymanga",
        "ceui.pixiv",
        "com.meteor.kikoeruflutter",
        "moe.rukamori.archivetune",
        "moe.rukamori.archivetune.lite",
        "io.github.aedev.flow",
        "re.muwmix.yumaplayer",
        "com.convx.music",
        "com.ivor.ivormusic",
        "com.music.bitchord",
        "com.nevar.nzik.foss",
        "dev.citali.lunartune",
        "com.alexjames.applemusic",
        "app.fujitone",
        "r.r.refreezer",
        "com.harsh.shah.saavnmp3",
        "dev.melodify.uranophilelab",
        "ls.bloomee.musicplayer",
        "com.anandnet.harmonymusic",
        "com.tiefensuche.soundcrowd",
        "org.mosad.teapod",
        "io.pockets.musicbestsp",
        "com.fazilvk.fluxtube",
        "com.skipii",
        "com.yuno",
        "com.sutube",
        "app.pluto",
        "com.hhst.litube",
        "dev.begati.youtubeauto",
        "app.smarttube.fdroid",
        "me.jaival.sponsorskip",
        "com.abhinavxt.debforge",
        "dev.beamlak.flixquest_v2",
        "com.ivor.openstream",
        "com.fenyx.jtv",
        "com.phstudio.freetv",
        "com.tiwee.media",
        "com.kl3jvi.animity",
        "com.example.knkpanime",
        "com.predidit.kazumi",
        "dev.daika.davy",
        "com.xanyme.app",
        "com.aniarab.app",
        "com.lanlinju.animius",
        "com.github.avbox.osc",
        "com.amanoteam.kahon",
        "app.komikku",
        "dev.mirutime.app",
        "app.xreader",
        "org.forthecommunity.torrentsdigger",
        "com.torrents_csv_android",
        "hu.tagsoft.ttorrent.search",
        "com.pg_axis.ytcnv",
        "com.hazel.android",
        "app.grab.grab",
        "com.deniscerri.ytdl",
        "rs.in.dbase.downloader",
        "fr.odrevet.youtube_dl_kivy",
        "com.material.downloader",
        "com.sahalikhon.nabbo",
        "com.example.audiodownloader",
        "cc.kafuu.bilidownload",
        "io.github.akarimarisa.tumblrdownloader",
        "com.myallvideobrowser",
        "com.mvrk.vrka",
        "com.opdownloader.app",
        "com.universaldownloader.universal_downloader_mobile",
        "org.strigate.ferrot",
        "io.github.jqssun.gpssetter",
        "eu.hxreborn.phdp",
        "eu.hxreborn.cleanshare",
        "eu.hxreborn.remembermysort",
        "com.droidrooter.virtualnet",
        "com.clipvault.app",
        "com.sal.privacykit.lite",
        "org.schabi.stethox",
        "io.github.ephemera42.tapjackingbypass",
        "config.applicationid",
        "com.nahnah.florid",
        "com.scariflabs.horus",
        "de.monocles.browser.standard"
    )

    private val hardExcludedPatterns: List<Pair<String, Regex>> = listOf(
        "morphe" to Regex("\\bmorphe\\b", RegexOption.IGNORE_CASE),
        "revanced/vanced" to Regex("\\b(revanced|vanced|rvx|xmanager|instander|aeroinsta|honista|lucky\\s*patcher|lspatch)\\b", RegexOption.IGNORE_CASE),
        "modded/patched-client" to Regex("\\b(modded\\s+apk|patched\\s+(?:youtube|spotify|instagram|tiktok|reddit|whatsapp|snapchat|twitter|discord)|youtube\\s+(?:morphe|patch|premium\\s+free)|spotify\\s+(?:mod|patch|ad[- ]?free|downloader)|ad[- ]?block(?:ing)?\\s+patch|premium\\s+unlocked|crack(?:ed)?\\s+apk)\\b", RegexOption.IGNORE_CASE),
        "piracy/keygen" to Regex("\\b(keygen|warez|crack\\s+hashes|dictionary\\s+attack|drm\\s+bypass|piracy|torrent\\s+search|stream\\s+torrents|iptv\\s+stalker|magisk\\s+module)\\b", RegexOption.IGNORE_CASE),
        "gambling" to Regex("\\b(casino|gambl(?:e|ing|er)|slot\\s+machine|sportsbook|card[- ]counting|blackjack|roulette\\s+bet|lottery\\s+sim|texas\\s+hold'?em|poker\\s+(?:payout|tracker|odds))\\b", RegexOption.IGNORE_CASE),
        "nsfw/adult" to Regex("\\b(nsfw|hentai|nhentai|e-?hentai|exhentai|ehviewer|pornograph|erotica?|onlyfans|chaturbate|rule34|gelbooru|danbooru|xxx\\s+video)\\b", RegexOption.IGNORE_CASE),
        "spyware-product" to Regex("\\b(stalkerware\\s+tool|spy\\s+app|hidden\\s+call\\s+recorder|stealth\\s+tracker|keylogger|sms\\s+interceptor)\\b", RegexOption.IGNORE_CASE),
        "xposed/lsposed" to Regex("\\b(xposed|lsposed|lspatch)\\b", RegexOption.IGNORE_CASE),
        "nsfw/booru/doujin" to Regex("\\b(booru|doujinshi|nclient|nhentai|e-?hentai|exhentai|ehviewer)\\b", RegexOption.IGNORE_CASE),
        "debrid/shadow-lib" to Regex("\\b(real[- ]debrid|alldebrid|torbox|debrid[- ]link|libgen|anna'?s\\s+archive|shadow\\s+librar(?:y|ies))\\b", RegexOption.IGNORE_CASE),
        "ytm/unofficial-clone" to Regex("\\b(youtube\\s+music|yt\\s+music|ytm\\s+client|sponsorblock|unofficial\\s+(?:jiosaavn|deezer|apple\\s+music|crunchyroll))\\b", RegexOption.IGNORE_CASE)
    )

    /** Returns an exclusion reason string if an app violates hard legal/safety rules, else null. */
    fun checkHardExclusion(
        packageName: String,
        name: String,
        repo: String,
        sourceUrl: String = "",
        description: String = ""
    ): String? {
        if (packageName.lowercase(Locale.ROOT) in HARD_EXCLUDED_PACKAGES) {
            return "blocked-package:$packageName"
        }
        val combined = "$packageName $name $repo $sourceUrl $description"
        for ((reason, regex) in hardExcludedPatterns) {
            if (regex.containsMatchIn(combined)) return "blocked-pattern:$reason"
        }
        return null
    }

    /** Precompute a compact lowercase search string once during catalog load to keep search jank-free. */
    fun buildSearchIndex(
        name: String,
        category: String,
        license: String,
        description: String,
        repo: String,
        packageName: String,
        sourceLabel: String,
        shizukuMode: ShizukuMode = ShizukuMode.NONE
    ): String = buildString {
        append("$name\n$category\n$license\n$description\n$repo\n$packageName\n$sourceLabel")
        if (shizukuMode != ShizukuMode.NONE) append("\nShizuku")
    }.lowercase(Locale.ROOT)

    /** Fast multi-token search across precomputed search index (falls back cleanly if unset). */
    fun matchesSearch(app: StoreApp, rawQuery: String): Boolean {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return true
        val index = app.precomputedSearchIndex.ifEmpty {
            buildSearchIndex(
                app.name, app.category, app.license, app.description,
                app.repo, app.packageName, app.sourceLabel, app.shizukuMode
            )
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        if (' ' !in lower) return lower in index
        return lower.split(' ').all { token -> token.isEmpty() || token in index }
    }

    fun filterShizukuApps(apps: List<StoreApp>, mode: ShizukuMode? = null): List<StoreApp> =
        apps.filter { app ->
            app.shizukuMode != ShizukuMode.NONE && (mode == null || app.shizukuMode == mode)
        }

    /** Honest community-stat formatter returning "Unknown" when unavailable instead of fabricating values. */
    fun formatStatOrUnknown(count: Long, noun: String): String =
        if (count > 0L) "${formatExactCount(count)} $noun" else "$noun: unknown"

    const val MAX_SCREENSHOTS_PER_APP = 6

    /** Validate, deduplicate (case-insensitively), and cap screenshot URLs (HTTPS-only, preserving order). */
    fun sanitizeScreenshotUrls(urls: List<String>, maxCount: Int = MAX_SCREENSHOTS_PER_APP): List<String> {
        if (urls.isEmpty() || maxCount <= 0) return emptyList()
        val seenLower = HashSet<String>()
        val result = ArrayList<String>(minOf(urls.size, maxCount))
        for (raw in urls) {
            val cleaned = raw.trim()
            if (!isSafeHttpsUrl(cleaned) || cleaned.length < 12 || cleaned.contains("#")) continue
            if (seenLower.add(cleaned.lowercase(Locale.ROOT))) {
                result.add(cleaned)
                if (result.size >= maxCount) break
            }
        }
        return if (result.isEmpty()) emptyList() else result
    }

    /** Derive an honest attribution label from an official screenshot URL's host. */
    fun screenshotSourceLabel(url: String): String {
        val host = try {
            URI(url).host?.removePrefix("www.")?.lowercase(Locale.ROOT).orEmpty()
        } catch (_: Exception) {
            ""
        }
        return when {
            host == "f-droid.org" || host.endsWith(".f-droid.org") -> "F-Droid"
            host == "apt.izzysoft.de" || host.endsWith(".izzysoft.de") -> "IzzyOnDroid"
            host == "raw.githubusercontent.com" || host == "github.com" || host.endsWith(".githubusercontent.com") -> "GitHub"
            host == "codeberg.org" -> "Codeberg"
            host == "gitlab.com" -> "GitLab"
            host.isNotBlank() -> host
            else -> "Official source"
        }
    }
}
