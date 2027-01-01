package com.openfree.store.model

import androidx.compose.runtime.Immutable

enum class ShizukuMode {
    NONE,
    REQUIRED,
    OPTIONAL;

    companion object {
        fun fromValue(value: String?): ShizukuMode = when (value?.trim()?.lowercase(java.util.Locale.ROOT)) {
            "required" -> REQUIRED
            "optional" -> OPTIONAL
            else -> NONE
        }
    }
}

@Immutable
data class StoreApp(
    val name: String,
    val packageName: String,
    val repo: String,
    val category: String,
    val description: String,
    val license: String,
    val featured: Boolean,
    val color: String,
    val iconUrl: String = "",
    val avatarUrl: String = "",
    val stars: Int = 0,
    val latestDownloads: Int = 0,
    val sourceType: String = "github",
    val sourceUrl: String = "",
    val totalDownloads: Long = 0L,
    val statsFetchedAt: String = "",
    val repoUrl: String = "",
    val version: String = "",
    val antiFeatures: List<String> = emptyList(),
    val screenshots: List<String> = emptyList(),
    val shizukuMode: ShizukuMode = ShizukuMode.NONE,
    val precomputedMetaLine: String = "",
    val precomputedStarsLabel: String = "",
    val precomputedDownloadsLabel: String = "",
    val precomputedMonogram: String = "",
    val precomputedSearchIndex: String = "",
    val signingCertSha256: String? = null
) {
    val effectiveDownloads: Long
        get() = if (totalDownloads > 0L) totalDownloads else latestDownloads.toLong()

    val metaLine: String
        get() = precomputedMetaLine.ifEmpty { "$category • $license" }

    val monogram: String
        get() = precomputedMonogram.ifEmpty { name.take(1).uppercase(java.util.Locale.ROOT) }

    val isPureFoss: Boolean
        get() = antiFeatures.isEmpty()

    val screenshotsSourceLabel: String
        get() = screenshots.firstOrNull()?.let { com.openfree.store.data.CatalogUtils.screenshotSourceLabel(it) } ?: sourceLabel

    val sourceLabel: String
        get() = when (sourceType.lowercase(java.util.Locale.ROOT)) {
            "fdroid" -> "F-Droid"
            "izzyondroid" -> "IzzyOnDroid"
            "gitlab" -> "GitLab"
            "codeberg" -> "Codeberg"
            "direct" -> "Official site"
            else -> "GitHub"
        }

    val sourceRepoWebUrl: String
        get() = when {
            repoUrl.startsWith("https://", ignoreCase = true) -> repoUrl
            sourceType.equals("codeberg", ignoreCase = true) -> {
                val slug = sourceUrl.ifBlank { repo }.removePrefix("https://codeberg.org/").removePrefix("http://codeberg.org/").trim('/')
                "https://codeberg.org/$slug"
            }
            sourceType.equals("gitlab", ignoreCase = true) -> {
                val slug = sourceUrl.ifBlank { repo }.removePrefix("https://gitlab.com/").removePrefix("http://gitlab.com/").trim('/')
                "https://gitlab.com/$slug"
            }
            sourceType.equals("fdroid", ignoreCase = true) || sourceType.equals("izzyondroid", ignoreCase = true) -> {
                "https://github.com/$repo"
            }
            sourceType.equals("direct", ignoreCase = true) -> {
                sourceUrl.takeIf { it.startsWith("https://", ignoreCase = true) } ?: "https://github.com/$repo"
            }
            else -> "https://github.com/$repo"
        }

    val sourceRepoDisplay: String
        get() = sourceRepoWebUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')

    val isGithubHostedRepo: Boolean
        get() = sourceRepoWebUrl.startsWith("https://github.com/", ignoreCase = true)

    val releasePageFallbackUrl: String
        get() = when (sourceType.lowercase(java.util.Locale.ROOT)) {
            "fdroid" -> "https://f-droid.org/packages/$packageName/"
            "izzyondroid" -> "https://apt.izzysoft.de/fdroid/index/apk/$packageName"
            "codeberg" -> "${sourceRepoWebUrl.trimEnd('/')}/releases"
            "gitlab" -> "${sourceRepoWebUrl.trimEnd('/')}/-/releases"
            "direct" -> sourceUrl.takeIf { it.startsWith("https://", ignoreCase = true) } ?: sourceRepoWebUrl
            else -> "https://github.com/$repo/releases"
        }

    val releaseCacheKey: String
        get() = if (sourceType.equals("github", ignoreCase = true)) repo else "${sourceType.lowercase(java.util.Locale.ROOT)}:$packageName:$repo"
}

@Immutable
data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val downloadCount: Int,
    val score: Int,
    val isRecommended: Boolean = false,
    val sha256: String = ""
)

@Immutable
data class ReleaseInfo(
    val tag: String,
    val releaseName: String,
    val body: String,
    val publishedAt: String,
    val pageUrl: String,
    val assets: List<ReleaseAsset>,
    val fetchedAtMillis: Long = System.currentTimeMillis()
) {
    val recommendedAsset: ReleaseAsset?
        get() = assets.firstOrNull { it.isRecommended } ?: assets.firstOrNull()
}

@Immutable
data class CachedApkInfo(
    val packageName: String,
    val tag: String,
    val assetName: String,
    val filePath: String,
    val sizeBytes: Long,
    val downloadedAtMillis: Long
)

enum class InstallActionMode {
    Download,
    InstallCached,
    InstallCachedOrUpdate,
    OpenInstalled,
    InstallCachedUpdate,
    UpdateDownload
}

sealed class SelfUpdateDecision {
    data class ShowPrompt(val release: ReleaseInfo) : SelfUpdateDecision()
    data class UpToDate(val installedVersion: String, val latestTag: String) : SelfUpdateDecision()
    data class Skipped(val latestTag: String) : SelfUpdateDecision()
    data class Snoozed(val latestTag: String) : SelfUpdateDecision()
    data class NoApkAsset(val latestTag: String) : SelfUpdateDecision()
    data object Throttled : SelfUpdateDecision()
    data object Disabled : SelfUpdateDecision()
}

data class RepoHealth(
    val fullName: String,
    val description: String,
    val stars: Int,
    val openIssues: Int,
    val licenseSpdx: String?,
    val isPrivate: Boolean,
    val isArchived: Boolean,
    val pushedAt: String,
    val htmlUrl: String,
    val defaultBranch: String,
    val fetchedAtMillis: Long = System.currentTimeMillis()
) {
    val isHealthyOpenSource: Boolean
        get() = !isPrivate && !isArchived && !licenseSpdx.isNullOrBlank()
}

data class SubmissionCheckItem(
    val label: String,
    val passed: Boolean,
    val detail: String
)

data class SubmissionCheckResult(
    val repoHealth: RepoHealth,
    val latestRelease: ReleaseInfo?,
    val releaseError: String?,
    val checks: List<SubmissionCheckItem>
) {
    val passedAll: Boolean get() = checks.all { it.passed }
}

data class UpdateHistoryEntry(
    val timestampMillis: Long,
    val checkedCount: Int,
    val updatesFound: Int,
    val failedCount: Int,
    val summary: String,
    val updatedApps: List<String> = emptyList()
)

@Immutable
data class CuratedCollection(
    val id: String,
    val title: String,
    val subtitle: String,
    val colorStartHex: String,
    val colorEndHex: String,
    val packageNames: List<String>
)

@Immutable
sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class UpToDate(val installedVersion: String, val latestTag: String) : UpdateState()
    data class UpdateAvailable(val installedVersion: String, val release: ReleaseInfo) : UpdateState()
    data class Failed(val message: String) : UpdateState()
}

@Immutable
sealed class DownloadState {
    data object Idle : DownloadState()
    data class Resolving(val message: String) : DownloadState()
    data class Downloading(
        val fileName: String,
        val progressPercent: Int?,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val paused: Boolean = false
    ) : DownloadState()
    data class Verifying(val fileName: String) : DownloadState()
    data class ReadyToInstall(val fileName: String, val cachedApk: CachedApkInfo? = null) : DownloadState()
    data class NeedsPermission(val message: String) : DownloadState()
    data class Failed(val message: String, val fallbackUrl: String? = null) : DownloadState()
    data object Cancelled : DownloadState()
}

enum class AppSort(val label: String) {
    Featured("Featured"),
    MostStarred("Most starred"),
    MostDownloaded("Most downloaded"),
    NameAsc("A–Z"),
    NameDesc("Z–A"),
    Category("Category")
}

enum class ThemeMode(val label: String) {
    Dark("Dark"),
    System("System"),
    Light("Light")
}

data class UserBackupData(
    val version: Int = 1,
    val favorites: Set<String> = emptySet(),
    val themeMode: ThemeMode = ThemeMode.Dark,
    val autoCheckUpdates: Boolean = false,
    val wifiOnlyDownloads: Boolean = false,
    val searchHistory: List<String> = emptyList(),
    val recentlyViewed: List<String> = emptyList(),
    val updateHistory: List<UpdateHistoryEntry> = emptyList()
)

enum class Tab(val label: String) {
    Home("Home"),
    Categories("Categories"),
    Search("Search"),
    Updates("Updates"),
    Submit("Submit")
}
