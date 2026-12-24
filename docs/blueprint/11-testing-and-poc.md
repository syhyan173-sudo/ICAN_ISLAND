# 11 — Testing Strategy & Proof of Concept (Phase 0)

## 1. Filosofi pengujian

- **Logika murni diuji di host (cepat):** Rust (`cargo test`) dan Kotlin JVM (reducer, validator, formatter, fallback).
- **Android API diuji dengan fake/adapter:** setiap adapter Android punya interface sehingga domain tidak butuh emulator.
- **Perilaku platform dibuktikan di perangkat fisik:** overlay, IME, NLS, RemoteInput, MediaSession, UsageStats, MIUI background. Tidak bisa dibuktikan dengan unit test.
- **Privasi dalam pengujian:** gunakan akun/percakapan dummy; jangan commit logcat/screenshot berisi pesan nyata; scrub data sebelum dilampirkan ke issue.

## 2. Piramida & alat

| Level | Cakupan | Lokasi | Alat | Kapan |
|---|---|---|---|---|
| Rust unit + proptest | 3 fungsi Rust | `rust/island-core/tests` | `cargo test`, `proptest`, `clippy` | Setiap commit/PR |
| Kotlin JVM unit | Reducer, mode resolver (fallback), quick reply validator, volume math, timer math, parser dengan DTO fixture, ViewModel | `app/src/test` | JUnit4/5 + kotlin.test, coroutines-test, Turbine | Setiap commit/PR |
| Compose UI test | Layar & komponen dengan state fixture | `app/src/androidTest` (atau Robolectric untuk subset) | `compose-ui-test-junit4`, Robolectric opsional | PR yang menyentuh UI |
| Instrumented | Overlay smoke, NLS pipeline, RemoteInput delivery, media, Rust binding smoke | `app/src/androidTest` | AndroidX Test, UiAutomator (sedikit) | Malam/rilis + perangkat |
| Manual PoC | Eksperimen Phase 0 | Perangkat Redmi Note 9 | Panduan di §4 | Sebelum implementasi & setiap rilis |
| Performance | gfxinfo/Perfetto, memori, baterai | Perangkat | `adb`, Perfetto, Battery Historian | Phase 0, 1, 7 |
| Static | Lint Android, Detekt (opsional), R8 build | CI | `./gradlew lint`, `assembleRelease` | Setiap PR |

## 3. Matriks pengujian per fitur

| Fitur | Unit (host) | Instrumented/UI | Manual PoC |
|---|---|---|---|
| Overlay engine | Reducer semua transisi, TTL, prioritas, Game hide | Add/remove window, flags, lifecycle owner, visibility | Jank animasi, posisi cutout, touch pass-through, IME |
| Notifikasi | Parser fixtures (text, bigText, MessagingStyle, grup, sensitif, action), repo update/remove/promote | NLS pipeline dengan notifikasi uji | 7 app nyata, grup, update cepat |
| Quick Reply | Validator, manager fake gateway (sukses/gagal/expired), copy state | RemoteInput delivery test (bila memungkinkan) | Kirim nyata di 7 app, verifikasi diterima; cek IME overlay |
| Musik | Pemilihan sesi, interpolasi progress, fallback | Adapter dengan fake MediaController sulit → terutama PoC | YouTube Music/Spotify/player lokal; headset |
| Volume | Persen, step, mute, fixed | UI slider | Tombol fisik, DND, perubahan dari app lain, observer bekerja |
| Status sistem | Mapping event, timer math | UI mode status | Charging, headphone plug, wifi on/off, telepon, rotasi, download |
| Game Mode | Policy Rust (unit+proptest), fallback Kotlin, repo daftar game | Tracker dengan fake UsageStats provider | Game nyata, switch game→game, keluar ke home, screen off, 8 jam service |
| Permission | Status logic dengan fake | UI Permission Manager | Alur tiap izin, deep link MIUI, cabut izin saat berjalan |
| Rust | Semua fungsi + parity fixture | Binding smoke test | Build APK, ukur ukuran/startup, R8 |
| UI/UX | ViewModel state, format | Compose UI test tiap layar | Font scale 1.3×, TalkBack, Reduce Motion |

## 4. Phase 0 — Proof of Concept Plan (WAJIB dijalankan sebelum implementasi fitur)

**Status saat dokumen ini dibuat:** ⬜ **Belum dijalankan** (tidak ada perangkat fisik dalam sesi riset). Setiap eksperimen di bawah adalah gerbang; hasilnya dicatat di tabel §4.3 dan memperbarui matriks kompatibilitas [03](03-feasibility-risk-security.md).

**Aturan PoC:**
- Kode PoC boleh berupa modul/spike terpisah yang **tidak** menjadi fondasi production; setelah kesimpulan dicatat, kode PoC dihapus atau diarsipkan.
- Jangan mengubah brief/dokumen ini; tambahkan hasil di §4.3.
- Setiap eksperimen punya kriteria lulus dan rencana cadangan.

### 4.1 Daftar eksperimen

| ID | Eksperimen | Tujuan | Langkah ringkas | Kriteria lulus | Cadangan bila gagal |
|---|---|---|---|---|---|
| POC-01 | Overlay + posisi + touch pass-through | Pastikan window overlay satu biji, berada di bawah cutout, tidak memblokir touch di luar pill | App minimal: `TYPE_APPLICATION_OVERLAY`, `WRAP_CONTENT`, flags `NOT_FOCUSABLE\|NOT_TOUCH_MODAL\|LAYOUT_IN_SCREEN`; tombol app di bawah overlay untuk uji tap; animasi expand/collapse | Tap di luar pill sampai ke app bawah; island bisa di-tap; posisi ≤ 8 dp dari target; tidak ada exception | Koreksi y offset manual via `status_bar_height`; tambah `FLAG_NOT_TOUCHABLE` tidak dipakai |
| POC-02 | IME pada overlay (Quick Reply) | Buktikan keyboard bisa muncul & teks terkirim dari overlay di MIUI 13 | Overlay dengan `BasicTextField`; lepas `FLAG_NOT_FOCUSABLE` saat fokus, `softInputMode=ADJUST_RESIZE`, `showSoftInput`; kirim teks ke dummy receiver | IME muncul ≤ 500 ms, teks masuk, back menutup IME & kembali idle, tidak ada crash | Fallback `QuickReplyActivity` transparan; catat pilihan |
| POC-03 | NLS + RemoteInput lintas 7 app | Validasi ekstraksi notifikasi & ketersediaan `RemoteInput` + pengiriman nyata | Instal PoC NLS; log (tanpa isi pesan, hanya struktur: punya MessagingStyle? jumlah RemoteInput? allowFreeForm?) untuk WhatsApp, Telegram, Google Messages, Discord, Instagram, Messenger, LINE; kirim balasan dummy ke akun uji | Minimal 5/7 app menampilkan notifikasi dengan preview; minimal 3/7 app memiliki RemoteInput & balasan terverifikasi diterima di app tujuan; tabel aktual terisi | Jika RemoteInput minoritas: tetap implementasi mekanisme + fallback buka app; dokumentasikan daftar app yang didukung aktual |
| POC-04 | MediaSession | Pastikan `getActiveSessions(componentNLS)` mengembalikan controller & kontrol berfungsi | PoC NLS + `MediaSessionManager`; uji dengan pemutar musik lokal/YouTube Music/Spotify; play/pause/next/prev; metadata/artwork | ≥ 2 pemutar terdeteksi; kontrol mengubah pemutaran; metadata & artwork terbaca; tidak ada `SecurityException` | Hanya tampilkan media yang terdeteksi; catat pemutar yang tidak kompatibel |
| POC-05 | Volume observer + kontrol | Pastikan `ContentObserver` mendeteksi perubahan dari tombol fisik premium di MIUI 13 | Daftarkan observer `volume_music`; log index saat tombol volume ditekan; kontrol via `adjustStreamVolume` | Observer menerima ≥ 90% perubahan tombol fisik dalam 200 ms; kontrol dari app bekerja; panel sistem tidak rusak | Poll 500 ms hanya saat mode Volume tampil; catat keterbatasan |
| POC-06 | Deteksi game (UsageStats + MIUI 13) | Pastikan event `ACTIVITY_RESUMED` untuk game terdeteksi saat game berjalan & saat keluar | PoC tracker polling 2 dtk; uji 3 game (ringan, menengah, berat) + keluar ke launcher + pindah game→game | Game terdeteksi ≤ 3 dtk setelah masuk; keluar game terdeteksi ≤ 3 dtk; tidak ada false positive saat di launcher/settings | Perpendek interval saat transisi; atau minta pengguna memilih mode Manual; catat keterbatasan |
| POC-07 | Ketahanan background MIUI 13 | Ukur berapa lama FGS + NLS bertahan dengan setelan MIUI yang disarankan | Aktifkan Autostart, Battery No restrictions, Lock recents; FGS dengan notifikasi; uji 8 jam layar mati + reboot + swipe Recents; catat `dumpsys activity services` / notifikasi uji tiap 30 menit | Service hidup ≥ 95% pengamatan 8 jam; restart otomatis setelah reboot; setelah swipe Recents dengan Lock tetap hidup (atau tercatat gagal) | Dokumentasikan batasan; tambah pengingat di Dashboard; tidak menjanjikan 100% |
| POC-08 | Performa overlay & animasi | Ukur fps/jank expand/collapse & memori di Redmi Note 9 | Animasi expand/collapse 20×; `dumpsys gfxinfo <pkg> framestats`; `dumpsys meminfo` | Rata-rata ≥ 55 fps, jank < 5%; RSS idle ≤ 120 MB | Terapkan Rencana B di [07](07-animation-performance.md) §3 |
| POC-09 | Rust UniFFI end-to-end | Validasi build Rust→Kotlin, ukuran APK, startup, R8 | Build 3 fungsi dengan proc-macro; bindgen via Gradle; JNA; `assembleRelease`; ukur APK & panggil dari instrumented test | APK release arm64 ≤ 15 MB; panggilan Kotlin berhasil; tidak ada `UnsatisfiedLinkError`; R8 build sukses | JNI manual atau fallback Kotlin penuh (ADR-001) |
| POC-10 | Status sistem | Verifikasi battery, headphone, Wi-Fi, call mode, rotasi, download, clipboard | PoC collector; uji tiap event | Semua kecuali clipboard terdeteksi < 1 dtk; clipboard hanya saat fokus | Catat fitur yang tidak andal; turunkan prioritas |

### 4.2 Kebutuhan perangkat & lingkungan PoC

- Redmi Note 9 (Android 12, MIUI 13) dengan akun uji untuk 7 aplikasi.
- Kabel USB + ADB; laptop dengan Android Studio, JDK 17+, Rust stable + target Android, NDK ter-pin, `cargo-ndk`.
- Delay antara pengujian NLS/Quick Reply dan penulisan hasil: 1 hari (cukup untuk semua POC).
- Tidak ada root.

### 4.3 Template pencatatan hasil

Salin tabel ini ke bagian bawah dokumen ini saat PoC dijalankan.

| ID | Tanggal | Perangkat/ROM | Hasil | Bukti ringkas | Keputusan/Catatan |
|---|---|---|---|---|---|
| POC-01 | — | — | ⬜ | — | — |
| POC-02 | — | — | ⬜ | — | — |
| POC-03 | — | — | ⬜ | — | — |
| POC-04 | — | — | ⬜ | — | — |
| POC-05 | — | — | ⬜ | — | — |
| POC-06 | — | — | ⬜ | — | — |
| POC-07 | — | — | ⬜ | — | — |
| POC-08 | — | — | ⬜ | — | — |
| POC-09 | — | — | ⬜ | — | — |
| POC-10 | — | — | ⬜ | — | — |

**Format hasil matriks Quick Reply aktual (POC-03):**

| App | Versi | Notif terbaca | Preview terbaca | RemoteInput | Balasan diterima | Catatan |
|---|---|---|---|---|---|---|
| WhatsApp | | | | | | |
| Telegram | | | | | | |
| Google Messages | | | | | | |
| Discord | | | | | | |
| Instagram | | | | | | |
| Messenger | | | | | | |
| LINE | | | | | | |

### 4.4 Gerbang keputusan setelah PoC

- **Gate 0:** semua POC kritis (01, 02, 03, 06, 07, 08, 09) selesai dengan keputusan terdokumentasi (lulus atau cadangan dipilih). Jika gagal total pada salah satu, roadmap disesuaikan sebelum Tahap 1.
- Hasil POC-03 memperbarui tabel kompatibilitas di [03](03-feasibility-risk-security.md) dari `[P]` menjadi fakta terverifikasi.
- Hasil POC-02 menentukan apakah `QuickReplyActivity` masuk lingkup.
- Hasil POC-08 menentukan Rencana A/B animasi.

## 5. Kasus uji penting (spesifik)

### 5.1 Reducer
- Event notifikasi saat mode Quick Reply aktif → tidak mengganti mode, hanya menambah antrean.
- Volume masuk saat notifikasi tampil → mode Volume menang; setelah TTL habis → kembali ke Notification.
- Game Hide saat Quick Reply aktif → Quick Reply dibatalkan, `overlayVisible=false`, mode HIDDEN.
- Game restore → mode kembali ke kandidat aktif terbaik (bukan selalu Compact).
- `islandEnabled=false` → `overlayVisible=false` walau Game tidak hidden.
- Notifikasi dihapus saat sedang ditampilkan → fallback ke notifikasi berikutnya / Music / Compact.

### 5.2 Quick Reply
- Teks kosong/whitespace → tombol kirim disabled.
- Teks 4001 karakter → dipotong/ditolak (4000 max) dengan counter.
- Target kedaluwarsa → `Expired`, tidak memanggil `send`.
- `PendingIntent.send` melempar `CanceledException` → `Failed`, UI menampilkan tombol "Buka aplikasi".
- Dua aksi RemoteInput → memilih aksi berjudul balas; jika tidak ada → aksi RemoteInput pertama.
- Aplikasi tanpa RemoteInput → tidak ada tombol Balas, hanya Buka.

### 5.3 Game Mode
- `screenOn=false` → `shouldPoll=false`.
- Game A → Game B dalam < 700 ms → tetap hidden, tanpa restore.
- Game → launcher stabil 300 ms (< 700) → tidak restore; stabil ≥ 700 → restore.
- Mode `AlwaysShow` → `shouldPoll=false`, overlay tetap.
- Mode `Manual` + manualVisible=false → hidden tanpa polling.
- Daftar game kosong → tidak pernah hide.

### 5.4 Timer/Stopwatch
- Mulai → jeda → lanjut: elapsed tidak menghitung waktu jeda.
- Reset saat berjalan: ticker berhenti.
- Timer 0:01 selesai → event "Timer selesai" satu kali, tidak berulang.
- Rotasi/konfigurasi berubah → state tetap (ViewModel/repo), bukan di Composable.

## 6. Kriteria kualitas rilis

- Semua unit test Rust & Kotlin hijau; `cargo clippy -D warnings` bersih; Android Lint tanpa error.
- `assembleRelease` sukses dan APK terpasang di perangkat; smoke test harian lulus (8 skenario di §4.1 yang relevan).
- Tidak ada crash di Firebase? (tidak ada analytics) → cek logcat selama sesi uji manual.
- Tidak ada permission tak terduga di manifest gabungan (`apkanalyzer manifest permissions`).
- Ukuran APK & memori dalam anggaran atau ada catatan penyimpangan yang disetujui.
