package com.openfree.store

import com.openfree.store.data.CatalogUtils
import com.openfree.store.data.ScreenshotGesturePolicy
import com.openfree.store.data.ScreenshotZoomState
import com.openfree.store.model.CachedApkInfo
import com.openfree.store.model.DownloadState
import com.openfree.store.model.InstallActionMode
import com.openfree.store.model.ReleaseAsset
import com.openfree.store.model.ReleaseInfo
import com.openfree.store.model.RepoHealth
import com.openfree.store.model.SelfUpdateDecision
import com.openfree.store.model.StoreApp
import com.openfree.store.model.ShizukuMode
import com.openfree.store.model.ThemeMode
import com.openfree.store.model.UpdateHistoryEntry
import com.openfree.store.model.UserBackupData
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

class CatalogUtilsTest {

    @Test
    fun isNewer_comparesSemanticVersionsAndPrefixedTags() {
        assertTrue(CatalogUtils.isNewer("v1.2.0", "1.1.9"))
        assertTrue(CatalogUtils.isNewer("v2.0", "1.9.9"))
        assertTrue(CatalogUtils.isNewer("v2026.12.1-bwpm", "2026.12.0"))
        assertFalse(CatalogUtils.isNewer("v1.2.0", "1.2.0"))
        assertFalse(CatalogUtils.isNewer("v1.1.0", "1.2.0"))
        assertFalse(CatalogUtils.isNewer("latest", "1.0.0"))
    }

    @Test
    fun isNewer_handlesHugeDateBasedNumbersWithoutOverflow() {
        assertTrue(CatalogUtils.isNewer("v202612310200", "202612310100"))
        assertFalse(CatalogUtils.isNewer("v202612310100", "202612310200"))
    }

    @Test
    fun apkScore_prefersPrimaryAbiOverUniversalAndWrongAbi() {
        val abis = listOf("arm64-v8a", "armeabi-v7a")
        val arm64 = CatalogUtils.apkScore("Seal-1.13.1-arm64-v8a-release.apk", abis, 34)
        val arm32 = CatalogUtils.apkScore("Seal-1.13.1-armeabi-v7a-release.apk", abis, 34)
        val universal = CatalogUtils.apkScore("Seal-1.13.1-universal-release.apk", abis, 34)
        val x8664 = CatalogUtils.apkScore("Seal-1.13.1-x86_64-release.apk", abis, 34)
        val debug = CatalogUtils.apkScore("Seal-1.13.1-arm64-v8a-debug.apk", abis, 34)
        val beta = CatalogUtils.apkScore("Seal-1.13.1-arm64-v8a-beta.apk", abis, 34)

        assertTrue(arm64 > arm32)
        assertTrue(arm32 > universal)
        assertTrue(universal > x8664)
        assertTrue(arm64 > debug)
        assertTrue(arm64 > beta)
    }

    @Test
    fun apkScore_handlesLocalSendX64AndArmNaming() {
        val x64Abis = listOf("x86_64", "x86")
        val x64Apk = CatalogUtils.apkScore("LocalSend-1.19.1-android-x64.apk", x64Abis, 34)
        val arm64Apk = CatalogUtils.apkScore("LocalSend-1.19.1-android-arm64v8.apk", x64Abis, 34)
        val arm32Apk = CatalogUtils.apkScore("LocalSend-1.19.1-android-arm32v7.apk", listOf("armeabi-v7a"), 34)
        assertTrue(x64Apk > arm64Apk)
        assertTrue(arm32Apk > 0)
    }

    @Test
    fun apkScore_doesNotConfuseX8664WithX86Only() {
        val x86OnlyAbis = listOf("x86")
        val x8664Score = CatalogUtils.apkScore("app-x86_64-release.apk", x86OnlyAbis, 34)
        val x86Score = CatalogUtils.apkScore("app-x86-release.apk", x86OnlyAbis, 34)
        assertTrue(x86Score > x8664Score)
    }

    @Test
    fun apkScore_doesNotMatchSubstringAllInWords() {
        val abis = listOf("arm64-v8a")
        val installWordScore = CatalogUtils.apkScore("installer-v1.0.apk", abis, 34)
        val universalAllScore = CatalogUtils.apkScore("app-all-release.apk", abis, 34)
        assertTrue(universalAllScore > installWordScore)
    }

    @Test
    fun apkScore_penalizesHigherApiLevelBuilds() {
        val abis = listOf("arm64-v8a")
        val okApi = CatalogUtils.apkScore("app-arm64-v8a-api28-release.apk", abis, 30)
        val tooNewApi = CatalogUtils.apkScore("app-arm64-v8a-api35-release.apk", abis, 30)
        assertTrue(okApi > tooNewApi)
    }

    @Test
    fun sanitizeApkFileName_stripsPathTraversalAndAddsExtension() {
        assertEquals("NewPipe_v0.29.4.apk", CatalogUtils.sanitizeApkFileName("../../NewPipe_v0.29.4.apk", "NewPipe"))
        assertEquals("My_App.apk", CatalogUtils.sanitizeApkFileName("", "My App"))
        assertEquals("app_release.apk", CatalogUtils.sanitizeApkFileName("folder/app release", "fallback"))
    }

    @Test
    fun validateAndNormalizeRepoSlug_handlesUrlsAndSlugs() {
        assertTrue(CatalogUtils.validateRepoSlug("Kamal-628/OpenFree-Store"))
        assertTrue(CatalogUtils.validateRepoSlug("TeamNewPipe/NewPipe"))
        assertFalse(CatalogUtils.validateRepoSlug("not-a-repo"))
        assertFalse(CatalogUtils.validateRepoSlug("https://github.com/a/b"))
        assertFalse(CatalogUtils.validateRepoSlug("a/b/c"))
        assertEquals("owner/repo", CatalogUtils.normalizeRepoInput("https://github.com/owner/repo.git"))
        assertEquals("owner/repo", CatalogUtils.normalizeRepoInput("github.com/owner/repo/"))
    }

    @Test
    fun formatHelpers_returnReadableStrings() {
        assertEquals("Unknown size", CatalogUtils.formatBytes(0))
        assertEquals("512 B", CatalogUtils.formatBytes(512))
        assertEquals("1 KB", CatalogUtils.formatBytes(1024))
        assertEquals("2.5 MB", CatalogUtils.formatBytes((2.5 * 1024 * 1024).toLong()))
        assertEquals("1.5k", CatalogUtils.formatCount(1520))
        assertEquals("42", CatalogUtils.formatCount(42))
        assertEquals("Hello%20world", CatalogUtils.encodeQueryParam("Hello world"))
        assertEquals("github.com", CatalogUtils.extractDownloadHost("https://github.com/a/b/releases/download/v1/app.apk"))
    }

    @Test
    fun formatRelativeAge_formatsDaysMonthsAndYears() {
        val now = Instant.parse("2026-12-31T00:00:00Z").toEpochMilli()
        assertEquals("today", CatalogUtils.formatRelativeAge("2026-12-30T20:00:00Z", now))
        assertEquals("1d ago", CatalogUtils.formatRelativeAge("2026-12-29T20:00:00Z", now))
        assertEquals("10d ago", CatalogUtils.formatRelativeAge("2026-12-20T20:00:00Z", now))
        assertEquals("2mo ago", CatalogUtils.formatRelativeAge("2026-10-20T00:00:00Z", now))
    }

    @Test
    fun evaluateSubmissionChecks_reportsPassAndFailStatesAccurately() {
        val healthy = RepoHealth(
            fullName = "org/app",
            description = "Nice app",
            stars = 100,
            openIssues = 5,
            licenseSpdx = "GPL-3.0",
            isPrivate = false,
            isArchived = false,
            pushedAt = "2026-12-20T00:00:00Z",
            htmlUrl = "https://github.com/org/app",
            defaultBranch = "main"
        )
        val rel = ReleaseInfo(
            tag = "v1.0.0",
            releaseName = "1.0.0",
            body = "",
            publishedAt = "2026-12-20T00:00:00Z",
            pageUrl = "https://github.com/org/app/releases/tag/v1.0.0",
            assets = listOf(ReleaseAsset("app-arm64.apk", "https://github.com/app.apk", 1024, 50, 100, true))
        )
        val okChecks = CatalogUtils.evaluateSubmissionChecks(healthy, rel)
        assertTrue(okChecks.all { it.passed })

        val badHealth = healthy.copy(isArchived = true, licenseSpdx = null)
        val badChecks = CatalogUtils.evaluateSubmissionChecks(badHealth, null, "No release")
        assertFalse(badChecks.all { it.passed })
        assertFalse(badChecks[1].passed) // archived
        assertFalse(badChecks[2].passed) // missing license
        assertFalse(badChecks[3].passed) // missing APK
    }

    @Test
    fun buildCatalogJsonEntry_producesValidSchemaObject() {
        val raw = CatalogUtils.buildCatalogJsonEntry(
            name = "Sample \"App\"",
            packageName = "org.example.sample",
            repo = "org/sample",
            category = "Tools",
            description = "A test app",
            license = "MIT"
        )
        val obj = JSONObject(raw)
        assertEquals("Sample \"App\"", obj.getString("name"))
        assertEquals("org.example.sample", obj.getString("packageName"))
        assertEquals("org/sample", obj.getString("repo"))
        assertEquals("MIT", obj.getString("license"))
        assertFalse(obj.getBoolean("featured"))
    }

    @Test
    fun updateHistory_roundTripsAndCapsAt25Entries() {
        val entries = (1..30).map { i ->
            UpdateHistoryEntry(
                timestampMillis = 1000L * i,
                checkedCount = 3,
                updatesFound = if (i % 2 == 0) 1 else 0,
                failedCount = 0,
                summary = "Check $i",
                updatedApps = if (i % 2 == 0) listOf("NewPipe v$i") else emptyList()
            )
        }
        val json = CatalogUtils.serializeUpdateHistory(entries)
        val parsed = CatalogUtils.parseUpdateHistory(json)
        assertEquals(25, parsed.size)
        assertEquals("Check 1", parsed.first().summary)
        assertEquals(listOf("NewPipe v2"), parsed[1].updatedApps)
        assertTrue(CatalogUtils.parseUpdateHistory("corrupt").isEmpty())
    }

    @Test
    fun stripMarkdownLite_cleansHeadingsLinksAndComments() {
        val raw = "<!-- hidden -->\n## Release Notes\n- Added [dark mode](https://example.com) **now**"
        val cleaned = CatalogUtils.stripMarkdownLite(raw)
        assertFalse(cleaned.contains("hidden"))
        assertFalse(cleaned.contains("https://"))
        assertTrue(cleaned.contains("Release Notes"))
        assertTrue(cleaned.contains("dark mode now"))
    }

    @Test
    fun catalogJsonAndCuratedCollections_areValidAndConsistent() {
        val candidates = listOf(
            File("src/main/assets/catalog.json"),
            File("app/src/main/assets/catalog.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("catalog.json not found from working directory")
        val arr = JSONArray(file.readText())
        assertEquals("Unexpected catalog count", 6_022, arr.length())
        val seenPkgs = mutableSetOf<String>()
        val seenRepos = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.getString("name")
            val pkg = obj.getString("packageName")
            val repo = obj.getString("repo")
            val color = obj.getString("color")
            val repoUrl = obj.optString("repoUrl", "")
            val srcType = obj.optString("sourceType", "github").ifBlank { "github" }
            val desc = obj.optString("description", "")
            val srcUrl = obj.optString("sourceUrl", ""); println("CHECKREC " + name + " | " + pkg + " | " + repo + " | " + srcType + " | desc=" + desc.length + " | icon=" + obj.optString("iconUrl","") + " | avatar=" + obj.optString("avatarUrl","") + " | src=" + srcUrl + " | repoUrl=" + repoUrl)
            assertTrue(
                "Unsafe or invalid catalog record: $name ($pkg)",
                CatalogUtils.isValidCatalogRecord(
                    name = name,
                    packageName = pkg,
                    repo = repo,
                    sourceType = srcType,
                    description = desc,
                    iconUrl = obj.optString("iconUrl", ""),
                    avatarUrl = obj.optString("avatarUrl", ""),
                    sourceUrl = srcUrl,
                    repoUrl = repoUrl,
                    screenshots = obj.optJSONArray("screenshots")?.let { shots ->
                        (0 until shots.length()).map { shots.getString(it) }
                    }.orEmpty()
                )
            )
            assertTrue("Name blank at index $i", name.isNotBlank())
            assertTrue("Duplicate packageName: $pkg", seenPkgs.add(pkg.lowercase()))
            assertTrue("Duplicate repo: $repo", seenRepos.add(repo.lowercase()))
            if (srcType == "github") {
                assertTrue("Invalid GitHub repo slug for $name: $repo", CatalogUtils.validateRepoSlug(repo))
            } else {
                assertTrue("Invalid source repo slug for $name: $repo", CatalogUtils.validateSourceRepoSlug(repo))
            }
            if (repoUrl.isNotEmpty()) {
                assertTrue("Non-HTTPS repoUrl for $name: $repoUrl", repoUrl.startsWith("https://"))
            }
            assertTrue("Invalid hex color for $name: $color", Regex("^#[0-9A-Fa-f]{6}$").matches(color))
            val iconUrl = obj.optString("iconUrl", "")
            val avatarUrl = obj.optString("avatarUrl", "")
            assertTrue("Missing or non-HTTPS iconUrl for $name: $iconUrl", iconUrl.startsWith("https://"))
            assertTrue("Missing or non-HTTPS avatarUrl for $name: $avatarUrl", avatarUrl.startsWith("https://"))
            val afArr = obj.optJSONArray("antiFeatures")
            if (afArr != null) {
                for (j in 0 until afArr.length()) {
                    val af = afArr.getString(j)
                    assertFalse("Disallowed anti-feature $af on $name", af in CatalogUtils.EXCLUDED_ANTI_FEATURES)
                    assertTrue("Unknown anti-feature label $af on $name", af in CatalogUtils.ALLOWED_LABELED_ANTI_FEATURES)
                }
            }
            val ssArr = obj.optJSONArray("screenshots")
            if (ssArr != null) {
                assertTrue("Too many screenshots for $name: ${ssArr.length()}", ssArr.length() <= CatalogUtils.MAX_SCREENSHOTS_PER_APP)
                val seenSs = mutableSetOf<String>()
                for (j in 0 until ssArr.length()) {
                    val s = ssArr.getString(j)
                    assertTrue("Non-HTTPS screenshot for $name: $s", s.startsWith("https://"))
                    assertTrue("Duplicate screenshot for $name: $s", seenSs.add(s))
                }
            }
            assertEquals(
                "Hard-excluded app found in catalog: $name ($pkg)",
                null,
                CatalogUtils.checkHardExclusion(pkg, name, repo, srcUrl, desc)
            )
        }
        // Every curated collection package must exist in catalog.json
        CatalogUtils.curatedCollections.forEach { col ->
            assertTrue("Collection ${col.id} should not be empty", col.packageNames.isNotEmpty())
            col.packageNames.forEach { pkg ->
                assertTrue("Collection ${col.id} references missing package $pkg", pkg.lowercase() in seenPkgs)
            }
        }
    }

    @Test
    fun decideSelfUpdate_coversNewerEqualOlderSkippedSnoozedNoAssetAndManual() {
        val now = 100_000_000L
        val asset = ReleaseAsset("OpenFree-Store-v1.3.0.apk", "https://github.com/r/a.apk", 15_000_000L, 10, 100, true)
        val newerRel = ReleaseInfo("v1.3.0", "1.3.0", "Notes", "2026-12-31T00:00:00Z", "https://github.com/r", listOf(asset))
        val equalRel = newerRel.copy(tag = "v1.2.0")
        val olderRel = newerRel.copy(tag = "v1.1.0")
        val noAssetRel = newerRel.copy(assets = emptyList())

        assertTrue(
            CatalogUtils.decideSelfUpdate("1.2.0", newerRel, null, 0L, 0L, now, autoCheckEnabled = true, isManual = false)
                is SelfUpdateDecision.ShowPrompt
        )
        assertTrue(
            CatalogUtils.decideSelfUpdate("1.2.0", equalRel, null, 0L, 0L, now, autoCheckEnabled = true, isManual = false)
                is SelfUpdateDecision.UpToDate
        )
        assertTrue(
            CatalogUtils.decideSelfUpdate("1.2.0", olderRel, null, 0L, 0L, now, autoCheckEnabled = true, isManual = false)
                is SelfUpdateDecision.UpToDate
        )
        assertTrue(
            CatalogUtils.decideSelfUpdate("1.2.0", newerRel, "v1.3.0", 0L, 0L, now, autoCheckEnabled = true, isManual = false)
                is SelfUpdateDecision.Skipped
        )
        assertTrue(
            CatalogUtils.decideSelfUpdate("1.2.0", newerRel, null, now + 3600_000L, 0L, now, autoCheckEnabled = true, isManual = false)
                is SelfUpdateDecision.Snoozed
        )
        assertTrue(
            CatalogUtils.decideSelfUpdate("1.2.0", noAssetRel, null, 0L, 0L, now, autoCheckEnabled = true, isManual = false)
                is SelfUpdateDecision.NoApkAsset
        )
        assertTrue(
            CatalogUtils.decideSelfUpdate("1.2.0", newerRel, null, 0L, now - 60_000L, now, autoCheckEnabled = true, isManual = false)
                is SelfUpdateDecision.Throttled
        )
        assertTrue(
            CatalogUtils.decideSelfUpdate("1.2.0", newerRel, null, 0L, 0L, now, autoCheckEnabled = false, isManual = false)
                is SelfUpdateDecision.Disabled
        )
        // Manual check overrides disabled, throttle, skip, and snooze
        assertTrue(
            CatalogUtils.decideSelfUpdate("1.2.0", newerRel, "v1.3.0", now + 99999L, now - 1000L, now, autoCheckEnabled = false, isManual = true)
                is SelfUpdateDecision.ShowPrompt
        )
    }

    @Test
    fun resolveInstallActionMode_coversAllCacheAndInstallStates() {
        assertEquals(
            InstallActionMode.InstallCached,
            CatalogUtils.resolveInstallActionMode(installedVersion = null, cachedTag = "v1.2.0", cachedFileValid = true, latestTag = "v1.2.0")
        )
        assertEquals(
            InstallActionMode.InstallCachedOrUpdate,
            CatalogUtils.resolveInstallActionMode(installedVersion = null, cachedTag = "v1.2.0", cachedFileValid = true, latestTag = "v1.3.0")
        )
        assertEquals(
            InstallActionMode.Download,
            CatalogUtils.resolveInstallActionMode(installedVersion = null, cachedTag = "v1.2.0", cachedFileValid = false, latestTag = "v1.2.0")
        )
        assertEquals(
            InstallActionMode.InstallCachedUpdate,
            CatalogUtils.resolveInstallActionMode(installedVersion = "1.1.0", cachedTag = "v1.2.0", cachedFileValid = true, latestTag = "v1.2.0")
        )
        assertEquals(
            InstallActionMode.UpdateDownload,
            CatalogUtils.resolveInstallActionMode(installedVersion = "1.1.0", cachedTag = "v1.1.0", cachedFileValid = true, latestTag = "v1.3.0")
        )
        assertEquals(
            InstallActionMode.OpenInstalled,
            CatalogUtils.resolveInstallActionMode(installedVersion = "1.3.0", cachedTag = "v1.3.0", cachedFileValid = true, latestTag = "v1.3.0")
        )
        assertTrue(CatalogUtils.shouldCleanupCachedApk("1.3.0", "v1.3.0"))
        assertTrue(CatalogUtils.shouldCleanupCachedApk("1.4.0", "v1.3.0"))
        assertFalse(CatalogUtils.shouldCleanupCachedApk("1.2.0", "v1.3.0"))
        assertFalse(CatalogUtils.shouldCleanupCachedApk(null, "v1.3.0"))
    }

    @Test
    fun cachedApkSerialization_roundTripsAndHandlesCorruption() {
        val sample = mapOf(
            "org.example.app" to CachedApkInfo(
                packageName = "org.example.app",
                tag = "v1.3.0",
                assetName = "app-v1.3.0.apk",
                filePath = "/storage/app-v1.3.0.apk",
                sizeBytes = 12345678L,
                downloadedAtMillis = 1700000000000L
            )
        )
        val json = CatalogUtils.serializeCachedApks(sample)
        val parsed = CatalogUtils.parseCachedApks(json)
        assertEquals(1, parsed.size)
        assertEquals("v1.3.0", parsed["org.example.app"]?.tag)
        assertEquals(12345678L, parsed["org.example.app"]?.sizeBytes)
        assertTrue(CatalogUtils.parseCachedApks("invalid-json").isEmpty())
    }

    @Test
    fun downloadProgress_computesPercentAndActiveStates() {
        assertEquals(0, CatalogUtils.computeDownloadProgressPercent(0L, 1000L))
        assertEquals(50, CatalogUtils.computeDownloadProgressPercent(500L, 1000L))
        assertEquals(100, CatalogUtils.computeDownloadProgressPercent(1200L, 1000L))
        assertEquals(0, CatalogUtils.computeDownloadProgressPercent(-50L, 1000L))
        assertEquals(null, CatalogUtils.computeDownloadProgressPercent(500L, 0L))
        assertEquals(null, CatalogUtils.computeDownloadProgressPercent(500L, -10L))

        assertTrue(CatalogUtils.isDownloadActive(DownloadState.Resolving("Checking")))
        assertTrue(CatalogUtils.isDownloadActive(DownloadState.Downloading("a.apk", 42, 42, 100)))
        assertFalse(CatalogUtils.isDownloadActive(DownloadState.ReadyToInstall("a.apk")))
        assertFalse(CatalogUtils.isDownloadActive(DownloadState.Failed("err")))
        assertFalse(CatalogUtils.isDownloadActive(DownloadState.Cancelled))
        assertFalse(CatalogUtils.isDownloadActive(DownloadState.Idle))
    }

    @Test
    fun wifiOnlyCheck_blocksMeteredWhenEnabled() {
        assertTrue(CatalogUtils.canStartDownloadOnNetwork(wifiOnly = false, isUnmeteredNetwork = false))
        assertTrue(CatalogUtils.canStartDownloadOnNetwork(wifiOnly = false, isUnmeteredNetwork = true))
        assertTrue(CatalogUtils.canStartDownloadOnNetwork(wifiOnly = true, isUnmeteredNetwork = true))
        assertFalse(CatalogUtils.canStartDownloadOnNetwork(wifiOnly = true, isUnmeteredNetwork = false))
    }

    @Test
    fun searchHistoryAndRecentlyViewed_deduplicateAndCap() {
        val sh1 = CatalogUtils.addSearchHistoryItem(emptyList(), "vpn")
        val sh2 = CatalogUtils.addSearchHistoryItem(sh1, "maps")
        val sh3 = CatalogUtils.addSearchHistoryItem(sh2, "  VPN  ")
        assertEquals(listOf("VPN", "maps"), sh3)
        // Too short (<2 chars) ignored
        assertEquals(sh3, CatalogUtils.addSearchHistoryItem(sh3, "a"))
        val cappedSh = (1..15).fold(emptyList<String>()) { acc, i -> CatalogUtils.addSearchHistoryItem(acc, "term$i", maxItems = 10) }
        assertEquals(10, cappedSh.size)
        assertEquals("term15", cappedSh.first())

        val rv = (1..12).fold(emptyList<String>()) { acc, i -> CatalogUtils.addRecentlyViewed(acc, "pkg.$i", maxItems = 8) }
        assertEquals(8, rv.size)
        assertEquals("pkg.12", rv.first())
        assertEquals("pkg.5", CatalogUtils.addRecentlyViewed(rv, "pkg.5", maxItems = 8).first())
    }

    @Test
    fun findSimilarApps_excludesSelfAndPrefersCategoryThenLicense() {
        val target = StoreApp("A", "p.a", "o/a", "Security", "d", "GPL-3.0", true, "#000000")
        val sameCat = StoreApp("B", "p.b", "o/b", "Security", "d", "MIT", false, "#000000")
        val sameLic = StoreApp("C", "p.c", "o/c", "Media", "d", "GPL-3.0", true, "#000000")
        val other = StoreApp("D", "p.d", "o/d", "Travel", "d", "Apache-2.0", true, "#000000")

        val similar = CatalogUtils.findSimilarApps(target, listOf(target, other, sameLic, sameCat), limit = 2)
        assertEquals(listOf("p.b", "p.c"), similar.map { it.packageName })
    }

    @Test
    fun offlineReleaseCache_roundTripsAndHandlesCorruption() {
        val rel = ReleaseInfo(
            tag = "v2.4.1",
            releaseName = "Release 2.4.1",
            body = "Bug fixes",
            publishedAt = "2026-12-30T10:00:00Z",
            pageUrl = "https://github.com/org/app/releases/tag/v2.4.1",
            assets = listOf(ReleaseAsset("app-arm64.apk", "https://github.com/org/app/a.apk", 2048L, 99, 100, true)),
            fetchedAtMillis = 1700000000000L
        )
        val raw = CatalogUtils.serializeReleaseCache(mapOf("org/app" to rel))
        val parsed = CatalogUtils.parseReleaseCache(raw)
        assertEquals("v2.4.1", parsed["org/app"]?.tag)
        assertEquals("app-arm64.apk", parsed["org/app"]?.recommendedAsset?.name)
        assertTrue(CatalogUtils.parseReleaseCache("{broken").isEmpty())
    }

    @Test
    fun userBackupJson_roundTripsAndRejectsInvalidInput() {
        val original = UserBackupData(
            version = 1,
            favorites = setOf("org.schabi.newpipe", "app.organicmaps"),
            themeMode = ThemeMode.Light,
            autoCheckUpdates = true,
            wifiOnlyDownloads = true,
            searchHistory = listOf("VPN", "Notes"),
            recentlyViewed = listOf("org.schabi.newpipe"),
            updateHistory = listOf(UpdateHistoryEntry(1000L, 2, 1, 0, "1 update found", listOf("NewPipe v0.29.4")))
        )
        val json = CatalogUtils.exportUserBackupJson(original)
        val restored = CatalogUtils.parseUserBackupJson(json)
        assertTrue(restored != null)
        assertEquals(original.favorites, restored!!.favorites)
        assertEquals(ThemeMode.Light, restored.themeMode)
        assertTrue(restored.autoCheckUpdates)
        assertTrue(restored.wifiOnlyDownloads)
        assertEquals(original.searchHistory, restored.searchHistory)
        assertEquals(original.recentlyViewed, restored.recentlyViewed)
        assertEquals(1, restored.updateHistory.size)

        assertEquals(null, CatalogUtils.parseUserBackupJson("not json"))
        assertEquals(null, CatalogUtils.parseUserBackupJson("{\"unrelated\": 123}"))
    }

    @Test
    fun sortApps_ordersByStarsDownloadsNameAndCategory() {
        val a = StoreApp("Alpha", "p.a", "o/a", "Tools", "d", "MIT", featured = false, "#000000", stars = 100, latestDownloads = 5000)
        val b = StoreApp("Beta", "p.b", "o/b", "Media", "d", "GPL-3.0", featured = true, "#000000", stars = 500, latestDownloads = 200)
        val c = StoreApp("Gamma", "p.c", "o/c", "Media", "d", "Apache-2.0", featured = false, "#000000", stars = 2000, latestDownloads = 1000)
        val list = listOf(a, b, c)

        assertEquals(listOf("p.b", "p.c", "p.a"), CatalogUtils.sortApps(list, com.openfree.store.model.AppSort.Featured).map { it.packageName })
        assertEquals(listOf("p.c", "p.b", "p.a"), CatalogUtils.sortApps(list, com.openfree.store.model.AppSort.MostStarred).map { it.packageName })
        assertEquals(listOf("p.a", "p.c", "p.b"), CatalogUtils.sortApps(list, com.openfree.store.model.AppSort.MostDownloaded).map { it.packageName })
        assertEquals(listOf("p.a", "p.b", "p.c"), CatalogUtils.sortApps(list, com.openfree.store.model.AppSort.NameAsc).map { it.packageName })
        assertEquals(listOf("p.c", "p.b", "p.a"), CatalogUtils.sortApps(list, com.openfree.store.model.AppSort.NameDesc).map { it.packageName })
        assertEquals(listOf("p.c", "p.b", "p.a"), CatalogUtils.sortApps(list, com.openfree.store.model.AppSort.Category).map { it.packageName })
    }

    @Test
    fun multiSourceStoreApp_resolvesLabelAndCacheKey() {
        val gh = StoreApp("NewPipe", "org.schabi.newpipe", "TeamNewPipe/NewPipe", "Media", "d", "GPL-3.0", true, "#E53935")
        val fd = StoreApp("Aurora Store", "com.aurora.store", "whyorean/AuroraStore", "Tools", "d", "GPL-3.0", true, "#1565C0", sourceType = "fdroid")
        val gl = StoreApp("BT Remote", "com.atharok.btremote", "Atharok/BtRemote", "Tools", "d", "GPL-3.0", false, "#00897B", sourceType = "gitlab", sourceUrl = "Atharok/BtRemote")
        val cb = StoreApp("Transistor", "org.y20k.transistor", "y20k/transistor", "Media", "d", "MIT", false, "#E53935", sourceType = "codeberg", sourceUrl = "y20k/transistor")

        assertEquals("GitHub", gh.sourceLabel)
        assertEquals("TeamNewPipe/NewPipe", gh.releaseCacheKey)
        assertEquals("F-Droid", fd.sourceLabel)
        assertEquals("fdroid:com.aurora.store:whyorean/AuroraStore", fd.releaseCacheKey)
        assertEquals("GitLab", gl.sourceLabel)
        assertEquals("Codeberg", cb.sourceLabel)
    }

    @Test
    fun countFormattingAndDownloadAggregation_areExactAndHonest() {
        assertEquals("0", CatalogUtils.formatCountLong(0L))
        assertEquals("0", CatalogUtils.formatCountLong(-5L))
        assertEquals("950", CatalogUtils.formatCountLong(950L))
        assertEquals("1.2k", CatalogUtils.formatCountLong(1_234L))
        assertEquals("3.4M", CatalogUtils.formatCountLong(3_420_000L))
        assertEquals("1.2B", CatalogUtils.formatCountLong(1_200_000_000L))
        assertEquals("19,000,622", CatalogUtils.formatExactCount(19_000_622L))
        assertEquals("0", CatalogUtils.formatExactCount(-10L))

        val assets = listOf(
            ReleaseAsset("app-arm64.apk", "https://example.com/1.apk", 100L, 1_500, 100, true),
            ReleaseAsset("app-universal.APK", "https://example.com/2.APK", 120L, 500, 50, false),
            ReleaseAsset("app.apk.sha256", "https://example.com/sum", 64L, 999, 0, false),
            ReleaseAsset("source.tar.gz", "https://example.com/src", 500L, 250, 0, false)
        )
        assertEquals(2_000L, CatalogUtils.sumApkDownloadCounts(assets))

        val withTotal = StoreApp("T", "p.t", "o/t", "Tools", "d", "MIT", false, "#000000", latestDownloads = 100, totalDownloads = 9_000L)
        val latestOnly = StoreApp("L", "p.l", "o/l", "Tools", "d", "MIT", false, "#000000", latestDownloads = 500, totalDownloads = 0L)
        assertEquals(listOf("p.t", "p.l"), CatalogUtils.sortApps(listOf(latestOnly, withTotal), com.openfree.store.model.AppSort.MostDownloaded).map { it.packageName })
        assertEquals(9_000L, withTotal.effectiveDownloads)
        assertEquals(500L, latestOnly.effectiveDownloads)
    }

    @Test
    fun carouselMotionMath_scalesAndFadesSmoothly() {
        assertEquals(1.0f, CatalogUtils.computeCarouselScale(0f, 500f), 0.0001f)
        assertEquals(0.93f, CatalogUtils.computeCarouselScale(500f, 500f), 0.0001f)
        assertEquals(0.93f, CatalogUtils.computeCarouselScale(900f, 500f), 0.0001f)
        assertEquals(1.0f, CatalogUtils.computeCarouselScale(200f, 0f), 0.0001f)

        assertEquals(1.0f, CatalogUtils.computeCarouselAlpha(0f, 500f), 0.0001f)
        assertEquals(0.82f, CatalogUtils.computeCarouselAlpha(-500f, 500f), 0.0001f)
        assertEquals(0.82f, CatalogUtils.computeCarouselAlpha(900f, 500f), 0.0001f)
        assertEquals(1.0f, CatalogUtils.computeCarouselAlpha(200f, -10f), 0.0001f)
    }

    @Test
    fun paginateWindow_capsListSafelyAcrossEdgeCases() {
        val items = (1..150).toList()
        assertEquals(emptyList<Int>(), CatalogUtils.paginateWindow(emptyList<Int>(), 60))
        assertEquals(emptyList<Int>(), CatalogUtils.paginateWindow(items, 0))
        assertEquals(emptyList<Int>(), CatalogUtils.paginateWindow(items, -5))
        assertEquals(60, CatalogUtils.paginateWindow(items, 60).size)
        assertEquals(150, CatalogUtils.paginateWindow(items, 150).size)
        assertEquals(150, CatalogUtils.paginateWindow(items, 500).size)
        assertEquals((1..60).toList(), CatalogUtils.paginateWindow(items, CatalogUtils.CATALOG_PAGE_SIZE))
    }

    @Test
    fun storeAppPrecomputedLabels_fallBackCleanlyWhenUnset() {
        val raw = StoreApp("newpipe", "org.schabi.newpipe", "TeamNewPipe/NewPipe", "Media", "d", "GPL-3.0", true, "#E53935")
        assertEquals("Media • GPL-3.0", raw.metaLine)
        assertEquals("N", raw.monogram)

        val pre = raw.copy(
            precomputedMetaLine = "Media • GPL-3.0",
            precomputedStarsLabel = "34.2k",
            precomputedDownloadsLabel = "19.0M",
            precomputedMonogram = "N"
        )
        assertEquals("Media • GPL-3.0", pre.metaLine)
        assertEquals("34.2k", pre.precomputedStarsLabel)
        assertEquals("19.0M", pre.precomputedDownloadsLabel)
        assertEquals("N", pre.monogram)
    }

    @Test
    fun waveAndCompletionMotionMath_stayBoundedAndAccurate() {
        assertEquals(0f, CatalogUtils.computeWaveY(0f, 0f, 10f, cycles = 2f), 0.0001f)
        assertEquals(10f, CatalogUtils.computeWaveY(0.125f, 0f, 10f, cycles = 2f), 0.001f)
        assertEquals(-10f, CatalogUtils.computeWaveY(0.375f, 0f, 10f, cycles = 2f), 0.001f)
        assertEquals(0f, CatalogUtils.computeWaveY(0.5f, 0f, 0f, cycles = 2f), 0.0001f)
        assertEquals(0f, CatalogUtils.computeWaveY(0.5f, 0f, 10f, cycles = 0f), 0.0001f)

        assertEquals(0.06f, CatalogUtils.computeAuroraRibbonAlpha(-1f), 0.0001f)
        assertEquals(0.06f, CatalogUtils.computeAuroraRibbonAlpha(0f), 0.0001f)
        assertEquals(0.12f, CatalogUtils.computeAuroraRibbonAlpha(0.5f), 0.0001f)
        assertEquals(0.18f, CatalogUtils.computeAuroraRibbonAlpha(1f), 0.0001f)
        assertEquals(0.18f, CatalogUtils.computeAuroraRibbonAlpha(2f), 0.0001f)

        assertEquals(0f, CatalogUtils.computeCheckmarkProgress(-0.5f), 0.0001f)
        assertEquals(0f, CatalogUtils.computeCheckmarkProgress(0f), 0.0001f)
        assertEquals(0.875f, CatalogUtils.computeCheckmarkProgress(0.5f), 0.0001f)
        assertEquals(1f, CatalogUtils.computeCheckmarkProgress(1f), 0.0001f)
        assertEquals(1f, CatalogUtils.computeCheckmarkProgress(1.5f), 0.0001f)
    }

    @Test
    fun downloadProgressAndFormat_handlesUnknownTotalAndZeroBytesHonesty() {
        // Content-Length missing (-1) -> fall back to API asset size (15.6 MB)
        assertEquals(16_351_098L, CatalogUtils.effectiveTotalBytes(-1L, 16_351_098L))
        assertEquals(16_351_098L, CatalogUtils.effectiveTotalBytes(0L, 16_351_098L))
        assertEquals(10_000_000L, CatalogUtils.effectiveTotalBytes(10_000_000L, 16_351_098L))
        assertEquals(0L, CatalogUtils.effectiveTotalBytes(-1L, 0L))

        // 0 bytes downloaded MUST print "0 B", never "Unknown size"
        assertEquals("0 B", CatalogUtils.formatDownloadedBytes(0L))
        assertEquals("0% • 0 B / 15.6 MB", CatalogUtils.formatDownloadProgressLine(0L, 16_351_098L, 0))
        assertEquals("50% • 7.8 MB / 15.6 MB", CatalogUtils.formatDownloadProgressLine(8_175_549L, 16_351_098L, 50))
        assertEquals("Paused • 50% • 7.8 MB / 15.6 MB", CatalogUtils.formatDownloadProgressLine(8_175_549L, 16_351_098L, 50, paused = true))
        // Both unknown -> indeterminate bytes only, no fake % or "Unknown size"
        assertEquals("3.0 MB", CatalogUtils.formatDownloadProgressLine(3L * 1024 * 1024, 0L, null))
    }

    @Test
    fun redirectAndRateLimitHelpers_followHttpsAndRejectInsecureHops() {
        assertTrue(CatalogUtils.isRedirectStatus(301))
        assertTrue(CatalogUtils.isRedirectStatus(302))
        assertTrue(CatalogUtils.isRedirectStatus(307))
        assertTrue(CatalogUtils.isRedirectStatus(308))
        assertFalse(CatalogUtils.isRedirectStatus(200))
        assertFalse(CatalogUtils.isRedirectStatus(404))

        val githubHop = "https://release-assets.githubusercontent.com/pkg/OpenFree-Store-v1.4.2.apk"
        assertEquals(githubHop, CatalogUtils.resolveHttpRedirect("https://github.com/a/b/releases/download/v1.4.2/app.apk", githubHop))
        assertEquals("https://github.com/new/path.apk", CatalogUtils.resolveHttpRedirect("https://github.com/old/a.apk", "/new/path.apk"))
        assertEquals(null, CatalogUtils.resolveHttpRedirect("https://github.com/a.apk", "http://insecure.example.com/a.apk"))
        assertEquals(null, CatalogUtils.resolveHttpRedirect("https://github.com/a.apk", "https://user:pass@example.com/a.apk"))
        assertEquals(null, CatalogUtils.resolveHttpRedirect("https://github.com/a.apk", "https://127.0.0.1/a.apk"))
        assertEquals(null, CatalogUtils.resolveHttpRedirect("https://github.com/a.apk", ""))

        val now = 1_000_000_000L
        assertEquals(45L, CatalogUtils.parseRetryAfterSeconds("45", null, now))
        assertEquals(3600L, CatalogUtils.parseRetryAfterSeconds("99999", null, now))
        assertEquals(120L, CatalogUtils.parseRetryAfterSeconds(null, ((now + 120_000L) / 1000L).toString(), now))
        assertEquals(null, CatalogUtils.parseRetryAfterSeconds(null, null, now))
    }

    @Test
    fun safeHttpsAndCatalogValidation_rejectHostileUrlsAndOversizedFields() {
        assertTrue(CatalogUtils.isSafeHttpsUrl("https://github.com/openfree/store"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("http://github.com/openfree/store"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("javascript:alert(1)"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("data:text/html,hi"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("file:///etc/passwd"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("intent://example.com/#Intent;end"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("https://user:pass@example.com/app.apk"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("https://localhost/app.apk"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("https://printer/app.apk"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("https://10.0.0.1/app.apk"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("https://0177.0.0.1/app.apk"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("https://0x7f.0x0.0x0.0x1/app.apk"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("https://[::1]/app.apk"))
        assertFalse(CatalogUtils.isSafeHttpsUrl("https://xn--e1afmkfd.example/app.apk"))

        val validRecord = mapOf(
            "name" to "Example",
            "packageName" to "org.example.app",
            "repo" to "owner/example",
            "sourceType" to "github",
            "description" to "Open-source app",
            "iconUrl" to "https://raw.githubusercontent.com/owner/example/main/icon.png",
            "avatarUrl" to "https://github.com/owner.png",
            "sourceUrl" to "",
            "repoUrl" to "",
            "screenshots" to emptyList<String>()
        )
        fun validate(overrides: Map<String, Any?> = emptyMap()): Boolean {
            val values = validRecord + overrides
            @Suppress("UNCHECKED_CAST")
            return CatalogUtils.isValidCatalogRecord(
                name = values.getValue("name") as String,
                packageName = values.getValue("packageName") as String,
                repo = values.getValue("repo") as String,
                sourceType = values.getValue("sourceType") as String,
                description = values.getValue("description") as String,
                iconUrl = values.getValue("iconUrl") as String,
                avatarUrl = values.getValue("avatarUrl") as String,
                sourceUrl = values.getValue("sourceUrl") as String,
                repoUrl = values.getValue("repoUrl") as String,
                screenshots = values.getValue("screenshots") as List<String>
            )
        }
        assertTrue(validate())
        assertFalse(validate(mapOf("iconUrl" to "https://127.0.0.1/icon.png")))
        assertFalse(validate(mapOf("screenshots" to listOf("https://user:pass@example.com/shot.png"))))
        assertFalse(validate(mapOf("packageName" to "org.example;intent://evil")))
        assertFalse(validate(mapOf("description" to "x".repeat(CatalogUtils.MAX_CATALOG_DESCRIPTION_CHARS + 1))))
    }

    @Test
    fun apkIdentityVerification_failsClosedOnUnavailableOrMismatchedIdentity() {
        val expectedCert = "a".repeat(64)
        val otherCert = "b".repeat(64)
        assertTrue(
            CatalogUtils.verifyApkIdentity(
                "org.example.app", "org.example.app", setOf(expectedCert), expectedCert
            )
        )
        assertFalse(
            CatalogUtils.verifyApkIdentity(
                "org.example.app", "org.attacker.app", setOf(expectedCert), expectedCert
            )
        )
        assertFalse(
            CatalogUtils.verifyApkIdentity(
                "org.example.app", "org.example.app", setOf(otherCert), expectedCert
            )
        )
        assertFalse(
            CatalogUtils.verifyApkIdentity(
                "org.example.app", "org.example.app", emptySet(), null
            )
        )
        assertFalse(
            CatalogUtils.verifyApkIdentity(
                "org.example.app", "org.example.app", setOf(expectedCert), null,
                installedCertSha256s = setOf(otherCert)
            )
        )
        assertFalse(
            CatalogUtils.verifyApkIdentity(
                "org.example.app", "org.example.app", setOf(expectedCert), "not-a-hash"
            )
        )
    }

    @Test
    fun apkVerificationAndSha256_catchCorruptEmptyHtmlAndMismatch() {
        val zipHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        val htmlHeader = "<!DO".toByteArray()
        val validSha = "a53045701583088f6a1f7627c6d836084d762afb6d8db78139efa0eac7c7cd9f"

        assertTrue(CatalogUtils.verifyApkFileBasics(16_351_098L, 16_351_098L, zipHeader).first)
        assertTrue(CatalogUtils.verifyApkFileBasics(500_000L, 0L, zipHeader).first)
        assertFalse(CatalogUtils.verifyApkFileBasics(0L, 100L, zipHeader).first)
        assertFalse(CatalogUtils.verifyApkFileBasics(500L, 500L, htmlHeader).first)
        assertFalse(CatalogUtils.verifyApkFileBasics(1000L, 2000L, zipHeader).first)

        assertEquals(validSha, CatalogUtils.parseSha256Digest("sha256:$validSha"))
        assertEquals(validSha, CatalogUtils.parseSha256Digest(validSha.uppercase()))
        assertEquals("", CatalogUtils.parseSha256Digest("sha256:not-a-valid-hash"))
        assertTrue(CatalogUtils.verifySha256Match(validSha, "sha256:$validSha"))
        assertFalse(CatalogUtils.verifySha256Match("0".repeat(64), "sha256:$validSha"))
        assertFalse(CatalogUtils.verifySha256Match(validSha, "sha256:invalid"))
        assertTrue(CatalogUtils.verifySha256Match("0".repeat(64), "")) // honest pass when API has no digest

        // Retry state machine & self-update version detection (1.4.0 -> 1.4.1 / 1.4.2)
        assertFalse(CatalogUtils.canStartOrRetryDownload(DownloadState.Resolving("x")))
        assertFalse(CatalogUtils.canStartOrRetryDownload(DownloadState.Downloading("a.apk", 10, 10, 100)))
        assertFalse(CatalogUtils.canStartOrRetryDownload(DownloadState.Verifying("a.apk")))
        assertTrue(CatalogUtils.canStartOrRetryDownload(DownloadState.Failed("err")))
        assertTrue(CatalogUtils.canStartOrRetryDownload(DownloadState.Cancelled))
        assertTrue(CatalogUtils.canStartOrRetryDownload(DownloadState.Idle))

        assertTrue(CatalogUtils.isNewer("v1.4.1", "1.4.0"))
        assertTrue(CatalogUtils.isNewer("v1.4.2", "1.4.0"))
        assertTrue(CatalogUtils.isNewer("v1.4.2", "1.4.1"))
        assertFalse(CatalogUtils.isNewer("v1.4.2", "1.4.2"))
    }

    @Test
    fun staleTempCleanupAndSigningMatch_protectActiveAndCatchKeyMismatch() {
        val now = 10L * 24 * 60 * 60 * 1000L
        val oldTime = now - (8L * 24 * 60 * 60 * 1000L)
        val freshTime = now - (2L * 60 * 60 * 1000L)

        // Old .part file -> delete; fresh .part -> keep; active .part -> keep
        assertTrue(CatalogUtils.isStaleTempFile("app.apk.part", oldTime, now, emptySet(), emptySet()))
        assertFalse(CatalogUtils.isStaleTempFile("app.apk.part", freshTime, now, emptySet(), emptySet()))
        assertFalse(CatalogUtils.isStaleTempFile("app.apk.part", oldTime, now, emptySet(), setOf("app.apk.part")))
        // Referenced cached .apk -> keep; orphaned old .apk -> delete; unrelated file -> keep
        assertFalse(CatalogUtils.isStaleTempFile("keep.apk", oldTime, now, setOf("keep.apk"), emptySet()))
        assertTrue(CatalogUtils.isStaleTempFile("orphan.apk", oldTime, now, setOf("keep.apk"), emptySet()))
        assertFalse(CatalogUtils.isStaleTempFile("notes.txt", oldTime, now, emptySet(), emptySet()))

        // Signing cert matching (INSTALL_FAILED_UPDATE_INCOMPATIBLE protection)
        assertEquals(null, CatalogUtils.signingCertsMatch(emptySet(), setOf("aa")))
        assertEquals(null, CatalogUtils.signingCertsMatch(setOf("aa"), emptySet()))
        assertEquals(true, CatalogUtils.signingCertsMatch(setOf("AABB"), setOf("aabb")))
        assertEquals(false, CatalogUtils.signingCertsMatch(setOf("debugkey"), setOf("releasekey")))

        // Debug DN detection + pinned release cert format
        assertTrue(CatalogUtils.isDebugSigningDn("CN=Android Debug,O=Android,C=US"))
        assertFalse(CatalogUtils.isDebugSigningDn("CN=OpenFree Store,OU=Open Source,O=OpenFree,C=IN"))
        assertFalse(CatalogUtils.isDebugSigningDn(""))
        assertEquals(64, CatalogUtils.PINNED_RELEASE_CERT_SHA256.length)
        assertTrue(CatalogUtils.PINNED_RELEASE_CERT_SHA256.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun hardExclusions_blockMorpheRevancedAndModdedClients() {
        assertTrue(CatalogUtils.checkHardExclusion("app.morphe.manager", "Morphe Manager", "morpheapp/morphe-manager") != null)
        assertTrue(CatalogUtils.checkHardExclusion("com.example.x", "My Morphe App", "org/app") != null)
        assertTrue(CatalogUtils.checkHardExclusion("app.revanced.manager", "ReVanced Manager", "ReVanced/revanced-manager") != null)
        assertTrue(CatalogUtils.checkHardExclusion("com.mgoogle.android.gms", "Vanced microG", "TeamVanced/VancedMicroG") != null)
        assertTrue(CatalogUtils.checkHardExclusion("bluepie.ad_silence", "Ad-silence", "aghontpi/ad-silence") != null)
        assertTrue(CatalogUtils.checkHardExclusion("com.nikhil.yt", "Velune", "foo/bar") != null)
        assertTrue(CatalogUtils.checkHardExclusion("com.foo.app", "Free Music", "foo/bar", description = "Patched Spotify client") != null)
        assertTrue(CatalogUtils.checkHardExclusion("com.foo.key", "Tool", "foo/bar", description = "WiFi keygen generator") != null)
        assertEquals(null, CatalogUtils.checkHardExclusion("org.schabi.newpipe", "NewPipe", "TeamNewPipe/NewPipe", description = "Lightweight streaming frontend"))
        assertEquals(null, CatalogUtils.checkHardExclusion("org.fossify.gallery", "Fossify Gallery", "FossifyOrg/Gallery", description = "Ad-free photo gallery"))
    }

    @Test
    fun multiSourceUrlsAndAntiFeatures_resolveHonestly() {
        val cb = StoreApp(
            name = "CoMaps", packageName = "app.comaps", repo = "comaps/comaps",
            category = "Travel", description = "Maps", license = "GPL-3.0",
            featured = false, color = "#2E7D32", sourceType = "codeberg", sourceUrl = "comaps/comaps"
        )
        assertEquals("https://codeberg.org/comaps/comaps", cb.sourceRepoWebUrl)
        assertEquals("codeberg.org/comaps/comaps", cb.sourceRepoDisplay)
        assertEquals("https://codeberg.org/comaps/comaps/releases", cb.releasePageFallbackUrl)
        assertFalse(cb.isGithubHostedRepo)
        assertTrue(cb.isPureFoss)

        val fdGitlab = StoreApp(
            name = "SubApp", packageName = "org.sub.app", repo = "group/sub/app",
            category = "Tools", description = "d", license = "GPL-3.0",
            featured = false, color = "#00897B", sourceType = "fdroid", sourceUrl = "org.sub.app",
            repoUrl = "https://gitlab.com/group/sub/app", antiFeatures = listOf("NonFreeNet")
        )
        assertTrue(CatalogUtils.validateSourceRepoSlug("group/sub/app"))
        assertTrue(CatalogUtils.validateSourceRepoSlug("~user/app"))
        assertEquals("https://gitlab.com/group/sub/app", fdGitlab.sourceRepoWebUrl)
        assertEquals("https://f-droid.org/packages/org.sub.app/", fdGitlab.releasePageFallbackUrl)
        assertFalse(fdGitlab.isPureFoss)
        assertTrue(CatalogUtils.antiFeatureLabel("NonFreeNet").contains("non-free", ignoreCase = true))
        assertTrue(CatalogUtils.antiFeatureLabel("TetheredNet").contains("server", ignoreCase = true))
        assertEquals("Stars: unknown", CatalogUtils.formatStatOrUnknown(0L, "Stars"))
        assertEquals("1,250 Stars", CatalogUtils.formatStatOrUnknown(1250L, "Stars"))
    }

    @Test
    fun precomputedSearchAndLargePagination_workFastAndAccurately() {
        val sampleApps = (1..5500).map { i ->
            val src = if (i % 2 == 0) "F-Droid" else "GitHub"
            val name = if (i == 4200) "WireGuard Tunnel" else "App $i"
            val cat = if (i == 4200) "Security" else "Tools"
            val lic = if (i % 3 == 0) "MIT" else "GPL-3.0"
            StoreApp(
                name = name,
                packageName = "org.example.app$i",
                repo = "org/app$i",
                category = cat,
                description = "Sample FOSS app $i",
                license = lic,
                featured = i == 1,
                color = "#00897B",
                sourceType = if (i % 2 == 0) "fdroid" else "github",
                precomputedSearchIndex = CatalogUtils.buildSearchIndex(
                    name, cat, lic, "Sample FOSS app $i", "org/app$i", "org.example.app$i", src
                )
            )
        }

        fun shizukuModeParsingFilteringAndSearch_areSafeAndExplicit() {
            assertEquals(ShizukuMode.REQUIRED, ShizukuMode.fromValue("required"))
            assertEquals(ShizukuMode.OPTIONAL, ShizukuMode.fromValue(" OPTIONAL "))
            assertEquals(ShizukuMode.NONE, ShizukuMode.fromValue(null))
            assertEquals(ShizukuMode.NONE, ShizukuMode.fromValue("future-value"))

            val required = StoreApp("Canta", "p.required", "owner/canta", "Tools", "d", "GPL-3.0", false, "#000000", shizukuMode = ShizukuMode.REQUIRED)
            val optional = StoreApp("Hail", "p.optional", "owner/hail", "Tools", "d", "GPL-3.0", false, "#000000", shizukuMode = ShizukuMode.OPTIONAL)
            val ordinary = StoreApp("Notes", "p.none", "owner/notes", "Tools", "d", "MIT", false, "#000000")

            assertEquals(listOf(required, optional), CatalogUtils.filterShizukuApps(listOf(required, optional, ordinary)))
            assertEquals(listOf(required), CatalogUtils.filterShizukuApps(listOf(required, optional, ordinary), ShizukuMode.REQUIRED))
            assertEquals(listOf(optional), CatalogUtils.filterShizukuApps(listOf(required, optional, ordinary), ShizukuMode.OPTIONAL))
            assertTrue(CatalogUtils.matchesSearch(required, "shizuku"))
            assertFalse(CatalogUtils.matchesSearch(ordinary, "shizuku"))
        }

        fun screenshotGesturePolicy_clampsIndexesResetsZoomAndArbitratesSwipes() {
            assertEquals(0, ScreenshotGesturePolicy.clampPageIndex(-1, 4))
            assertEquals(3, ScreenshotGesturePolicy.clampPageIndex(9, 4))
            assertEquals(0, ScreenshotGesturePolicy.clampPageIndex(9, 0))
            assertEquals(ScreenshotZoomState(), ScreenshotGesturePolicy.resetZoom())
            assertTrue(ScreenshotGesturePolicy.pagerSwipeEnabled(1f))
            assertTrue(ScreenshotGesturePolicy.pagerSwipeEnabled(1.01f))
            assertFalse(ScreenshotGesturePolicy.pagerSwipeEnabled(1.02f))
        }
        shizukuModeParsingFilteringAndSearch_areSafeAndExplicit(); screenshotGesturePolicy_clampsIndexesResetsZoomAndArbitratesSwipes()
        val hits = sampleApps.filter { CatalogUtils.matchesSearch(it, "wireguard f-droid security") }; assertEquals(1, hits.size)
        assertEquals("org.example.app4200", hits.first().packageName)
        assertEquals(60, CatalogUtils.paginateWindow(sampleApps, CatalogUtils.CATALOG_PAGE_SIZE).size)
        assertEquals(5500, CatalogUtils.paginateWindow(sampleApps, 6000).size)
    }

    @Test
    fun findSimilarApps_ranksFeaturedThenStarsThenName() {
        val target = StoreApp("T", "p.t", "o/t", "Security", "d", "GPL-3.0", true, "#000000")
        val lowStar = StoreApp("Alpha", "p.a", "o/a", "Security", "d", "GPL-3.0", false, "#000000", stars = 10)
        val highStar = StoreApp("Zeta", "p.z", "o/z", "Security", "d", "GPL-3.0", false, "#000000", stars = 5000)
        val featuredLow = StoreApp("Beta", "p.b", "o/b", "Security", "d", "MIT", true, "#000000", stars = 50)
        val result = CatalogUtils.findSimilarApps(target, listOf(target, lowStar, highStar, featuredLow), limit = 3)
        assertEquals(listOf("p.b", "p.z", "p.a"), result.map { it.packageName })
    }

    @Test
    fun collisionProofFilenames_andContentRange_andSlugTraversal() {
        val f1 = CatalogUtils.buildUniqueApkFileName("org.one.app", "v1.0", "app-release.apk", "One")
        val f2 = CatalogUtils.buildUniqueApkFileName("org.two.app", "v1.0", "app-release.apk", "Two")
        assertTrue(f1 != f2)
        assertTrue(f1.endsWith(".apk"))
        assertTrue(f2.endsWith(".apk"))
        assertFalse(f1.contains(".."))

        assertTrue(CatalogUtils.isValidContentRange("bytes 1024-2047/4096", 1024L))
        assertFalse(CatalogUtils.isValidContentRange("bytes 0-2047/4096", 1024L))
        assertFalse(CatalogUtils.isValidContentRange(null, 1024L))
        assertTrue(CatalogUtils.isValidContentRange(null, 0L))

        assertFalse(CatalogUtils.validateSourceRepoSlug("org/../etc/passwd"))
        assertFalse(CatalogUtils.validateSourceRepoSlug("org//repo"))
        assertFalse(CatalogUtils.validateSourceRepoSlug("org/repo/"))
        assertTrue(CatalogUtils.validateSourceRepoSlug("org/sub/repo"))
        assertTrue(CatalogUtils.validateSourceRepoSlug("~alice/app"))
    }

    @Test
    fun screenshotSanitization_dedupesCapsAndAttributesHonestly() {
        val raw = listOf(
            "http://insecure.example.com/1.png",
            "https://f-droid.org/repo/org.app/en-US/1.png",
            "https://f-droid.org/repo/org.app/en-US/1.png",
            "https://f-droid.org/repo/org.app/en-US/1.PNG",
            "https://f-droid.org/repo/org.app/en-US/#hash.png",
            "https://f-droid.org/repo/org.app/en-US/bad space.png",
            "https://f-droid.org/repo/org.app/en-US/2.png",
            "https://f-droid.org/repo/org.app/en-US/3.png",
            "https://f-droid.org/repo/org.app/en-US/4.png",
            "https://f-droid.org/repo/org.app/en-US/5.png",
            "https://f-droid.org/repo/org.app/en-US/6.png",
            "https://f-droid.org/repo/org.app/en-US/7.png"
        )
        val cleaned = CatalogUtils.sanitizeScreenshotUrls(raw)
        assertEquals(6, cleaned.size)
        assertEquals("https://f-droid.org/repo/org.app/en-US/1.png", cleaned.first())
        assertEquals("https://f-droid.org/repo/org.app/en-US/6.png", cleaned.last())

        assertEquals("F-Droid", CatalogUtils.screenshotSourceLabel("https://f-droid.org/repo/a.png"))
        assertEquals("IzzyOnDroid", CatalogUtils.screenshotSourceLabel("https://apt.izzysoft.de/fdroid/repo/a.jpg"))
        assertEquals("GitHub", CatalogUtils.screenshotSourceLabel("https://raw.githubusercontent.com/o/r/main/s.png"))
        assertEquals("Codeberg", CatalogUtils.screenshotSourceLabel("https://codeberg.org/o/r/raw/main/s.png"))
        assertEquals("GitLab", CatalogUtils.screenshotSourceLabel("https://gitlab.com/o/r/-/raw/main/s.png"))
        assertEquals("Official source", CatalogUtils.screenshotSourceLabel("not a valid url"))

        // Post-audit v1.5.0 exclusions
        assertTrue(CatalogUtils.checkHardExclusion("com.noaisu.loliSnatcher", "LoliSnatcher", "NO-ob/LoliSnatcher_Droid") != null)
        assertTrue(CatalogUtils.checkHardExclusion("moe.rukamori.archivetune", "ArchiveTune", "rukamori/ArchiveTune") != null)
        assertTrue(CatalogUtils.checkHardExclusion("com.abhinavxt.debforge", "DebForge", "AbhinavXT/debforge") != null)
        assertTrue(CatalogUtils.checkHardExclusion("io.github.jqssun.gpssetter", "GPS Setter", "jqssun/gps-setter") != null)
        assertTrue(CatalogUtils.checkHardExclusion("com.test.x", "Tool", "org/x", description = "An Xposed module for tweaks") != null)
        assertTrue(CatalogUtils.checkHardExclusion("com.test.y", "Reader", "org/y", description = "Browse booru and doujinshi") != null)
        assertTrue(CatalogUtils.checkHardExclusion("com.test.z", "DL", "org/z", description = "Download from Anna's Archive") != null)
        assertTrue(CatalogUtils.checkHardExclusion("com.test.m", "Music", "org/m", description = "Unofficial YouTube Music client") != null)
    }
}
