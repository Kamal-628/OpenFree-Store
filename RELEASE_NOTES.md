# OpenFree Store v1.6.0

**Catalog: 6,019 → 6,022 apps. Adds 2 Shizuku-capable apps plus the Shizuku manager listing; tags 25 existing apps with documented support.**

## Shizuku Apps

- **27 apps** in the collection: **6 require Shizuku** and **21 offer it as an optional mode**. Two clients were newly added (Canta and ShizuTools); 25 existing catalog apps were newly tagged. The Shizuku manager is also listed in-store for the detail-page setup link, but is not itself tagged as a Shizuku client.
- The new catalog entries are Canta (`io.github.samolego.canta`, optional), ShizuTools (`com.legendsayantan.adbtools`, required), and Shizuku (`moe.shizuku.privileged.api`, not a client). All three use official GitHub repositories, stable APK releases, source application IDs, SPDX licenses, and first-party icons. New-entry screenshots are omitted where official Fastlane metadata was unavailable.
- **Catalog source counts after ingest:** F-Droid `4,185`, GitHub `1,242`, IzzyOnDroid `578`, Codeberg `17`. All three new entries are GitHub-sourced.
- **Screenshot coverage:** `17 / 27` Shizuku clients have screenshots already sourced from approved F-Droid / IzzyOnDroid metadata. Screenshots remain detail-only and are not loaded in app rows.
- The reproducible discovery, source-vetting, ingest, and audit outputs are in `scripts/shizuku_pipeline.py` and `scripts/audit/`. Included records contain package IDs, source evidence, icon/release evidence, and baked stats. A live GitHub check sampled **28 entries** (27 clients plus the in-store Shizuku manager) for stars and latest APK release download counts; the verified values were refreshed in the catalog. Names and descriptions had **no banned-term hits**.
- Excluded examples: Shevery and Shizako are Shizuku service implementations rather than client apps; Dhizuku is Dhizuku-only. The report lists other unreviewed discovery leads as omitted rather than treating them as compliant.

## UI and Screenshot Interaction

- Added a Shizuku Apps home collection card, browse chip, Required / Optional subfilters, search filter, and requirement badges on app cards. Search filtering runs off the main thread.
- Detail pages distinguish “Requires Shizuku” from “Enhanced with Shizuku” and link to the in-store Shizuku manager listing. Trust copy describes the upstream evidence; it does not claim apps are “verified safe.”
- Fixed screenshot paging: the detail gallery now uses `HorizontalPager` instead of a `LazyRow` of clickable thumbnails, and the full-screen viewer only captures touch movement for pinch zoom or panning while zoomed. At 1×, horizontal drags page and vertical drags remain available to the detail scroll; zoom resets on page changes. Page indicators stay synchronized, tapping opens the selected page, and closing returns to that page.
- **Screenshot interaction was not confirmed on-device; Kamal’s phone verification is pending.**

## Security review and hardening

| Finding / area | Severity | Status | Evidence |
|---|---|---|---|
| Download, redirect, icon, screenshot, and external-link URL checks previously accepted any `https://` prefix | MEDIUM | Fixed | Shared URI validation rejects credentials, unsupported schemes, local/private IP literals, single-label/local hosts, malformed numeric IP forms, and non-allowlisted punycode. HTTP cleartext is also denied by the manifest and network security config. |
| APK install identity checks could treat unavailable package/signature metadata as “no mismatch” | MEDIUM | Fixed | Installer now fails closed unless the archive package and signing certificate can be read; it checks catalog pins when present and compares signers to installed apps before update. Supplied malformed SHA-256 digests also block downloads; provided hashes are verified. |
| FileProvider exposed an unused external Downloads path; app backup was enabled | LOW | Fixed | Provider now exposes only internal `files/apks/`; installer URI grants are scoped with ClipData and revoked if launch fails. Backup is disabled, with explicit cache/APK-cache exclusions in both backup rule resources. |
| Catalog parser had no input-size, field-size, URL, or duplicate-entry validation | MEDIUM | Fixed | Streaming parse is capped at 16 MiB / 10,000 entries, applies text and collection limits, validates package IDs and HTTPS metadata URLs, rejects duplicate fields/packages, and logs malformed records without logging their content. |
| Release APK was not minified or resource-shrunk | LOW | Fixed | Release now has `debuggable=false`, R8 minification, and resource shrinking; no custom keep rules or obfuscation-disabling rules were added. |
| Exported components, WebView, permissions, TLS overrides, and permanent signing | — | Reviewed / already acceptable | Only the launcher activity is exported and it does not consume external data; no WebView or custom trust manager/hostname verifier exists. Permissions are `INTERNET` (catalog/network access), `ACCESS_NETWORK_STATE` (metered-network policy), `REQUEST_INSTALL_PACKAGES` (user-approved APK installation), and `QUERY_ALL_PACKAGES` (single-call installed-app scan against the catalog). Existing self-update RSA certificate pinning and the CI missing-signing-secret failure guard are unchanged. |

**Known security limits:** first installs without a catalog `signingCertSha256` value have package/signature structure checked, but no independent trusted signer fingerprint to compare against; Android’s installer performs the platform signature validation. The catalog currently supplies no such signer pins. Host checks reject literal private addresses and known local-name patterns but do not resolve every hostname before connecting, so DNS rebinding is not claimed to be eliminated. One reviewed upstream repository URL uses the exact IDN host `git.fabian.xn--laptre-kxa.eu`; other punycode hosts are rejected.

No WebView is used. No dependency versions were changed; declared Gradle dependencies remain fixed versions with no dynamic selectors. OSV/GitHub advisory lookup and Gradle dependency reporting could not be completed because the required advisory/network endpoints were unreachable and no Gradle executable, wrapper, cached Android Gradle Plugin, or Android SDK is available in this environment. A custom credential-pattern scan of the workspace and visible Git history found no matches; `gitleaks` itself was unavailable.

**Validation available locally:** `python3 scripts/verify_sources.py --offline` passed for all **6,022** catalog entries with zero failures, and `git diff --check` passed. Android unit tests, lint, and `assembleRelease` could not run locally because Gradle and the Android build toolchain are unavailable; PR CI results are authoritative when they complete. The release signing workflow was not modified.

## Sources, Scope, and Known Limits

- GitHub repository search, code-search samples for `dev.rikka.shizuku`, `moe.shizuku.manager.permission.API_V23`, and `rish`, and the `awesome-shizuku` directory produced **1,496 unique repository leads** in this run; source-level checks included manifest permissions/providers, Gradle dependencies, and `rish` references. Only apps with direct source evidence were tagged.
- **1,466 of those leads remain unreviewed** in this bounded run and are explicitly excluded from the release rather than presumed compliant; the exact excluded count and reason are in `scripts/audit/shizuku-excluded.json`.
- DNS resolution was unavailable for **F-Droid (`f-droid.org`), IzzyOnDroid (`apt.izzysoft.de`), GitLab (`gitlab.com`), and Codeberg (`codeberg.org`)**, so their live indexes/search endpoints could not be queried. The included list is the maximum verifiable subset from reachable GitHub sources and the existing catalog; the previously reported ~598-candidate discovery batch was not present in this checkout and is not represented as audited.
- Agent disclosure: the supplied discovery/UI-prototype history says Antigravity/Gemini hit quota before ingestion and its UI work is not in this repo; the review gates were supplied by Claude and Gemini web reviewers. Copilot implemented this release. ChatGPT/Codex were unreachable after a Cloudflare check; Kiro/Kilo were not signed in. No independent review by those unavailable tools is claimed here.
- Local test/lint and release-build status is reported in the PR. The permanent RSA 4096 signing workflow and missing-secret failure guard are unchanged.

---

## OpenFree Store v1.5.0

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
