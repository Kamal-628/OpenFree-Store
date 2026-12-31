# OpenFree Store

**A premium, open-source Android app store - built from scratch in Kotlin + Jetpack Compose.**

Discover the best free and open-source Android apps and install them directly from each developer's GitHub releases. No ads, no tracking, no middleman.

## Download

Get the latest APK from the [Releases page](https://github.com/Kamal-628/OpenFree-Store/releases/latest) (`OpenFree-Store.apk`), then allow installs from your browser/files app when Android asks.

## Features

- **Home** - gradient hero, featured editor's-choice apps, category chips, curated list
- **Categories** - browse Communication, Media, Security, Productivity, Travel, Tools, Social, Photos
- **Search** - instant search across names, categories, descriptions and GitHub repos
- **App detail** - about, license, package, source repo, installed version
- **Catalog JSON** - 25 best open-source apps in `app/src/main/assets/catalog.json` (Signal, NewPipe, Bitwarden, AntennaPod, Organic Maps, Immich, LocalSend and more)
- **Download from GitHub releases** - fetches the latest release via the GitHub API and downloads the APK with progress
- **Install intent** - opens the system installer via FileProvider (asks for unknown-apps permission first)
- **Updates check** - compares installed versions with latest GitHub release tags for every installed catalog app, including OpenFree Store itself
- **Submit your app** - in-app form that opens a pre-filled GitHub issue

## Tech

- Kotlin, Jetpack Compose, Material 3 (original code, written for this project)
- Single-activity app, minSdk 26, targetSdk 34
- GitHub Actions builds the APK on every push and publishes it as a release

## Submit an app

Your app needs a public GitHub repo with an `.apk` attached to its latest release. Use the **Submit** tab in the app, or open an issue here with the app name, repo (`owner/name`), category and a short description.

## Build locally

Open in Android Studio, or run `gradle assembleDebug` with JDK 17 and the Android SDK (compileSdk 34).

## License

MIT

## Trust badge

> **No spyware. No malware. Trusted open source apps only.**

Every app in the catalog is verified before listing: `scripts/verify_sources.py` runs in CI on every push and checks that each app's GitHub repo exists, is public, is not archived, and reports an open-source license. Apps are installed directly from the developer's own GitHub release - OpenFree Store never repackages or modifies APKs. The source repo and license are shown on every app detail page so you can audit them yourself.

## Recommended version for your phone

No confusion about which APK to pick. OpenFree Store detects your phone's **CPU architecture** (arm64-v8a, armeabi-v7a, x86_64, x86) and **Android version (API level)**, shows them on the app detail page, and automatically selects the **Recommended version** - the exact-architecture build first, then any supported architecture, then universal builds. Wrong-architecture, debug, pre-release and too-new-Android builds are avoided. Just tap **Download Recommended version**.
