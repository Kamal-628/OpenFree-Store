# OpenFree Store

**An original, polished, open-source Android app store — built from scratch in Kotlin + Jetpack Compose.**

Discover **1,295 verified free and open-source Android apps** across **14 categories** and install them directly from each developer's official release channel (GitHub, F-Droid, Codeberg, and GitLab). No ads, no tracking, no middleman.

## Download

Get the latest APK from the [Releases page](https://github.com/Kamal-628/OpenFree-Store/releases/latest) (`OpenFree-Store-v1.4.1.apk`), then allow installs from your browser/files app when Android asks.

## What's new in v1.4.1 (Scroll Performance Fix)

Fixes real-device scroll lag reported on Android 16 (`arm64-v8a`) across the **1,295-app** catalog while keeping all features intact (stars/downloads, multi-source downloads, VAULTX & Mitra, *Built by Kamal*, and animations where they do not affect scrolling):

- **Root cause #1 — Idle progress-ring frame loops:** `DownloadProgressRingFrame` previously instantiated two `rememberInfiniteTransition()` animations, `animateFloatAsState`, and a `Canvas` on every visible row even when idle. Fast-pathed to render `content()` directly when `Idle`/`Cancelled`/`NeedsPermission`.
- **Root cause #2 — Per-row Binder IPC storms:** `AppIconLoader` synchronously called `PackageManager.getApplicationIcon()` for every non-installed app on scroll, throwing `NameNotFoundException` stack traces with no negative cache. Replaced with a single `getInstalledPackages(0)` scan + negative cache (`notInstalledPackages`).
- **Root cause #3 — Heavy icon decoding & cache wipes:** `AppIconLoader` previously decoded icons up to `512 px` (~1 MB each), ran `SHA-256` + `File.exists()` repeatedly, and `MainActivity` called `clearMemoryCache()` on every `ON_RESUME`. Now downsamples to `160 px`, uses a bounded `16 MB` LRU cache with fast cached 64-bit hex keys + disk key index, cancels off-screen loads via `AtomicBoolean`, and preserves the cache across resume.
- **Root cause #4 — Main-thread startup work:** Moved 639 KB `catalog.json` parsing, installed-app scanning, and cached APK reconciliation off the main thread on startup and resume.
- **Root cause #5 — Unbounded row effects & animations during scroll:** Removed per-row `ShimmerBox` transitions, `pressScale`, `AnimatedHeartButton`, and `Modifier.animateItem()` on the 1,295-app list; paused hero aurora drift and carousel parallax while `listState.isScrollInProgress`; precomputed `metaLine`/`starsLabel`/`downloadsLabel`/`monogram` on `StoreApp` (annotated `@Immutable`) and cached colors/shapes.
- **Windowed pagination:** Home, Categories, and Search render 60 apps initially and auto-grow by 60 as you scroll near the bottom (with a **Show more** footer), preserving full search, sort, filter, and total-count accuracy.
- **Honest limitations:** No release keystore is configured in the repo, so the APK is debug-signed (`isDebuggable = true`, no R8/minification) and `profileinstaller`/Baseline Profile could not be fetched while Maven Central returned HTTP 429 offline. Please recheck scroll smoothness directly on your phone — 60fps on device has not been measured in this VM.

## What's in v1.4.0

- **Complete verified catalog expansion: 25 → 1,295 verified FOSS apps (+1,270 net new apps)** — audited every single app in the public checklist with **no arbitrary cap**, restored all **7** previously retired apps (`AntennaPod`, `Aurora Store`, `Joplin`, `KDE Connect`, `OsmAnd`, `Standard Notes`, `VLC`) via official **F-Droid**, added **24** verified **Codeberg / F-Droid / IzzyOnDroid** apps, and added **VAULTX** & **Mitra**. Strictly filtered for legal, safe, genuinely open-source Android apps with original descriptions.
- **Official multi-source downloads** — supports **GitHub Releases**, **F-Droid** signed repo (`f-droid.org/api/v1`), **IzzyOnDroid**, **GitLab Releases**, **Codeberg Releases**, and official HTTPS direct APKs — with transparent `"Via <source>"` display in Detail & Trust cards.
- **Real GitHub stars & total APK download counts + ETag caching** — baked into `catalog.json` at build time (real `stargazers_count` and total `.apk` asset `download_count` summed across up to the 100 most recent releases per GitHub repo, honestly labeled & omitted for non-GitHub/unavailable counts). Displayed with vector icons across rows, Featured spotlight, Curated collections, Recently viewed, and Similar apps, with exact comma-formatted counts and snapshot/fetched timestamps on Detail. Runtime requests use `ETag` / `If-None-Match` conditional caching (304 Not Modified), `Retry-After`/`X-RateLimit-Reset` cooldown backoff, and stale-cache fallback.
- **New sort options: Most starred & Most downloaded** — sort the full 1,295-app catalog instantly on Home and Search by Featured, Most starred, Most downloaded, A–Z, Z–A, or Category.
- **14 categories with dedicated icons & colors** — Tools, Media, Productivity, Security, Reading, Social, Photos, Development, Browsers, Communication, Games, Health, Travel, and Education, with memoized counts and 7 **Curated Collections** (including **Built by Kamal**: OpenFree Store, VAULTX & Mitra).
- **Multi-source CI verification** — `scripts/verify_sources.py` verifies all **1,295** apps across GitHub (batched GraphQL), F-Droid, Codeberg, and GitLab, checking repo health, license, downloadable `.apk` asset, and HTTP 200 valid image bytes for every `iconUrl` and `avatarUrl`.

## Features

- **Home & Discover** — animated aurora hero (`arm64-v8a` / API level auto-pick), update banner, recently viewed rail, 7 **Curated Collections**, auto-advancing **Featured spotlight** carousel, expandable trust card, category/`Downloaded`/`Saved`/`Installed` chips, and sorting (incl. Most starred & Most downloaded)
- **Categories** — responsive 2-column category grid across 14 categories with icons, colors, memoized counts, and installed counts
- **Search** — instant search across names, categories, licenses, descriptions, package names, and GitHub repos, with recent search history, quick suggestions, `Downloaded`/`Installed`/`Saved` and license filters, and sorting
- **App detail & Source transparency** — live GitHub release + repository health metadata (stars, latest APK downloads, active/archived status, license, last push, open issues), shimmer loading skeleton, **Recommended APK** auto-selection + optional alternate APK picker, cached APK direct **Install** / **Delete** card, release notes, download host readout, live progress ring + cancel/retry, share, copy repo/package, app info shortcut, and **Similar apps**
- **Animated download progress ring & APK caching** — real `DownloadManager` progress synced globally across every screen; cancelled installs offer direct **Install** with zero re-download and auto-cleanup after install
- **In-app self-update popup** — checks `Kamal-628/OpenFree-Store` on launch (respecting auto-check + 6h throttle) or manually from Settings / Updates, with **Update now**, **Later** (24h snooze), and **Skip**
- **Extra features** — Wi-Fi-only downloads toggle, offline release metadata disk cache, **Backup & restore** JSON export/import, and **What's new** dialog on upgrade
- **Submit your app** — live GitHub pre-flight verifier checking public status, archival state, license, and APK release assets, auto-filling metadata, with pre-filled GitHub issue submission and `catalog.json` snippet export
- **Settings** — Dark (*Obsidian Aurora*) / Light (*Alabaster Mint*) / System themes, auto-check, Wi-Fi-only downloads, manual self-update check, backup/restore, and APK/metadata/icon/history cleanup

## Build & test locally

```bash
python3 scripts/verify_sources.py --offline
gradle testDebugUnitTest lintDebug assembleDebug
```

## Trust & transparency

Every app in the catalog is verified before listing: `scripts/verify_sources.py` runs in CI on every push and checks schema validity, repo health (public, non-archived, SPDX license match), downloadable `.apk` asset in latest release, and live image availability for every `iconUrl` and `avatarUrl`. APKs are downloaded directly from the developer's own GitHub release — OpenFree Store never repackages or modifies APKs, and Android enforces signing-key matching on updates. (OpenFree Store does not run a cloud antivirus scanner — source repositories and licenses are shown openly so you can audit them yourself.)

## License

MIT
