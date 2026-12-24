# 14 — Guides: Build, Testing, Device Compatibility, Troubleshooting

Dokumen ini adalah kerangka dokumentasi operasional. Isi perintah/versi konkret ditetapkan saat Phase 0 (versi di-*lock* di `gradle/libs.versions.toml` dan `Cargo.lock`); jika ada perbedaan dengan kondisi aktual toolchain, perbarui dokumen ini.

---

## 1. Build Guide

### 1.1 Prasyarat (Windows/macOS/Linux)

| Alat | Versi | Catatan |
|---|---|---|
| JDK | 17 | Wajib untuk AGP modern |
| Android Studio / SDK | SDK Platform API 31+, Build-Tools, Platform-Tools | `compileSdk` mengikuti versi stabil yang dipakai |
| Android NDK | Versi di-pin di `ndkVersion` | Diperlukan untuk Rust; instal lewat SDK Manager |
| Rust | Stable + `rustup target add aarch64-linux-android` | Opsional target `armv7-linux-androideabi` untuk debug |
| `cargo-ndk` | v4+ | `cargo install cargo-ndk --locked` |
| Git | — | Repo belum diinisialisasi; lakukan `git init` saat mulai coding |

**Environment variable:** `ANDROID_HOME`/`ANDROID_SDK_ROOT`; NDK terdeteksi dari `ndkVersion` atau `ANDROID_NDK_HOME`. Pastikan `~/.cargo/bin` ada di `PATH`.

### 1.2 Langkah pertama (setelah PoC)

```bash
# 1. Dari root proyek
#    - Buat gradle wrapper (sekali): gradle wrapper --gradle-version <PIN>
#    - Isi gradle/libs.versions.toml dengan versi teruji Phase 0

# 2. Cek toolchain Rust
rustc --version
cargo ndk --version
rustup target list --installed | findstr aarch64   # Windows PowerShell: Select-String

# 3. Build debug
./gradlew :app:assembleDebug        # Windows: .\gradlew.bat :app:assembleDebug

# 4. Pasang ke perangkat
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Task `generateUniffiBindings` (dependsOn `buildRustRelease`) berjalan otomatis sebelum `preBuild` (lihat [10](10-rust-kotlin-integration.md) §3). Bindings muncul di `app/build/generated/uniffi/kotlin`, `.so` di `app/build/generated/rustJniLibs/arm64-v8a/`. Keduanya tidak di-commit.

### 1.3 Build release

1. Siapkan `keystore.properties` (tidak di-commit) berisi path keystore, alias, password.
2. `./gradlew :app:assembleRelease` → APK di `app/build/outputs/apk/release/`.
3. Verifikasi: `apkanalyzer apk summary <apk>`, `apkanalyzer manifest permissions <apk>`, `apkanalyzer apk file-size <apk>`.
4. Uji pasang di perangkat sebelum distribusi.

### 1.4 Struktur artefak

| Artefak | Lokasi | Di-commit? |
|---|---|---|
| Kode app Kotlin | `app/src/main/java/...` | Ya |
| Rust crate | `rust/island-core/` | Ya (`Cargo.lock` ikut) |
| Generated Kotlin bindings | `app/build/generated/uniffi/kotlin` | Tidak |
| `.so` hasil cargo-ndk | `app/build/generated/rustJniLibs` | Tidak |
| APK | `app/build/outputs/apk/` | Tidak |
| Keystore & properties | di luar repo | Tidak |

---

## 2. Testing Guide

### 2.1 Menjalankan pengujian

```bash
# Rust
cd rust/island-core
cargo fmt --check
cargo clippy -- -D warnings
cargo test
# Property test lebih lama (opsional):
PROPTEST_CASES=500 cargo test

# Kotlin JVM unit test
./gradlew :app:testDebugUnitTest

# Android Lint
./gradlew :app:lintDebug

# Instrumented (butuh perangkat/emulator terhubung)
./gradlew :app:connectedDebugAndroidTest

# Release build + cek ukuran/izin
./gradlew :app:assembleRelease
```

### 2.2 Daftar pengujian manual minimum per rilis (di perangkat)

| # | Skenario | Ekspektasi |
|---|---|---|
| 1 | Instal bersih → buka app | Dashboard tampil; izin tertulis jelas |
| 2 | Aktifkan overlay tanpa izin | Diarahkan ke Settings; service tidak start |
| 3 | Beri izin overlay → Aktifkan Island | FGS aktif, island compact muncul di bawah cutout |
| 4 | Tap island | Expanded; tap luar → collapse |
| 5 | Notifikasi WhatsApp/Telegram masuk | Mode Notification; preview benar; update & hapus benar |
| 6 | Balas dari island (app yang mendukung) | Pesan diterima di app tujuan; status "Diteruskan" |
| 7 | Putar musik → kontrol dari island | Play/pause/next/prev berfungsi; progress maju |
| 8 | Tekan tombol volume fisik | Island Volume muncul (atau fallback poll), level benar |
| 9 | Game mode Hide → buka game → keluar | Island hilang saat game, kembali tanpa flicker |
| 10 | Reboot dengan Autostart aktif | Service & overlay kembali (jika lolos POC-07) |
| 11 | Matikan island | Overlay hilang, service berhenti, notifikasi FGS hilang |
| 12 | Cek privasi | Tidak ada isi pesan di `filesDir`/logcat; tidak ada permission internet |

### 2.3 PoC Phase 0

Ikuti tabel eksperimen di [11](11-testing-and-poc.md) §4; isi hasil di §4.3; perbarui matriks kompatibilitas di [03](03-feasibility-risk-security.md).

### 2.4 Data uji

- Gunakan akun/percakapan dummy; hapus riwayat uji setelah selesai.
- Jangan melampirkan screenshot berisi pesan nyata ke issue; sensor atau gunakan data dummy.
- Log debug tidak berisi isi pesan.

---

## 3. Device Compatibility Guide

### 3.1 Target resmi

| Komponen | Nilai |
|---|---|
| Perangkat | Xiaomi Redmi Note 9 (untuk pengujian utama) |
| OS | Android 12 (API 31) |
| Skin | MIUI 13 |
| ABI | arm64-v8a |
| Root | Tidak diperlukan |
| Arsitektur app | minSdk 31, targetSdk 31 |

### 3.2 Prasyarat perangkat (wajib diatur pengguna)

1. **Overlay:** Settings → Apps → Manage apps → Ican Soft Island → "Display over other apps" ON. (MIUI juga punya izin tambahan "Display pop-up windows while running in background" pada beberapa versi; aktifkan bila ada.)
2. **Notification Access:** Settings → Apps → Special app access / Notifications → Notification access → Ican Soft Island ON (atau melalui tombol di Permission Manager).
3. **Usage Access (Game Mode):** Settings → Apps → Special app access → Usage access → Ican Soft Island ON.
4. **Autostart (disarankan):** Info Aplikasi → Autostart ON.
5. **Battery Saver:** Info Aplikasi → Battery saver → No restrictions.
6. **Lock di Recents (disarankan):** buka Recents → tahan kartu → Lock.
7. **Bluetooth (opsional):** izin `BLUETOOTH_CONNECT` saat diminta (hanya untuk nama perangkat).

### 3.3 Dukungan fitur per Android

| Fitur | Android 12 (target) | Android 13+ (tidak resmi) |
|---|---|---|
| Overlay, NLS, Quick Reply, Media | Didukung | Didukung; notifikasi FGS perlu `POST_NOTIFICATIONS` bila target 33+ |
| Volume observer | Best-effort (PoC) | Perilaku dapat berbeda |
| UsageStats game detection | Didukung dengan Usage Access | Serupa; aturan FGS lebih ketat (Android 14+ butuh tipe) |
| Clipboard | Hanya saat fokus (Android 10+) | Sama |
| `MediaSessionManager.getActiveSessions` | Didukung via NLS | Sama |

### 3.4 Matriks kompatibilitas aplikasi

Lihat [03](03-feasibility-risk-security.md) §2.1. Status awal `[P]`; diperbarui setelah POC-03. Aplikasi tanpa `RemoteInput` tetap mendapat notifikasi + tombol "Buka aplikasi".

### 3.5 Keterbatasan platform yang harus dikomunikasikan ke pengguna

- Quick Reply hanya untuk app yang menyediakan `RemoteInput`.
- Clipboard tidak dipantau di background.
- Tombol volume fisik mencerminkan perubahan; panel volume MIUI tetap muncul.
- MIUI dapat menghentikan service walau semua setelan dilakukan (keterbatasan ROM, bukan bug aplikasi semata).
- Tidak ada sinkronisasi/cloud.

---

## 4. Troubleshooting Guide

| Gejala | Kemungkinan penyebab | Solusi |
|---|---|---|
| Island tidak muncul | Izin overlay belum diberikan / dicabut | Permission Manager → Overlay ON; cek `Settings.canDrawOverlays`; restart island |
| Island muncul lalu hilang | MIUI membunuh FGS / Autostart mati / swipe Recents | Autostart ON, Battery Saver No restrictions, Lock Recents; cek `isBackgroundRestricted` |
| Notifikasi tidak tampil | Notification Access belum aktif; app tidak ada di daftar; filter paket | Cek Permission Manager → Notification Access; tambahkan app di Notification Settings; kirim notifikasi uji |
| Quick Reply tidak ada tombol Balas | Notifikasi tidak mengekspos `RemoteInput` | Gunakan "Buka aplikasi"; verifikasi dengan POC-03; app mungkin mengubah perilaku di update |
| Balasan "Gagal diteruskan" | Notifikasi kedaluwarsa/diupdate, `PendingIntent` dibatalkan | Buka app; coba dari notifikasi terbaru |
| Keyboard tidak muncul di Quick Reply | IME tidak didukung pada overlay ROM ini | Gunakan fallback Activity (dikonfigurasi dari POC-02); laporkan ROM/versi |
| Musik tidak tampil | NLS belum aktif / pemutar tidak memakai MediaSession | Aktifkan Notification Access; uji dengan pemutar lain; putar musik dulu |
| Artwork hilang / hitam | Bitmap tidak disertakan / gagal decode | Placeholder tampil; bukan crash; laporkan pemutar |
| Volume indicator tidak muncul saat tombol fisik | `ContentObserver` tidak dipicu ROM | Gunakan fallback poll (aktif saat mode Volume/Expanded); catat di POC-05 |
| Game tidak terdeteksi | Usage Access belum ada; game tidak ada di daftar; event UsageStats tertunda | Beri Usage Access; tambahkan game manual; coba mode Manual; catat di POC-06 |
| Island tidak kembali setelah game | Debounce 700 ms + interval poll 2 dtk; proses dibunuh MIUI | Tunggu ~3 dtk; cek service hidup; lihat setelan MIUI |
| Timer hilang setelah lama idle | Proses dibunuh sistem / service dihentikan | Pastikan MIUI settings; timer in-memory (batasan terdokumentasi) |
| Build gagal: `cargo ndk` tidak ditemukan | `cargo-ndk` belum terinstal / PATH | `cargo install cargo-ndk --locked`; buka terminal baru; cek PATH |
| Build gagal: target Rust belum ada | target Android belum ditambahkan | `rustup target add aarch64-linux-android` |
| `UnsatisfiedLinkError` saat runtime | `.so` tidak ikut / ABI salah / R8 membuang JNA | Cek `jniLibs` di APK (`apkanalyzer`); pastikan hanya `arm64-v8a` untuk perangkat; tambahkan keep rule; lihat `rustAvailable` di log debug |
| R8 release crash di fitur Rust | Missing keep rule / reflective JNA | Tambah keep rules di [10](10-rust-kotlin-integration.md) §3; uji release build |
| Overlay tidak bisa di-tap | Flag window salah / opacity/touch pass-through | Pastikan tidak `FLAG_NOT_TOUCHABLE`; flags sesuai ADR-003; cek logcat `Untrusted touch` |
| Izin Usage Access tidak bisa diberikan (greyed out) | MIUI membatasi / app belum pernah dibuka | Buka app sekali, lalu buka Settings via tombol Permission Manager |

**Mengumpulkan diagnostik (tanpa data sensitif):**
```bash
adb shell dumpsys activity services com.icansoft.island
adb shell dumpsys notification --noredact   # hanya untuk debug sendiri; berisi isi notifikasi — jangan dibagikan
adb shell dumpsys meminfo com.icansoft.island
adb shell am start -W -n com.icansoft.island/.MainActivity
adb logcat -s RustBridge IslandOverlayService QuickReplyManager
```
Jangan pernah membagikan output `dumpsys notification` atau screenshot berisi pesan pribadi.

---

## 5. Feature Documentation — referensi cepat

| Fitur | Ringkasan pengguna | Spesifikasi teknis | Izin |
|---|---|---|---|
| Island | Dynamic Island satu window untuk semua aktivitas; tap untuk expand | [08 A](08-feature-specifications.md), [06](06-uiux-neobrutalism.md) | Overlay |
| Notifikasi | Tampilkan pesan masuk real-time, grup, sensor, filter app | [08 B](08-feature-specifications.md), [02 B](02-technical-research.md) | Notification Access |
| Quick Reply | Balas langsung bila app menyediakan RemoteInput; selain itu buka app | [08 C](08-feature-specifications.md), [02 C](02-technical-research.md) | Notification Access |
| Musik | Judul, artis, artwork, play/pause/next/prev, progress | [08 D](08-feature-specifications.md), [02 D](02-technical-research.md) | Notification Access |
| Volume | Indicator & kontrol volume musik; deteksi tombol fisik best-effort | [08 E](08-feature-specifications.md), [02 E](02-technical-research.md) | — |
| Status sistem | Baterai, charging, jaringan, BT, headphone, panggilan, rotasi, download, timer/stopwatch; clipboard tempel manual | [08 F](08-feature-specifications.md), [02 F](02-technical-research.md) | Opsional BT |
| Game Mode | Hide otomatis / Always / Manual; daftar game; debounce restore | [08 G](08-feature-specifications.md), [02 G](02-technical-research.md) | Usage Access |
| Pengaturan | Dashboard, Notifikasi, Tampilan, Animasi, Game Mode, Permission, About | [06](06-uiux-neobrutalism.md) §5 | — |
| Rust Core | Tiga fungsi murni untuk kondensasi, arbitrase mode, kebijakan game | [10](10-rust-kotlin-integration.md) | — |

---

## 6. Peta dokumen

- [README](../../README.md) — ringkasan & indeks
- [00 Executive Summary](00-executive-summary.md)
- [01 Requirements](01-requirements.md)
- [02 Technical Research](02-technical-research.md)
- [03 Feasibility, Risk & Security](03-feasibility-risk-security.md)
- [04 System Architecture](04-system-architecture.md)
- [05 Folder Structure](05-folder-structure.md)
- [06 UI/UX Neobrutalism](06-uiux-neobrutalism.md)
- [07 Animation & Performance](07-animation-performance.md)
- [08 Feature Specifications](08-feature-specifications.md)
- [09 Permissions & Background Services](09-permissions-background-services.md)
- [10 Rust–Kotlin Integration](10-rust-kotlin-integration.md)
- [11 Testing & PoC](11-testing-and-poc.md)
- [12 Roadmap, Build & Release](12-roadmap-build-release.md)
- [13 ADR](13-adr.md)
- [14 Guides](14-guides.md)
