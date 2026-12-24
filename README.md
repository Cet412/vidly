<p align="center">
  <img src="https://capsule-render.vercel.app/api?type=wave&color=gradient&height=260&section=header&text=Vidly&fontSize=72&fontAlignY=30&fontAlign=50&fontColor=ffffff&animation=fadeIn&desc=Android%20video%20and%20photo%20downloader&descAlign=50&descAlignY=48&descSize=20" alt="Vidly header" />
</p>

<p align="center">
  <strong>English</strong> | <a href="README.id.md">Bahasa Indonesia</a>
</p>

<p align="center">
  <img src="https://readme-typing-svg.demolab.com?font=Inter&weight=600&size=18&pause=1200&color=7C3AED&center=true&vCenter=true&width=720&height=50&lines=Download+videos+and+photos+from+a+shared+link!;Instagram%2C+TikTok%2C+and+YouTube+supported;Background+downloads+with+on-device+history" alt="Vidly highlights" />
</p>

<p align="center">
  <a href="https://github.com/Cet412/vidly/releases/latest"><img src="https://img.shields.io/github/v/release/Cet412/vidly?style=for-the-badge" alt="Latest release" /></a>
  <a href="https://github.com/Cet412/vidly/actions/workflows/android-build.yml"><img src="https://github.com/Cet412/vidly/actions/workflows/android-build.yml/badge.svg" alt="Android build status" /></a>
  <a href="https://github.com/Cet412/vidly/actions/workflows/android-release.yml"><img src="https://github.com/Cet412/vidly/actions/workflows/android-release.yml/badge.svg" alt="Android release status" /></a>
  <img src="https://img.shields.io/badge/Android-API%2026%2B-brightgreen?style=for-the-badge&logo=android&logoColor=white" alt="Android API 26 and above" />
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-blueviolet?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.0.21" />
  <img src="https://img.shields.io/github/downloads/Cet412/vidly/total?style=for-the-badge" alt="Total downloads" />
</p>

<p align="center">
  <img src="app/src/main/assets/branding/Vidly_logo_nobackground.png" width="170" alt="Vidly logo" />
</p>

**Vidly** is a native Android app (Kotlin and Jetpack Compose) for downloading videos and photos from Instagram, TikTok, and YouTube. Share any supported link to Vidly and the download runs in the background through a small Go backend that resolves and streams the media file. No account or login is required. Files are saved to the device gallery and listed in a local history.

## Contents

- [Features](#features)
- [How it works](#how-it-works)
- [Download](#download)
- [Build locally](#build-locally)
- [Configuration](#configuration)
- [Project structure](#project-structure)
- [Testing](#testing)
- [CI/CD](#cicd)
- [Contributing](#contributing)

## Features

- **Share intent** - Share a link from Instagram, TikTok, or YouTube to Vidly and the download starts in a background service.
- **Download queue** - Inline queue container with progress, pause, resume, and remove controls. Empty state text follows the selected language.
- **Local history** - Room-backed history with search, platform filter chips (Instagram, TikTok, YouTube, Local), swipe-to-delete, and confirmation dialog.
- **Videos and photos** - Videos are saved to `Movies/Vidly`. Photos go to `Pictures/Vidly`, and photo carousels arrive as a ZIP that is extracted into separate files.
- **Thumbnails** - Video frames and photo previews are shown in the queue and in history.
- **History restore** - After a fresh install, existing files in `Movies/Vidly` and `Pictures/Vidly` are picked up again and restored into history.
- **Settings drawer** - Opens by swiping from the left edge (hint strip on the edge) or with the round gear button at the bottom right. Includes theme (follow system, light, dark), language (system default, English, Bahasa Indonesia), and app version info in the footer.
- **Localized UI** - English and Bahasa Indonesia for the UI, notifications, and error messages.
- **Notifications** - Progress, completion, and failure notifications for background downloads.
- **Rate limit** - The backend limits downloads per IP (default 5 per hour, configurable on the server).

## How it works

```mermaid
flowchart LR
  A["Share a link to Vidly"] --> B["Android app"]
  B -->|"POST /api/v1/download"| C["Go backend on EC2"]
  C --> D["yt-dlp / gallery-dl"]
  D --> C
  C -->|"Media stream"| B
  B --> E["MediaStore<br/>Movies/Vidly or Pictures/Vidly"]
  B --> F["Room history and thumbnails"]
```

1. You share a video or photo URL to Vidly from another app, or paste it on the home screen.
2. The app sends the URL to the backend (`POST /api/v1/download`) and shows progress in the queue and in a notification.
3. The backend validates the URL against a host allowlist, resolves the media with yt-dlp or gallery-dl, and streams the file back.
4. The app saves the file through MediaStore and records it in the local Room history with a thumbnail.

The backend lives in a separate repository: [Cet412/Vidly-backend](https://github.com/Cet412/Vidly-backend).

## Download

### Release APK (signed)

Get the latest signed APK from [GitHub Releases](https://github.com/Cet412/vidly/releases/latest). Each release contains:

- `vidly-vX.Y.Z.apk` - the signed production APK (package `com.vidly.app`)
- `checksums.txt` - SHA-256 checksums for verification

Install steps:

1. Download the APK on your phone.
2. Allow installs from your browser or file manager if Android asks.
3. Open the APK to install. The production build can coexist with the staging build because they use different package names.

### Staging debug APK

For development builds, open the latest run of the [Android Build workflow](https://github.com/Cet412/vidly/actions/workflows/android-build.yml) and download the `vidly-staging-debug` artifact. The staging package is `com.vidly.app.staging`.

## Build locally

Prerequisites:

- Android Studio with JBR 17 or newer (or any JDK 17)
- Android SDK with platform 36 (compileSdk 36)

```powershell
# Clone the repository
git clone https://github.com/Cet412/vidly.git
cd vidly

# Staging debug build
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
$env:Path="$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat testStagingDebugUnitTest assembleStagingDebug

# Install the staging APK on a connected device
adb install app\build\outputs\apk\staging\debug\app-staging-debug.apk
```

Signed production release build (requires `keystore.properties` in the project root, which is gitignored):

```powershell
# keystore.properties should contain:
# storeFile=release.keystore
# storePassword=...
# keyAlias=...
# keyPassword=...

.\gradlew.bat testProductionReleaseUnitTest assembleProductionRelease
```

## Configuration

### Backend URL

Set in `app/build.gradle.kts` through `API_BASE_URL`. Both flavors currently point to the same backend host:

```kotlin
buildConfigField("String", "API_BASE_URL", "\"https://vidly-staging.ddns.net/\"")
```

| Flavor | Package | Signing | Backend |
|---|---|---|---|
| `staging` | `com.vidly.app.staging` | Stable shared debug key | `https://vidly-staging.ddns.net` |
| `production` | `com.vidly.app` | Release keystore | `https://vidly-staging.ddns.net` (same host for now) |

A separate production backend environment will get its own URL before public rollout beyond personal use.

### Branches

- `staging` - development branch. Backend auto-deploys from this branch only.
- `main` - release snapshot. Tagging `vX.Y.Z` here builds the signed APK and creates a GitHub Release.

## Project structure

```
vidly/
├── app/
│   ├── src/main/
│   │   ├── java/com/vidly/app/
│   │   │   ├── MainActivity.kt           # UI, share intent, settings drawer
│   │   │   ├── data/                     # API, Room, queue manager, repositories
│   │   │   ├── notification/             # Download notifications
│   │   │   ├── service/                  # Background download service
│   │   │   ├── settings/                 # Theme mode and app locale
│   │   │   ├── ui/                       # Compose screens: download, history, settings, theme
│   │   │   └── util/                     # Network and thumbnail helpers
│   │   ├── assets/branding/              # Original logo sources
│   │   └── res/                          # Drawables, launcher icons, values and values-in strings
│   └── build.gradle.kts                  # Flavors, signing, versioning
├── .github/workflows/
│   ├── android-build.yml                 # CI: staging tests and debug APK
│   └── android-release.yml               # CD: signed production APK and GitHub Release
├── README.md                             # English readme (this file)
└── README.id.md                          # Bahasa Indonesia readme
```

## Testing

```powershell
# Unit tests
.\gradlew.bat testStagingDebugUnitTest

# All main variants
.\gradlew.bat assembleStagingDebug assembleProductionRelease
```

## CI/CD

| Workflow | Trigger | Output |
|---|---|---|
| `android-build.yml` | Push to `staging`, PR to `staging` or `main` | Unit tests and staging debug APK artifact |
| `android-release.yml` | Push to `main`, tag `v*`, manual dispatch | Signed production APK. On tags, also creates a GitHub Release with the APK and checksums |

Required repository secrets for release signing:

| Secret | Description |
|---|---|
| `KEYSTORE_BASE64` | Release keystore, base64 encoded |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias |
| `KEY_PASSWORD` | Key password |

## Contributing

1. Fork this repository.
2. Create a feature branch from `staging`: `git checkout -b feat/your-feature`.
3. Commit your changes with a clear message.
4. Push the branch and open a Pull Request targeting `staging`.

<p align="center">
  <img src="https://capsule-render.vercel.app/api?type=wave&color=gradient&height=120&section=footer&animation=fadeIn" alt="" />
</p>
