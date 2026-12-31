# OpenFree Store

**An original, polished, open-source Android app store — built from scratch in Kotlin + Jetpack Compose.**

Discover curated free and open-source Android apps and install them directly from each developer's GitHub releases. No ads, no tracking, no middleman.

## Download

Get the latest APK from the [Releases page](https://github.com/Kamal-628/OpenFree-Store/releases/latest) (`OpenFree-Store-v1.3.0.apk`), then allow installs from your browser/files app when Android asks.

## What's new in v1.3.0

- **Real app icons for all 25/25 catalog apps** — verified official `iconUrl` + GitHub owner `avatarUrl` fallback entries in `catalog.json`, bounded LRU + disk-cached `AppIconLoader` with safe launcher-icon decoding and redirect/`User-Agent` handling, and multi-level fallback (`self → installed launcher icon → official iconUrl → GitHub owner avatar → polished monogram`). Live icon verification runs in CI via `scripts/verify_sources.py` (supports `--offline` schema check).
- **Animated circular download progress ring** — real `DownloadManager` progress synced across Home, Categories, Search, Updates, Detail, and the self-update dialog. Includes pulsing connect ring, determinate sweep arc (or smooth indeterminate spin when size is unknown), paused state, animated checkmark badge transitioning to direct **Install**, instant cancel, error/retry, and reduced-motion/accessibility support.
- **APK download caching with direct Install** — persists downloaded APK metadata (`packageName`, `tag`, `assetName`, `filePath`, `sizeBytes`, timestamp) across restarts. Cancelled installs show **Install** everywhere with zero re-download, warn when a newer version exists while keeping cached install available, auto-clean stale/missing files or installed versions on launch/resume, and support per-app delete + clear-all in Settings.
- **In-app self-update popup** — checks `Kamal-628/OpenFree-Store` latest release on launch (respecting auto-check + 6-hour throttle) or manually from Settings / Updates. Shows version, date, APK size, and changelog with **Update now** / **Install now**, **Later** (24-hour snooze), and **Skip**.
- **Original OpenFree Obsidian Aurora / Alabaster Mint design & motion** — subtle animated aurora hero drift, auto-advancing **Featured spotlight** carousel (pauses on drag), tactile press-scale cards, spring-pop favorite hearts, shimmer release skeletons, smooth tab/detail transitions, and animated badges — all respecting system reduced-motion.
- **Extra store features:**
  - **Wi-Fi-only downloads** (Data Saver toggle using `ConnectivityManager` + `setAllowedOverMetered`)
  - **Offline release metadata disk cache** (`release_cache.json`) with offline/rate-limit fallback
  - **Recently viewed** rail on Home + **Search history** chips on Search
  - **Similar apps** carousel on Detail (category/license matching, zero fake data)
  - **Backup & restore** versioned JSON export/import for favorites, settings, histories, and recently viewed
  - **What's new in OpenFree Store** dialog on upgrade (and accessible from Settings)

## Features

- **Home & Discover** — brand header, update banner, device auto-match hero (`arm64-v8a` / API level), recently viewed strip, **Curated Collections**, **Featured spotlight** carousel, expandable trust card, category/`Downloaded`/`Saved`/`Installed` chips, and sorting
- **Categories** — responsive 2-column category grid with category-specific icons, colors, and installed counts
- **Search** — instant search across names, categories, licenses, descriptions, package names, and GitHub repos, with recent search history, quick suggestions, `Downloaded`/`Installed`/`Saved` and license filters, and sorting
- **App detail & Source transparency** — live GitHub release + repository health metadata (stars, active/archived status, license, last push, open issues), shimmer loading skeleton, **Recommended APK** auto-selection + optional alternate APK picker, cached APK direct **Install** / **Delete** card, release notes, download host readout, live progress ring + cancel/retry, share, copy repo/package, app info shortcut, and **Similar apps**
- **Updates & Changelog History** — summary metrics, nav-bar update badge, **Ready to install** section, inline expandable *"What's new"* changelogs, persisted check history, manual self-update check, optional auto-check on launch (off by default), per-app retry, and install-permission prompt
- **Submit your app** — live GitHub pre-flight verifier checking public status, archival state, license, and APK release assets, auto-filling metadata, with pre-filled GitHub issue submission, `catalog.json` snippet export, copy draft, and form reset
- **Settings** — Dark / Light / System themes, auto-check, Wi-Fi-only downloads, manual self-update check, Backup & Restore JSON export/import, APK/metadata/icon/history cleanup, and What's new dialog

## Build & test locally

```bash
python3 scripts/verify_sources.py --offline
gradle testDebugUnitTest lintDebug assembleDebug
```

## Trust & transparency

Every app in the catalog is verified before listing: `scripts/verify_sources.py` runs in CI on every push and checks schema validity, repo health (public, non-archived, license reported), and live image availability for every `iconUrl`. APKs are downloaded directly from the developer's own GitHub release — OpenFree Store never repackages or modifies APKs, and Android enforces signing-key matching on updates. (OpenFree Store does not run a cloud antivirus scanner — source repositories and licenses are shown openly so you can audit them yourself.)

## License

MIT
