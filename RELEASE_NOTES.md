# OpenFree Store v1.5.0

**Catalog expanded nearly 5×: 1,294 → 6,019 verified open-source Android apps (+4,725 net new), plus official app screenshots, stricter legal/safety exclusions, honest anti-feature labels, and security/performance hardening.**

## Highlights

### Catalog Expansion (1,294 → 6,019 verified apps, +4,725 net new)
- **By source:**
  - **F-Droid official (`index-v2.json`):** `4,185`
  - **GitHub Releases:** `1,239`
  - **IzzyOnDroid official (`index-v2.json`):** `578`
  - **Codeberg Releases:** `17`
- **By category (14 categories):** Tools (`1,874`), Media (`718`), Productivity (`673`), Security (`399`), Health (`336`), Education (`324`), Games (`324`), Reading (`272`), Travel (`261`), Photos (`254`), Communication (`221`), Development (`177`), Social (`123`), Browsers (`63`).
- Reproducible bulk pipelines committed under `scripts/ingest_catalog.py`, `scripts/enrich_screenshots.py`, and `scripts/verify_sources.py`.
- Stars and APK download counts are baked into `catalog.json` at ingest time (no runtime rate-limit storms); unavailable stats show honestly as **`unknown`** rather than invented values.

### Official App Screenshots (Detail Pages Only)
- **Coverage:** **`4,507 / 6,019` apps (`74.9%`)** have ≥1 official screenshot (`20,641` unique URLs, max `6`/app, `≤4 MB` each, HTTPS-only, percent-encoded, case-insensitively deduped).
- **By screenshot host:** `f-droid.org` (`3,440` apps) and `apt.izzysoft.de` (`1,067` apps — preferred when available for smaller JPEGs).
- **By app source (with screenshots / total):** F-Droid `3,463 / 4,185`, IzzyOnDroid `546 / 578`, GitHub `483 / 1,239`, Codeberg `15 / 17`.
- **Verification honesty:** `600 / 20,844` candidate URLs were HEAD-probed live during ingest (`600/600` HTTP `200`, `image/*`). All `7` URLs needing percent-encoding (`tk.giesecke.disaster_radio` `#` filenames and `company.kano.belespritetbonnehumeur` UTF-8) were encoded and re-verified HTTP `200`; `3` case-insensitive duplicate pairs (`io.treehouses.remote`) were deduped. Remaining URLs come directly from official F-Droid / IzzyOnDroid `index-v2.json` Fastlane metadata.
- **Performance & UX:** Shown strictly on `DetailScreen` (never in list rows). Lazy-loaded, downsampled (`720 px` inline / `1280 px` fullscreen), cached separately (`12 MB` RAM / `50 MB` disk), shimmer/error placeholders, full-screen swipe & pinch/double-tap zoom viewer, and explicit source attribution (`Official via F-Droid` / `Official via IzzyOnDroid`).

### Strict Legal & Safety Exclusions (89 removed total)
- **Explicitly EXCLUDED:** **Morphe**, **ReVanced**, Vanced, RVX, xManager, Lucky Patcher, modded/patched APKs, unofficial YouTube Music / Spotify / Apple Music / Deezer / JioSaavn / Crunchyroll clones, ad-free/SponsorBlock YouTube clones, piracy/debrid/shadow-library tools (Anna's Archive, libgen, zlib), booru/doujinshi/nhentai/NSFW apps, torrent search engines, YouTube/social video downloaders (`yt-dlp` frontends, Insta/TikTok savers), Xposed/LSPosed modules, OS security bypasses, gambling/casino/poker apps, spyware/stalkerware, and proprietary/APK-mirror-only apps.
- During our final audit and live CI check, **`89` entries were removed**:
  - `85` legal/safety/placeholder/hard-AF removals — including `LoliSnatcher`, `NClientV3`, `OpenlibExtended`, `Ichaival`, `ArchiveTune`, `YumaPlayer`, `Convx`, `Apple Music`, `ReFreezer`, `DebForge`, `SmartTube F-Droid`, `YTDLnis`, `Torrents Digger`, 8 F-Droid Xposed/LSPosed modules, placeholder `XGram`, and 2 new GitHub-search apps flagged `Tracking`/`NonFreeAdd` (`florid`, `horus`).
  - `1` duplicate listing: `de.monocles.browser.standard` (duplicate of official F-Droid `de.monocles.browser`).
  - `3` pre-existing `v1.4.2` F-Droid/IzzyOnDroid entries caught by live CI anti-feature checks: `Aurora Store` (`Tracking` — sends app list/device info to Google Play by default), `OsmAnd` (`Tracking` + `NonFreeAssets` — installation ID unless disabled, non-commercial artwork/voices), and `Thor` (`NoSourceSince: 1.98.0`).
- **Disclosed legacy retention:** Standalone clean-room FOSS apps inherited from `v1.4.2` (`NewPipe`, `LibreTube`, `PipePipe`, `SkyTube`, `Seal`) are kept for continuity (they are not Morphe/ReVanced patched binaries). Additionally, `31` pre-existing `v1.4.2` GitHub-release apps carry upstream F-Droid/IzzyOnDroid anti-feature flags (such as `NonFreeAssets`, `NonFreeComp`, `NonFreeAdd`, `Ads`, or opt-out `Tracking`); future releases will review each individually.

### Honest Trust, Anti-Feature Disclosure & Polish
- **794 apps** with `NonFreeNet` (`681`) or `TetheredNet` (`160`; `47` both) are **explicitly labeled** with an amber badge, `"Network note"` pill, and Detail disclosure banner — including **107 legacy GitHub apps** backfilled from official F-Droid/IzzyOnDroid indexes.
- Verification scope honestly states what OpenFree Store checks (public repo, SPDX license, official APK asset, live icon) and what it **does NOT** do (not independently malware-audited, not reproducible-build verified).
- Original OpenFree UI & animations (no Orion/Morphe assets copied) respect Android reduced-motion and `ActivityManager.isLowRamDevice`.
- Streaming `JsonReader` catalog parse, precomputed search index with `120 ms` debounce, `Pure FOSS` / source / license filter chips, and `60`-item windowed pagination across Home, Categories, and Search.

### Security, Self-Update & Permanent Release Signing
- HTTPS-only enforcement (`android:usesCleartextTraffic="false"`, manual HTTPS-only redirects across catalog, downloader, icons, and screenshots), narrowed `FileProvider` paths (`apks/`, `Download/`), collision-proof APK filenames, HTTP `206` `Content-Range` check, and pinned RSA 4096 cert verification on self-updates.
- Split read-only `verify` and write-scoped `build_and_release` GitHub Actions jobs; CI **fails loudly** if release signing secrets are absent instead of falling back to debug signing.
- **Permanent RSA 4096 certificate SHA-256 fingerprint (`v1.4.2+`):**
  `44:43:26:A2:D9:D3:C2:EF:30:2F:50:A7:2B:5D:0D:A9:00:4C:88:81:D6:DF:E8:B6:95:8C:AF:ED:44:0D:6C:9B`
- Download `OpenFree-Store-v1.5.0.apk` (or `OpenFree-Store.apk`) and verify against `OpenFree-Store-v1.5.0.sha256`. Updates cleanly over `v1.4.2` without uninstalling.

## Honest Review & Testing Disclosure
- **Reviewed by Antigravity internal subagents (4 parallel/sequential read-only audits):** Performance & UI Reviewer, Build/Signing & Security Reviewer, Catalog & Dedupe Auditor, and Legal/Exclusion & Trust Auditor. All critical/high findings were fixed before release.
- **External reviewers NOT run:** Claude, Gemini, ChatGPT, Kiro, Codex, Copilot, and Kilo CLIs/apps are not installed or reachable in this environment, so no external review is claimed.
- **Known limits:** On-device Android 16 (`arm64-v8a`) runtime testing was not performed in this CI/VM environment; `catalog.json` is ~5.26 MB uncompressed (compressed in APK); CI probes a deterministic `60`-app sample per bulk index (`--sample-size 60`).
