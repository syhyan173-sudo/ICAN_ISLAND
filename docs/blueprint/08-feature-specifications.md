# 08 — Feature Technical Specifications

Format setiap fitur: Purpose · Responsibility · Dependencies · Input · Output · Internal Mechanism · Execution Flow · Permission · State Management · Error Handling · Lifecycle · Performance · Limitations · Testing.

---

## A. Dynamic Island Engine

| Bagian | Spesifikasi |
|---|---|
| **Purpose** | Menampilkan satu floating island interaktif yang menjadi wajah semua aktivitas. |
| **Responsibility** | `IslandOverlayService` (lifecycle FGS), `OverlayWindowController` (window), `IslandOverlayHost` + presentasi mode (Compose), `IslandStateStore`/`IslandReducer` (state), `IslandModeResolver` (arbitrase). |
| **Dependencies** | `WindowManager`, `IslandStateStore`, `OverlayLifecycleOwner`, `PermissionManager`, `AppGraph`; efek samping: IME (`InputMethodManager`) untuk Quick Reply. |
| **Input** | `IslandEvent` dari semua collector/manager; aksi pengguna (tap, tutup, back, teks); perubahan setting (`islandEnabled`, posisi, style, animasi); event layar on/off; perubahan foreground. |
| **Output** | Window overlay terlihat/tersembunyi; presentasi mode aktif; side effect (show IME, removeView, launch app); status service ke Dashboard. |
| **Permission** | `SYSTEM_ALERT_WINDOW` (wajib). |
| **State Management** | `IslandUiState` di `StateFlow`; `OverlayWindowController` menyimpan `view: View?`, `isAdded`, `desiredVisible` di main thread. Tidak ada state visual di Composable. |
| **Lifecycle** | Service dibuat dari aksi pengguna / BootReceiver; `onCreate` → buat channel & `startForeground` ≤ 5 dtk; `onStartCommand` → `START_STICKY`; `onDestroy` → `removeView`, unregister semua listener, batalkan coroutine. Compose lifecycle dibuat saat attach, di-destroy saat detach. |
| **Performance** | Satu window `WRAP_CONTENT`; animasi tanpa blur; ticker hanya saat terlihat; `setVisible(false)` melepas view. |
| **Limitations** | Overlay bisa dimatikan sistem; IME di overlay bergantung ROM (fallback Activity); tidak bisa menutupi status bar/SystemUI; z-order terhadap overlay lain ditentukan sistem. |
| **Testing** | Unit test reducer untuk semua transisi mode & prioritas; unit test TTL; UI test presentasi dengan state fixture; instrumented test add/remove window & visibility; PoC IME & jank. |

**Internal mechanism — keputusan mode (pseudocode):**

```text
input: candidates[{kind, priority, ttlMs, sticky, createdAt}], now, gameHidden, overlayVisible
1. buang kandidat kedaluwarsa (now - createdAt > ttlMs dan bukan sticky)
2. jika gameHidden → HIDDEN
3. pilih kandidat dengan prioritas tertinggi; seri → createdAt terbaru; masih seri → urutan tetap (QuickReply > Expanded > Volume > System > Notification > Music > Compact)
4. mode = kandidat.kind atau COMPACT (jika overlayVisible)
```

**Execution flow (start):**
1. User tap "Aktifkan Island" → cek izin overlay; jika belum → buka Settings, berhenti.
2. `startForegroundService(Intent(ctx, IslandOverlayService::class.java))`.
3. Service `startForeground` (channel `island_service`, importance LOW, ongoing, small icon).
4. Pastikan NLS enabled (banner jika belum); sambungkan collector ringan (battery, audio device, screen receiver).
5. `OverlayWindowController.ensureAdded()` → tampilkan Compact.
6. Dashboard mengamati `IslandUiState.serviceRunning`.

**Stop:** user tap "Hentikan" → `stopService`; service hapus view, unregister, `stopForeground(STOP_FOREGROUND_REMOVE)`; NLS tetap sistem-bound (tidak dihentikan paksa; tidak berbuat apa-apa bila service mati).

---

## B. Universal Notification System

| Bagian | Spesifikasi |
|---|---|
| **Purpose** | Menerima, memfilter, mengekstrak, mengelompokkan, dan menampilkan notifikasi aplikasi komunikasi secara real-time. |
| **Responsibility** | `IslandNotificationListenerService` (penerima callback sistem), `NotificationParser` (SBN → `RawNotification`), `NotificationCondenser` (Rust via bridge, fallback Kotlin), `NotificationIconCache`, `NotificationRepository`. |
| **Dependencies** | Notification Access; `PackageManager`; `NotificationRepository`; `IslandStateStore`; RustCore `condense_notification`. |
| **Input** | `StatusBarNotification` dari `onNotificationPosted`, key dari `onNotificationRemoved`, `getActiveNotifications()` saat connect/rebind, `AppSettings.monitoredPackages`, `hidePreview`, `hideSensitive`. |
| **Output** | `NotificationView` (view model UI) di repo; `IslandEvent.NotificationPosted/Removed`; icon cache. |
| **Permission** | Notification Access (`BIND_NOTIFICATION_LISTENER_SERVICE` di manifest; diaktifkan pengguna di Settings). Tidak ada `uses-permission` runtime. |
| **State Management** | Repo in-memory: `LinkedHashMap<String, NotificationView>` maks 20 (LRU); `groupIndex: Map<groupKey, Set<key>>`; `seenPackages` (untuk daftar app di Settings, in-memory + disimpan sebagai string set? **tidak** — nama paket bukan sensitif, boleh disimpan di DataStore untuk kenyamanan; default: tidak disimpan, cukup ditampilkan dari notifikasi aktif + 7 default). |
| **Lifecycle** | Sistem bind NLS saat access aktif; `onListenerConnected`: `requestRebind` bila perlu, `getActiveNotifications()` → replay ke parser; `onListenerDisconnected`: bersihkan callback media, tapi jangan hapus notifikasi repo kecuali diminta. Repo dibersihkan saat service overlay destroy? Notifikasi tetap valid sistem; bersihkan saat proses mati. |
| **Error Handling** | Exception parsing ditangkap per notifikasi → item fallback "Notifikasi baru dari <app>"; icon gagal → ikon placeholder; `getActiveNotifications` gagal → log debug, lanjut. |
| **Performance** | Filter paket sebelum parsing; coalesce event 150 ms; parsing berat off-main; ikon cache; tidak ada polling; truncate terjadi di Rust (aman UTF-8). |
| **Limitations** | Hanya notifikasi yang diposting ke sistem; `customRemoteViews` bisa tanpa teks di extras; notifikasi yang sudah dihapus sebelum listener aktif tidak bisa dibaca; konten bisa diredaksi saat layar terkunci untuk `VISIBILITY_SECRET`; notifikasi ongoing sistem diabaikan. |
| **Testing** | Unit test parser dengan fixture SBN-like DTO (title/text/bigText/messages/actions/group/sensitive); unit test kondensasi Rust (dedup, merge grup, UTF-8 aman, batas panjang); test repositori (update/remove/promote group); PoC di app nyata. |

**Internal mechanism — ekstraksi:**
- `extras = notification.extras`.
- Jika `extras.getParcelableArrayList(Notification.EXTRA_MESSAGES)` (API 24+, `MessagingStyle`): mapping `MessagingStyle.Message` → `RawMessage(sender, text, timestamp)` untuk `messages`; judul = `EXTRA_TITLE` (nama percakapan).
- Fallback: title = `EXTRA_TITLE` atau `EXTRA_CONVERSATION_TITLE`, body = `EXTRA_BIG_TEXT` ?: `EXTRA_TEXT`.
- `appLabel` = `PackageManager.getApplicationLabel(applicationInfo)`.
- `isSensitive = (notification.visibility == Notification.VISIBILITY_SECRET)`.
- `canReply` dihitung di Quick Reply domain (tidak di sini).
- Filter: paket sendiri, flag `FLAG_FOREGROUND_SERVICE`, `isOngoing` dari `android`/`com.android.systemui` diabaikan; hanya paket di `monitoredPackages`.

**Filter & pengelompokan:**
- Notifikasi dengan key sama → replace (update).
- `groupKey` sama dan bukan summary → tampilkan sebagai ringkasan grup di mode Notification (chip "+N"), aksi reply diambil dari child terbaru yang punya `RemoteInput`.
- Saat child dihapus dan masih ada sibling → tampilkan sibling terbaru; jika tidak ada → hapus dari repo.

---

## C. Universal Quick Reply

| Bagian | Spesifikasi |
|---|---|
| **Purpose** | Membalas pesan langsung dari island tanpa membuka aplikasi sumber, bila aplikasi menyediakan `RemoteInput`. |
| **Responsibility** | `QuickReplyValidator` (domain), `QuickReplyManager` (kirim & status), `QuickReplyIsland` (UI input), `NotificationRepository` (validasi target), `IslandOverlayHost` (fokus/IME). |
| **Dependencies** | `Notification.Action`, `RemoteInput`, `PendingIntent` dari notifikasi sumber; `NotificationParser`; `InputMethodManager`; fallback `QuickReplyActivity` / launch intent. |
| **Input** | `key` notifikasi, teks balasan (1–4000 karakter), aksi pengguna (kirim/batal/tempel/buka app). |
| **Output** | `QuickReplyState`: `Editing`, `Sending`, `Delivered(appLabel)`, `Failed(reason)`, `Expired(fallback)`, `Cancelled`; panggilan `actionIntent.send(context, 0, resultIntent)`. |
| **Permission** | Cukup Notification Access (tidak ada permission tambahan). |
| **State Management** | `QuickReplyState` di `IslandUiState`; teks hanya di memori ViewModel/Composable, tidak pernah disimpan; status hasil ditampilkan 1,2 dtk lalu collapse. |
| **Lifecycle** | Dibuka dari Notification Mode; ditutup saat kirim sukses/timeout/batal/notifikasi hilang/mode Hide dipaksa; IME disembunyikan saat tutup; coroutine timeout dibatalkan. |
| **Error Handling** | `CanceledException`, `SecurityException`, `IllegalArgumentException` → `Failed` + tombol buka app; notifikasi hilang sebelum kirim → `Expired`; tidak ada `RemoteInput` → tombol Reply tidak ditampilkan (UI memilih "Buka"). IME gagal muncul dalam 500 ms → fallback Activity. |
| **Internal Mechanism** | Lihat urutan di [04 §8.2](04-system-architecture.md). Validasi target: key ada di repo; notifikasi masih aktif (opsional cek `getActiveNotifications` saat ragu); action masih sama (signature action: judul + key remote input + hashCode PendingIntent tidak bisa diakses → gunakan key notif + index aksi + judul). Ambil `remoteInputs.filter { it.allowFreeFormInput }`; pilih aksi pertama yang `actionIntent != null`. |
| **Performance** | Operasi < 1 ms; tidak ada I/O; teks input tidak memicu recomposition seluruh overlay (state lokal field). |
| **Limitations** | Hanya app dengan `RemoteInput` + `PendingIntent` mutable; tidak ada konfirmasi pengiriman; notifikasi grup/summary bisa tanpa aksi; beberapa app mengabaikan input dari NLS meski API valid; IME pada overlay perlu PoC. |
| **Testing** | Unit test validator (berbagai kombinasi action); unit test manager dengan fake `ReplyGateway` (sukses, exception, expired); UI test state input; instrumented/PoC: kirim balasan nyata di WhatsApp/Telegram/Google Messages dan verifikasi di app tujuan; catat matriks hasil. |

**Copy status (dibakukan):**
- Mengirim: "Mengirim…"
- Sukses: "Diteruskan ke <app>" (bukan "Terkirim")
- Gagal: "Gagal diteruskan. Coba buka aplikasi."
- Kedaluwarsa: "Notifikasi sudah tidak berlaku."
- Fallback: "Aplikasi ini tidak menyediakan balasan cepat."

---

## D. Music Player Integration

| Bagian | Spesifikasi |
|---|---|
| **Purpose** | Mendeteksi dan mengontrol pemutar media eksternal dari island. |
| **Responsibility** | `MediaSessionAdapter` (akses `MediaSessionManager`), `MediaRepository` (state), `MusicIsland` (UI). |
| **Dependencies** | NLS enabled (syarat `getActiveSessions`), `MediaController`, `MediaMetadata`, `PlaybackState`; `NotificationListenerService` ComponentName. |
| **Input** | Callback `MediaController.Callback` (`onMetadataChanged`, `onPlaybackStateChanged`, `onSessionDestroyed`), perubahan notifikasi media sebagai trigger refresh, aksi pengguna (play/pause/next/prev). |
| **Output** | `MediaView(appLabel, title, artist, album, artwork, isPlaying, state, positionMs, durationMs, packageName, lastUpdateElapsedRealtime, speed)`; panggilan `transportControls`. |
| **Permission** | Tidak ada tambahan; memakai status NLS. |
| **State Management** | `MediaRepository.media: StateFlow<MediaView?>`; sesi terpilih disimpan bersama `MediaController`; artwork cache LRU 5. |
| **Lifecycle** | Refresh daftar sesi saat `onListenerConnected` & saat notifikasi paket media berubah; register callback pada controller terpilih; unregister di sesi hilang / NLS disconnect / service destroy; callback di main thread dirapikan ke Store; ticker progress hanya di UI saat terlihat. |
| **Error Handling** | `SecurityException` (NLS belum enabled) → media null tanpa crash; metadata null → placeholder; artwork null → placeholder; controller `transportControls` exception → abaikan + log debug; bitmap terlalu besar → downscale. |
| **Performance** | Tidak polling sesi; callback event-driven; progress tick 1 Hz hanya saat mode Musik terlihat & playing; artwork downscale ≤ 160 px; lepas bitmap lama. |
| **Limitations** | Butuh NLS; pemutar yang tidak memakai MediaSession tidak terdeteksi; sesi video/browser bisa muncul (filter: utamakan yang `metadata.title` tidak kosong dan state playing/paused); tidak ada kontrol seek di rilis awal; artwork URI/content bisa gagal dibaca → fallback. |
| **Testing** | Unit test pemilihan sesi (playing > paused > buffering, urut sistem, skip paket sendiri); unit test interpolasi progress; UI test state media; PoC dengan YouTube Music/Spotify/player lokal. |

**Pemilihan sesi:**
```text
controllers = mediaSessionManager.getActiveSessions(ComponentName(ctx, IslandNotificationListenerService::class.java))
filter: packageName != ctx.packageName
rank: state == PLAYING (0) < BUFFERING (1) < PAUSED (2) < other (3), tie: index asli dari sistem (lebih kecil menang)
pilih rank terbaik yang metadata/title tidak kosong; jika semua kosong → null
```

**Progress:**
```text
if state == PLAYING && speed > 0:
  pos = min(duration, state.position + (elapsedRealtime() - state.lastPositionUpdateTime) * speed)
else pos = state.position
```
Tampilkan counter `elapsed/total`; progress bar lebar relatif.

---

## E. Volume Control

| Bagian | Spesifikasi |
|---|---|
| **Purpose** | Menampilkan level volume secara real-time dan mengubahnya dari island. |
| **Responsibility** | `VolumeManager` (kontrol via `AudioManager`), `VolumeChangeObserver` (ContentObserver), `VolumeRepository`, `VolumeIsland`. |
| **Dependencies** | `AudioManager` (`STREAM_MUSIC` default), `Settings.System` ContentObserver, `IslandStateStore`. |
| **Input** | Perubahan volume sistem/tombol fisik (observer), aksi pengguna (slider/±/mute), setting pilihan stream (rilis awal: music saja). |
| **Output** | `VolumeView(stream, index, min, max, percent, isMuted, isFixed)`; panggilan `adjustStreamVolume`/`setStreamVolume`. |
| **Permission** | Tidak ada. |
| **State Management** | `VolumeRepository` menyimpan `VolumeView` terakhir; setiap perubahan → `IslandEvent.VolumeChanged` + TTL 1,5 dtk (auto-hide efek di reducer). |
| **Lifecycle** | Observer didaftarkan saat service overlay aktif; dilepas saat destroy. Observer bisa pause saat layar mati (volume tidak relevan) dan re-sync saat `ACTION_SCREEN_ON`. |
| **Error Handling** | `SecurityException`/`IllegalArgumentException` (DND, stream tidak valid) → abaikan aksi, tampilkan state tetap; `isVolumeFixed` → UI disabled; observer tidak menerima perubahan → fallback poll 500 ms hanya saat mode Volume/Expanded terbuka. |
| **Performance** | Event-driven; tidak ada polling default; vibrasi tidak dipakai. |
| **Limitations** | Tidak bisa mencegat tombol volume fisik atau menyembunyikan panel volume MIUI; `ContentObserver` atas kunci setting internal bersifat best-effort (PoC); persentase berbasis index stream (bukan dB). |
| **Testing** | Unit test perhitungan persen/step; UI test slider; unit test manager dengan fake `AudioGateway`; PoC: deteksi perubahan dari tombol fisik di MIUI 13, perubahan via island, perilaku DND. |

**Detail:** `min = getStreamMinVolume(STREAM_MUSIC)` (API 28+), `max = getStreamMaxVolume`, `percent = if (max>min) round((index-min)*100f/(max-min)) else 0`. Tombol +: `adjustStreamVolume(STREAM_MUSIC, ADJUST_RAISE, 0)`; −: `ADJUST_LOWER`; mute toggle: `ADJUST_MUTE`/`ADJUST_UNMUTE` (jika `isStreamMute` tersedia API 23+). Slider drag → `setStreamVolume(STREAM_MUSIC, index, 0)`.

---

## F. System Status Monitoring

| Bagian | Spesifikasi |
|---|---|
| **Purpose** | Menampilkan status perangkat dan event sistem yang relevan melalui island. |
| **Responsibility** | `SystemStatusCollector` (battery, connectivity, Bluetooth, audio devices, call mode, display rotation), `TimerManager` (timer/stopwatch), `SystemStatusRepository`, `SystemEventIsland`. |
| **Dependencies** | Broadcast battery/headset, `ConnectivityManager`, `BluetoothManager` (opsional), `AudioManager` (`registerAudioDeviceCallback`, `addOnModeChangedListener`), `DisplayManager`, NLS untuk download progress. |
| **Input** | Event sistem (battery, network, device, mode, rotation, notif progress), aksi timer. |
| **Output** | `SystemEventView` (transien), `SystemStatusSnapshot` (kondisi terkini), `TimerView`. |
| **Permission** | Tanpa permission untuk battery, Wi-Fi status, headphone, call mode, rotation; `BLUETOOTH_CONNECT` opsional untuk nama perangkat; `VIBRATE` opsional (normal) untuk timer selesai jika diinginkan. |
| **State Management** | Snapshot disimpan di repo; event transien punya TTL 2–3 dtk di reducer; timer state (idle/running/paused/finished; startElapsed; accumulated) di `TimerManager`, in-memory (tidak bertahan setelah proses mati). |
| **Lifecycle** | Collector didaftarkan saat overlay service aktif, dilepas saat destroy; timer berjalan hanya selama service aktif; ticker UI hanya saat mode Status terlihat. |
| **Error Handling** | Broadcast tanpa extra → abaikan; `SecurityException` Bluetooth → status "Tidak diketahui" + link izin; `registerDefaultNetworkCallback` duplicate → pastikan unregister; `addOnModeChangedListener` tidak tersedia (API < 31) → guard versi (target 31 jadi aman). |
| **Performance** | Semua event-driven; tidak ada sensor; collector ringan; event transien di-coalesce; timer ticker 1 dtk (tampilan) / stopwatch 100 ms hanya saat terlihat. |
| **Limitations** | Clipboard tidak dapat dipantau di background (hanya tempel manual saat input fokus); download hanya dari notifikasi yang menyertakan progress; incoming call hanya indikator mode, bukan nomor; SSD/band Wi-Fi tidak ditampilkan tanpa lokasi; rotasi 180° mungkin tidak terdeteksi; timer hilang bila service dibunuh. |
| **Testing** | Unit test mapping event → view; unit test timer (mulai/jeda/reset/selesai, elapsedRealtime monotonic); UI test mode status; PoC perangkat: charging, headphone plug/unplug, Wi-Fi on/off, telepon masuk, rotasi, unduhan browser. |

**Tabel penanganan event:**

| Event | Sumber | View |
|---|---|---|
| Baterai berubah/charging | `ACTION_BATTERY_CHANGED` | Update snapshot; event transient saat status plug/unplug berubah |
| Wi-Fi/seluler berubah | `NetworkCallback` | Update snapshot; event transient saat transport utama berubah |
| Headphone terhubung/lepas | `AudioDeviceCallback` | Event transient "Headphone terhubung/terputus" |
| Bluetooth on/off | `ACTION_STATE_CHANGED` (butuh izin untuk detail) | Update snapshot; event bila berubah |
| Panggilan aktif | `AudioManager.OnModeChangedListener` | Snapshot `callMode`; event "Panggilan aktif" saat masuk IN_CALL |
| Rotasi | `DisplayManager.DisplayListener` | Event transient dengan orientasi baru |
| Progress download | Notifikasi (NLS) dengan `EXTRA_PROGRESS` | Update event (throttle 500 ms) |
| Timer selesai | `TimerManager` | Event "Timer selesai" + ticker berhenti |

---

## G. Smart Game Mode

| Bagian | Spesifikasi |
|---|---|
| **Purpose** | Menyembunyikan island otomatis saat bermain game dan mengembalikannya saat keluar, dengan mode Hide/Always/Manual dan daftar game yang bisa dikelola. |
| **Responsibility** | `ForegroundAppTracker` (polling UsageStats), `GameModePolicy` (Rust, debounce & keputusan), `GameAppsRepository` (daftar & setting mode), `GameModeManager` (orkestrasi + efek ke Store), `BootReceiver`. |
| **Dependencies** | `UsageStatsManager` + Usage Access; `PackageManager` (daftar app launcher); `IslandStateStore`; `OverlayWindowController` (via state); DataStore. |
| **Input** | Event foreground dari polling, daftar game, mode, `screenInteractive`, `overlayVisible`, aksi pengguna (pilih mode, tambah/hapus game, toggle manual). |
| **Output** | `ForegroundChanged(pkg)`, `GamePolicyDecision { hideIsland, shouldPoll, nextState }` → reducer mengubah `overlayVisible` & `mode`; event diagnostik status game terkini (untuk layar Game Mode). |
| **Permission** | `PACKAGE_USAGE_STATS` (special app access, Usage Access), `RECEIVE_BOOT_COMPLETED` untuk autostart. |
| **State Management** | `GameAppsRepository`: `mode` (HIDE_AUTO default), `gamePackages: Set<String>` di DataStore; `lastForegroundPkg` di memori; state machine debounce di Rust (stateless call dengan field `candidatePkg`, `candidateSinceMs`, `lastDecision`). |
| **Lifecycle** | Tracker hanya berjalan saat `IslandOverlayService` aktif **dan** `screenInteractive` **dan** mode `HIDE_AUTO`/`MANUAL`; berhenti saat `ALWAYS_SHOW`; register `SCREEN_ON/OFF` receiver; dibatalkan saat service destroy. |
| **Error Handling** | Usage Access belum diberikan → `hasUsageAccess=false`, tracker tidak jalan, UI menampilkan permintaan izin (bukan crash); `queryEvents` null/exception → pertahankan foreground terakhir; daftar game kosong → tidak ada yang disembunyikan; package game di-uninstall → diabaikan saat evaluasi (opsional bersihkan saat buka setting). |
| **Performance** | Polling 2000 ms hanya layar nyala; query incremental; berhenti di mode Always; tanpa AccessibilityService; efek Hide menghentikan semua ticker UI. |
| **Limitations** | Bukan real-time instan (deteksi hingga ~2 dtk + debounce 700 ms); event UsageStats dapat terlewat/terlambat di MIUI; game cloud/launcher/emulator mungkin bukan package game; split-screen memakai foreground terakhir; aplikasi yang tidak ada di daftar tidak terdeteksi; MIUI dapat mematikan service (butuh setelan pengguna). |
| **Testing** | Rust unit/proptest: hide saat game, restore setelah stabil 700 ms, tidak flicker saat game→game, screen off → tidak hide/restore salah; unit test repo; UI test daftar game; PoC game nyata di MIUI 13 + uji 8 jam service bertahan. |

**State machine (Rust, konseptual):**

```text
evaluate_game_mode(input: {
  foregroundPkg: Option<String>,         // hasil poll (None = tidak ada event baru)
  screenOn: bool,
  mode: HideAuto | AlwaysShow | Manual,
  gamePackages: Set<String>,
  manualVisible: bool,
  candidatePkg: Option<String>,
  candidateSinceMs: u64,                 // 0 jika tidak ada kandidat
  nowMs: u64,
  currentlyHiddenByGame: bool
}) -> {
  hideIsland: bool,
  shouldPoll: bool,
  candidatePkg: Option<String>,
  candidateSinceMs: u64,
  currentlyHiddenByGame: bool
}
```

Aturan:
1. Jika `!screenOn`: jangan ubah visibilitas karena game; `shouldPoll=false`; kembalikan state hidden apa adanya? **Keputusan:** saat layar mati, status game dibekukan (window tidak terlihat anyway); saat layar nyala, evaluasi ulang.
2. `AlwaysShow` / `Manual`: `hideIsland = false`, `shouldPoll = false` (untuk Always; Manual bisa false), `currentlyHiddenByGame=false`.
3. `HideAuto`: `shouldPoll=true`. `isGame = foregroundPkg in gamePackages`.
   - Jika `isGame`: kandidat = foregroundPkg; jika kandidat stabil (atau sama dengan `currentlyHiddenByGame`), `hideIsland = true`, `currentlyHiddenByGame = true`.
   - Jika bukan game dan ada kandidat non-game: mulai `candidateSinceMs = nowMs`; jika `nowMs - candidateSinceMs >= 700`, `hideIsland = false`, `currentlyHiddenByGame = false`.
   - Jika `foregroundPkg == null` (tidak ada event baru): pertahankan keputusan sebelumnya; `shouldPoll` tetap true.
4. Efek `hideIsland=true` → reducer: `overlayVisible = if (islandEnabled) !hideIsland else false`; `mode` disimpan; Quick Reply aktif dibatalkan sebelum hide.

**Daftar aplikasi (tambah manual):** query `Intent(ACTION_MAIN).addCategory(CATEGORY_LAUNCHER)` via `PackageManager.queryIntentActivities` dengan `<queries>` di manifest (tanpa `QUERY_ALL_PACKAGES`); tampilkan nama + ikon; badge "Game" bila `applicationInfo.category == CATEGORY_GAME`; pengguna memilih → tambah package ke set.
