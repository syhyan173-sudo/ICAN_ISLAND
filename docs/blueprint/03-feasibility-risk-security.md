# 03 — Feasibility Study, Compatibility Matrix, Risk & Security

## 1. Feasibility Matrix

Skala: **Tinggi** = dapat diimplementasikan penuh dengan API resmi; **Sedang** = dapat dengan batasan/bergantung perilaku OEM atau aplikasi lain; **Rendah** = tidak layak tanpa izin/akses tambahan.

| Fitur | Kelayakan | Dasar | Batasan / Alternatif |
|---|---|---|---|
| Overlay window di atas semua app | Tinggi | `TYPE_APPLICATION_OVERLAY` + `SYSTEM_ALERT_WINDOW` `[F]` | Izin manual pengguna |
| Compact/Expanded & multi-mode island | Tinggi | WindowManager + Compose | IME overlay perlu PoC |
| Baca notifikasi real-time | Tinggi | NLS `[F]` | Hanya notifikasi yang di-posting sistem |
| Ekstraksi pengirim & isi | Tinggi–Sedang | `MessagingStyle` / extras `[F]` | `customRemoteViews` atau app dengan format khusus bisa kosong |
| Grouped notifications | Tinggi | `groupKey`, `EXTRA_IS_GROUP_SUMMARY`, `EXTRA_MESSAGES` `[F]` | Perlu logika promote child saat summary hilang |
| Ikon aplikasi sumber | Tinggi | `PackageManager.getApplicationIcon` `[F]` | Cache drawable |
| Quick Reply | Sedang | `RemoteInput` + `actionIntent.send` `[F]` | Hanya app dengan `RemoteInput` mutable; tidak ada konfirmasi terkirim; fallback buka app |
| Kontrol musik + metadata + progress | Tinggi–Sedang | `MediaSessionManager.getActiveSessions(nlsComponent)` `[F]` | Wajib NLS aktif; app non-MediaSession tidak terdeteksi |
| Kontrol volume | Tinggi | `AudioManager` `[F]` | Panel sistem tetap muncul pada tombol fisik |
| Deteksi perubahan volume tombol fisik | Sedang | `ContentObserver` best-effort `[P]` | Tidak dijamin; fallback poll saat UI terbuka |
| Battery & charging | Tinggi | Sticky `ACTION_BATTERY_CHANGED` `[F]` | — |
| Bluetooth / Wi-Fi / headphone | Tinggi–Sedang | ConnectivityManager, AudioDeviceCallback `[F]` | Nama perangkat BT butuh `BLUETOOTH_CONNECT`; SSID butuh lokasi (tidak dipakai) |
| Incoming call indicator | Sedang | `AudioManager` mode `[F]` | Hanya status panggilan, bukan identitas |
| Download progress | Sedang | Notifikasi `EXTRA_PROGRESS` `[F]` | Tergantung app memposting progress |
| Screen rotation | Tinggi | `DisplayManager` `[F]` | 180° bisa tidak terdeteksi |
| Timer / Stopwatch | Tinggi | Internal `elapsedRealtime` | Hilang bila proses dibunuh (tanpa alarm) |
| Clipboard notification | **Rendah** | Clipboard hanya untuk app fokus/IME (Android 10+) `[F]` | Tidak bisa monitor background; alternatif: tempel manual saat input fokus |
| Game detection otomatis | Sedang | `UsageStatsManager` + Usage Access `[F]` | Polling; MIUI 13 behavior perlu PoC |
| Hide saat game & restore | Tinggi–Sedang | State machine + overlay controller | Debounce untuk hindari flicker |
| Restart setelah reboot | Sedang | `BOOT_COMPLETED` → FGS (exempt Android 12) `[F]` | MIUI Autostart wajib |
| Tema Neobrutalism & animasi | Tinggi | Compose | Performa diukur |
| Rust core via UniFFI | Tinggi (opsional) | UniFFI + cargo-ndk `[F]` | Ukuran/startup diukur; fallback Kotlin |

## 2. Compatibility Matrix

### 2.1 Aplikasi (status: `[P]` = belum diverifikasi di perangkat — wajib PoC Phase 0)

| Aplikasi | Terima notifikasi | Baca preview | `RemoteInput` tersedia | Kirim Quick Reply | Keterbatasan yang diketahui |
|---|---|---|---|---|---|
| WhatsApp | Ya (NLS) | Ya (MessagingStyle) `[P]` | Umumnya ya `[P]` | Ya bila RemoteInput ada `[P]` | Notif grup bisa summary tanpa aksi; status "terkirim" tidak dapat dikonfirmasi |
| Telegram | Ya | Ya (MessagingStyle/`EXTRA_TEXT`) `[P]` | Umumnya ya `[P]` | Ya bila RemoteInput ada `[P]` | Channel/mute notification bisa tanpa aksi reply |
| Google Messages | Ya | Ya `[P]` | Umumnya ya `[P]` | Ya bila ada `[P]` | — |
| Discord | Ya | Ya `[P]` | Tergantung tipe notifikasi `[P]` | Mungkin `[P]` | DM vs mention/kanal berbeda; fallback buka app |
| Instagram | Ya | Ya `[P]` | Sering tidak `[P]` | Sering fallback `[P]` | Jangan andalkan reply inline |
| Facebook Messenger | Ya | Ya `[P]` | Tidak konsisten `[P]` | Sering fallback `[P]` | Notif chat terkadang ringkasan |
| LINE | Ya | Ya `[P]` | Tergantung versi `[P]` | Mungkin fallback `[P]` | — |
| Aplikasi lain (manual add) | Ya bila NLS mengirim | Tergantung style | Tergantung app | Tergantung app | UI mendeteksi otomatis ketersediaan RemoteInput |

**Aturan UI:** ketersediaan Quick Reply dideteksi runtime per notifikasi (`action.remoteInputs` bebas teks + `actionIntent != null`). Jika tidak ada, tombol "Balas" diganti "Buka aplikasi" — bukan dinonaktifkan diam-diam.

### 2.2 Sistem & perangkat

| Komponen | Android 12 API 31 (target) | Catatan MIUI 13 Redmi Note 9 |
|---|---|---|
| `TYPE_APPLICATION_OVERLAY` | Didukung | Perlu izin "Tampilkan di atas aplikasi lain"; MIUI punya toggle tambahan |
| Untrusted touch (opacity 0.8) | Berlaku | Desain window kecil → tidak terdampak |
| `PendingIntent` mutability | Wajib `FLAG_IMMUTABLE`/`FLAG_MUTABLE` | — |
| NLS | Didukung | Notification Access ada di Settings MIUI 13 (Privacy → Special permissions / Notifications) |
| `MediaSessionManager.getActiveSessions(component)` | Didukung bila NLS enabled | Perlu PoC dengan pemutar musik target |
| `PendingIntent` FGS start restriction | Berlaku untuk target 31 | Mulai dari aksi pengguna; reboot exempt |
| `getActiveNotifications` | Didukung | — |
| UsageStatsManager | Didukung dengan Usage Access | Perlu PoC: apakah event tetap tercatat saat game berjalan di MIUI 13 |
| IME pada overlay | Didukung secara API | Perlu PoC; fallback Activity transparan |
| Autostart / battery | — | Wajib diatur user; FGS dapat dibunuh saat swipe Recents |

## 3. Technology Assessment (ringkas)

| Opsi | Nilai | Risiko | Putusan |
|---|---|---|---|
| Compose untuk overlay | Tinggi — satu sistem desain & animasi deklaratif | Relayout window tiap frame pada animasi | **Dipilih**; diukur di PoC |
| Android Views untuk overlay | Performa ukuran lebih terkontrol | Duplikasi design system | Ditolak (kecuali PoC menunjukkan Compose tidak layak) |
| UniFFI | Binding aman, produktif | JNA menambah ukuran; toolchain lebih kompleks | **Dipilih** untuk Rust; alternatif JNI manual |
| JNI manual | Ukuran lebih kecil | Boilerplate & rawan error memori | Cadangan bila ukuran APK kritis |
| Hilt | Mengurangi wiring manual | Menambah build/kode | Ditolak; manual `AppGraph` cukup |
| Room | Riwayat notifikasi | Menyimpan data sensitif | Ditolak; sesuai brief jangan pakai DB tanpa kebutuhan |
| WorkManager untuk polling | Tahan reboot | Interval minimum 15 menit, tidak cocok deteksi game | Ditolak untuk inti |
| Accessibility Service | Akses penuh, bisa cegat tombol | Izin sangat sensitif, risiko privasi & keamanan | Ditolak untuk rilis awal |

## 4. Risk Register

| ID | Risiko | Prob. | Dampak | Mitigasi | Pemilik/Fase |
|---|---|---|---|---|---|
| R-01 | MIUI mematikan FGS saat layar mati/Recents | Tinggi | Tinggi | Panduan Autostart + battery no restrictions + lock recents; `START_STICKY`; `BOOT_COMPLETED`; deteksi `isBackgroundRestricted`; uji 8 jam | Phase 0 & 6 |
| R-02 | IME tidak muncul pada overlay window | Sedang | Tinggi | PoC; fallback `QuickReplyActivity` transparan | Phase 0 |
| R-03 | `RemoteInput` tidak tersedia di app target | Tinggi | Sedang | Fallback "Buka aplikasi"; copy jujur; PoC per app | Phase 0 & 2 |
| R-04 | `PendingIntent` dikirim tapi gagal di app tujuan | Sedang | Sedang | Tangani exception; status "diteruskan"; verifikasi manual di app | Phase 2 |
| R-05 | Polling UsageStats terlambat di MIUI | Sedang | Sedang | Interval 2 dtk + debounce 700 ms; uji di game nyata; opsi interval lebih cepat saat transisi | Phase 0 & 6 |
| R-06 | Jank animasi resize overlay di Helio G85 | Sedang | Sedang | Animasi ringan, tanpa blur; ukur frame stats; fallback resize 2 fase | Phase 1 & 7 |
| R-07 | Ukuran APK/startup membengkak karena Rust+JNA | Sedang | Rendah–Sedang | Hanya arm64-v8a, `strip`+LTO, lazy load; fallback Kotlin | Phase 0 & 3 |
| R-08 | Kebocoran isi notifikasi (log/storage) | Rendah | Tinggi | In-memory only; no logging; sensor notif `SECRET`; R8 release | Desain & semua fase |
| R-09 | Touch overlay memblokir interaksi aplikasi bawah | Rendah | Sedang | Window hanya seukuran island; `FLAG_NOT_TOUCH_MODAL`; tidak full-screen | Phase 1 |
| R-10 | NLS dicabut/di-restart sistem | Sedang | Sedang | Cek `isNotificationListenerEnabled`; `requestRebind`; resync `getActiveNotifications`; banner di Dashboard | Phase 1–2 |
| R-11 | Bitmap artwork OOM | Rendah | Sedang | Downscale ≤ 160 px, LRU 5, recycle saat ganti | Phase 4 |
| R-12 | Target SDK 31 tidak memenuhi syarat Play Store | Tinggi (bila distribusi Play) | Rendah untuk sideload | ADR-009: migrasi ke target 34+ (POST_NOTIFICATIONS, FGS type) sebelum publikasi Play | Sebelum rilis publik |
| R-13 | Perubahan perilaku Android 13+ pada perangkat lain | Sedang | Rendah (device target 12) | Guard `Build.VERSION.SDK_INT` di kode; uji minimal di emulator 33+ | Phase 7 |
| R-14 | Kebijakan Play untuk NotificationListener/Overlay | Tinggi (bila Play) | Tinggi | Sideload/rilis pribadi; bila Play, siapkan justifikasi kebijakan & disclosure | Sebelum distribusi |

## 5. Security & Privacy Assessment

### 5.1 Data yang disentuh

| Data | Lokasi | Retensi | Akses |
|---|---|---|---|
| Isi notifikasi & pengirim | Memori proses saja (`NotificationRepository`) | Hanya selama notifikasi aktif; maks 20 item; hilang saat proses mati | Overlay UI & parser |
| Ikon aplikasi | Cache memori | Sesi proses | Overlay |
| Artwork musik | Cache LRU memori (≤ 5) | Sesi proses | Overlay |
| Setting (game list, toggle, pilihan) | DataStore Preferences | Persisten | Hanya app |
| Log | Logcat debug only; tanpa isi pesan/nama pengirim | — | Developer saat debug |

### 5.2 Ancaman & mitigasi

| Ancaman | Mitigasi |
|---|---|
| Kebocoran notifikasi lewat log/backup | Tidak logging isi; `android:allowBackup="false"` atau exclude DataStore? Setting non-sensitif; tetap `allowBackup=false` untuk kesederhanaan; tidak ada file notifikasi |
| Notifikasi sensitif terlihat di layar saat ada orang lain | `VISIBILITY_SECRET` disamarkan default; opsi "Sembunyikan pratinjau" global; tombol sembunyikan cepat |
| Tapjacking oleh overlay app lain | Aplikasi ini sendiri tidak menampilkan UI sensitif di bawah overlay; `setFilterTouchesWhenObscured(true)` pada UI setting yang sensitif (opsional) |
| Overlay disalahgunakan untuk mencuri touch | Window hanya seukuran island & sentuhabel di area itu; tidak `FLAG_NOT_TOUCHABLE` layar penuh; tidak `FLAG_DIM_BEHIND` |
| Ekspor komponen oleh app lain | Semua komponen `android:exported="false"` kecuali NLS (dengan permission `BIND_NOTIFICATION_LISTENER_SERVICE`) dan launcher Activity |
| PendingIntent hijack | Aplikasi tidak membuat PendingIntent dari data notifikasi; hanya meneruskan `actionIntent` milik app sumber |
| Tidak ada network | Tidak ada permission INTERNET → tidak mungkin eksfiltrasi data |
| Rust memory safety | Rust safe code, tanpa `unsafe`; panic ditangkap UniFFI jadi exception; input divalidasi panjang maksimum |
| Input teks berbahaya | Quick Reply hanya mengirim `CharSequence` ke `RemoteInput`; batas panjang wajar (mis. 4000 karakter); escape tidak diperlukan untuk Bundle |

### 5.3 Prinsip privasi

1. **Local-only**: seluruh pemrosesan di perangkat.
2. **Data minimization**: hanya 3 permission inti + 1 opsional; tidak ada lokasi, kontak, SMS, telepon.
3. **Ephemeral**: isi notifikasi tidak pernah menyentuh disk.
4. **Transparan**: setiap permission dijelaskan di Permission Manager dengan alasan dan tombol ke Settings.
5. **Kontrol pengguna**: toggle per app, sensor preview, hapus riwayat in-memory (restart service), matikan Game Mode/Music.

## 6. Kesimpulan kelayakan

Proyek **layak dibangun** untuk seluruh tujuan utama brief dengan tiga penyesuaian yang didokumentasikan (Quick Reply bersyarat + fallback, clipboard manual, volume mirroring without key interception). Tidak ada fitur yang memerlukan root. Risiko terbesar bersifat operasional (MIUI background policy) dan UX IME pada overlay; keduanya dijadwalkan sebagai eksperimen PoC Phase 0 sebelum implementasi fitur.
