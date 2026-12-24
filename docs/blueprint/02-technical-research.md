# 02 — Technical Research Report

**Tanggal riset:** 24 Desember 2026
**Target:** Android 12 (API 31) / MIUI 13 / Redmi Note 9 / tanpa root
**Aturan bukti:** `[F]` = fakta dari dokumentasi resmi/API reference; `[A]` = asumsi engineering; `[P]` = hipotesis yang wajib dibuktikan PoC di perangkat.

> Catatan: riset dilakukan dari dokumentasi resmi Android Developers, UniFFI User Guide, dan Xiaomi (MIUI 13 Privacy White Paper) via web. Tidak ada perangkat fisik dalam sesi riset ini; seluruh perilaku OEM dan kompatibilitas aplikasi ditandai `[P]`.

---

## 1. Technology Stack Investigation

### 1.1 Pembagian peran

| Kandidat | Peran yang direkomendasikan | Alasan |
|---|---|---|
| **Kotlin** | Bahasa utama: service, adapter Android API, ViewModel, UI Compose, permission flow | Satu-satunya bahasa yang akses langsung Android SDK secara aman & idiomatis; coroutines untuk lifecycle |
| **Jetpack Compose** | Seluruh UI: Dashboard, setting, **dan** isi overlay window | Satu design system; state-driven sehingga cocok dengan reducers; animasi deklaratif |
| **XML** | Hanya `AndroidManifest.xml`, `res/xml` (backup rules, data extraction), ikon adaptif, theme splash minimal bila perlu | Tidak perlu layout XML untuk komponen utama |
| **Java** | Tidak dipakai untuk kode baru | Tidak ada kebutuhan interoperabilitas Java |
| **Gradle (Kotlin DSL)** | Build sistem, version catalog, task `cargo-ndk` + bindgen | Standar Android; Rust di-integrasikan sebagai task |
| **Rust** | Hanya 3 fungsi murni: kondensasi/dedup notifikasi, arbitrase aktivitas island, state machine Game Mode | Lihat §1.3 |
| **UniFFI** | Bridge Kotlin↔Rust | Menghasilkan binding Kotlin tipe-aman; lebih sedikit boilerplate JNI; mendukung `cargo-ndk` |
| **JNI manual** | Alternatif bila ukuran APK/startup JNA bermasalah | Konsekuensi di ADR-001 |
| **Room / database** | **Tidak dipakai** | Setting cukup DataStore; riwayat notifikasi tidak boleh permanen |
| **Hilt** | **Tidak dipakai** | Manual `AppGraph` lebih sederhana untuk satu modul |
| **WorkManager** | Tidak untuk inti; opsional untuk pemeliharaan | Polling foreground butuh FGS, bukan WorkManager |

### 1.2 Kompatibilitas toolchain dengan Android 12

| Komponen | Rekomendasi | Catatan kompatibilitas |
|---|---|---|
| minSdk / targetSdk | **31 / 31** | Device hanya Android 12; menghindari beban perilaku target 33+ (POST_NOTIFICATIONS, FGS type 34+). Konsekuensi & jalur migrasi: ADR-009 `[F]` |
| compileSdk | Stabil terbaru yang didukung AGP/Kotlin yang di-*pin* saat Phase 0 | Boleh > 31; jangan pakai API > 31 tanpa `Build.VERSION.SDK_INT` guard |
| Kotlin | 2.x (versi di-*lock* di `libs.versions.toml`) | Compose compiler plugin menyatu dengan Kotlin 2.x |
| AGP / Gradle | AGP 8.x / Gradle 8.x | gunakan kombinasi resmi yang didukung; di-*lock* di Phase 0 |
| Android NDK | NDK LTS yang di-*pin* (mis. r26/r27), Rust target `aarch64-linux-android` | `cargo-ndk` memakai NDK tersebut; hanya `arm64-v8a` untuk device target |
| Rust | Stable terkini; `uniffi` crate + `uniffi-bindgen` binary dari crate yang sama | Versi bindgen & crate harus identik `[F]` |
| JNA | `net.java.dev.jna:jna` (≥ 5.12 untuk UniFFI Kotlin) | Menambah ukuran APK; diukur Phase 0 `[F]` |

### 1.3 Apakah Rust memberi keuntungan nyata?

**Analisis fungsi:**

| Fungsi | Di Kotlin | Di Rust | Putusan |
|---|---|---|---|
| Overlay window, Compose, permission flow, service, NLS, MediaSession, AudioManager, UsageStats | Wajib Kotlin (Android API) | Tidak mungkin tanpa wrapper | **Kotlin** |
| Kondensasi `MessagingStyle` (banyak pesan → ringkasan), dedup & signature, truncate UTF-8 aman | Bisa | Ringkas, mudah diuji lintas platform | **Rust** |
| Arbitrase mode aktif & prioritas (state machine murni) | Bisa | Deterministik, exhaustive test dengan proptest | **Rust** |
| Debounce/klasifikasi foreground game → visibility decision | Bisa | State machine murni berbatas jelas | **Rust** |
| Parsing tanggal/format, helper UI | Ya | Tidak perlu | **Kotlin** |
| Enkripsi/penyimpanan | Tidak perlu (tidak ada penyimpanan data sensitif) | — | — |
| Network/HTTP | Tidak ada (tanpa INTERNET) | — | — |

**Biaya integrasi Rust (perkiraan, diukur di Phase 0):**

| Dimensi | Dampak |
|---|---|
| Ukuran APK | `.so` Rust murni ~150–400 KB per ABI (release, strip, LTO) + JNA AAR (beberapa ratus KB–1 MB) `[P]` |
| Startup | Pemuatan `.so` saat pertama kali binding disentuh (~10–40 ms) `[P]`; dimuat lazy di background |
| RAM | Native code + JNA overhead kecil untuk fungsi stateless; tidak ada handle persisten `[A]` |
| Kompleksitas build | +Rust toolchain, target Android, `cargo-ndk`, bindgen task; CI lebih berat |
| Debugging | Error lintas FFI harus dibungkus exception yang jelas; panic Rust diubah jadi exception UniFFI |
| Nilai bisnis | Bukan "karena ingin Rust", tetapi karena logika inti menjadi deterministik dan teruji ketat |

**Kesimpulan:** Rust **layak** hanya untuk 3 fungsi murni di atas, dengan batas tegas "tanpa akses Android API dan tanpa state global". Jika Phase 0 menunjukkan biaya APK/startup melebihi manfaat, rencana cadangan: pindahkan ketiga fungsi ke Kotlin (API domain tetap sama) tanpa mengubah arsitektur. Ini dicatat di ADR-001.

### 1.4 Strategi pengujian komponen Rust

- `cargo test` untuk unit test tiap pure function + `proptest` untuk invarian (mis. tidak pernah ada dua mode aktif, output selalu ≤ batas panjang, dedup idempoten).
- Test golden/fixture untuk input notifikasi sintetis (bukan data pengguna nyata).
- Binding contract test: panggil lewat binding Kotlin hasil generate di JVM unit test? JNA di JVM desktop berbeda library; kontrak diuji di instrumented test/emulator atau PoC perangkat.
- `cargo clippy -- -D warnings`, `cargo fmt --check` di CI.

### 1.5 Lifecycle komunikasi native

- Binding dimuat **lazy** saat pertama kali dibutuhkan (bukan di `Application.onCreate`) agar startup Dashboard cepat.
- Fungsi Rust **stateless** — tidak ada objek/handle lintas panggilan yang perlu ditutup; menghilangkan risiko kebocoran memori native.
- Panggilan kecil (< 1 ms) boleh langsung dari main; payload besar (kondensasi grup notifikasi) di `Dispatchers.Default`.
- Kegagalan muat native (`UnsatisfiedLinkError`) ditangkap sekali, di-set flag `rustAvailable=false`, dan aplikasi masuk mode aman: tampilkan notifikasi apa adanya tanpa kondensasi/arbitrase Rust (reducer Kotlin minimal tetap berjalan).
- Tidak ada callback dari Rust ke Kotlin (menghindari threading/lifecycle rumit).

---

## 2. Core Feature Research

### A. Dynamic Island Engine

**Fakta kunci Android 12:**

- Overlay non-root memakai `WindowManager.addView` dengan `TYPE_APPLICATION_OVERLAY` dan izin `SYSTEM_ALERT_WINDOW` (special app access, diberikan pengguna di Settings) `[F]`.
- Android 12 memblokir *untrusted touch* yang menembus overlay: untuk `TYPE_APPLICATION_OVERLAY` dengan `FLAG_NOT_TOUCHABLE`, sistem memblokir touch jika opacity gabungan > **0.8** (`InputManager.getMaximumObscuringOpacityForTouch()`), kecuali window tak terlihat/alpha 0/transparan penuh `[F]`.
- Konsekuensi desain: **island tidak boleh berupa window layar penuh transparan** yang menutupi aplikasi lain. Window harus seukuran konten (`WRAP_CONTENT`), area sentuh hanya di island. Tidak memakai `FLAG_DIM_BEHIND` (menambah lapisan dim yang bisa memblokir touch) `[F]`.
- Android 12 mewajibkan `PendingIntent` eksplisit `FLAG_IMMUTABLE` atau `FLAG_MUTABLE`; aksi dengan `RemoteInput` wajib mutable (ditangani di §C) `[F]`.

**Desain engine:**

- **Satu window** `TYPE_APPLICATION_OVERLAY`, gravity `TOP|CENTER_HORIZONTAL`, `x=0`, `y` = offset di bawah status bar/cutout. Flags saat idle: `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | FLAG_LAYOUT_IN_SCREEN`; `FLAG_NOT_TOUCH_MODAL` agar touch di luar island tetap ke aplikasi bawah.
- Isi window adalah `ComposeView` dengan `LifecycleOwner` + `SavedStateRegistryOwner` sendiri (overlay bukan Activity). Lifecycle dibuat saat view attach, di-`destroy` saat view dihapus.
- State tampilan = fungsi dari `IslandUiState` (lihat [04](04-system-architecture.md)): `mode` (Compact/Expanded/Notification/QuickReply/Music/Volume/Status/GameSettings?), `activity` (payload aktif), `visible`.
- Ukuran window mengikuti konten (`WRAP_CONTENT`); animasi ukuran dilakukan di dalam Compose (`animateContentSize` / `Animatable`). Risiko jank karena WindowManager relayout setiap frame → diuji PoC; fallback: dua fase (resize window sekali + animasi konten internal).
- **Quick Reply & IME:** saat input teks aktif, flag `FLAG_NOT_FOCUSABLE` dilepas agar window bisa menerima fokus & IME; `softInputMode = SOFT_INPUT_ADJUST_RESIZE`; posisi island dihitung ulang terhadap IME insets. Bila IME tidak muncul pada overlay di MIUI → fallback: `QuickReplyActivity` transparan (window Activity di atas, bukan overlay) yang menampilkan UI balasan dan langsung menutup setelah kirim/batal `[P]`.
- **Prioritas aktivitas:** reducer murni (Rust) menerima daftar kandidat `{kind, priority, createdAt, ttl, sticky}` dan state UI; menghasilkan satu mode aktif. Aturan: mode yang sedang diinteraksi pengguna (Quick Reply, Expanded manual) mengalahkan mode otomatis; Volume/Status transient punya TTL; notifikasi terbaru mengalahkan musik; musik mengalahkan compact.
- **Visibilitas:** `OverlayWindowController.setVisible(false)` melepas view dari WindowManager (bukan sekadar alpha 0) untuk menghemat surface saat Game Mode Hide; `true` menambah ulang sekali (idempoten, dijaga main-thread state).
- **Konflik dengan app lain:** tidak ada mekanisme eksklusif; window berada di layer overlay di atas app biasa. Jika aplikasi lain punya overlay sendiri, z-order ditentukan sistem; kita tidak mencoba menutupi status bar sistem dan tidak meminta `FLAG_LAYOUT_NO_LIMITS`.
- **Status bar / cutout:** Redmi Note 9 punya punch-hole kiri-atas. Island diposisikan di bawah `statusBars` inset (atau di kanan cutout jika pengaturan Appearance "kanan"). Nilai y dihitung dari `WindowInsets`/`DisplayCutout` yang dikirim ke overlay view; bila insets tidak terkirim ke overlay (kemungkinan di beberapa ROM), fallback resource `status_bar_height` `[P]`.

**Alur data umum:** semua sumber (NLS, MediaSession, AudioManager, Connectivity, UsageStats, timer) → event → `IslandStateStore` → reducer (Rust untuk arbitrase) → `StateFlow<IslandUiState>` → Compose overlay + Dashboard.

### B. Universal Notification System

**Fakta kunci:**

- `NotificationListenerService` (NLS) menerima `onNotificationPosted/Removed` dan harus dideklarasikan dengan permission service `BIND_NOTIFICATION_LISTENER_SERVICE` + intent-filter `android.service.notification.NotificationListenerService`; pengguna mengaktifkannya di Notification Access `[F]`.
- NLS memberi `StatusBarNotification` berisi: key, packageName, postTime, `Notification` (extras, actions, category, visibility, group). `isOngoing`, `isClearable` tersedia `[F]`.
- `Notification.EXTRA_MESSAGES` (`MessagingStyle`) berisi daftar pesan (sender, text, timestamp) pada API 24+; `EXTRA_TITLE`, `EXTRA_TEXT`, `EXTRA_BIG_TEXT` untuk gaya lain `[F]`.
- `getActiveNotifications()` tersedia saat listener terhubung; berguna sinkronisasi setelah reconnect `[F]`.
- Batasan: notifikasi yang di-`setLocalOnly`/tidak di-posting ke system tidak terlihat; NLS tidak bisa membaca notifikasi yang sudah dihapus; konten dapat diredaksi sistem pada layar kunci untuk `VISIBILITY_SECRET`; beberapa app memakai `customRemoteViews` sehingga isi di extras bisa kosong/generic `[A]`.
- Android 12: notifikasi yang di-update memanggil `onNotificationPosted` dengan key sama → harus replace by key `[F]`.

**Pipeline desain:**

1. Filter awal di NLS: abaikan paket sendiri, notifikasi `FLAG_FOREGROUND_SERVICE` milik sendiri, `isOngoing` dari sistem, dan paket yang tidak diaktifkan pengguna. Default allowlist: WhatsApp, Discord, Telegram, Instagram, Facebook Messenger, LINE, Google Messages (+ user dapat menambah).
2. Ekstraksi di `NotificationParser` (Kotlin, adapter): ambil `MessagingStyle` messages → daftar `RawMessage`; fallback title/text/bigText; ekstrak actions (`title`, ada `RemoteInput` atau tidak, `PendingIntent`), metadata group (`groupKey`, `isGroupSummary`), visibilitas, waktu.
3. **Rust Core** `condense_notification`: merge per conversation (groupKey/key), ambil N pesan terakhir, buat preview aman (truncate UTF-8, buang newline berlebih), buat `signature` hash stabil untuk dedup, klasifikasikan sensitif (OTP/pola kata sandi) sebagai flag opsional; tidak pernah logging isi.
4. `NotificationRepository` (in-memory, LRU 20 item, tidak persisten) menyimpan state per key + per group.
5. Event `NotificationPosted/Updated/Removed` dikirim ke `IslandStateStore`; reducer menentukan mode tampilan. Semua di proses yang sama (service & app satu proses) → komunikasi in-process; tidak perlu Bound Service/IPC.
6. Ikon: `PackageManager.getApplicationIcon` → cache `Drawable` per paket (maks 20). Ikon aplikasi sumber bukan aset sensitif.
7. Notifikasi dihapus: hapus dari repo; jika group masih punya child, tampilkan child terbaru; jika kosong, kembali ke aktivitas sebelumnya.
8. **Sinkronisasi ulang:** `onListenerConnected` memanggil `getActiveNotifications()` untuk mengisi ulang state setelah proses mati/di-restart sistem.
9. **Privasi:** `VISIBILITY_SECRET` → default hanya "Notifikasi baru dari <app>"; pengaturan untuk menampilkan pratinjau (default off). Tidak menyimpan isi ke disk atau log. `NotificationListenerService` di-`requestRebind` bila perlu setelah di-enable.

**Batasan yang diakui:** tidak ada jaminan urutan/kelengkapan untuk notifikasi yang di-update sangat cepat (coalesce 150 ms di main thread untuk menghindari recomposition beruntun); NLS harus di-enable manual oleh pengguna dan dapat dicabut sistem.

### C. Universal Quick Reply

**Mekanisme resmi (fakta):**

1. Aplikasi sumber membuat `Notification.Action` berisi `PendingIntent` (Android 12: **wajib `FLAG_MUTABLE`** bila ada `RemoteInput`) dan satu/lebih `RemoteInput` `[F]`.
2. Dari NLS, ambil `action.remoteInputs` (bukan `dataOnlyRemoteInputs` untuk balasan teks biasa). Validasi: ada remote input dengan `allowFreeFormInput = true`, ada key hasil, dan `action.actionIntent != null` `[F]`.
3. Buat `Intent intent = Intent()`; `Bundle results = new Bundle(); results.putCharSequence(resultKey, teks)`; `RemoteInput.addResultsToIntent(remoteInputs, intent, results)`; lalu `action.actionIntent.send(context, 0, intent)` `[F]`.
4. `PendingIntent` dikirim oleh proses kita dengan identitas/UID app sumber (yang membuat PendingIntent), sehingga app sumber menerima balasan lewat receiver-nya. Tidak butuh permission tambahan selain NLS.

**Batasan & realita:**

- Tidak semua aplikasi mengekspos `RemoteInput`; tergantung versi & jenis notifikasi (mis. notifikasi grup ringkasan, notifikasi yang di-update, atau app yang memakai mekanisme internal). **Tidak boleh diasumsikan** `[F]` (API memungkinkan, tapi eksposur per app `[P]`).
- Keberhasilan `send()` hanya berarti PendingIntent di-*fire*. Tidak ada callback dari Android API yang mengonfirmasi pesan terkirim/dibaca. Karena itu status UI maksimal "Diteruskan ke <app>"; kegagalan hanya terdeteksi untuk `CanceledException`/`SecurityException`/`IllegalArgumentException` atau bila notifikasi hilang sebelum dikirim `[F]` `[A]`.
- Notifikasi bisa kedaluwarsa/di-update antara saat tampil dan saat tombol kirim ditekan: sebelum `send()`, cek ulang apakah key masih ada dan action masih sama (signature action). Jika tidak → tampilkan "Notifikasi sudah tidak berlaku", tawarkan buka aplikasi.
- Satu notifikasi bisa punya beberapa aksi dengan `RemoteInput` (mis. balas di WhatsApp vs aksi lain) → pilih aksi pertama yang `allowFreeFormInput` dan judulnya mengandung "Reply"/"Balas" bila ada, fallback aksi RemoteInput pertama.

**Fallback:** tombol "Buka aplikasi" memakai `notification.contentIntent.send()` bila tersedia (membuka layar percakapan), fallback `packageManager.getLaunchIntentForPackage(pkg)`. Jika `contentIntent` immutable/tidak ada → launch intent dengan `FLAG_ACTIVITY_NEW_TASK`.

**Tabel kompatibilitas (ringkas — detail & status verifikasi di [03](03-feasibility-risk-security.md)):**

| App | Notifikasi terbaca (NLS) | Preview pesan | RemoteInput | Quick Reply | Catatan |
|---|---|---|---|---|---|
| WhatsApp | Ya `[F]` via MessagingStyle `[P]` | Ya `[P]` | Umumnya ya `[P]` | Ya setelah PoC `[P]` | Notifikasi grup bisa berupa summary |
| Telegram | Ya | Ya | Umumnya ya `[P]` | Ya setelah PoC `[P]` | Beberapa notifikasi channel tanpa reply |
| Google Messages | Ya | Ya | Umumnya ya `[P]` | Ya setelah PoC `[P]` | — |
| Discord | Ya | Ya | Tergantung jenis notifikasi `[P]` | Mungkin `[P]` | DM vs mention berbeda |
| Instagram | Ya | Ya `[P]` | Sering tidak `[P]` | Sering fallback buka app `[P]` | DM notif bisa tanpa RemoteInput |
| Messenger | Ya | Ya `[P]` | Sering tidak/tidak konsisten `[P]` | Sering fallback `[P]` | — |
| LINE | Ya | Ya `[P]` | Tergantung versi `[P]` | Mungkin fallback `[P]` | — |

**Kesimpulan:** fitur dibangun penuh secara mekanisme; hasil per aplikasi adalah hasil PoC, dan UI wajib menyediakan fallback serta copy yang jujur.

### D. Music Player Integration

**Fakta kunci:**

- `MediaSessionManager.getActiveSessions(ComponentName notificationListener)` mengembalikan `List<MediaController>`; boleh dipanggil tanpa `MEDIA_CONTENT_CONTROL` **jika** aplikasi kita adalah enabled notification listener dan parameter diisi `ComponentName` milik NLS kita `[F]`.
- `MediaController.getMetadata()` → `MediaMetadata` (title, artist, album, artwork bitmap/uri, duration); `getPlaybackState()` → state, position, speed, actions; `getTransportControls()` untuk play/pause/skip/seek; `registerCallback(MediaController.Callback)` untuk perubahan `[F]`.
- Posisi progress tidak dikirim kontinu; harus diinterpolasi: `pos = state.position + (elapsedRealtime() - state.lastPositionUpdateTime) * state.speed` saat `STATE_PLAYING` `[F]` `[A]`.
- Artwork bitmap bisa besar dan dikirim lintas binder → risiko `TransactionTooLargeException`/memory; downscale ke ≤ 128–160 px dan cache LRU kecil `[A]`.

**Desain:**

- `MediaSessionController` memanggil `getActiveSessions(ComponentName(ctx, IslandNotificationListener::class.java))` saat NLS terhubung dan saat ada perubahan notifikasi media (trigger refresh), lalu register callback pada controller terpilih.
- Pemilihan sesi: urutkan — `STATE_PLAYING` prioritas tertinggi, lalu `STATE_PAUSED`, lalu `STATE_BUFFERING`; jika seri pakai `PlaybackState.lastPositionUpdateTime`/urutan dari sistem (index 0 paling penting). Abaikan sesi milik paket sendiri.
- Tampilan Compact: ikon equalizer mini/artwork + judul terpotong; Expanded: artwork besar, judul, artis, progress + durasi, prev/play-pause/next; tap artwork membuka app pemutar? `MediaController` tidak punya launch intent → pakai `packageManager.getLaunchIntentForPackage(controller.packageName)` opsional.
- Ticker: hanya berjalan saat mode Musik terlihat **dan** state `PLAYING`; update tiap 1 dtk dengan `elapsedRealtime` (monotonic). Hentikan saat layar mati/mode hidden.
- Cleanup: `unregisterCallback` + lepas referensi controller saat sesi `onSessionDestroyed`, saat NLS disconnect, dan saat service stop.

**Batasan:** butuh NLS aktif; tidak semua app memakai MediaSession standar (mis. video app bisa punya sesi aktif — filter hanya bila metadata punya title atau state playing); metadata bisa kosong sinyal stream → tampilkan placeholder.

### E. Volume Control

**Fakta kunci:**

- `AudioManager` mengontrol stream (`STREAM_MUSIC`, `STREAM_RING`, `STREAM_ALARM`, `STREAM_VOICE_CALL`, `STREAM_NOTIFICATION`, dll). `adjustStreamVolume(stream, ADJUST_RAISE/LOWER, flags)`, `setStreamVolume(stream, index, flags)`, `getStreamVolume`, `getStreamMinVolume`/`getStreamMaxVolume` (API 28+). Tidak butuh permission untuk mengubah volume `[F]`.
- Android **tidak** menyediakan API publik untuk menangkap penekanan tombol volume fisik dari background tanpa menjadi foreground activity/MediaSession/accessibility. Broadcast `VOLUME_CHANGED_ACTION` bukan API publik `[A]` (terverifikasi: tidak ada di referensi publik).
- Mendeteksi perubahan level secara best-effort: `ContentObserver` pada `Settings.System.CONTENT_URI` dengan URI `Settings.System.getUriFor("volume_music")` dsb. Kunci setting ini adalah implementasi internal yang stabil bertahun-tahun tetapi tidak dijamin kontrak publik → `[P]` wajib PoC di MIUI 13; fallback: poll `getStreamVolume` tiap 500 ms hanya saat mode Volume/Expanded terbuka.
- Panel volume sistem MIUI akan tetap muncul saat tombol fisik ditekan; aplikasi tidak bisa menggantinya tanpa Accessibility/SystemUI modification `[A]` `[P]`.

**Desain:**

- Kategori utama: `STREAM_MUSIC`. Opsional: pilih stream ring/notification/alarm di expanded (read + control), tapi default UI hanya music agar sederhana.
- Persentase: `(index - min) / (max - min) * 100`; jumlah langkah dari `getStreamMaxVolume` (biasanya 15 untuk music).
- Perubahan dari island: `audioManager.adjustStreamVolume(STREAM_MUSIC, ADJUST_RAISE/LOWER, 0)` atau set langsung dari slider (`setStreamVolume`). Flag `0` agar tidak memunculkan UI volume sistem (kecuali mode DND/ring yang memerlukan konfirmasi).
- Deteksi perubahan eksternal: `ContentObserver` (daftar di `Settings.System` untuk `volume_music`, `volume_ring`, `volume_alarm`) → saat berubah, kirim `VolumeChanged` ke store → tampilkan island mode Volume dengan TTL 1,5 dtk.
- `isVolumeFixed()` → tampilkan disabled.
- Hormati mode senyap/DND: untuk `STREAM_RING` jangan paksa unmute; untuk `STREAM_MUSIC` aman.
- Battery: observer event-driven, tanpa polling.

**Batasan yang diakui:** tidak bisa mencegat tombol hardware untuk mencegah panel sistem; andai kata pengguna ingin "kontrol volume dari island" itu terpenuhi; "deteksi perubahan via tombol fisik" = mencerminkan hasil perubahan, bukan mengambil alih tombol.

### F. System Status Monitoring

| Fitur | API | Permission | Mekanisme & frekuensi | Batasan Android 12 | Dampak baterai | Service khusus |
|---|---|---|---|---|---|---|
| Battery % | Sticky broadcast `ACTION_BATTERY_CHANGED` | Tidak ada | Event-driven (registerReceiver, sticky awal); ≤ beberapa/menit | Tidak ada | Sangat rendah | Tidak (receiver di service/collector) |
| Charging Status | Extra `EXTRA_STATUS`, `EXTRA_PLUGGED` dari broadcast yang sama | Tidak ada | Event-driven | — | Sangat rendah | Tidak |
| Bluetooth Connection | `BluetoothManager.adapter`, `ACTION_STATE_CHANGED`, `ACTION_CONNECTION_STATE_CHANGED` (A2DP/headset) | `BLUETOOTH_CONNECT` (runtime, API 31+) untuk query state/nama perangkat `[F]` | Event-driven; degradasi "Tidak diketahui" bila ditolak | Tanpa izin, detail perangkat tidak dapat dibaca | Rendah | Tidak |
| Wi-Fi Connection | `ConnectivityManager.registerDefaultNetworkCallback` (`ACCESS_NETWORK_STATE` normal) | Tidak ada untuk status tersambung; SSID butuh lokasi (tidak dipakai) | Event-driven | SSID/band butuh `ACCESS_FINE_LOCATION` + lokasi aktif → tidak ditampilkan | Rendah | Tidak |
| Incoming Call Indicator | `AudioManager.addOnModeChangedListener` (API 31) → `MODE_IN_CALL` / `MODE_IN_COMMUNICATION` | Tidak ada `[F]` | Event-driven | Tidak memberi nomor/nama penelepon; hanya indikator panggilan aktif | Rendah | Tidak |
| Timer | Internal: `SystemClock.elapsedRealtime` + FGS ticker | Tidak ada | Ticker 1 dtk hanya saat timer jalan | Bila proses dibunuh sistem, timer hilang (tanpa alarm) | Sedang saat berjalan | FGS yang sama |
| Stopwatch | Internal `elapsedRealtime` | Tidak ada | Ticker 100 ms hanya saat terlihat; akurasi tampilan | Sama seperti timer | Sedang saat berjalan | FGS yang sama |
| Clipboard Notification | `ClipboardManager.getPrimaryClip()` hanya saat app fokus | Tidak ada | **Tidak bisa background** (Android 10+) `[F]`; hanya tempel manual saat Quick Reply/input island fokus | Tidak bisa memantau copy dari app lain; Android 12 menampilkan toast saat baca clipboard `[F]` | — | — |
| Download Progress | NLS: `EXTRA_PROGRESS`, `EXTRA_PROGRESS_MAX` (DownloadManager/Chrome) | Sudah tercakup NLS | Event-driven dari update notifikasi | Tidak semua download memakai notifikasi progress | Rendah | Tidak |
| Headphone Connection | `AudioManager.registerAudioDeviceCallback` + `getDevices(GET_DEVICES_OUTPUTS)`; `ACTION_HEADSET_PLUG` sticky | Tidak ada untuk ada/tidaknya; nama BT butuh `BLUETOOTH_CONNECT` | Event-driven | — | Rendah | Tidak |
| Screen Rotation | `DisplayManager.registerDisplayListener` → `Display.getRotation()` | Tidak ada | Event-driven saat rotasi berubah; indikator transient TTL 2 dtk | Rotasi 180° bisa tidak dilaporkan pada beberapa device; hanya saat layar nyala | Sangat rendah | Tidak |

**Kesimpulan:** 9 dari 11 layak tanpa permission berlebihan; Clipboard hanya sebagai aksi tempel manual; Timer/Stopwatch adalah fitur internal.

### G. Smart Game Mode

**Fakta kunci:**

- `UsageStatsManager.queryEvents(begin, end)` mengembalikan `UsageEvents`; event `ACTIVITY_RESUMED` (API 29+, nilai sama dengan `MOVE_TO_FOREGROUND` lama) menandai activity masuk foreground `[F]`.
- Akses butuh `PACKAGE_USAGE_STATS` yang merupakan *special app access* (Settings → Usage Access), bukan runtime dialog `[F]`.
- Tidak ada callback publik untuk perubahan foreground; harus polling `[F]`.
- Broadcast `BOOT_COMPLETED` adalah pengecualian yang diizinkan memulai FGS pada Android 12 (untuk target 31; pembatasan tipe FGS baru muncul di target 34+/Android 15) `[F]`.
- MIUI 13: pengguna harus mengaktifkan **Autostart** dan menonaktifkan pembatasan baterai; aplikasi tetap bisa dibunuh bila di-swipe dari Recents (perlu lock) `[F]` (MIUI white paper + laporan komunitas).

**Desain:**

- `ForegroundAppTracker` di dalam FGS (`IslandOverlayService`) atau collector terpisah di proses yang sama.
- Polling adaptif: tiap **2000 ms** saat layar menyala & mode Game = Hide atau Manual; saat layar mati berhenti total (register `ACTION_SCREEN_ON/OFF`); query incremental `queryEvents(lastPollTime, now)` dengan `lastPollTime` digeser. Bila sebuah poll tidak menemukan event baru, foregound tidak berubah (tidak dianggap keluar).
- Event yang diambil hanya `ACTIVITY_RESUMED`; ambil yang paling baru. Abaikan event milik paket sendiri (overlay/Activity pengaturan) dan paket launcher sistem? **Jangan** abaikan launcher: keluar game ke home = foreground launcher → restore island.
- **Rust Core** `GameModePolicy`: input `{foregroundPkg, isGame, mode(Hide/Always/Manual), screenOn, now, lastFgChange}` → output `{islandVisible, shouldPoll, ...}` dengan debounce: sembunyikan segera saat game terdeteksi; tampilkan kembali setelah foreground non-game stabil **700 ms** (mencegah flicker saat game berpindah activity/transisi). State machine ini murni → diuji.
- Efek Hide: reducer mode → `visible=false`; `OverlayWindowController` menghapus view; ticker (musik/progress, timer UI) dihentikan; MediaController callback tetap terdaftar tapi event hanya disimpan (tidak recompose); collector volume/battery tetap ringan atau di-pause (battery receiver murah, boleh tetap; polling game tetap jalan agar tahu kapan keluar). **Service inti tetap hidup**.
- Efek restore: `visible=true` sekali; window di-add ulang; state island dipulihkan dari `IslandUiState` (tanpa flicker karena satu transisi).
- **Game list:** `GameAppsRepository` menyimpan set package (DataStore string set). Saran otomatis: `PackageManager.getInstalledApplications` dengan `ApplicationInfo.category == CATEGORY_GAME` (API 26+) atau query launcher activities (`ACTION_MAIN`+`CATEGORY_LAUNCHER`) lalu filter; butuh `<queries>` untuk visibility paket di Android 11+; tidak memakai `QUERY_ALL_PACKAGES` `[A]`. Pengguna dapat menambah package lain via daftar aplikasi launcher.
- **Mode:** `HIDE_AUTO` (default), `ALWAYS_SHOW` (tracker dimatikan → hemat baterai), `MANUAL` (visibilitas diatur tombol pengguna di Dashboard/quick toggle).
- **MIUI:** daftar periksa di UI Permission Manager; deep-link ke Autostart MIUI (`miui.intent.action.OP_AUTO_START`) dicoba dalam try/catch, fallback ke `ACTION_APPLICATION_DETAILS_SETTINGS`.
- **Alternatif yang ditolak:** AccessibilityService (izin jauh lebih sensitif, ditolak untuk rilis awal), `getRunningTasks` (deprecated/terbatas), deteksi via `ActivityManager.RunningAppProcessInfo` (tidak akurat).

**Batasan:** granularitas event UsageStats bisa terlambat/terlewat pada MIUI; game dengan beberapa activity bisa memicu event beruntun (ditangani debounce); screen off dianggap bukan game; split-screen tidak ditangani khusus (foreground terakhir menang).

### H. Permission & Background Service

Lihat detail lengkap di [09-permissions-background-services.md](09-permissions-background-services.md). Ringkasan:

- **Wajib fitur inti:** `SYSTEM_ALERT_WINDOW`, Notification Access (bukan `uses-permission`), `FOREGROUND_SERVICE`, notifikasi FGS (channel `island_service`).
- **Wajib Game Mode:** Usage Access (`PACKAGE_USAGE_STATS`).
- **Opsional:** `RECEIVE_BOOT_COMPLETED` (auto-start setelah reboot), `BLUETOOTH_CONNECT` (nama perangkat Bluetooth), `POST_NOTIFICATIONS` hanya bila target 33+ nanti.
- **Tidak dipakai:** INTERNET, READ_SMS, READ_CONTACTS, ACCESS_FINE_LOCATION, READ_PHONE_STATE, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, QUERY_ALL_PACKAGES, SCHEDULE_EXACT_ALARM, akses root.
- FGS dijalankan dari aksi pengguna (tombol "Aktifkan Island" di Dashboard) → tidak melanggar larangan start FGS dari background Android 12; `BOOT_COMPLETED` receiver memulai service dengan pengecualian resmi `[F]`.
- MIUI: Autostart ON, Battery saver No restrictions, lock di Recents; disediakan panduan in-app dan cara cek `ActivityManager.isBackgroundRestricted` (API 28+) untuk mendeteksi pembatasan `[A]`.

---

## 3. Rekomendasi teknologi (berbasis bukti)

1. Gunakan **NLS sebagai satu pintu** untuk notifikasi, RemoteInput, dan akses MediaSession — mengurangi permission (tidak perlu `MEDIA_CONTENT_CONTROL`) dan menyatukan lifecycle.
2. Gunakan **satu overlay window + Compose** dengan ukuran konten, bukan window layar penuh — mematuhi aturan untrusted touch Android 12 dan menghindari konflik touch.
3. Gunakan **UsageStatsManager polling** untuk game — satu-satunya jalur tanpa Accessibility yang dapat diterima; wajib PoC untuk memastikan MIUI 13 tidak menekan event.
4. Gunakan **Rust hanya untuk 3 pure function** via UniFFI; jika biaya build/APK tidak sepadan, fallback ke Kotlin tanpa mengubah arsitektur.
5. Gunakan **DataStore** untuk setting dan **in-memory** untuk data notifikasi — tidak ada DB.
6. Terima keterbatasan platform secara eksplisit: clipboard background, intersepsi tombol volume, dan kompatibilitas RemoteInput per app.
