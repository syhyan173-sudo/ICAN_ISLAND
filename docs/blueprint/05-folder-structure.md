# 05 — Modular Folder Structure

Struktur ini adalah **target akhir** (bukan berarti semua file dibuat sekaligus; ikuti roadmap di [12](12-roadmap-build-release.md)). Hanya file yang punya tanggung jawab nyata — tidak ada file kosong, tidak ada folder dekoratif. File generated (`uniffi` binding, `BuildConfig`) berada di `build/` dan tidak di-commit.

## 1. Struktur proyek

```text
ICAN_SOFT_ISLAND/
├── baca.md                                  # brief asli (tidak diubah)
├── README.md                                # ringkasan & indeks blueprint
├── docs/blueprint/                          # dokumen 00–14 ini
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/libs.versions.toml                # version catalog (pin semua versi)
├── gradlew / gradlew.bat
├── rust/
│   └── island-core/                         # crate Rust (pure logic)
│       ├── Cargo.toml
│       ├── Cargo.lock                       # di-commit untuk reproducible build
│       ├── uniffi.toml                      # konfigurasi generator Kotlin
│       ├── src/
│       │   ├── lib.rs                       # deklarasi modul + uniffi scaffolding
│       │   ├── notification.rs              # condense_notification
│       │   ├── island_mode.rs               # resolve_active_mode
│       │   ├── game_mode.rs                 # evaluate_game_mode
│       │   └── bin/uniffi-bindgen.rs        # binary generator bindgen
│       ├── tests/
│       │   ├── notification_props.rs
│       │   ├── mode_props.rs
│       │   └── game_props.rs
│       └── island_core.udl                  # definisi antarmuka (jika pakai UDL)
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro                   # aturan R8 (UniFFI/JNA, model)
    ├── start-cargo-ndk.gradle.kts           # opsional; task build Rust (lihat dok 10)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/
        │   │   ├── drawable/ic_island_notification.xml   # ikon notifikasi FGS
        │   │   ├── mipmap-*/ic_launcher*.webp
        │   │   ├── values/strings.xml, colors.xml, themes.xml
        │   │   └── xml/backup_rules.xml, data_extraction_rules.xml
        │   └── java/com/icansoft/island/
        │       ├── IcanIslandApp.kt                     # Application; buat AppGraph
        │       ├── MainActivity.kt                      # host Compose Navigation
        │       ├── core/
        │       │   ├── model/                           # shared models (murni Kotlin)
        │       │   │   ├── IslandUiState.kt
        │       │   │   ├── IslandEvent.kt
        │       │   │   ├── IslandMode.kt
        │       │   │   ├── NotificationModels.kt
        │       │   │   ├── MediaModels.kt
        │       │   │   ├── VolumeModels.kt
        │       │   │   ├── SystemModels.kt
        │       │   │   ├── GameModels.kt
        │       │   │   └── SettingsModels.kt
        │       │   ├── domain/                          # pure logic Kotlin
        │       │   │   ├── NotificationCondenser.kt     # interface + fallback Kotlin
        │       │   │   ├── IslandModeResolver.kt        # wrapper ke Rust + fallback
        │       │   │   ├── GameModePolicy.kt
        │       │   │   ├── QuickReplyValidator.kt
        │       │   │   └── time/TimeFormatter.kt
        │       │   └── util/
        │       │       ├── PermissionStatus.kt
        │       │       ├── PackageVisibility.kt         # daftar app launcher
        │       │       └── Log.kt                       # debug log tanpa data sensitif
        │       ├── data/
        │       │   ├── rust/RustBridge.kt               # lazy load + safe wrapper
        │       │   ├── settings/
        │       │   │   ├── AppSettings.kt               # (bisa di core.model)
        │       │   │   └── SettingsRepository.kt        # DataStore → StateFlow
        │       │   ├── notification/
        │       │   │   ├── NotificationRepository.kt
        │       │   │   └── NotificationParser.kt        # SBN → RawNotification
        │       │   ├── source/
        │       │   │   ├── NotificationListenerDataSource.kt (jika dipisah)
        │       │   │   ├── BatteryDataSource.kt
        │       │   │   ├── ConnectivityDataSource.kt
        │       │   │   ├── AudioDeviceDataSource.kt
        │       │   │   ├── AudioModeDataSource.kt       # panggilan masuk/komunikasi
        │       │   │   ├── DisplayDataSource.kt         # rotasi
        │       │   │   └── UsageStatsDataSource.kt
        │       │   ├── media/MediaRepository.kt
        │       │   ├── volume/VolumeRepository.kt
        │       │   ├── system/SystemStatusRepository.kt
        │       │   └── game/GameAppsRepository.kt
        │       ├── feature/
        │       │   ├── overlay/
        │       │   │   ├── IslandOverlayService.kt
        │       │   │   ├── OverlayWindowController.kt
        │       │   │   ├── OverlayLifecycleOwner.kt
        │       │   │   └── IslandOverlayHost.kt        # Composable root overlay
        │       │   ├── notification/
        │       │   │   ├── IslandNotificationListenerService.kt
        │       │   │   └── NotificationIconCache.kt
        │       │   ├── quickreply/
        │       │   │   ├── QuickReplyManager.kt
        │       │   │   └── QuickReplyActivity.kt       # fallback IME (jika PoC membuktikan perlu)
        │       │   ├── media/
        │       │   │   └── MediaSessionAdapter.kt
        │       │   ├── volume/
        │       │   │   ├── VolumeManager.kt
        │       │   │   └── VolumeChangeObserver.kt
        │       │   ├── system/
        │       │   │   ├── SystemStatusCollector.kt
        │       │   │   └── TimerManager.kt
        │       │   ├── gamemode/
        │       │   │   ├── ForegroundAppTracker.kt
        │       │   │   ├── GameModeManager.kt
        │       │   │   └── BootReceiver.kt
        │       │   └── permissions/PermissionManager.kt
        │       ├── state/
        │       │   ├── IslandStateStore.kt
        │       │   └── IslandReducer.kt
        │       ├── di/AppGraph.kt                       # composition root manual
        │       └── ui/
        │           ├── theme/
        │           │   ├── Color.kt
        │           │   ├── Type.kt
        │           │   ├── Shape.kt
        │           │   ├── Tokens.kt                    # spacing, border, shadow, motion
        │           │   └── IcanTheme.kt
        │           ├── components/                      # NeoCard, NeoButton, NeoIconButton, NeoChip, NeoSwitch, NeoTopBar, VolumeBar, Artwork, EqualizerBars
        │           ├── navigation/IcanNavHost.kt, Routes.kt
        │           ├── dashboard/DashboardScreen.kt, DashboardViewModel.kt
        │           ├── settings/
        │           │   ├── NotificationSettingsScreen.kt + ViewModel
        │           │   ├── AppearanceSettingsScreen.kt + ViewModel
        │           │   ├── AnimationSettingsScreen.kt + ViewModel
        │           │   ├── GameModeScreen.kt + ViewModel
        │           │   ├── PermissionManagerScreen.kt + ViewModel
        │           │   └── AboutScreen.kt
        │           ├── overlay/                         # 8 mode island (Compose)
        │           │   ├── CompactIsland.kt
        │           │   ├── ExpandedIsland.kt
        │           │   ├── NotificationIsland.kt
        │           │   ├── QuickReplyIsland.kt
        │           │   ├── MusicIsland.kt
        │           │   ├── VolumeIsland.kt
        │           │   ├── SystemEventIsland.kt
        │           │   └── IslandTransition.kt
        │           └── preview/PreviewFixtures.kt       # data fake untuk @Preview
        ├── test/java/com/icansoft/island/               # JVM unit tests
        │   ├── core/domain/...
        │   ├── state/IslandReducerTest.kt
        │   ├── feature/quickreply/...
        │   └── feature/gamemode/...
        └── androidTest/java/com/icansoft/island/        # instrumented tests
            ├── overlay/OverlaySmokeTest.kt
            ├── notification/NlsPipelineTest.kt
            └── quickreply/RemoteInputDeliveryTest.kt
```

## 2. Tanggung jawab folder & file penting

| Path | Fungsi | Jenis kode | Hubungan |
|---|---|---|---|
| `rust/island-core/` | Logika murni: kondensasi notifikasi, arbitrase mode, kebijakan game | Rust (tanpa Android API) | Dipanggil lewat `RustBridge`; diuji `cargo test` |
| `core/model/` | Shared immutable model & event | Kotlin data class/enum/sealed | Diimpor semua layer; tanpa dependency internal |
| `core/domain/` | Interface + fallback Kotlin untuk logika murni, validator, formatter | Fungsi murni | Dipakai reducer/manager/ViewModel |
| `data/rust/RustBridge.kt` | Satu-satunya titik panggil binding UniFFI; lazy load; mapping model; fallback | Wrapper | `IslandModelResolver` → Rust |
| `data/settings/` | DataStore; satu sumber setting | Repositori + mapping | Dibaca reducer & ViewModel |
| `data/notification/` | Parser `StatusBarNotification`→`RawNotification`, repo in-memory | Adapter + repo | NLS → repo → event |
| `data/source/` | Pembungkus tipis Android API sistem (battery, konektivitas, audio device, mode audio, display, usage stats) | Adapter event-driven | Collector/manager → adapter → event |
| `data/media/`, `data/volume/`, `data/system/`, `data/game/` | Repository per domain | State holder + operasi | Manager/collector → repo → event |
| `feature/overlay/IslandOverlayService.kt` | FGS: startForeground, host lifecycle, register collector, start/stop tracker | Service | `AppGraph` menyuntik manager; mengontrol `OverlayWindowController` |
| `feature/overlay/OverlayWindowController.kt` | addView/removeView/updateLayout; flags; offset status bar; idempoten | Manager Android | Dipanggil efek state oleh service |
| `feature/overlay/IslandOverlayHost.kt` | Root Composable yang memilih mode dari `IslandUiState` + transisi | UI | Observe store |
| `feature/notification/IslandNotificationListenerService.kt` | NLS: forward callback → parser/repo/manager; akses MediaSession | Service | Satu-satunya service yang di-bind sistem |
| `feature/notification/NotificationIconCache.kt` | Cache ikon app (LRU) | Helper | Parser |
| `feature/quickreply/QuickReplyManager.kt` | Validasi target, kirim RemoteInput, status, fallback open app | Manager | Dipanggil UI/ViewModel; membaca repo |
| `feature/media/MediaSessionAdapter.kt` | `getActiveSessions`, pilih controller, callback, pilih transport | Adapter/Manager | NLS → adapter → repo |
| `feature/volume/` | Observasi & kontrol volume, TTL event | Manager + observer | Store / VolumeIsland |
| `feature/system/` | Collector status sistem & event transien; TimerManager | Manager | Store |
| `feature/gamemode/` | Tracker polling, evaluasi Rust, BootReceiver | Manager + receiver | Store; service lifecycle |
| `feature/permissions/PermissionManager.kt` | Cek status izin & intent ke Settings (termasuk halaman MIUI dengan fallback) | Manager | ViewModel/UI |
| `state/IslandStateStore.kt` | Satu `MutableStateFlow<IslandUiState>`; queue event serial di main | State holder | Semua event masuk sini |
| `state/IslandReducer.kt` | Fungsi murni `reduce(state, event, now)` | Pure | `domain` + Rust resolver |
| `di/AppGraph.kt` | Komposisi manual semua singleton | Configuration | `IcanIslandApp` |
| `ui/theme/` | Design tokens Neobrutalism | Compose | Semua UI |
| `ui/components/` | Komponen reusable | Compose | Semua layar |
| `ui/dashboard/`, `ui/settings/` | Layar Activity + ViewModel | UI | Store/Manager/Repo |
| `ui/overlay/` | 8 presentasi island | Compose | Store (state) + callback aksi |
| `ui/preview/` | Fixture untuk `@Preview` & screenshot manual | Data | Hanya Kompose preview/test |
| `src/test/` | Unit test JVM cepat (reducer, parser dengan fake, quick reply validator) | Test | CI tiap commit |
| `src/androidTest/` | Uji instrumentasi terbatas (overlay smoke, NLS pipeline) | Test | Perangkat/emulator |

## 3. Yang sengaja **tidak** dibuat

| Tidak ada | Alasan |
|---|---|
| Modul Gradle `:core`, `:feature-notification`, dst. pada awal | Overhead build/Gradle untuk aplikasi satu proses; package sudah memberi batas jelas. Dipecah hanya jika build time > 60 dtk atau ada kebutuhan tim |
| `res/layout/*.xml` untuk layar | Semua Compose; XML hanya manifest/res/values |
| Folder `domain/entity`, `domain/usecase` berlapis-lapis | Over-engineering; model di `core.model`, logika di `core.domain`/`state` |
| Folder `database/` | Tidak ada kebutuhan DB (brief) |
| Folder `network/` | Aplikasi tanpa INTERNET |
| `di/` dengan Hilt module | Manual `AppGraph` cukup |
| File `Constants.kt` raksasa | Konstanta berada di dekat pemiliknya; `AppConfig` untuk nilai global |

## 4. Aturan dependency yang divalidasi

1. `core.model` tanpa impor internal. 
2. `core.domain` hanya impor `core.model` + `RustBridge` interface (bukan implementasi Android). 
3. `data.*` boleh impor `core.model`, Android API, RustBridge. 
4. `feature.*` boleh impor `data.*` (interface), `core.*`, Android API; **tidak** impor `ui.*`. 
5. `ui.*` boleh impor `core.model`, `feature.*` (Manager), ViewModel; **tidak** impor `data.source.*` atau service langsung (kecuali memulai service lewat `IslandController` di `feature.overlay`). 
6. `IslandStateStore` dan `IslandReducer` tidak mengimpor Compose/Android View. 
7. Tidak ada circular dependency: diverifikasi manual saat review + test arsitektur opsional (Konsist) bila diperlukan.
