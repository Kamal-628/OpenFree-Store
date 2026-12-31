package com.openfree.store.model

data class StoreApp(
    val name: String,
    val packageName: String,
    val repo: String,
    val category: String,
    val description: String,
    val license: String,
    val featured: Boolean,
    val color: String
)

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val downloadCount: Int,
    val score: Int,
    val isRecommended: Boolean = false
)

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

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class UpToDate(val installedVersion: String, val latestTag: String) : UpdateState()
    data class UpdateAvailable(val installedVersion: String, val release: ReleaseInfo) : UpdateState()
    data class Failed(val message: String) : UpdateState()
}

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
    data class ReadyToInstall(val fileName: String) : DownloadState()
    data class NeedsPermission(val message: String) : DownloadState()
    data class Failed(val message: String, val fallbackUrl: String? = null) : DownloadState()
    data object Cancelled : DownloadState()
}

enum class AppSort(val label: String) {
    Featured("Featured"),
    NameAsc("A–Z"),
    NameDesc("Z–A"),
    Category("Category")
}

enum class ThemeMode(val label: String) {
    Dark("Dark"),
    System("System"),
    Light("Light")
}

enum class Tab(val label: String) {
    Home("Home"),
    Categories("Categories"),
    Search("Search"),
    Updates("Updates"),
    Submit("Submit")
}
