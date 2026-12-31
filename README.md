# OpenFree Store

**An original, polished, open-source Android app store — built from scratch in Kotlin + Jetpack Compose.**

Discover **6,019 verified free and open-source Android apps** across **14 categories** with official app screenshots and install directly from each developer's official release channel (**F-Droid**, **GitHub**, **IzzyOnDroid**, and **Codeberg**). No ads, no tracking, no middleman.

## Download

Get the latest signed release APK from the [Releases page](https://github.com/Kamal-628/OpenFree-Store/releases/latest) (`OpenFree-Store-v1.5.0.apk` or `OpenFree-Store.apk`, plus `OpenFree-Store-v1.5.0.sha256`), then allow installs from your browser/files app when Android asks.

## What's new in v1.5.0 (6,019 Apps + Official Screenshots + Security & Exclusion Hardening)

- **Catalog expansion: 1,294 → 6,019 verified FOSS apps (+4,725 net new):**
  - **By source:** **F-Droid** `4,185`, **GitHub Releases** `1,239`, **IzzyOnDroid** `578`, **Codeberg** `17`.
  - **Reproducible bulk pipelines:** `scripts/ingest_catalog.py`, `scripts/enrich_screenshots.py`, and `scripts/verify_sources.py`.
  - **Baked stats:** real GitHub stars and total APK downloads are baked at ingest time (no runtime rate-limit storms); unavailable counts display honestly as **`unknown`**.
- **Official app screenshots (Detail pages only):**
  - **`4,507 / 6,019` apps (`74.9%`)** include ≥1 official screenshot (`20,641` unique URLs, max `6`/app, `≤4 MB` each, HTTPS-only, percent-encoded, case-insensitively deduped).
  - **By host:** `f-droid.org` (`3,440` apps) and `apt.izzysoft.de` (`1,067` apps, preferred for smaller JPEGs).
  - **By app source (with / total):** F-Droid `3,463 / 4,185`, IzzyOnDroid `546 / 578`, GitHub `483 / 1,239`, Codeberg `15 / 17`.
  - **Verification honesty:** `600 / 20,844` candidate URLs were HEAD-probed live (`600/600` HTTP `200`, `image/*`); `7` `#`/UTF-8 URLs were percent-encoded and re-verified HTTP `200`; `3` case-insensitive dup pairs were removed; remaining URLs come directly from official `index-v2.json` Fastlane metadata.
  - Lazy-loaded, downsampled (`720 px` inline / `1280 px` fullscreen), cached separately (`12 MB` RAM / `50 MB` disk), shimmer/error placeholders, full-screen swipe & zoom viewer, explicit source attribution — **never** loaded in list rows.
- **Strict legal & safety exclusions (`89` removed total):**
  - Explicitly excludes **Morphe**, **ReVanced**, Vanced, RVX, xManager, Lucky Patcher, modded/patched APKs, unofficial YouTube Music / Spotify / Apple Music / Deezer / JioSaavn / Crunchyroll clones, ad-free/SponsorBlock YouTube clones, piracy/debrid/shadow-library tools, booru/doujinshi/nhentai/NSFW apps, torrent search engines, YouTube/social video downloaders, Xposed/LSPosed modules, OS security bypasses, gambling, spyware/stalkerware, and proprietary/APK-mirror-only apps.
  - Includes removal of `3` pre-existing `v1.4.2` entries caught by live CI anti-feature checks (`Aurora Store`: `Tracking`, `OsmAnd`: `Tracking` + `NonFreeAssets`, `Thor`: `NoSourceSince: 1.98.0`).
  - Standalone pre-existing `v1.4.2` FOSS frontends (`NewPipe`, `LibreTube`, `PipePipe`, `SkyTube`, `Seal`) are disclosed honestly as retained from prior releases (not Morphe/ReVanced patched binaries).
- **Honest anti-feature labeling & trust copy:**
  - **`794` apps** with `NonFreeNet` (`681`) or `TetheredNet` (`160`; `47` both) are explicitly flagged (incl. `107` legacy GitHub apps backfilled from official F-Droid/IzzyOnDroid indexes). `31` pre-existing `v1.4.2` GitHub apps carry upstream F-Droid/IzzyOnDroid hard anti-feature flags and are disclosed in `RELEASE_NOTES.md`.
  - Verification scope explicitly notes what is **not** done: no independent malware audit and no reproducible-build verification.
- **Performance, UI polish & security:**
  - Streaming `JsonReader` catalog parse (`~5.26 MB` uncompressed), precomputed search index with `120 ms` debounce, `Pure FOSS`/source/license filter chips, `60`-item windowed pagination, reduced-motion / low-RAM aware animations.
  - `android:usesCleartextTraffic="false"`, manual HTTPS-only redirects across all loaders/downloaders, narrowed `FileProvider` paths (`apks/`, `Download/`), collision-proof APK filenames, HTTP `206` `Content-Range` check, pinned RSA 4096 cert check on self-updates, and split read/write GitHub Actions release job that fails loudly without signing secrets.
- **Honest review disclosure:** Reviewed by 4 Antigravity internal audit subagents (Performance/UI, Build/Signing/Security, Catalog/Dedupe, Legal/Exclusion/Trust). External CLIs/apps (Claude, Gemini, ChatGPT, Kiro, Codex, Copilot, Kilo) are not available in this VM and were **not** run.

## Earlier in v1.4.2 (In-App Self-Update Fix + Signing Setup + IzzyOnDroid Metadata)

- **Root-caused & fixed 0% / `"Unknown size / 15.6 MB"` self-update bug:**
  - `CatalogUtils.formatBytes(0)` previously returned `"Unknown size"`, so `0` bytes downloaded displayed `"0% • Unknown size / 15.6 MB"`. Fixed with `formatDownloadedBytes` (`"0 B"`) and unified `formatDownloadProgressLine`.
  - Replaced Android `DownloadManager` (which sends no `User-Agent`/`Accept` headers and can stall in `STATUS_PENDING`/`STATUS_PAUSED` on cross-origin GitHub redirects on Android 16) with a **direct HTTPS streaming `HttpURLConnection` downloader** in `DownloadInstaller.kt`:
    - Manually follows up to 8 HTTPS-only redirects (`github.com` → `release-assets.githubusercontent.com`) preserving `User-Agent: OpenFree-Store/1.4.2 (Android)` and `Accept` headers.
    - Supports **HTTP `Range` resume** for interrupted `.part` files (handles `206`, `200`, and `416` cleanly).
    - Falls back to GitHub API `asset.sizeBytes` when `Content-Length` is missing/`-1`, showing real flowing bytes & %.
    - Atomic `putIfAbsent` guard prevents duplicate downloads on rapid taps; cancel disconnects immediately.
    - Clear `HTTP 403`/`429` rate-limit errors with `Retry-After` / `X-RateLimit-Reset` hints and working **Retry** button.
    - New **`Verifying`** stage validates non-empty file, ZIP APK header (`PK\x03\x04`), expected size, and **SHA-256 digest** (parsed from GitHub API asset `digest` field) before atomically renaming `.part` → `.apk` and launching Android's installer (`ACTION_VIEW` + `FileProvider`).
- **Original OpenFree animations & v1.4.1 scroll safeguards preserved:** `OpenFreeWaveLoader`, `WavyProgressBar`, `AnimatedCompletionCheck`, GPU `slide + scale + fade` transitions, hero aurora ribbon paused while scrolling, idle ring fast-path, single-IPC package scan, `160 px` icon decode, off-main startup/resume, and 60-item windowed pagination.
- **Permanent RSA 4096 release signing (no more `PACKAGE CONFLICT`):** CI now signs `assembleRelease` (non-debuggable, `isMinifyEnabled = false` for safety without device R8 testing) using one permanent keystore stored strictly in GitHub Actions secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) and deleted after every build in `if: always()`.
  - **Public SHA-256 certificate fingerprint:** `44:43:26:A2:D9:D3:C2:EF:30:2F:50:A7:2B:5D:0D:A9:00:4C:88:81:D6:DF:E8:B6:95:8C:AF:ED:44:0D:6C:9B`
  - **One-time migration:** If you have an old debug-signed `v1.4.0`/`v1.4.1` build installed, back up settings, **uninstall once**, and install `OpenFree-Store-v1.4.2.apk`. All future updates install cleanly over the old version. OpenFree Store also detects debug/key mismatch and warns instead of failing silently.
  - See [docs/SIGNING.md](docs/SIGNING.md) for verification, rotation, and the honest write-only GitHub Secrets custody warning.
- **IzzyOnDroid Fastlane metadata & clean APK:** `dependenciesInfo` is disabled (`includeInApk = false`, `includeInBundle = false`) to strip Google's dependency metadata blob, and `fastlane/metadata/android/en-US/` contains `title.txt` (≤30), `short_description.txt` (≤80), `full_description.txt` (≤4000), `changelogs/5..7.txt` (≤500 each), and `images/README.md` listing icon/screenshot specs to add before submitting.
- **Honest limitations:** On-device testing of in-app self-update, scrolling, and animations on Android 16 (`arm64-v8a`) has not been done in this VM — please retest on your phone.

## What's in v1.4.1 (Scroll Performance Fix + Original Animations)

Fixes real-device scroll lag reported on Android 16 (`arm64-v8a`) across the **1,295-app** catalog **and** adds original OpenFree animations designed for zero idle/scroll cost (no third-party animation code or assets copied):

- **Original OpenFree animations (transform/alpha/Canvas only, zero idle cost):**
  - **Wavy loading animation:** new original dual-phase Canvas `OpenFreeWaveLoader` used during initial catalog load (`HomeScreen`), release fetch (`DetailScreen`), and update checks (`UpdatesScreen`) — never per-row while scrolling.
  - **Wavy download progress bar & completion checkmark:** `WavyProgressBar` morphs from flowing sine wave to straight completed line on `DetailScreen` (only composed during active downloads), paired with `AnimatedCompletionCheck` path draw-in on `ReadyToInstall` badges and banners. Idle rows keep the `v1.4.1` zero-cost fast-path.
  - **Smooth tab & app-open transitions:** GPU-only `slide + scaleIn/scaleOut + fade` for directional tab switches and opening/closing Detail (`MainActivity`), interruptible and instant under reduced motion.
  - **Skeleton loading & micro-interactions:** `AppRowSkeleton` shimmer cards on initial catalog load, `ReleaseSkeletonCard` on Detail fetch, `pressScale` on Detail's primary CTA, `AnimatedHeartButton` on Detail, `PopInBadge` on Updates nav badge, and Material 3 `PullToRefreshBox` on Updates.
  - **Hero aurora motion graphic:** original translucent Canvas sine-ribbon wave inside the Home hero card, paused completely whenever `listState.isScrollInProgress`; `MotionPrefs.refresh()` runs on `ON_RESUME` so Android reduced-motion toggles take effect immediately without per-row reads.
- **Scroll-jank fixes kept intact:**
  - **Idle progress-ring loops removed:** `DownloadProgressRingFrame` returns `content()` directly when `Idle`/`Cancelled`/`NeedsPermission`.
  - **Per-row Binder IPC storms eliminated:** single `getInstalledPackages(0)` scan (`scanInstalledCatalogPackages`) + `notInstalledPackages` negative cache.
  - **Icon decoding & cache wipes fixed:** `160 px` downsample (from `512 px`), `16 MB` LRU cache, fast cached 64-bit hex keys + disk key index, `AtomicBoolean` off-screen cancellation, and no `clearMemoryCache()` on resume.
  - **Off-main startup/resume & windowed pagination:** 639 KB `catalog.json` parse, package scan, and APK reconciliation run off main thread; Home, Categories, and Search paginate 60 apps at a time with near-end auto-load + **Show more** footer while keeping full counts, search, and sorting.
  - **Flattened scrolling rows:** `@Immutable` models, precomputed `metaLine`/`starsLabel`/`downloadsLabel`/`monogram`, cached colors/shapes, no per-row `ShimmerBox`/`pressScale`/`AnimatedHeartButton`/`animateItem()` on the 1,295-app lists; hero aurora and carousel parallax pause while scrolling.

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
