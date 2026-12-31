package com.openfree.store

import com.openfree.store.data.CatalogUtils
import com.openfree.store.model.ReleaseAsset
import com.openfree.store.model.ReleaseInfo
import com.openfree.store.model.RepoHealth
import com.openfree.store.model.UpdateHistoryEntry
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
        assertTrue("Catalog should contain apps", arr.length() >= 20)
        val seenPkgs = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.getString("name")
            val pkg = obj.getString("packageName")
            val repo = obj.getString("repo")
            val color = obj.getString("color")
            assertTrue("Name blank at index $i", name.isNotBlank())
            assertTrue("Duplicate packageName: $pkg", seenPkgs.add(pkg))
            assertTrue("Invalid repo slug for $name: $repo", CatalogUtils.validateRepoSlug(repo))
            assertTrue("Invalid hex color for $name: $color", Regex("^#[0-9A-Fa-f]{6}$").matches(color))
        }
        // Every curated collection package must exist in catalog.json
        CatalogUtils.curatedCollections.forEach { col ->
            assertTrue("Collection ${col.id} should not be empty", col.packageNames.isNotEmpty())
            col.packageNames.forEach { pkg ->
                assertTrue("Collection ${col.id} references missing package $pkg", pkg in seenPkgs)
            }
        }
    }
}
