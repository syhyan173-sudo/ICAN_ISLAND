# 12 — Engineering Implementation Roadmap, Build & Release Strategy

## 1. Prinsip roadmap

- **Phase 0 (PoC) adalah gerbang.** Tidak ada tahap fitur dimulai sebelum Gate 0 lulus ([11](11-testing-and-poc.md) §4.4).
- **Fondasi dulu, lalu satu fitur per tahap.** Setiap tahap menghasilkan aplikasi yang bisa dijalankan & diuji, bukan setengah fitur mati.
- **Rust ditambahkan setelah baseline Kotlin stabil** (interface domain sudah terbukti), sehingga migrasi ke Rust tidak mengubah arsitektur.
- **Game Mode & MIUI hardening dekat akhir** karena butuh semua mekanisme service sudah stabil.
- Setiap tahap punya acceptance criteria yang dapat diuji di perangkat.

## 2. Ketergantungan fitur

```mermaid
flowchart LR
    P0["Phase 0: PoC"] --> T1["Tahap 1: Fondasi + Overlay Compact/Expanded"]
    T1 --> T2["Tahap 2: Notification Pipeline"]
    T2 --> T3["Tahap 3: Rust Core"]
    T2 --> T4["Tahap 4: Quick Reply"]
    T1 --> T5["Tahap 5: Music + Volume"]
    T1 --> T6["Tahap 6: System Status + Timer"]
    T4 --> T7["Tahap 7: Game Mode + MIUI Hardening"]
    T3 --> T7
    T5 --> T8["Tahap 8: Polish + Release"]
    T6 --> T8
    T7 --> T8
    T3 --> T8
```

## 3. Tahapan implementasi

### Phase 0 — PoC & gate (estimasi 1–2 hari)

- Jalankan 10 eksperimen di [11](11-testing-and-poc.md) §4.
- **Output:** tabel hasil PoC terisi, keputusan Rencana A/B animasi, daftar aktual app yang mendukung Quick Reply, konfirmasi target/compile SDK & versi toolchain.
- **Acceptance:** Gate 0 lulus; tidak ada asumsi `[P]` kritis yang belum dijawab.

### Tahap 1 — Fondasi + Overlay Compact/Expanded (kompleksitas: sedang)

**Scope:** setup Gradle/version catalog, `AppGraph`, `IcanIslandApp`, `core.model` inti, `IslandStateStore` + reducer Kotlin, design tokens & komponen UI dasar, `MainActivity` + Dashboard (status service + tombol start/stop), `PermissionManager`, `SettingsRepository` (DataStore), `IslandOverlayService` + `OverlayWindowController` + `IslandOverlayHost` dengan Compact & Expanded, permission screen.
**Dependencies:** Phase 0 (keputusan animasi & flags overlay).
**Risiko:** R-06 (jank), R-09 (touch), R-10 (service/NLS status).
**Testing:** unit reducer (mode dasar, visible), Compose UI Dashboard/Expanded, instrumented overlay add/remove, manual posisi & touch pass-through, POC-08 ulang dengan implementasi nyata.
**Acceptance criteria:**
- Izin overlay diminta dengan penjelasan; tanpa izin service tidak start.
- Tombol Dashboard menyalakan FGS dengan notifikasi persisten; island Compact muncul di bawah status bar/cutout; tap → Expanded; tap luar → collapse; "Hentikan" menghapus overlay & service.
- Tidak ada isi notifikasi yang dibaca/ditampilkan pada tahap ini.
- Animasi expand/collapse memenuhi anggaran fps atau Rencana B diterapkan; RSS idle ≤ 120 MB.

### Tahap 2 — Notification Pipeline (kompleksitas: sedang–tinggi)

**Scope:** `IslandNotificationListenerService`, `NotificationParser`, `NotificationRepository`, filter paket, mode Notification (header, preview, grup, sensitif), `NotificationSettingsScreen` (daftar app, toggle preview/sensor, notifikasi uji, hapus riwayat), sinkronisasi `getActiveNotifications`, kondensasi Kotlin sementara.
**Dependencies:** Tahap 1.
**Risiko:** R-08 (privasi), R-10 (NLS reconnect), variasi format notifikasi.
**Testing:** unit parser fixtures, repo, reducer (prioritas Notification vs Compact, update/remove/promote), instrumented dengan notifikasi uji, manual 7 app (POC-03).
**Acceptance criteria:**
- Notifikasi dari app terpilih muncul ≤ 300 ms setelah diposting; update mengganti item yang sama; dihapus hilang atau memunculkan sibling grup; kembali ke Compact bila kosong.
- Mode sensitif tersamar default; tidak ada penulisan isi notifikasi ke disk/log (diverifikasi dengan inspeksi `filesDir` & logcat).
- Daftar app dapat dikonfigurasi; toggle "Kirim notifikasi uji" memverifikasi pipeline.

### Tahap 3 — Rust Core (kompleksitas: sedang–tinggi)

**Scope:** crate `rust/island-core` (3 fungsi), `RustBridge`, fallback Kotlin, integrasi Gradle `cargo-ndk` + bindgen, R8 keep rules, ganti pemanggilan `resolve_mode` & `condense` ke bridge, unit/proptest Rust, tes parity.
**Dependencies:** Tahap 2 (bentuk input notifikasi & kandidat mode stabil), POC-09.
**Risiko:** R-07 (ukuran/startup), build chain lintas OS, R8/JNA.
**Testing:** `cargo test`/proptest/clippy; instrumented binding smoke; parity fixture; `assembleRelease` + ukur APK.
**Acceptance criteria:**
- Aplikasi berjalan sama dengan Tahap 2 saat Rust aktif dan saat `RustBridge` dipaksa fallback (simulasi library hilang) — parity lolos.
- `assembleRelease` menghasilkan APK arm64 ≤ 15 MB; cold start Dashboard tidak memburuk > 100 ms; tidak ada crash/`UnsatisfiedLinkError`.
- CI menjalankan Rust tests + Kotlin tests + R8 build.

### Tahap 4 — Universal Quick Reply (kompleksitas: tinggi)

**Scope:** `QuickReplyValidator`, `QuickReplyManager`, `QuickReplyIsland`, fokus + IME di overlay (atau `QuickReplyActivity` fallback sesuai POC-02), clipboard tempel manual saat fokus, status Delivered/Failed/Expired, tombol "Buka aplikasi" fallback, copy jujur.
**Dependencies:** Tahap 2 (notif + action), Tahap 3 (reducer prioritas Quick Reply di Rust; boleh sementara di Kotlin lalu pindah), POC-02 & POC-03.
**Risiko:** R-02 (IME), R-03 (RemoteInput), R-04 (pengiriman).
**Testing:** unit validator/manager dengan fake gateway; UI test state input/sukses/gagal; manual kirim ke app yang mendukung (sesuai hasil POC-03), uji notifikasi kedaluwarsa, uji app tanpa RemoteInput.
**Acceptance criteria:**
- Hanya notifikasi dengan `RemoteInput` bebas teks yang menampilkan "Balas"; selain itu "Buka".
- Mengirim teks membentuk Intent hasil yang benar dan memanggil `actionIntent.send`; balasan diterima app tujuan pada app yang lolos POC-03.
- Teks balasan tidak pernah ditulis ke disk/log; status tidak pernah mengklaim "terkirim" tanpa dasar; kegagalan/expired menawarkan buka app.
- Notifikasi baru saat Quick Reply aktif tidak mengganggu input; Game Hide membatalkan input dengan aman.

### Tahap 5 — Music Player + Volume (kompleksitas: sedang)

**Scope:** `MediaSessionAdapter` + `MediaRepository` + `MusicIsland` (metadata, artwork, kontrol, progress 1 Hz); `VolumeManager` + `VolumeChangeObserver` + `VolumeRepository` + `VolumeIsland` (bar, ±, slider, TTL, mute, fixed); urutan prioritas di reducer/Rust.
**Dependencies:** Tahap 1 (overlay), Tahap 2 (NLS aktif), POC-04 & POC-05.
**Risiko:** R-11 (OOM artwork), variasi pemutar, observer volume.
**Testing:** unit pemilihan sesi & interpolasi, unit volume math, UI test music/volume, manual dengan ≥ 2 pemutar & tombol fisik + DND.
**Acceptance criteria:**
- Musik: sesi playing terdeteksi; play/pause/next/prev berfungsi; metadata & artwork tampil; progress maju akurat saat playing dan berhenti saat paused; memori tidak naik setelah 20 pergantian lagu; tidak ada callback bocor setelah sesi ditutup.
- Volume: perubahan tombol fisik memunculkan island Volume ≤ 200 ms (atau fallback poll terdokumentasi); tombol +/−/slider mengubah volume; auto-hide 1,5 dtk; mode fixed menonaktifkan kontrol.

### Tahap 6 — System Status + Timer/Stopwatch (kompleksitas: sedang)

**Scope:** `SystemStatusCollector` (battery/charging, network, Bluetooth opsional, headphone, call mode, rotation, download dari notifikasi), `SystemEventIsland`, `SystemStatusIsland` (expanded grid status + timer & stopwatch), `TimerManager`, `PermissionManager` untuk `BLUETOOTH_CONNECT` on-demand.
**Dependencies:** Tahap 1, Tahap 2 (download progress via NLS), POC-10.
**Risks:** R-08 (data status bukan sensitif), sensor/battery, 180° rotation.
**Testing:** unit mapping event & timer math, UI test mode status, manual semua event (charging, headphone plug/unplug, Wi-Fi off/on, telepon, rotasi, download, timer selesai).
**Acceptance criteria:**
- Event battery/charging, headphone, Wi-Fi, call mode, rotation tampil sebagai event transien dengan TTL benar dan tidak menabrak prioritas Quick Reply.
- Timer & stopwatch akurat memakai `elapsedRealtime`; berhenti saat layar mati/hidden; selesai sekali.
- Clipboard tidak dibaca di background (diuji dengan logcat/tidak ada toast clipboard saat idle).

### Tahap 7 — Smart Game Mode + MIUI 13 Hardening (kompleksitas: tinggi)

**Scope:** `ForegroundAppTracker` (polling 2 dtk saat layar nyala), `GamePolicy` Rust (`evaluate_game_mode`), `GameAppsRepository`, `GameModeManager`, `GameModeScreen` (mode, daftar game, saran `CATEGORY_GAME`, status deteksi), integrasi Hide/Restore ke overlay (remove view, hentikan ticker, restore tanpa flicker), `BootReceiver`, panduan MIUI + deteksi `isBackgroundRestricted`.
**Dependencies:** Tahap 1, 3, 4 (pembatalan Quick Reply), POC-06 & POC-07.
**Risiko:** R-01 (MIUI kill), R-05 (deteksi game), R-09.
**Testing:** Rust proptest policy, unit tracker fake provider, UI test daftar game, manual 3 game + pindah game + keluar + screen off + reboot + uji 8 jam.
**Acceptance criteria:**
- Mode Hide: island hilang ≤ 3 dtk setelah game foreground, tetap tersembunyi saat pindah game, kembali ≤ 1,5 dtk (2 dtk poll + 700 ms debounce) setelah keluar; tidak ada window duplikat/flicker; ticker berhenti (diverifikasi log/perf).
- Mode Always: tracker tidak polling (hemat baterai), island tetap.
- Mode Manual: tombol cepat di Dashboard mengatur visibilitas; tracker tidak mengubah.
- Daftar game: tambah/hapus persisten; saran `CATEGORY_GAME` tampil; app tanpa izin Usage Access tidak crash.
- Setelah reboot dengan setting aktif + Autostart MIUI: service & overlay kembali (bila lolos POC-07).

### Tahap 8 — Polish, Performance & Release (kompleksitas: sedang)

**Scope:** Animation Settings, Appearance Settings, About, seluruh string Indonesia, aksesibilitas (content description, font scale, Reduce Motion), R8/resource shrink, profiling & optimasi, build release bertanda tangan, dokumentasi final ([14](14-guides.md)), CI.
**Dependencies:** Tahap 1–7.
**Risiko:** regresi performa, ukuran APK, signing.
**Testing:** full regression checklist, perf POC-08 di build release, `apkanalyzer`, uji 8 jam final, uji semua layar fontScale 1.3 + TalkBack.
**Acceptance criteria:**
- Semua acceptance criteria NFR di [01](01-requirements.md) §3 terukur dan tercatat.
- `assembleRelease` sukses, APK ≤ 15 MB, terpasang dan berjalan di Redmi Note 9.
- Tidak ada crash pada checklist manual; semua layar dapat diakses; dokumentasi sesuai implementasi.

## 4. Prioritas fitur & kompleksitas (ringkas)

| Fitur | Prioritas | Kompleksitas | Tahap | Dependensi |
|---|---|---|---|---|
| Overlay Compact/Expanded | P0 | Sedang | 1 | Phase 0 |
| Notification + Settings | P0 | Sedang–Tinggi | 2 | Tahap 1 |
| Rust Core | P1 (fondasi kualitas) | Sedang–Tinggi | 3 | Tahap 2 |
| Quick Reply | P0 | Tinggi | 4 | Tahap 2, 3, PoC |
| Music | P1 | Sedang | 5 | Tahap 1, 2 |
| Volume | P1 | Sedang | 5 | Tahap 1 |
| System Status + Timer | P1/P2 | Sedang | 6 | Tahap 1, 2 |
| Game Mode | P0 | Tinggi | 7 | Tahap 1, 3, 4 |
| Appearance/Animation/About | P2 | Rendah–Sedang | 8 | Tahap 1 |

**Bisa dikembangkan independen setelah Tahap 3:** Music/Volume (Tahap 5) dan System Status (Tahap 6) dapat berjalan paralel; Quick Reply (Tahap 4) dan Game Mode (Tahap 7) bergantung pada pipeline notifikasi & Rust.

## 5. Build & Release Strategy

### 5.1 Konfigurasi build

| Item | Nilai |
|---|---|
| Gradle | Kotlin DSL, version catalog `gradle/libs.versions.toml`, wrapper di-commit |
| Plugin | Android Application, Kotlin Android, Compose Compiler plugin |
| `applicationId` / namespace | `com.icansoft.island` |
| `minSdk` / `targetSdk` / `compileSdk` | 31 / 31 / versi stabil yang didukung (ADR-009) |
| Build types | `debug` (multi-ABI opsional, debug logging terbatas, no minify) & `release` (`isMinifyEnabled=true`, `shrinkResources=true`, `arm64-v8a` saja, R8 keep rules) |
| Signing | Keystore release di luar repo; `keystore.properties` tidak di-commit; build CI memakai secret |
| Dependencies | Pin semua di `libs.versions.toml`; tidak menambah library tanpa ADR |
| Java/Kotlin target | JVM 17 (sesuai AGP); Kotlin 2.x |
| NDK | versi di-pin di `ndkVersion`; Rust build lewat task Gradle |
| ProGuard/R8 | keep generated UniFFI + JNA; verifikasi release build di Phase 0/Tahap 3 |

### 5.2 Perintah build

```bash
# Debug (butuh Rust toolchain + NDK)
./gradlew :app:assembleDebug

# Release (arm64-v8a)
./gradlew :app:assembleRelease

# Unit test
./gradlew :app:testDebugUnitTest
cd rust/island-core && cargo test && cargo clippy -- -D warnings

# Pasang ke perangkat
adb install -r app/build/outputs/apk/release/app-release.apk
```

(Detail prasyarat & troubleshooting ada di [14-guides.md](14-guides.md).)

### 5.3 CI (usulan)

- Job 1 (Linux/Windows): JDK 17, Android SDK + NDK ter-pin, Rust stable + target `aarch64-linux-android`, `cargo-ndk`; jalankan `cargo fmt --check`, `cargo clippy -- -D warnings`, `cargo test`, `./gradlew testDebugUnitTest lint`, `./gradlew assembleRelease`; unggah APK sebagai artefak.
- Job 2 (opsional, butuh emulator/perangkat): instrumented test subset overlay + NLS pipeline.
- Cache: Gradle, Cargo registry/target, NDK.
- Tidak ada secrets di repo; signing key hanya di CI secret.

### 5.4 Release checklist

1. Semua acceptance criteria tahap terpenuhi; test suite hijau; lint bersih.
2. Versi dinaikkan (`versionCode`/`versionName`); changelog internal ditulis di About/rilis.
3. `assembleRelease` ditandatangani; ukuran & permission diverifikasi (`apkanalyzer`).
4. Smoke test di Redmi Note 9: install bersih → izin → semua mode → reboot → 8 jam.
5. Backup keystore & mapping R8.
6. Distribusi: APK sideload untuk perangkat pribadi; bila Play, selesaikan ADR-009 & kebijakan permission.
7. Rollback: simpan APK versi sebelumnya; penurunan versi butuh uninstall (tanpa data sensitif yang hilang selain setting).

### 5.5 Versioning & branch

- SemVer `MAJOR.MINOR.PATCH`; `versionCode = MAJOR*10000 + MINOR*100 + PATCH`.
- Branch: `main` stabil; fitur per tahap di branch `feature/tahap-N-...`; merge setelah acceptance criteria.
- Commit kecil, sesuai konvensi; tidak commit `build/`, `.gradle/`, `jniLibs` hasil generate, `keystore.properties`.
