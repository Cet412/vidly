<p align="center">
  <img src="https://capsule-render.vercel.app/api?type=wave&color=gradient&height=260&section=header&text=Vidly&fontSize=72&fontAlignY=30&fontAlign=50&fontColor=ffffff&animation=fadeIn&desc=Pengunduh%20video%20dan%20foto%20Android&descAlign=50&descAlignY=48&descSize=20" alt="Header Vidly" />
</p>

<p align="center">
  <a href="README.md">English</a> | <strong>Bahasa Indonesia</strong>
</p>

<p align="center">
  <img src="https://readme-typing-svg.demolab.com?font=Inter&weight=600&size=18&pause=1200&color=7C3AED&center=true&vCenter=true&width=720&height=50&lines=Unduh+video+dan+foto+dari+tautan+yang+dibagikan!;Mendukung+Instagram%2C+TikTok%2C+dan+YouTube;Unduhan+latar+belakang+dengan+riwayat+di+perangkat" alt="Sorotan Vidly" />
</p>

<p align="center">
  <a href="https://github.com/Cet412/vidly/releases/latest"><img src="https://img.shields.io/github/v/release/Cet412/vidly?style=for-the-badge" alt="Rilis terbaru" /></a>
  <a href="https://github.com/Cet412/vidly/actions/workflows/android-build.yml"><img src="https://github.com/Cet412/vidly/actions/workflows/android-build.yml/badge.svg" alt="Status build Android" /></a>
  <a href="https://github.com/Cet412/vidly/actions/workflows/android-release.yml"><img src="https://github.com/Cet412/vidly/actions/workflows/android-release.yml/badge.svg" alt="Status rilis Android" /></a>
  <img src="https://img.shields.io/badge/Android-API%2026%2B-brightgreen?style=for-the-badge&logo=android&logoColor=white" alt="Android API 26 ke atas" />
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-blueviolet?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.0.21" />
  <img src="https://img.shields.io/github/downloads/Cet412/vidly/total?style=for-the-badge" alt="Total unduhan" />
</p>

<p align="center">
  <img src="app/src/main/assets/branding/Vidly_logo_nobackground.png" width="170" alt="Logo Vidly" />
</p>

**Vidly** adalah aplikasi Android native (Kotlin dan Jetpack Compose) untuk mengunduh video dan foto dari Instagram, TikTok, dan YouTube. Bagikan tautan yang didukung ke Vidly dan unduhan akan berjalan di latar belakang melalui backend Go kecil yang menyelesaikan dan mengalirkan file medianya. Akun atau login tidak diperlukan. File disimpan ke galeri perangkat dan tercatat di riwayat lokal.

## Daftar Isi

- [Fitur](#fitur)
- [Cara Kerja](#cara-kerja)
- [Unduh](#unduh)
- [Build Lokal](#build-lokal)
- [Konfigurasi](#konfigurasi)
- [Struktur Proyek](#struktur-proyek)
- [Pengujian](#pengujian)
- [CI/CD](#cicd)
- [Kontribusi](#kontribusi)

## Fitur

- **Share intent** - Bagikan tautan dari Instagram, TikTok, atau YouTube ke Vidly dan unduhan langsung berjalan di service latar belakang.
- **Antrean unduhan** - Kontainer antrean inline dengan progres, jeda, lanjutkan, dan hapus. Teks kosong mengikuti bahasa yang dipilih.
- **Riwayat lokal** - Riwayat berbasis Room dengan pencarian, filter platform (Instagram, TikTok, YouTube, Lokal), hapus dengan swipe dan dialog konfirmasi.
- **Video dan foto** - Video disimpan ke `Movies/Vidly`. Foto masuk ke `Pictures/Vidly`, dan carousel foto dikirim sebagai ZIP yang diekstrak menjadi beberapa file.
- **Thumbnail** - Frame video dan pratinjau foto tampil di antrean dan di riwayat.
- **Pemulihan riwayat** - Setelah install baru, file lama di `Movies/Vidly` dan `Pictures/Vidly` dibaca kembali dan dipulihkan ke riwayat.
- **Drawer pengaturan** - Dibuka dengan swipe dari tepi kiri (ada strip hint di tepi) atau tombol gear bulat di kanan bawah. Isinya tema (ikuti sistem, terang, gelap), bahasa (bahasa sistem, English, Bahasa Indonesia), dan info versi aplikasi di footer.
- **UI terlokalisasi** - English dan Bahasa Indonesia untuk UI, notifikasi, dan pesan error.
- **Notifikasi** - Notifikasi progres, selesai, dan gagal untuk unduhan latar belakang.
- **Rate limit** - Backend membatasi unduhan per IP (default 5 per jam, bisa diatur di server).

## Cara Kerja

```mermaid
flowchart LR
  A["Bagikan tautan ke Vidly"] --> B["Aplikasi Android"]
  B -->|"POST /api/v1/download"| C["Backend Go di EC2"]
  C --> D["yt-dlp / gallery-dl"]
  D --> C
  C -->|"Stream media"| B
  B --> E["MediaStore<br/>Movies/Vidly atau Pictures/Vidly"]
  B --> F["Riwayat Room dan thumbnail"]
```

1. Anda membagikan URL video atau foto ke Vidly dari aplikasi lain, atau menempelkannya di layar utama.
2. Aplikasi mengirim URL ke backend (`POST /api/v1/download`) dan menampilkan progres di antrean dan di notifikasi.
3. Backend memvalidasi URL dengan allowlist host, menyelesaikan media dengan yt-dlp atau gallery-dl, lalu mengalirkan file kembali.
4. Aplikasi menyimpan file melalui MediaStore dan mencatatnya di riwayat Room lokal beserta thumbnail.

Backend berada di repo terpisah: [Cet412/Vidly-backend](https://github.com/Cet412/Vidly-backend).

## Unduh

### APK rilis (signed)

Unduh APK signed terbaru dari [GitHub Releases](https://github.com/Cet412/vidly/releases/latest). Setiap rilis berisi:

- `vidly-vX.Y.Z.apk` - APK production yang sudah ditandatangani (package `com.vidly.app`)
- `checksums.txt` - checksum SHA-256 untuk verifikasi

Langkah install:

1. Unduh APK di ponsel Anda.
2. Izinkan install dari browser atau file manager jika Android meminta izin.
3. Buka APK untuk install. Build production bisa berdampingan dengan build staging karena nama package-nya berbeda.

### APK debug staging

Untuk build pengembangan, buka run terbaru [workflow Android Build](https://github.com/Cet412/vidly/actions/workflows/android-build.yml) dan unduh artifact `vidly-staging-debug`. Package staging adalah `com.vidly.app.staging`.

## Build Lokal

Prasyarat:

- Android Studio dengan JBR 17 atau lebih baru (atau JDK 17 apa pun)
- Android SDK dengan platform 36 (compileSdk 36)

```powershell
# Clone repo
git clone https://github.com/Cet412/vidly.git
cd vidly

# Build debug staging
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
$env:Path="$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat testStagingDebugUnitTest assembleStagingDebug

# Install APK staging ke perangkat yang terhubung
adb install app\build\outputs\apk\staging\debug\app-staging-debug.apk
```

Build production release yang ditandatangani (memerlukan `keystore.properties` di root proyek, file ini di-gitignore):

```powershell
# keystore.properties harus berisi:
# storeFile=release.keystore
# storePassword=...
# keyAlias=...
# keyPassword=...

.\gradlew.bat testProductionReleaseUnitTest assembleProductionRelease
```

## Konfigurasi

### URL backend

Diatur di `app/build.gradle.kts` melalui `API_BASE_URL`. Kedua flavor saat ini menunjuk ke host backend yang sama:

```kotlin
buildConfigField("String", "API_BASE_URL", "\"https://vidly-staging.ddns.net/\"")
```

| Flavor | Package | Signing | Backend |
|---|---|---|---|
| `staging` | `com.vidly.app.staging` | Debug key stabil yang sama | `https://vidly-staging.ddns.net` |
| `production` | `com.vidly.app` | Release keystore | `https://vidly-staging.ddns.net` (host yang sama untuk sekarang) |

Environment backend production terpisah akan mendapat URL sendiri sebelum rilis publik di luar pemakaian pribadi.

### Branch

- `staging` - branch pengembangan. Backend hanya auto-deploy dari branch ini.
- `main` - snapshot rilis. Tag `vX.Y.Z` di sini akan membangun APK signed dan membuat GitHub Release.

## Struktur Proyek

```
vidly/
├── app/
│   ├── src/main/
│   │   ├── java/com/vidly/app/
│   │   │   ├── MainActivity.kt           # UI, share intent, drawer pengaturan
│   │   │   ├── data/                     # API, Room, manager antrean, repository
│   │   │   ├── notification/             # Notifikasi unduhan
│   │   │   ├── service/                  # Service unduhan latar belakang
│   │   │   ├── settings/                 # Mode tema dan locale aplikasi
│   │   │   ├── ui/                       # Layar Compose: unduhan, riwayat, pengaturan, tema
│   │   │   └── util/                     # Helper jaringan dan thumbnail
│   │   ├── assets/branding/              # Sumber logo asli
│   │   └── res/                          # Drawable, ikon launcher, string values dan values-in
│   └── build.gradle.kts                  # Flavor, signing, versioning
├── .github/workflows/
│   ├── android-build.yml                 # CI: test staging dan APK debug
│   └── android-release.yml               # CD: APK production signed dan GitHub Release
├── README.md                             # Readme English
└── README.id.md                          # Readme Bahasa Indonesia (file ini)
```

## Pengujian

```powershell
# Unit test
.\gradlew.bat testStagingDebugUnitTest

# Semua variant utama
.\gradlew.bat assembleStagingDebug assembleProductionRelease
```

## CI/CD

| Workflow | Trigger | Output |
|---|---|---|
| `android-build.yml` | Push ke `staging`, PR ke `staging` atau `main` | Unit test dan artifact APK debug staging |
| `android-release.yml` | Push ke `main`, tag `v*`, dispatch manual | APK production signed. Pada tag, sekaligus membuat GitHub Release berisi APK dan checksum |

Secret repo yang diperlukan untuk signing rilis:

| Secret | Deskripsi |
|---|---|
| `KEYSTORE_BASE64` | Release keystore, base64 |
| `KEYSTORE_PASSWORD` | Password keystore |
| `KEY_ALIAS` | Alias key |
| `KEY_PASSWORD` | Password key |

## Kontribusi

1. Fork repo ini.
2. Buat branch fitur dari `staging`: `git checkout -b feat/fitur-anda`.
3. Commit perubahan dengan pesan yang jelas.
4. Push branch dan buka Pull Request ke `staging`.

<p align="center">
  <img src="https://capsule-render.vercel.app/api?type=wave&color=gradient&height=120&section=footer&animation=fadeIn" alt="" />
</p>
