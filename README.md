# Ican Soft Island — Engineering Blueprint

Paket dokumentasi hasil **Engineering Discovery** untuk aplikasi Android Native *Ican Soft Island* (Dynamic Island alternatif) yang ditargetkan berjalan di **Xiaomi Redmi Note 9 — Android 12 (API 31) — MIUI 13 — tanpa root**.

> **Status:** Blueprint selesai — **belum ada kode produksi** (sesuai brief). Tahap berikutnya adalah **Phase 0: PoC di perangkat fisik** sebelum implementasi fitur.
>
> **Tanggal riset:** 24 Desember 2026. Versi library/toolchain harus di-*lock* ulang saat Phase 0 dimulai.

## Ringkasan keputusan

| Area | Keputusan |
|---|---|
| Bahasa utama | **Kotlin** + **Jetpack Compose** untuk seluruh UI (app & overlay) |
| Rust Core | **Ya, terbatas** — hanya logika murni: kondensasi/dedup notifikasi, arbitrase prioritas aktivitas island, state machine Game Mode. Komunikasi lewat **UniFFI** |
| Build | **Satu modul Gradle `:app`** (package-by-feature) + crate Rust `rust/island-core`; dipecah menjadi multi-modul hanya jika build time terbukti mengganggu |
| State | **Event → Reducer → `StateFlow<IslandUiState>`** (single source of truth), tanpa database; setting di **DataStore Preferences** |
| Overlay | **Satu** `TYPE_APPLICATION_OVERLAY` window + Compose; visibilitas diatur oleh state machine |
| Sumber data | `NotificationListenerService` (notifikasi + RemoteInput + akses `MediaSessionManager`), `AudioManager`, `ConnectivityManager`, `UsageStatsManager`, broadcast sistem |
| Permission | Overlay, Notification Access, Usage Access (+ `BLUETOOTH_CONNECT` opsional). **Tanpa** root, **tanpa** INTERNET, **tanpa** akses SMS/kontak |
| Desain | **Neobrutalism** — palet lime `#C7F45B`, dark green `#071D16`, teal `#0B6B6E`, off-white `#F5F5F0`, border hitam tebal, hard shadow |

## Yang perlu diketahui sebelum coding

1. **Quick Reply tidak universal.** Mekanisme resmi adalah `Notification.Action` + `RemoteInput` + `PendingIntent`. Aplikasi yang tidak mengekspos `RemoteInput` hanya bisa dibuka aplikasinya. Status "terkirim" hanya berarti `PendingIntent` berhasil di-*fire*, bukan konfirmasi pengiriman.
2. **Clipboard tidak bisa dipantau di background.** Sejak Android 10, clipboard hanya bisa dibaca app yang sedang fokus atau IME default. Fitur "Clipboard Notification" dibatasi menjadi aksi tempel manual saat input island aktif.
3. **Tombol volume fisik tidak bisa dicegat** tanpa Accessibility Service/MediaSession. Island hanya *mencerminkan* perubahan volume (via `ContentObserver`, best-effort) dan bisa mengubah volume lewat `AudioManager`.
4. **MIUI 13 agresif mematikan background.** Autostart, Battery Saver "No restrictions", dan lock di Recents adalah syarat operasional, bukan opsional. Tidak ada jaminan 100% tetap hidup.
5. **Rust tidak dipaksakan.** Rust hanya untuk logika murni yang deterministik dan mudah diuji; seluruh akses Android API tetap di Kotlin.

## Indeks dokumen

| # | Dokumen | Isi |
|---|---|---|
| 00 | [Executive Summary](docs/blueprint/00-executive-summary.md) | Ringkasan eksekutif, jawaban 10 pertanyaan final goal |
| 01 | [Requirement Analysis](docs/blueprint/01-requirements.md) | Functional & non-functional requirements, prioritas, acceptance criteria |
| 02 | [Technical Research](docs/blueprint/02-technical-research.md) | Riset stack, Dynamic Island engine, notifikasi, quick reply, media, volume, status sistem, game mode |
| 03 | [Feasibility, Risk & Security](docs/blueprint/03-feasibility-risk-security.md) | Feasibility matrix, compatibility matrix, risk register, privasi & keamanan |
| 04 | [System Architecture](docs/blueprint/04-system-architecture.md) | Arsitektur, layer, dependency graph, data flow, sequence diagram, lifecycle, error handling |
| 05 | [Folder Structure](docs/blueprint/05-folder-structure.md) | Struktur folder final & tanggung jawab setiap komponen |
| 06 | [UI/UX Neobrutalism](docs/blueprint/06-uiux-neobrutalism.md) | Design tokens, komponen, 14 layar/mode, state & transisi |
| 07 | [Animation & Performance](docs/blueprint/07-animation-performance.md) | Spesifikasi animasi, strategi performa Redmi Note 9, batas baterai |
| 08 | [Feature Specifications](docs/blueprint/08-feature-specifications.md) | Spesifikasi teknis 7 fitur inti (input/output/flow/error/limitasi) |
| 09 | [Permissions & Background Services](docs/blueprint/09-permissions-background-services.md) | Daftar permission, alasan, lifecycle service, MIUI 13 |
| 10 | [Rust–Kotlin Integration](docs/blueprint/10-rust-kotlin-integration.md) | Batas Rust Core, API UniFFI, build, lifecycle, ukuran APK |
| 11 | [Testing & PoC](docs/blueprint/11-testing-and-poc.md) | Strategi pengujian, rencana & kriteria lulus PoC Phase 0 |
| 12 | [Roadmap, Build & Release](docs/blueprint/12-roadmap-build-release.md) | Roadmap implementasi bertahap, build & release strategy |
| 13 | [Architecture Decision Records](docs/blueprint/13-adr.md) | 11 keputusan arsitektur beserta alasan & konsekuensi |
| 14 | [Guides](docs/blueprint/14-guides.md) | Build guide, testing guide, device compatibility, troubleshooting |

## Sumber utama yang diverifikasi

- Android Developers — Behavior changes Android 12 (`Untrusted touch events`, `PendingIntent` mutability, FGS background start), `NotificationListenerService`, `RemoteInput`, `MediaSessionManager.getActiveSessions`, `UsageStatsManager`.
- Android Developers — Behavioral changes Android 10 (clipboard), Android 12 clipboard toast.
- UniFFI User Guide — integrasi Gradle/Kotlin untuk Android.
- Xiaomi — MIUI 13 Privacy White Paper (Autostart, permission settings).

Detail referensi per topik ada di dokumen 02 dan 03.
