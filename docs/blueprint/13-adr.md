# 13 — Architecture Decision Records (ADR)

Format: Status · Konteks · Keputusan · Konsekuensi · Alternatif yang ditolak.

---

## ADR-001 — Kotlin + Jetpack Compose sebagai fondasi, Rust Core terbatas via UniFFI

**Status:** Accepted (dapat ditinjau ulang setelah Phase 0 POC-09)

**Konteks:** Target Android 12, tanpa root. Mayoritas fitur bergantung pada Android SDK (overlay, NLS, MediaSession, AudioManager, UsageStats). Brief meminta investigasi apakah Rust memberi keuntungan nyata, bukan memaksakan.

**Keputusan:** Semua UI, service, adapter Android API, dan state store ditulis di Kotlin; UI memakai Compose. Rust hanya untuk 3 fungsi murni (kondensasi notifikasi, arbitrase mode, kebijakan game), diekspos lewat UniFFI. Fallback Kotlin dengan kontrak sama wajib ada.

**Konsekuensi:**
- (+ ) Logika krusial deterministik & teruji ketat; satu bahasa untuk akses Android; binding tipe-aman.
- (−) Toolchain build lebih kompleks (Rust, NDK, cargo-ndk, bindgen, JNA); APK bertambah ~0,7–2 MB; R8 perlu keep rules.
- Mitigasi: hanya `arm64-v8a` untuk release; `strip`+LTO+opt-size; lazy load; fallback Kotlin; ukur di POC-09.

**Alternatif ditolak:** (a) Rust/JNI untuk seluruh service — mustahil/terlalu mahal karena akses Android API; (b) tanpa Rust — kehilangan manfaat pengujian lintas-platform, namun tetap tersedia sebagai fallback; (c) JNI manual — boilerplate & rawan; dipilih hanya bila ukuran/startup bermasalah.

---

## ADR-002 — Satu modul Gradle `:app`, package-by-feature

**Status:** Accepted

**Konteks:** Aplikasi satu proses, satu tim/agen; aturan brief: jangan memaksakan Gradle module jika belum perlu.

**Keputusan:** Satu modul `:app` dengan struktur package `core/ data/ feature/ state/ di/ ui/`; batas dependency ditegakkan lewat aturan paket & review. Crate Rust tetap terpisah secara bahasa.

**Konsekuensi:**
- (+) Build & navigasi kode sederhana; tidak ada boilerplate Gradle; refactor cepat.
- (−) Batas modul tidak dipaksa compiler; disiplin review diperlukan; build time bisa naik seiring kode.
- Pemicu pemecahan module: build incremental > 60 dtk, atau ada pekerjaan paralel yang sering konflik.

**Alternatif ditolak:** multi-modul `:core:model`, `:feature:*` sejak awal — overhead konfigurasi tanpa manfaat nyata saat ini.

---

## ADR-003 — Satu overlay window + Compose, ukuran mengikuti konten

**Status:** Accepted

**Konteks:** Android 12 memblokir touch yang menembus overlay dengan opacity gabungan > 0,8; multi-window overlay menambah kompleksitas, flicker, dan risiko aturan opacity. Brief menekankan smooth & hemat resource.

**Keputusan:** Satu `TYPE_APPLICATION_OVERLAY` window `WRAP_CONTENT`, gravity atas-tengah, flags `NOT_FOCUSABLE|NOT_TOUCH_MODAL|LAYOUT_IN_SCREEN` (fokus dilepas saat Quick Reply). Semua mode dirender di dalam satu `ComposeView` dengan `OverlayLifecycleOwner`. Visibilitas = removeView/addView idempoten dari state. Animasi ukuran Rencana A; fallback Rencana B (snap resize + animasi konten) bila PoC jank.

**Konsekuensi:**
- (+) Tidak ada area overlay yang memblokir aplikasi di luar island; satu pemilik state & lifecycle; tidak ada duplikasi window.
- (−) Relayout window tiap frame berpotensi jank di Helio G85; IME pada overlay perlu PoC.
- Mitigasi: Rencana B; fallback `QuickReplyActivity` untuk IME.

**Alternatif ditolak:** (a) window layar penuh transparan + `FLAG_NOT_TOUCHABLE` — melanggar aturan touch pass-through Android 12 & berisiko memblokir sentuhan; (b) satu window per mode — flicker & duplikasi; (c) View XML — duplikasi design system.

---

## ADR-004 — Tanpa database; DataStore untuk setting, in-memory untuk data notifikasi

**Status:** Accepted

**Konteks:** Brief: jangan pakai database tanpa kebutuhan nyata; jangan simpan isi pesan permanen tanpa izin; prioritas pemrosesan lokal.

**Keputusan:** Setting (toggle, daftar game, daftar paket, pilihan tampilan/animasi) di DataStore Preferences. Notifikasi, ikon, artwork, timer hanya di memori (LRU kecil untuk notif/ikon/artwork). Tidak ada Room/SQLite. `allowBackup=false`.

**Konsekuensi:**
- (+) Permukaan privasi kecil; tidak ada migrasi skema; kode lebih sederhana; isi pesan hilang saat proses mati.
- (−) Riwayat notifikasi hilang saat proses dibunuh/restart; timer tidak bertahan setelah proses mati (diterima & didokumentasikan).
- Jika kelak butuh riwayat opt-in terenkripsi, butuh ADR baru.

**Alternatif ditolak:** Room untuk riwayat notifikasi — menyimpan data sensitif & tidak diminta; SharedPreferences — DataStore lebih aman/async.

---

## ADR-005 — Unidirectional Data Flow berbasis event + StateFlow, reducer murni

**Status:** Accepted

**Konteks:** Banyak sumber asinkron (NLS, media callbacks, broadcast, observer, UI) harus memperbarui island tanpa saling ketergantungan langsung.

**Keputusan:** Semua sumber menghasilkan `IslandEvent` → `IslandStateStore` (serial di main) → `IslandReducer` murni (+ Rust untuk keputusan mode) → `StateFlow<IslandUiState>` → UI/manager. Efek samping (addView, IME, peluncuran app) dijalankan oleh manager berdasarkan state/aksi, bukan di reducer.

**Konsekuensi:**
- (+) Satu sumber kebenaran; keputusan mode & prioritas dapat diuji tanpa Android; UI deklaratif; tidak ada circular call.
- (−) Sedikit boilerplate event/model; event beruntun butuh coalescing (150 ms) agar tidak recompose berlebihan.

**Alternatif ditolak:** LiveData + observer langsung antar service; SharedFlow tanpa state tunggal; mutable singleton di Composable.

---

## ADR-006 — Sumber tunggal NotificationListenerService untuk notifikasi, Quick Reply, MediaSession, dan progress download

**Status:** Accepted

**Konteks:** `MediaSessionManager.getActiveSessions` hanya dapat dipakai tanpa `MEDIA_CONTENT_CONTROL` bila app adalah enabled notification listener. Quick Reply dan progress download juga berasal dari notifikasi.

**Keputusan:** Satu NLS menjadi pintu masuk ketiga domain. NLS adalah adapter tipis; parsing & state di komponen lain. NLS tidak menjalankan foreground service.

**Konsekuensi:**
- (+) Satu permission (Notification Access) untuk banyak fitur; tidak perlu `MEDIA_CONTENT_CONTROL`; satu titik resync `getActiveNotifications`.
- (−) Jika user mencabut Notification Access, tiga fitur mati sekaligus; harus dijelaskan di UI; NLS bisa di-unbind sistem → resync saat `onListenerConnected`.

**Alternatif ditolak:** `MEDIA_CONTENT_CONTROL` (signature permission, tidak mungkin); polling notification via Accessibility (ditolak).

---

## ADR-007 — Deteksi game via polling `UsageStatsManager`, tanpa Accessibility Service

**Status:** Accepted

**Konteks:** Brief meminta deteksi foreground yang kompatibel Android 12/MIUI 13 tanpa root; Accessibility Service sangat sensitif dan tidak diinginkan.

**Keputusan:** Polling incremental `queryEvents(lastPoll, now)` tiap 2000 ms hanya saat layar menyala di mode Hide/Manual; event `ACTIVITY_RESUMED`; debounce restore 700 ms di Rust; track dihentikan saat mode Always atau layar mati. Izin `PACKAGE_USAGE_STATS` via Settings.

**Konsekuensi:**
- (+) Tanpa Accessibility; baterai terkendali (hanya saat layar nyala); logika debounce deterministik di Rust.
- (−) Bukan real-time (≈2–3 dtk); MIUI dapat menunda event; tidak bisa membedakan game dari app lain tanpa daftar; user wajib memberi Usage Access.
- Mitigasi: PoC-06, fallback Manual, daftar game manual.

**Alternatif ditolak:** AccessibilityService (risiko privasi & kebijakan); `getRunningTasks` (deprecated/terbatas); `RunningAppProcessInfo` (tidak akurat); FCM (tidak ada network).

---

## ADR-008 — Manual dependency injection (`AppGraph`), tanpa Hilt

**Status:** Accepted

**Konteks:** Satu modul, jumlah singleton terbatas (~15). Brief: gunakan DI jika diperlukan.

**Keputusan:** `AppGraph` dibuat di `IcanIslandApp`, menyediakan repository, manager, bridge, store secara lazy. Service mengakses lewat `(application as IcanIslandApp).graph`. Unit test membuat objek dengan fake konstruktor.

**Konsekuensi:**
- (+) Tidak ada kode generasi/plugin; wiring eksplisit & mudah dibaca; build lebih cepat.
- (−) Perubahan konstruktor manual; tidak ada scope otomatis (tidak diperlukan karena singleton proses).

**Alternatif ditolak:** Hilt/Koin — menambah dependency & kompleksitas untuk kebutuhan kecil ini.

---

## ADR-009 — `minSdk 31`, `targetSdk 31`, `compileSdk` stabil; jalur migrasi target 34+ terdokumentasi

**Status:** Accepted

**Konteks:** Perangkat target hanya Android 12 (API 31). Target 33+ menambah `POST_NOTIFICATIONS` runtime & perilaku notifikasi; target 34+ mewajibkan `foregroundServiceType` + permission tipe FGS (`FOREGROUND_SERVICE_SPECIAL_USE` untuk kasus ini) dan aturan Play. Brief tidak menyebut publikasi Play.

**Keputusan:** `minSdk=31`, `targetSdk=31` untuk rilis perangkat target; `compileSdk` versi stabil yang didukung toolchain (boleh > 31) dengan guard API. Distribusi utama: sideload APK pribadi.

**Konsekuensi:**
- (+) Perilaku paling dekat dengan perangkat target; tidak perlu menangani izin runtime notifikasi di Android 12; build lebih sederhana.
- (−) Tidak memenuhi syarat target SDK Google Play (wajib 34+/35+ saat ini); pada perangkat Android 13+ aplikasi berjalan dengan perilaku target 31 (notifikasi FGS tanpa runtime permission).
- **Jalur migrasi bila publikasi Play diinginkan:** naikkan `targetSdk` ke 34+; tambahkan `POST_NOTIFICATIONS` + minta runtime di Dashboard (API 33+); deklarasikan `foregroundServiceType="specialUse"` + `FOREGROUND_SERVICE_SPECIAL_USE` + `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" ...>`; tinjau ulang kebijakan Play untuk overlay/NLS; uji ulang di API 34+.

**Alternatif ditolak:** langsung target 34+ — menambah kompleksitas yang tidak dibutuhkan perangkat target tanpa manfaat langsung; ditunda sampai kebutuhan distribusi jelas.

---

## ADR-010 — Quick Reply memakai `RemoteInput` apa adanya, status jujur, fallback buka aplikasi

**Status:** Accepted

**Konteks:** Android tidak menyediakan callback konfirmasi pengiriman untuk `RemoteInput`; tidak semua app mengekspos aksi tersebut; brief melarang mengklaim keberhasilan tanpa dasar.

**Keputusan:** Validasi per notifikasi (`remoteInputs` bebas teks + `actionIntent != null`); kirim dengan `RemoteInput.addResultsToIntent` + `PendingIntent.send` di `Intent` kosong; tampilkan "Diteruskan ke <app>" saat tidak ada exception; kegagalan/expired ditangani eksplisit; bila tidak tersedia, tampilkan "Buka aplikasi" (contentIntent/launch intent). Tidak ada fallback aksesibilitas otomatis.

**Konsekuensi:**
- (+) Mematuhi API resmi; tidak menyesatkan pengguna; tidak butuh permission tambahan.
- (−) Fitur terasa tidak konsisten antar app (sesuai kenyataan platform); tidak bisa mengonfirmasi pengiriman; IME overlay berisiko (fallback Activity).

**Alternatif ditolak:** menjalankan `contentIntent` untuk semua app (bukan quick reply); mengklaim "terkirim" (melanggar kejujuran teknis); AccessibilityService untuk membaca/mengirim (ditolak).

---

## ADR-011 — Permission minimal & tanpa `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`

**Status:** Accepted

**Konteks:** Brief: jangan gunakan permission berlebihan, jelaskan transparan. Play policy membatasi `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`. MIUI memiliki manajemen baterai sendiri.

**Keputusan:** Manifest hanya memuat `FOREGROUND_SERVICE`, `RECEIVE_BOOT_COMPLETED`, `ACCESS_NETWORK_STATE`, `SYSTEM_ALERT_WINDOW`, `PACKAGE_USAGE_STATS`, `BLUETOOTH_CONNECT`, `VIBRATE` (opsional); tanpa INTERNET. `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` tidak dipakai; pengguna diarahkan ke setelan baterei/MIUI lewat panduan. Semua izin dijelaskan di Permission Manager.

**Konsekuensi:**
- (+) Permukaan keamanan & privasi minimal; tidak ada eksfiltrasi data; lebih mudah lolos audit internal.
- (−) Pengguna harus mengatur MIUI manual (Autostart, battery saving, lock recents); layanan bisa mati bila langkah tidak dilakukan.

**Alternatif ditolak:** menambah `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `QUERY_ALL_PACKAGES`, `READ_PHONE_STATE`, atau `ACCESS_FINE_LOCATION` — tidak sepadan dengan manfaatnya.
