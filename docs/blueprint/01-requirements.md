# 01 — Requirement Analysis

## 1. Stakeholder & konteks penggunaan

- **Pengguna utama:** pemilik Redmi Note 9 (Android 12, MIUI 13) yang menginginkan Dynamic Island fungsional tanpa root.
- **Konteks:** perangkat sehari-hari; island mengambang di atas aplikasi lain, termasuk saat bermain game (bisa disembunyikan otomatis).
- **Prinsip produk:** fungsional nyata > tampilan; stabil > banyak fitur; hemat baterai > animasi mewah.

## 2. Functional Requirements (FR)

Prioritas memakai MoSCoW: **M** = Must, **S** = Should, **C** = Could, **W** = Won't (untuk rilis awal).

### FR-01 Overlay Island (Dynamic Island Engine)

| ID | Requirement | Prioritas | Catatan |
|---|---|---|---|
| FR-01.1 | Menampilkan overlay di atas semua aplikasi setelah izin `SYSTEM_ALERT_WINDOW` | M | Satu window `TYPE_APPLICATION_OVERLAY` |
| FR-01.2 | Mode Compact: kapsul kecil berisi ikon aktivitas/indikator | M | Tinggi ~44 dp |
| FR-01.3 | Mode Expanded: kartu detail saat kapsul di-tap | M | Maks lebar layar − 32 dp |
| FR-01.4 | Mode Notifikasi, Quick Reply, Musik, Volume, Status Sistem | M | Satu mode aktif pada satu waktu |
| FR-01.5 | Animasi ekspansi/kontraksi halus (60 fps target) | S | Dapat dinonaktifkan (Reduce Motion) |
| FR-01.6 | Interaksi sentuh: tap, tombol aksi, ketuk di luar untuk menutup | M | Target sentuh ≥ 48 dp |
| FR-01.7 | Prioritas aktivitas: Quick Reply > Volume (transien) > Notifikasi > Musik > Status > Compact | M | Dihitung reducer deterministik (Rust) |
| FR-01.8 | Tidak konflik dengan aplikasi lain (tidak mencuri fokus saat idle) | M | `FLAG_NOT_FOCUSABLE` saat idle |
| FR-01.9 | Mulai/berhenti dari Dashboard; status service terlihat | M | FGS + notifikasi persisten |

### FR-02 Universal Notification System

| ID | Requirement | Prioritas |
|---|---|---|
| FR-02.1 | Menerima notifikasi via `NotificationListenerService` | M |
| FR-02.2 | Mengekstrak nama app, ikon, judul/pengirim, isi, waktu | M |
| FR-02.3 | Menangani notifikasi terkelompok (group) & `MessagingStyle` | M |
| FR-02.4 | Memperbarui/menghapus tampilan saat notifikasi di-update/di-remove | M |
| FR-02.5 | Filter app: hanya app komunikasi terpilih (default: 7 app target + bisa ditambah) | M |
| FR-02.6 | Sensor isi untuk notifikasi `VISIBILITY_SECRET` (default) | S |
| FR-02.7 | Tidak menyimpan isi notifikasi ke disk | M |

### FR-03 Universal Quick Reply

| ID | Requirement | Prioritas |
|---|---|---|
| FR-03.1 | Mendeteksi aksi yang memiliki `RemoteInput` bebas teks | M |
| FR-03.2 | Menampilkan input balasan di island + keyboard | M |
| FR-03.3 | Mengirim balasan via `actionIntent.send` + `RemoteInput.addResultsToIntent` | M |
| FR-03.4 | Menangani kegagalan (`CanceledException`, notifikasi kedaluwarsa) dengan pesan jelas | M |
| FR-03.5 | Fallback "Buka aplikasi" bila `RemoteInput` tidak tersedia | M |
| FR-03.6 | Tidak mengklaim "terkirim" — gunakan copy "Diteruskan ke <app>" | M |

### FR-04 Music Player Integration

| ID | Requirement | Prioritas |
|---|---|---|
| FR-04.1 | Mendeteksi sesi media aktif via `MediaSessionManager.getActiveSessions` (dengan NLS) | M |
| FR-04.2 | Menampilkan judul, artis, artwork, status main | M |
| FR-04.3 | Kontrol play/pause, next, previous | M |
| FR-04.4 | Progress bar + durasi, interpolasi posisi 1 Hz saat playing | S |
| FR-04.5 | Memilih sesi paling relevan (playing > paling baru) | M |
| FR-04.6 | Berhenti menampilkan saat sesi dihancurkan/tidak ada | M |

### FR-05 Volume Control

| ID | Requirement | Prioritas |
|---|---|---|
| FR-05.1 | Menampilkan level volume (stream musik) saat berubah | M |
| FR-05.2 | Tombol volume naik/turun dari island | M |
| FR-05.3 | Visual bar level volume | M |
| FR-05.4 | Mendeteksi perubahan dari tombol fisik (best-effort via `ContentObserver`) | S |
| FR-05.5 | Mendukung kategori stream (music, ring, alarm, call) minimal untuk membaca | C |
| FR-05.6 | Auto-hide indikator ~1,5 dtk setelah perubahan terakhir | S |

### FR-06 System Status Monitoring

| ID | Requirement | Prioritas |
|---|---|---|
| FR-06.1 | Persentase & status charging baterai | M |
| FR-06.2 | Status koneksi Wi-Fi / seluler / Bluetooth | S |
| FR-06.3 | Indikator panggilan masuk / mode komunikasi | S |
| FR-06.4 | Koneksi headphone/headset (wired & Bluetooth) | S |
| FR-06.5 | Indikator rotasi layar | C |
| FR-06.6 | Progress download (dari notifikasi) | S |
| FR-06.7 | Timer & stopwatch internal | C |
| FR-06.8 | Clipboard: tempel manual saat input island fokus | C |

### FR-07 Smart Game Mode

| ID | Requirement | Prioritas |
|---|---|---|
| FR-07.1 | Mendeteksi aplikasi foreground via `UsageStatsManager` | M |
| FR-07.2 | Mode **Hide Automatically**: sembunyikan island saat game aktif, hentikan ticker/animasi tak perlu, service inti tetap hidup | M |
| FR-07.3 | Mode **Always Show**: island tetap tampil | M |
| FR-07.4 | Mode **Manual Control**: pengguna yang mengatur | M |
| FR-07.5 | Daftar game dikelola manual (tambah/hapus) | M |
| FR-07.6 | Saran game otomatis dari kategori `CATEGORY_GAME` (bila terdeteksi) | C |
| FR-07.7 | Restore island saat keluar game tanpa flicker/duplikasi window | M |
| FR-07.8 | Panduan & status izin Usage Access + checklist MIUI | M |

### FR-08 Permission, Service & Pengaturan

| ID | Requirement | Prioritas |
|---|---|---|
| FR-08.1 | Permission Manager transparan: alasan + tombol ke setting sistem | M |
| FR-08.2 | Foreground service dengan notifikasi persisten, `START_STICKY` | M |
| FR-08.3 | Restart setelah reboot lewat `BOOT_COMPLETED` | S |
| FR-08.4 | Dashboard, Game Mode, Notification, Appearance, Animation, Permission, About | M |
| FR-08.5 | Semua setting tersimpan di DataStore | M |

## 3. Non-Functional Requirements (NFR)

| ID | Kategori | Target terukur |
|---|---|---|
| NFR-01 | Performa UI | ≥ 55 fps rata-rata pada animasi expand/collapse di Redmi Note 9; frame drop < 5% |
| NFR-02 | Memori | RSS proses idle dengan island compact ≤ 120 MB; tanpa kebocoran bitmap artwork (LRU max 5 entri) |
| NFR-03 | Baterai | Dalam mode game-hidden, tidak ada polling/ticker yang berjalan; polling foreground hanya saat layar menyala (interval 2 dtk); pada malam idle (layar mati) konsumsi ≤ 1%/jam (target internal, diukur Phase 0) |
| NFR-04 | Startup | Cold start ke Dashboard ≤ 1,5 dtk; overlay tampil ≤ 500 ms setelah service start |
| NFR-05 | Ukuran APK | Release APK `arm64-v8a` ≤ 15 MB (target; diukur setelah integrasi Rust/JNA) |
| NFR-06 | Stabilitas | Tidak ada crash/ANR pada skenario uji; service bertahan ≥ 95% setelah langkah MIUI diterapkan pada uji 8 jam |
| NFR-07 | Privasi | 0 permission jaringan; isi notifikasi tidak pernah ditulis ke storage/log; tidak ada analytics |
| NFR-08 | Maintainability | Logika murni di Rust/Kotlin reducer ditutup unit test; tidak ada logika bisnis di composable |
| NFR-09 | Aksesibilitas | Semua tombol punya content description; kontras teks memenuhi WCAG AA; mode Reduce Motion |
| NFR-10 | Kompatibilitas | Berjalan di Android 12 API 31 tanpa root; tidak bergantung fitur API 32+ tanpa guard |

## 4. Asumsi & batasan yang disepakati

- **Asumsi A1:** Pengguna mengizinkan overlay, notification access, usage access, dan mengatur MIUI (Autostart, battery). Tanpa itu fitur terkait tidak berfungsi.
- **Asumsi A2:** Aplikasi sumber notifikasi memposting notifikasi standar Android (bukan notifikasi `customRemoteViews` yang tidak mengekspos `MessagingStyle`). Apps dengan enkripsi/format khusus dapat tidak terbaca penuh.
- **Batasan B1:** Tidak menggunakan Accessibility Service pada rilis awal.
- **Batasan B2:** Tidak meneruskan notifikasi ke internet/perangkat lain.
- **Batasan B3:** Tidak menjamin Quick Reply pada app yang tidak menyediakan `RemoteInput`.
- **Batasan B4:** Satu bahasa UI: Indonesia (string disiapkan untuk lokalisasi).

## 5. Definisi selesai (Definition of Done) per fitur

Sebuah fitur dianggap selesai bila:
1. Perilaku sesuai FR & lolos acceptance criteria di [12](12-roadmap-build-release.md).
2. Unit test logika murni tersedia dan hijau.
3. Diverifikasi pada perangkat fisik Redmi Note 9 (atau dicatat keterbatasannya).
4. Tidak ada regresi permission/privasi (tidak ada permission baru tanpa ADR).
5. Dokumentasi fitur di [14](14-guides.md) diperbarui.
