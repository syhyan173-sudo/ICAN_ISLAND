# 06 — UI/UX Design Specification (Neobrutalism)

## 1. Identitas visual

**Arah:** Neobrutalism murni — blok warna solid, border hitam tebal, hard shadow tanpa blur, tipografi tebal, radius terbatas, hierarki kuat, micro-interaction playful. **Bukan** glassmorphism: tidak ada blur, transparansi kaca, gradient halus, atau glow. Island tetap solid dan kontras di atas aplikasi apa pun.

**Perangkat acuan:** Redmi Note 9 — 1080×2340 px, kerapatan ~395 dp lebar, 60 Hz, punch-hole kiri atas, MIUI 13. Semua ukuran di bawah dalam **dp/sp**.

## 2. Design Tokens

### 2.1 Warna

| Token | Nilai | Penggunaan |
|---|---|---|
| `color.primary` | `#C7F45B` | CTA utama, highlight, indikator aktif, aksen island |
| `color.secondary` | `#071D16` | Teks utama, latar island compact, header gelap |
| `color.accent` | `#0B6B6E` | Aksi sekunder, ikon aktif, link |
| `color.background` | `#F5F5F0` | Latar layar aplikasi |
| `color.surface` | `#FFFFFF` | Kartu, input, panel expanded |
| `color.border` | `#000000` | Semua border & hard shadow |
| `color.textOnDark` | `#FFFFFF` | Teks di atas `#071D16` |
| `color.textMuted` | `#4B5B53` | Deskripsi sekunder (di surface/background) |
| `color.danger` | `#C92A2A` | Error, hapus, gagal kirim (turunan semantik) |
| `color.warning` | `#F5B700` | Peringatan izin (turunan semantik) |
| `color.disabled` | `#D9D9D2` | Kontrol nonaktif |
| `color.islandSurface` | `#071D16` | Latar pill compact |
| `color.islandOutline` | `#C7F45B` 2 dp | Outline dalam opsional agar terbaca di atas wallpaper gelap |
| `color.scrim` | `#000000` @ 40% | Hanya di belakang dialog (tanpa blur) |

Kontras diverifikasi: `#071D16` di `#C7F45B` ≈ 11:1; `#FFFFFF` di `#071D16` ≈ 16:1; `#4B5B53` di `#FFFFFF` ≈ 7:1 — memenuhi WCAG AA.

### 2.2 Tipografi

Font: **system sans-serif** (MIUI memakai MiSans/Roboto) untuk menghindari ukuran APK bertambah; bisa diganti font variabel tebal di kemudian hari tanpa ubah token.

| Token | Ukuran/Line | Weight | Pemakaian |
|---|---|---|---|
| `type.display` | 28/32 sp, tracking −0.5 | 900 | Judul Dashboard, angka besar |
| `type.heading` | 20/24 sp, tracking −0.3 | 800 | Judul layar, judul kartu |
| `type.subheading` | 16/22 sp | 800 | Nama mode, label section |
| `type.body` | 15/22 sp | 500 | Isi, deskripsi |
| `type.label` | 13/16 sp | 700 | Tombol, chip, tab |
| `type.caption` | 12/16 sp | 600 | Metadata, waktu |
| `type.mono` | 22/26 sp | 800 | Timer/stopwatch (fontFamily monospace) |

### 2.3 Shape, border, shadow

| Token | Nilai |
|---|---|
| `radius.sm` | 8 dp |
| `radius.md` | 12 dp |
| `radius.lg` | 16 dp |
| `radius.xl` | 24 dp |
| `radius.pill` | 999 dp |
| `border.thin` | 2 dp `#000000` |
| `border.thick` | 3 dp `#000000` |
| `shadow.sm` | offset (2,2) dp, 0 blur, `#000000` |
| `shadow.md` | offset (4,4) dp, 0 blur, `#000000` |
| `shadow.lg` | offset (6,6) dp, 0 blur, `#000000` |
| `shadow.pressed` | offset (0,0), kontrol bergeser sebesar offset saat ditekan |
| `outline.island` | 2 dp `#C7F45B` (opsional di dalam border hitam untuk kontras di latar gelap) |

Shadow diimplementasikan dengan `Modifier` menggambar `background(shape, color)` pada `graphicsLayer { translationX/Y = offset }` di belakang konten — **tanpa `elevation`/blur**.

### 2.4 Spacing & layout

| Token | Nilai |
|---|---|
| `space.xs` / `sm` / `md` / `lg` / `xl` / `2xl` | 4 / 8 / 12 / 16 / 24 / 32 dp |
| `screen.padding` | 20 dp horizontal; 16 dp vertikal |
| `touch.min` | 48 dp (semua target sentuh) |
| `card.padding` | 16 dp |
| `island.expanded.maxWidth` | 360 dp (≈ lebar layar − 32 dp) |
| `island.expanded.maxHeight` | 440 dp (scroll internal jika lebih) |
| `island.compact.height` | 44 dp |
| `island.offset.top` | status bar inset + 6 dp (atau di kanan cutout) |
| `island.gap` | 8 dp antar elemen |

### 2.5 Motion tokens

| Token | Durasi | Easing |
|---|---|---|
| `motion.micro` | 100 ms | LinearOutSlowIn / FastOut |
| `motion.fast` | 160 ms | FastOutSlowIn |
| `motion.medium` | 240 ms | FastOutSlowIn |
| `motion.expand` | 300 ms | Emphasized (cubic-bezier 0.2, 0, 0.0, 1) |
| `motion.spring` | — | Spring(damping 0.55, stiffness 500) untuk tombol playful |
| `motion.reduce` | 0 ms / fade 80 ms | Untuk Reduce Motion |

Kecepatan global = durasi × `animationSpeed` (0.5×/1×/1.5×); 0× = Reduce Motion.

## 3. Komponen reusable

| Komponen | Deskripsi | State |
|---|---|---|
| `NeoCard` | Surface + border 2–3 dp + `shadow.md`, radius lg | default, pressed (opsional), disabled |
| `NeoButton` | Tinggi 48 dp, border 2 dp, shadow sm, teks label 700; varian `Primary` (lime), `Surface`, `Accent` (teal, teks putih), `Danger`, `Ghost` (tanpa shadow) | default, pressed (translate + shadow hilang), disabled, loading |
| `NeoIconButton` | 48×48 dp, ikon 24 dp, border 2 dp, shadow sm | default, pressed, selected (lime), disabled |
| `NeoSwitch` | Track 52×30 dp border 2 dp, thumb 24 dp kotak radius 6; ON = lime + thumb kanan | on/off |
| `NeoSlider` | Track 12 dp border 2 dp, isi lime, thumb 28×28 kotak border 2 dp | value, dragging |
| `NeoChip` | Pill border 2 dp, padding 10×6, label 700; selected = lime | selected/outline, disabled |
| `NeoTopBar` | Judul heading + tombol back kotak kiri; latar background, garis bawah 3 dp hitam | — |
| `NeoBadge` | Pill kecil lime/teal/danger untuk status | — |
| `SegmentedControl` | Pilihan 2–3 segmen dengan border & shadow; segmen aktif lime | selected |
| `Artwork` | Bitmap rounded md + border 2 dp + shadow sm; placeholder blok lime dengan ikon not musik | loading, ready, fallback |
| `VolumeBar` | 15 blok vertikal/horizontal 6 dp dengan border 2 dp; blok aktif lime | level |
| `EqualizerBars` | 3–4 bar animasi kecil untuk compact music; berhenti saat paused/hidden | playing/paused |
| `PermissionCard` | NeoCard dengan judul, alasan, badge status, tombol aksi | granted/missing/optional |
| `NeoDialog` | Surface border thick + shadow lg, tanpa blur | — |

## 4. Navigasi aplikasi

```mermaid
flowchart LR
    Dash["Dashboard"] --> Game["Game Mode"]
    Dash --> Notif["Notification Settings"]
    Dash --> Appear["Appearance"]
    Dash --> Anim["Animation"]
    Dash --> Perm["Permission Manager"]
    Dash --> About["About"]
    Perm --> Game
    Perm --> Notif
    Appear --> Anim
    Overlay["Overlay Island (di luar Activity)"] --> Quick["Shortcut: Buka pengaturan terkait"]
```

- `MainActivity` satu Activity, Compose Navigation, route: `dashboard`, `settings/game`, `settings/notification`, `settings/appearance`, `settings/animation`, `settings/permissions`, `about`.
- Transisi halaman: fade 120 ms + slide horizontal 20% selama `motion.medium`; Reduce Motion hanya fade.
- Back: dari setting kembali ke Dashboard; dari Dashboard keluar app (service tetap jalan).

## 5. Spesifikasi 14 layar / mode

### 5.1 Dashboard

**Tujuan:** pusat kendali status service & pintu ke semua pengaturan.
**Hierarki:**
1. `NeoTopBar` "ICAN SOFT ISLAND" + badge status kecil (v1.x).
2. **Master Card** (NeoCard lime): judul "Island" + status ("Aktif / Nonaktif / Butuh izin"); deskripsi singkat mode berjalan; tombol besar `Primary` "Aktifkan Island" atau `Danger` "Hentikan Island" (tinggi 56 dp).
3. **Permission banner** (muncul hanya jika ada izin wajib yang belum): `NeoCard` warning dengan daftar chip izin belum (Overlay, Notification Access, Usage Access opsional) + tombol "Periksa Izin" → Permission Manager.
4. **Preview Card**: mini preview island sesuai mode terakhir / compact statis di atas latar kotak-kotak pattern neobrutalist (garis grid 8 dp `#071D16` 8% opacity) + tombol "Lihat Mode" membuka overlay expanded (jika service aktif).
5. **Statistik ringkas** 3 kartu sejajar: Mode aktif, Game Mode, Notifikasi aktif (number display).
6. **Pengaturan** grid 2 kolom `NeoCard` (ikon + label): Game Mode, Notifikasi, Tampilan, Animasi, Izin, Tentang.

**State:** `serviceRunning` true/false; izin lengkap/sebagian; `rustAvailable` (jika false tampil catatan kecil "Mode kompatibilitas" di About, tidak di Dashboard). **Aksi:** toggle service → start/stop FGS; tap grid → navigasi. **Transisi:** status card berubah dengan `animateColorAsState` 160 ms.

### 5.2 Compact Mode (overlay)

- Pill tinggi 44 dp, padding horizontal 14 dp, radius pill, latar `islandSurface`, border 2 dp hitam, `shadow.sm` hitam, outline lime 1 dp opsional.
- Isi: ikon aktivitas 22 dp (app notif / ikon musik / volume / status), lalu teks kecil 1 baris (pengirim atau judul lagu) maks 120 dp, atau `EqualizerBars` untuk musik. Tanpa teks → hanya ikon 24 dp + padding.
- Mode "Ikon saja" dari Appearance menyembunyikan teks.
- Interaksi: tap → Expanded (atau mode terkait); tidak ada tombol kecil di compact. Touch target seluruh pill ≥ 44 dp tinggi (area sentuh diperluas ke 48 dp via minimumInteractiveComponentSize tanpa memperbesar visual).
- Tidak fokus (`FLAG_NOT_FOCUSABLE`), tidak memblokir sentuhan di luar pill.

### 5.3 Expanded Mode (overlay)

- Kartu lebar maks 360 dp, radius xl, surface putih, border thick 3 dp, `shadow.lg`.
- Header strip lime (tinggi 48 dp, border bawah 3 dp): ikon + judul aktivitas + tombol tutup kotak 36 dp (target 48).
- Body: konten mode aktif (ringkasan notifikasi terbaru, kontrol musik singkat, atau status); tombol cepat "Balas"/"Buka" sesuai konteks; footer kecil berisi shortcut "Pengaturan" (membuka app) dan jumlah notifikasi.
- Tap di luar island → collapse ke Compact. Back (saat fokus) → collapse.
- Bila tidak ada aktivitas: menampilkan status ringkas (baterai, koneksi, jumlah notif) + tombol cepat ke mode sistem.

### 5.4 Notification Mode (overlay)

**Hierarki:** Header app (ikon 24 + nama app + waktu relatif) → baris pengirim (label 700) → isi pesan (body, maks 3 baris dengan ellipsis) → badge "+N" bila grup > 1 → tombol aksi `Balas` (lime, hanya jika `canReply`), `Buka` (surface), `Tutup` (ghost/ikon X).
**State:** normal; sensitif (isi diganti "Notifikasi baru dari <app>", ikon gembok); grup (chip "N pesan"); basi/kedaluwarsa (aksi diganti "Buka aplikasi").
**Interaksi:** `Balas` → Quick Reply Mode (fokus + IME); `Buka` → kirim `contentIntent`/launch intent, island collapse; `Tutup` → collapse ke Compact (tidak menghapus notifikasi sistem). Notifikasi baru masuk mengganti konten dengan `AnimatedContent` slide 12 dp + fade 160 ms; jika sedang Quick Reply aktif, notifikasi baru masuk antrean dan tidak mengganggu input.

### 5.5 Quick Reply Mode (overlay)

**Hierarki:** Header app + nama pengirim → kutipan pesan terakhir (surface `#F5F5F0`, border 2 dp, maks 2 baris) → input field (`BasicTextField` dalam kotak surface border 2 dp; fokus = border 3 dp hitam + shadow sm lime) → baris bawah: penghitung karakter kecil, tombol `Kirim` (Primary, disabled saat kosong) dan ikon kembali/tutup.
**State:** editing; sending (spinner kecil di tombol, field disabled); sukses "Diteruskan ke <app>" (badge lime, auto-collapse 1,2 dtk); gagal (badge danger + pesan singkat + tombol "Buka aplikasi"); kedaluwarsa (pesan "Notifikasi sudah tidak berlaku" + tombol "Buka aplikasi").
**IME:** saat mode dibuka, keyboard muncul; island digeser/hanya bagian atas yang tetap terlihat di atas IME (`imePadding`); tinggi kartu menyusut, kutipan bisa di-scroll. Bila IME gagal muncul → fallback `QuickReplyActivity`.
**Kontrol:** tombol enter keyboard = kirim (imeAction Send); karakter maks 4000; tidak menyimpan draft di disk.

### 5.6 Music Player Mode (overlay)

- **Compact:** artwork mini 28 dp + `EqualizerBars` (playing) atau ikon pause + judul terpotong.
- **Expanded:** kartu dengan baris atas artwork 96 dp (kiri) + judul (subheading) + artis (body muted) + nama app kecil; progress bar 8 dp border 2 dp (isi lime) + waktu kiri/kanan `mm:ss` monospace 12; baris kontrol: Previous 48 dp, Play/Pause 64 dp lingkaran/kotak radius xl lime border 2 dp shadow, Next 48 dp; semua memanggil `transportControls`.
- **State:** playing / paused / buffering (indikator titik) / no session (mode tidak tampil, fallback compact status); artwork null → placeholder blok lime dengan ikon not.
- **Interaksi:** tap progress → tidak ada seek di rilis awal (atau long-press? hindari; kontrol hanya 3 tombol); tap judul/artwork → buka app pemutar (launch intent, best-effort).
- Ticker progress hanya aktif saat expanded & playing.

### 5.7 Volume Control Mode (overlay)

- **Compact:** ikon speaker + level bar mini 60 dp.
- **Expanded:** label stream ("Volume Media") + angka persen besar (type.heading) + `VolumeBar` 15 blok atau `NeoSlider`; tombol − dan + 48 dp di kiri-kanan; ikon volume sesuai level (mute/low/high).
- **State:** normal; muted (ikon mute, bar kosong); fixed-volume (disabled + teks "Volume dikunci perangkat").
- **Transisi:** otomatis muncul saat volume berubah, hilang setelah 1,5 dtk; jika expanded manual (pengguna tap), TTL dihentikan sampai tap luar/tutup.

### 5.8 System Status Mode (overlay)

- **Event transient (compact/expanded ringkas):** contoh kartu:
  - Charging → ikon baterai + "Mengisi 63%".
  - Headphone terhubung → ikon headphone + "Headphone terhubung".
  - Wi-Fi tersambung → ikon wifi + "Wi-Fi tersambung".
  - Download → progress bar + "Mengunduh 45%".
  - Rotasi layar → ikon rotasi + "Lanskap"/"Potret".
  - Panggilan aktif → ikon telepon + "Panggilan aktif".
  TTL 2–3 dtk, menggantikan volume/notif hanya saat prioritasnya menang.
- **Expanded "Status":** kisi 2 kolom chip status (Baterai & charging, Wi-Fi/seluler, Bluetooth, Headphone, Panggilan, Rotasi); blok Timer & Stopwatch:
  - Timer: input menit (stepper +/−) + tombol Mulai/Jeda/Reset; tampilan sisa `mm:ss` monospace; notifikasi/event saat selesai (suara/vibrasi mengikuti setelan sistem; tanpa alarm eksak).
  - Stopwatch: Mulai/Jeda/Reset + Lingkaran (lap) opsional; tampilan `mm:ss.SS`.
- **State:** connected/disconnected/unknown (chip abu); permission BT ditolak → "Bluetooth: tidak diketahui" + link izin.
- Clipboard tidak ditampilkan otomatis; aksi "Tempel" hanya tersedia di Quick Reply (ikon clipboard di input) dan membaca clipboard saat island fokus.

### 5.9 Game Mode Settings

**Hierarki:**
1. `NeoTopBar` "Game Mode" + back.
2. Kartu status: "Game terdeteksi: —" / "<Nama Game>" (live, hanya saat tracker aktif) + badge mode aktif.
3. Segmented `Hide Otomatis` / `Selalu Tampil` / `Manual` dengan deskripsi masing-masing di bawah (1 baris body).
4. Kartu izin Usage Access: badge Granted/Missing + tombol "Buka Pengaturan". Bila missing, opsi mode tetap bisa dipilih tetapi Hide tidak berfungsi — tampil peringatan.
5. **Daftar Game:** header + tombol `+ Tambah`; tiap item NeoCard baris: ikon 32 dp, nama, package (caption), tombol hapus ikon 48 dp; empty state ilustratif "Belum ada game. Tambahkan manual atau pilih dari saran."
6. Dialog tambah: search field, daftar aplikasi launcher yang belum ditambahkan, badge "Game" untuk `CATEGORY_GAME`; tap item menambah dan menutup dialog.
7. Kartu tips MIUI 13 (Autostart, Battery no restrictions, lock Recents) + tombol ke Permission Manager.
**State:** loading daftar app; izin usage missing; daftar kosong; tracker paused (mode Always).
**Manual Control:** saat mode Manual dipilih, Dashboard menampilkan kartu toggle cepat "Tampilkan / Sembunyikan Island".

### 5.10 Notification Settings

**Hierarki:**
1. Top bar "Notifikasi".
2. Kartu status Notification Access: Granted/Missing + tombol Settings.
3. Toggle "Aktifkan tampilan notifikasi di Island".
4. Toggle "Sembunyikan pratinjau pesan" + deskripsi; toggle "Sensor notifikasi sensitif" (default ON).
5. **Aplikasi:** daftar app yang terdeteksi + 7 app default dengan switch per app; tombol "Tambah aplikasi" (daftar app launcher); urutan: terpilih dulu lalu alfabetis.
6. Tombol sekunder "Kirim notifikasi uji" (membuat notifikasi lokal aplikasi sendiri untuk memverifikasi pipeline; dikecualikan dari filter paket sendiri secara khusus lewat flag debug).
7. "Hapus riwayat di memori" (mengosongkan `NotificationRepository`) — konfirmasi dialog.
**State:** akses belum ada (daftar app terlihat tapi nonaktif dengan overlay); daftar kosong (belum ada notifikasi terdeteksi) → teks panduan.
**Privasi:** setiap toggle menjelaskan apa yang tidak disimpan.

### 5.11 Appearance Settings

**Hierarki:** live preview kartu (Compact + Expanded kecil, dibatasi 2 mode); `SegmentedControl` Posisi Island: Kiri / Tengah / Kanan (relatif cutout); `SegmentedControl` Gaya Compact: Ikon saja / Ikon + teks; `NeoSwitch` "Garis aksen lime di island" (outline); `NeoSwitch` "Lebar kartu penuh" (expanded memakai max width tanpa margin vs 360 dp). Semua perubahan langsung ke preview (state lokal → simpan saat berhenti mengubah / tombol Simpan di top bar? **Keputusan:** auto-save ke DataStore dengan debounce 300 ms, tombol "Kembalikan default").
**State:** default vs modified (badge "Diubah").
**Batasan:** tema gelap terang aplikasi tetap Neobrutalism terang; tidak ada color picker agar identitas konsisten.

### 5.12 Animation Settings

**Hierarki:**
1. Toggle "Animasi aktif" (master).
2. Toggle "Kurangi gerakan (Reduce Motion)" — memaksa durasi 0/fade dan mematikan spring.
3. Segmented Kecepatan: 0.5× / 1× / 1.5× (disabled saat Reduce Motion).
4. Daftar toggle per animasi: Island Expand/Collapse, Notification Enter/Exit, Mode Transition, Micro-interaction tombol, Equalizer Bars.
5. Tombol "Putar contoh" — menjalankan preview expand/collapse di kartu preview.
**State:** perubahan langsung tersimpan (debounce 300 ms). **Aksesibilitas:** kontras & ukuran tombol sama dengan layar lain; hormati juga animasi sistem (`Settings.Global.ANIMATOR_DURATION_SCALE == 0` → otomatis Reduce Motion, toggle tetap terlihat).

### 5.13 Permission Manager

**Hierarki:** header penjelasan singkat "Ican Soft Island tidak meminta internet, kontak, SMS, atau lokasi."; daftar `PermissionCard`:
1. **Tampilkan di atas aplikasi lain** (Overlay) — Wajib; alasan; tombol "Buka Pengaturan" (Settings.ACTION_MANAGE_OVERLAY_PERMISSION dengan package URI).
2. **Akses notifikasi** (Notification Access) — Wajib untuk notifikasi, quick reply, musik; tombol ke `ACTION_NOTIFICATION_LISTENER_SETTINGS`.
3. **Akses penggunaan** (Usage Access) — Untuk Game Mode; opsional; tombol ke `ACTION_USAGE_ACCESS_SETTINGS`.
4. **Bluetooth Connect** — Opsional, hanya nama perangkat BT; runtime request `BLUETOOTH_CONNECT`.
5. **Baterai & MIUI** — checklist manual: Autostart ON, Battery Saver No restrictions, Lock di Recents, matikan "Restrict background activity"; tombol "Buka Info Aplikasi" + percobaan deep-link MIUI.
**State:** status dibaca ulang saat `ON_RESUME`; badge hijau "Diizinkan" / merah "Belum"; tombol "Periksa ulang".
**Transparansi:** setiap kartu mencantumkan dampak jika ditolak ("Tanpa izin ini, notifikasi tidak akan tampil.").

### 5.14 About Application

**Hierarki:** wordmark besar "ICAN / SOFT ISLAND" (display 900) + badge versi; kartu Info Perangkat target ("Dirancang untuk Redmi Note 9 · Android 12 · MIUI 13 · tanpa root"); kartu Privasi (poin local-only, tanpa internet, tanpa penyimpanan isi pesan, tanpa analytics); kartu Kredit & Lisensi (daftar library: Kotlin, Compose, AndroidX, Rust, UniFFI, JNA — dengan lisensi); kartu Keterbatasan yang Diketahui (Quick Reply bersyarat, Clipboard terbatas, Volume mengikuti sistem); tombol "Salin info versi" (ke clipboard saat app fokus) untuk laporan bug; "Kembalikan semua pengaturan" dengan dialog konfirmasi (opsional di About atau di Dashboard; letakkan di About).

## 6. Permission UX & empty/error states

- **Progressive disclosure:** Dashboard hanya menampilkan banner izin yang relevan; penjelasan lengkap di Permission Manager.
- **No dark pattern:** tombol menolak/tutup selalu tersedia; tidak ada dialog berulang otomatis.
- **Izin ditolak:** fitur terkait menjelaskan dampaknya + tombol coba lagi; tidak crash.
- **Empty state:** setiap daftar (game, notifikasi, app) punya pesan + CTA yang jelas.
- **Error state:** kartu error dengan warna danger, teks penyebab yang dapat ditindaklanjuti (bukan kode error mentah).

## 7. Responsif & aksesibilitas

- Lebar 360–420 dp: grid Dashboard 2 kolom, padding 20 dp, teks tidak boleh terpotong pada font scale 1.3× (layout mengizinkan wrap; tombol tetap ≥ 48 dp).
- Layar lanskap: expanded island lebar maks 440 dp; body boleh dua kolom (artwork kiri, kontrol kanan).
- Target sentuh 48 dp di semua mode; area sentuh compact diperluas tanpa memperbesar visual.
- Content description Bahasa Indonesia untuk setiap ikon/tombol: `"Balas pesan dari WhatsApp"`, `"Putar musik"`, `"Volume naik"`, dst.
- Fokus TalkBack mengikuti urutan visual; overlay fokus saat keyboard aktif; komponen dekoratif `clearAndSetSemantics {}`.
- Semua teks kontras WCAG AA; status tidak hanya bergantung warna (ikon + label).
- `Reduce Motion` menghormati setelan sistem.
