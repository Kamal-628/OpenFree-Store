# OpenFree Store

**A polished, open-source Android app store — built from scratch in Kotlin + Jetpack Compose.**

Discover the best free and open-source Android apps and install them directly from each developer's GitHub releases. No ads, no tracking, no middleman.

## Download

Get the latest APK from the [Releases page](https://github.com/Kamal-628/OpenFree-Store/releases/latest) (`OpenFree-Store.apk`), then allow installs from your browser/files app when Android asks.

## Features

- **Home** — brand header, interactive hero stats, expandable trust badge, editor's-choice carousel, category/saved/installed chips, and sorting (Featured, A–Z, Z–A, Category)
- **Categories** — responsive 2-column category grid with category-specific icons, colors, and installed counts
- **Search** — instant search across names, categories, licenses, descriptions, package names, and GitHub repos, with quick suggestions, license/state filters, and sorting
- **App detail** — live GitHub release fetching with in-memory caching, Recommended APK auto-selection + optional alternate APK picker, file size and download counts, expandable release notes, live download progress with cancel/retry, share, copy repo/package, and app info shortcut
- **Saved apps (Favorites)** — bookmark apps locally on your device (`SharedPreferences`)
- **Updates** — summary card with update count badge on the navigation bar, per-app retry, last checked timestamp, install-permission prompt, and automatic refresh when returning to the app
- **Themes & Settings** — Dark (default), Light, and System theme modes, device ABI/API readout, unknown-apps permission status, and APK/cache cleanup
- **Real installed icons** — displays the native launcher icon for installed catalog apps, falling back to stylized monograms
- **Catalog JSON** — 25 curated open-source apps in `app/src/main/assets/catalog.json` (Signal, NewPipe, Bitwarden, AntennaPod, Organic Maps, Immich, LocalSend and more)
- **Submit your app** — validated in-app form with category chips, GitHub URL normalization, copy draft, and pre-filled GitHub issue submission

## Tech

- Kotlin, Jetpack Compose, Material 3 (single-activity, edge-to-edge, custom adaptive launcher icon)
- `minSdk 26`, `targetSdk 34`, `compileSdk 34`, JVM unit tests with JUnit 4
- GitHub Actions verifies every catalog source (`scripts/verify_sources.py`), runs unit tests, builds the APK, and publishes the release

## Submit an app

Your app needs a public, non-archived GitHub repo with an open-source license and an `.apk` attached to its latest release. Use the **Submit** tab in the app, or open an issue here with the app name, repo (`owner/name`), category, and a short description.

## Build & test locally

Open in Android Studio, or run with JDK 17+ and the Android SDK (`compileSdk 34`):

```bash
gradle testDebugUnitTest lintDebug assembleDebug
```

## Trust badge

> **No spyware. No malware. Trusted open source apps only.**

Every app in the catalog is verified before listing: `scripts/verify_sources.py` runs in CI on every push and checks schema validity plus confirms that each app's GitHub repo exists, is public, is not archived, and reports an open-source license. Apps are installed directly from the developer's own GitHub release — OpenFree Store never repackages or modifies APKs.

## Recommended version for your phone

OpenFree Store detects your phone's **CPU architecture** (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) and **Android version (API level)**, displays them on the app detail page, and automatically selects the **Recommended version** — exact primary architecture first, then secondary supported architectures, then universal builds. Wrong-architecture, debug, pre-release, and incompatible-API builds are penalized automatically. Power users can also expand the release picker to choose a specific APK asset manually.

## License

MIT
