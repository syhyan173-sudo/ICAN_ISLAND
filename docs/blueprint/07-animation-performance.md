# 07 — Animation & Performance Strategy

## 1. Prinsip animasi

1. **Satu mekanisme:** seluruh animasi island & app memakai Compose animation API — tanpa View Animation, tanpa `ValueAnimator` terpisah, tanpa library animasi eksternal.
2. **Ukuran, bukan layer:** animasi ukuran/posisi/alpha/warna saja. Tidak ada blur, `RenderEffect`, shadow ber-blur, atau animasi `elevation`.
3. **Dibatalkan oleh lifecycle:** semua animasi berada di `LaunchedEffect`/`Animatable` dalam composable; saat view overlay dihapus atau layar ditinggalkan, scope dibatalkan otomatis.
4. **Ticker hanya saat terlihat:** progress musik, timer, equalizer, stopwatch berhenti saat mode tidak terlihat, layar mati, atau Game Mode Hide.
5. **Reduce Motion:** durasi 0 atau crossfade 80 ms; equalizer statis.

## 2. Spesifikasi animasi

| Animasi | Properti | Durasi (1×) | Easing / Spring | Catatan |
|---|---|---|---|---|
| Island Expansion | lebar, tinggi, radius, alpha konten | 300 ms | Emphasized `cubic-bezier(0.2, 0, 0, 1)` | `animateContentSize` + `AnimatedContent` untuk isi |
| Island Contraction | sama | 240 ms | FastOutSlowIn | Kebalikan arah, tanpa bounce |
| Notification Entrance | slide Y 16 dp + fade + scale 0.96→1 | 180 ms | FastOutSlowIn | `AnimatedContent` berdasarkan key notifikasi |
| Notification Exit | fade + slide Y −8 dp | 140 ms | FastOut | Saat di-update/dihapus |
| Mode Transition (Notif↔Musik↔Volume) | crossfade + tinggi | 200 ms | FastOutSlowIn | Hindari animasi simultan dua konten berat |
| Music Transition | crossfade artwork + slide judul | 200 ms | FastOutSlowIn | Artwork decode di background, fade-in |
| Volume Indicator | isi bar (width/segmen) | 80 ms per perubahan | LinearOutSlowIn | TTL 1,5 dtk; tidak beranimasi saat dragging slider |
| Quick Reply Expansion | tinggi + fade + fokus IME | 260 ms | Emphasized | Tunggu IME insets; jangan double-animate |
| Touch Feedback | translate (2,2) dp + shadow→0 | 100 ms | FastOut | Pressed state tombol island/app |
| State Transition (switch/chip) | warna + thumb posisi | 160 ms | FastOutSlowIn | |
| Game Mode Hide | fade 120 ms lalu hapus window | 120 ms | LinearOutSlowIn | Hindari animasi setelah hidden |
| Game Mode Restore | fade-in 160 ms | 160 ms | FastOutSlowIn | Window di-add sekali setelah debounce 700 ms |
| Timer/Stopwatch tick | teks bukan animasi | 1 dtk / 100 ms | — | Monospace mencegah lebar berubah |

## 3. Implementasi animasi island tanpa jank

**Risiko utama:** overlay window memakai `WRAP_CONTENT`; saat ukuran konten beranimasi, `WindowManager.updateViewLayout` dipanggil setiap frame layout pass. Di Redmi Note 9 (Helio G85, 60 Hz), relayout+resize Surface bisa memakan beberapa ms.

**Rencana A (default):** satu window `WRAP_CONTENT`; parent `Box` dengan `animateContentSize` dan `AnimatedContent`; target 60 fps. WindowManager dioptimalkan: tidak set `FLAG_LAYOUT_NO_LIMITS`, tidak `FLAG_DIM_BEHIND`, pixel format `TRANSLUCENT`, `gravity TOP|CENTER_HORIZONTAL`.

**Rencana B (fallback bila PoC menunjukkan jank > 5% dropped frames):**
- Ukuran window diubah **sekali** di awal transisi ke ukuran tujuan (snap resize), sedangkan konten di dalam beranimasi (scale/clip/fade) pada kanvas window yang sudah cukup besar.
- Atau: pisahkan dua window sementara (compact & expanded) dengan crossfade — hanya jika perlu; hindari karena z-order & opacity gabungan.
- Pilih berdasarkan hasil `Perfetto`/`gfxinfo` di perangkat, bukan asumsi.

**Aturan Compose:**
- State dibaca sedini mungkin (`collectAsStateWithLifecycle` di root overlay); composable anak menerima nilai immutable stabil (`@Immutable` model) agar skip recomposition.
- Hindari lambda baru di composable berat (`remember` callback).
- Gunakan `derivedStateOf` untuk nilai turunan (mis. persen progress) agar tidak memicu recomposition tiap tick.
- `key` pada `AnimatedContent`/`LazyColumn` untuk item notifikasi.
- Jangan memakai `Crossfade` untuk konten yang terus berubah tiap detik (progress) — hanya teks waktu yang diperbarui.

## 4. Anggaran performa (Redmi Note 9)

| Metrik | Target | Cara ukur |
|---|---|---|
| Frame rate animasi expand/collapse | ≥ 55 fps rata-rata, jank < 5% | `dumpsys gfxinfo` / Perfetto (Phase 0 & 7) |
| Waktu recompose mode notif baru | < 4 ms | Layout Inspector / macrobenchmark (opsional) |
| Memori RSS idle + compact | ≤ 120 MB | `adb shell dumpsys meminfo` |
| Memori saat musik dengan artwork | tambahan ≤ 25 MB | dumpsys meminfo |
| Cold start Dashboard | ≤ 1,5 dtk | `am start -W` |
| Waktu overlay tampil setelah start service | ≤ 500 ms | log timestamp debug |
| Baterai idle layar mati (game Hide) | ≤ 1%/jam | Battery Historian / uji 8 jam |
| Polling game (layar nyala) | query < 5 ms/poll, interval 2 dtk | trace + timing log debug |
| Ukuran APK release (arm64-v8a) | ≤ 15 MB | `apkanalyzer` |

Target angka adalah anggaran rekayasa, bukan janji; diukur di Phase 0/7 dan dicatat aktualnya.

## 5. Optimasi khusus Redmi Note 9 / MIUI 13

1. **ABI tunggal `arm64-v8a`** untuk build release perangkat target → `.so` Rust & JNA hanya satu; ukuran turun signifikan. Debug/emulator boleh multi-ABI.
2. **Hemat wake-up:** tidak ada `AlarmManager`, tidak ada `WakeLock`; polling game hanya saat `screenInteractive`; gunakan `Handler`/coroutine delay yang dibatalkan saat layar mati.
3. **Pause total saat layar mati:** hentikan ticker progress/timer UI & polling game; interval musik yang sedang playing boleh berhenti karena UI tidak terlihat; saat layar nyala, resync state musik via `MediaController.getPlaybackState` dan volume via `getStreamVolume`.
4. **Hindari foreground service work tiap frame:** tidak ada loop `while(true)`; semua berbasis event/coroutine delay.
5. **Sensor:** tidak memakai `OrientationEventListener` (akselerometer) — pakai `DisplayManager` untuk rotasi.
6. **Rendering:** tanpa blur/shadow GPU; hard shadow digambar sebagai shape offset; tidak memakai `elevation`; hindari `Modifier.shadow` (RenderNode shadow dengan blur).
7. **Notifikasi beruntun:** coalesce event 150 ms di parser; batch update repo; satukan emit StateFlow.
8. **Artwork:** decode & downscale (`BitmapFactory.Options.inSampleSize` atau `Bitmap.createScaledBitmap`) ke maks 160×160 dp px, recycle bitmap lama saat ganti, LRU 5.
9. **Ikon app:** cache `Drawable` LRU 20; jangan decode ulang tiap notifikasi.
10. **Logging:** tidak ada `Log.d` isi pesan; debug log hanya di build debug dan di-gate flag.
11. **R8/Resource shrink** di release; hapus resource debug.
12. **Doze/App Standby:** tidak melawan Doze; fitur yang butuh real-time (notifikasi, game) bergantung pada FGS & setting MIUI. Jangan gunakan `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (kebijakan Play); arahkan pengguna ke setelan MIUI.
13. **Startup:** `IcanIslandApp` hanya membuat `AppGraph` ringan; Rust dimuat lazy; DataStore dibaca async; tidak ada inisialisasi berat di main thread.
14. **Battery profiling checklist:** uji 8 jam dengan screen off, screen on idle, game 30 menit (Hide), musik 30 menit; catat `dumpsys batterystats` sebelum/sesudah; bandingkan.

## 6. Strategi mitigasi bila target tidak tercapai

| Gejala | Kemungkinan penyebab | Tindakan |
|---|---|---|
| Animasi expand patah-patah | Relayout window tiap frame | Terapkan Rencana B (snap resize + animasi konten) |
| GC pause saat notif masuk | Alokasi string/bitmap di main | Parsing offload ke `Dispatchers.Default`; reuse buffer |
| Memori naik terus | Artwork/icon cache tanpa batas | Batasi LRU; recycle; uji kebocoran dengan LeakCanary hanya build debug |
| Baterai boros saat idle | Polling tidak berhenti saat layar mati | Verifikasi register/unregister screen receiver; matikan dengan `screenInteractive` |
| Overlay hilang sendiri | MIUI membunuh proses | Panduan MIUI + `START_STICKY`; tampilkan peringatan status di Dashboard |
| Service restart loop | Crash di `onStartCommand` | Bungkus dengan try/catch; startForeground segera; log debug |
