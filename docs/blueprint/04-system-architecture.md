# 04 — System Architecture

## 1. Prinsip arsitektur

1. **Satu proses, satu sumber kebenaran.** Semua service berjalan di proses default aplikasi (tidak ada `android:process`), berbagi `AppGraph` dan `IslandStateStore`.
2. **Unidirectional Data Flow.** Sumber Android → adapter → event → reducer → `StateFlow<IslandUiState>` → UI. UI hanya mengirim *intent/aksi* ke ViewModel/Manager, tidak pernah memanggil Android API langsung.
3. **Package-by-feature, layer-by-layer di dalam fitur.** Satu modul Gradle `:app`; batas modul ditegakkan lewat package & aturan dependency, bukan Gradle module.
4. **Service adalah adapter tipis.** `IslandOverlayService` dan `IslandNotificationListenerService` tidak mengandung logika bisnis; mereka menerjemahkan callback Android menjadi event / memanggil manager.
5. **Rust hanya logika murni.** Tanpa state global, tanpa Android API, tanpa I/O.
6. **Tanpa database, tanpa jaringan.** Setting di DataStore; data notifikasi in-memory.
7. **Overlay = fungsi dari state.** Tidak ada state tampilan yang disimpan di dalam Composable; `OverlayWindowController` hanya mengurus window & lifecycle, isi mengikuti state.

## 2. Layer & tanggung jawab

| Layer | Paket | Tanggung jawab | Tidak boleh |
|---|---|---|---|
| **UI** | `ui.*`, `feature.overlay.*Presentation` | Render state, kirim aksi pengguna, animasi | Akses Android API/service langsung; business logic |
| **ViewModel** | `ui.*.ViewModel` | Orkestrasi state layar Activity + aksi pengguna | Menyimpan state domain jangka panjang |
| **Domain / Use Case** | `core.domain` | Reducer murni, resolusi prioritas, validasi Quick Reply, pemetaan model | Referensi `Context`/Android View |
| **Repository** | `data.*Repository` | Menyimpan/menyediakan state per domain; operasi baca/tulis setting | UI/Compose; memegang `View` |
| **Manager** | `feature.*Manager`, `feature.permissions` | Orkestrasi lintas sumber (window, quick reply, game mode, media, volume) | Render UI |
| **Service** | `feature.overlay.IslandOverlayService`, `feature.notification.IslandNotificationListenerService`, `feature.gamemode.BootReceiver` | Titik masuk sistem Android; mengelola lifecycle FGS/NLS | Logika parsing/priority sendiri |
| **Data Source / Adapter** | `data.source.*`, `feature.media.MediaSessionAdapter`, `feature.volume.VolumeChangeObserver`, `data.rust.RustBridge` | Membungkus Android API & Rust menjadi interface yang bisa di-fake | Menyimpan state domain |
| **Shared Models** | `core.model` | Data class immutable untuk state, event, konfigurasi | Bergantung pada Android/Compose/Rust generated types |
| **Configuration / DI** | `AppConfig`, `AppGraph`, `IcanIslandApp` | Konstruksi dependensi manual, konstanta, feature flag | Berisi logika bisnis |
| **Rust Core** | `rust/island-core` | 3 fungsi murni (kondensasi, arbitrase mode, kebijakan game) | Android API, I/O, state global |

## 3. Diagram komponen

```mermaid
flowchart TB
    subgraph AndroidSystem["Android 12 / MIUI 13"]
        NLSys["NotificationManagerService"]
        AMS["ActivityManager / UsageStats"]
        Audio["AudioManager / MediaSession"]
        Conn["Connectivity / Battery / Display"]
        WM["WindowManager"]
        IME["Input Method (IMS)"]
    end

    subgraph App[":app (single process)"]
        Activity["MainActivity + Compose Screens"]
        VM["ViewModels"]
        Store["IslandStateStore<br/>StateFlow&lt;IslandUiState&gt;"]
        Domain["Domain<br/>reducers & policies"]
        Repos["Repositories<br/>settings / notification / media / system / game"]
        Mgr["Managers<br/>OverlayWindow / QuickReply / GameMode / Volume / Media"]
        SvcFGS["IslandOverlayService<br/>Foreground Service"]
        SvcNLS["IslandNotificationListenerService"]
        Boot["BootReceiver"]
        Adapters["Data Source Adapters"]
        Bridge["RustBridge (UniFFI)"]
        Graph["AppGraph (manual DI)"]
    end

    subgraph Rust["rust/island-core"]
        Core["condense_notification<br/>resolve_active_mode<br/>evaluate_game_mode"]
    end

    NLSys --> SvcNLS
    AMS --> Adapters
    Audio --> Adapters
    Conn --> Adapters
    SvcNLS --> Adapters
    SvcNLS --> Mgr
    Activity --> VM --> Store
    Activity --> Mgr
    Mgr --> Store
    Mgr --> WM
    WM --> IME
    Mgr --> SvcFGS
    Boot --> SvcFGS
    Adapters --> Repos --> Store
    Domain --> Store
    Mgr --> Domain
    Store --> Adapters
    Domain --> Bridge --> Core
    Graph -.-> Activity
    Graph -.-> SvcFGS
    Graph -.-> SvcNLS
```

## 4. Feature boundaries & kepemilikan data

| Domain | Pemilik state | Model utama | Sumber |
|---|---|---|---|
| Notifikasi | `NotificationRepository` | `NotificationView`, `QuickReplyTarget` | NLS |
| Quick Reply | `QuickReplyManager` (state in-flight) + Store | `QuickReplyState` | UI + notification action |
| Media | `MediaRepository` | `MediaView` | MediaSessionManager + controller callbacks |
| Volume | `VolumeRepository` | `VolumeView` | AudioManager + ContentObserver |
| System status | `SystemStatusRepository` | `SystemStatus`, `SystemEventView` | Broadcast, AudioDeviceCallback, ConnectivityManager, DisplayManager |
| Game Mode | `GameAppsRepository` + `GameModeController` | `GamePolicyState` | UsageStatsManager + DataStore |
| Settings | `SettingsRepository` (DataStore) | `AppSettings` | UI |
| Island UI | `IslandStateStore` | `IslandUiState` | Semua domain via event |
| Timer/Stopwatch | `TimerRepository` | `TimerState` | UI + ticker |

**Kepemilikan data:** setiap repository satu-satunya pemilik state domainnya; komponen lain hanya membaca lewat event/snapshot yang diproyeksikan ke `IslandUiState` (atau lewat interface read-only).

## 5. Event & state management

### 5.1 Shared models (contoh kontrak)

```kotlin
// core.model
enum class IslandMode { COMPACT, EXPANDED, NOTIFICATION, QUICK_REPLY, MUSIC, VOLUME, SYSTEM_EVENT, HIDDEN }

data class NotificationView(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,          // pengirim / judul
    val messages: List<MessageLine>,
    val timestamp: Long,
    val count: Int,
    val isSensitive: Boolean,
    val canReply: Boolean,
    val contentAction: NotificationActionView?,   // buka app
)

data class IslandUiState(
    val islandEnabled: Boolean = false,
    val overlayVisible: Boolean = false,           // hasil Game Mode + enabled
    val mode: IslandMode = IslandMode.HIDDEN,
    val expanded: Boolean = false,
    val activeNotification: NotificationView? = null,
    val pendingCount: Int = 0,
    val quickReply: QuickReplyState? = null,
    val media: MediaView? = null,
    val volume: VolumeView? = null,
    val systemEvent: SystemEventView? = null,
    val game: GamePolicyState = GamePolicyState.idle(),
    val settings: AppSettings = AppSettings.defaults(),
)

sealed interface IslandEvent {
    data class NotificationPosted(val raw: RawNotification) : IslandEvent
    data class NotificationRemoved(val key: String) : IslandEvent
    data class MediaChanged(val media: MediaView?) : IslandEvent
    data class VolumeChanged(val stream: Int, val index: Int, val max: Int) : IslandEvent
    data class SystemEvent(val event: SystemEventView) : IslandEvent
    data class ForegroundChanged(val packageName: String?) : IslandEvent
    data class ScreenInteractiveChanged(val on: Boolean) : IslandEvent
    data class UserAction(val action: IslandAction) : IslandEvent
    data class SettingsChanged(val settings: AppSettings) : IslandEvent
}
```

### 5.2 Aliran state

1. Adapter/service membuat `IslandEvent`.
2. `IslandStateStore.onEvent(event)` menjalankan reducer (fungsi murni). Untuk keputusan mode, reducer memanggil `IslandModeResolver` → `RustBridge.resolveActiveMode(...)` (atau fallback Kotlin).
3. Store memperbarui `MutableStateFlow<IslandUiState>` di `Dispatchers.Main.immediate` (collector UI aman); pemrosesan berat (kondensasi) sebelumnya di `Dispatchers.Default`.
4. UI (`IslandScreen`, Dashboard) meng-`collectAsStateWithLifecycle`.
5. Efek samping (tambah/hapus window, show IME, permintaan data) dijalankan oleh manager berdasarkan transisi state — **bukan** di dalam reducer.

**Kenapa reducer + event?** Menghindari saling panggil langsung antara service, overlay, dan UI; memudahkan unit test seluruh keputusan tanpa Android; dan memungkinkan Rust mengambil alih bagian murni.

### 5.3 Mode arbitration (domain)

Kandidat mode dengan prioritas (angka lebih tinggi menang):

| Kandidat | Prioritas | TTL / kondisi lepas |
|---|---|---|
| Quick Reply (interaksi aktif pengguna) | 100 | Sampai kirim/batal/timeout 2 menit |
| Expanded manual | 90 | Sampai tap di luar / tombol tutup |
| Volume | 70 | 1,5 dtk setelah perubahan terakhir |
| System Event (charging, headphone, download selesai, rotasi) | 60 | 2–3 dtk |
| Notification | 50 | Sampai dismissed / dihapus (tetap tampil di compact bila dismissed) |
| Music | 30 | Sampai sesi berhenti |
| Compact | 10 | Default bila ada aktivitas ringkas |
| Hidden | 0 | Tidak ada aktivitas / Game mode Hide / overlay mati |

Aturan tambahan:
- Mode `NOTIFICATION` menampilkan notifikasi terbaru; jika notifikasi sudah di-dismiss pengguna tetapi masih aktif di sistem, compact tetap menampilkan ikon app + jumlah.
- `expanded=true` tidak mengubah `mode`; ia properti tampilan untuk mode Notification/Music/Compact (Expanded Mode = mode yang sama dengan kartu terbuka; default expanded menampilkan ringkasan aktivitas).
- Game Hide memaksa `overlayVisible=false`; Quick Reply yang sedang berjalan ditutup lebih dulu (cancel) sebelum hide.

## 6. Dependency graph

```mermaid
flowchart LR
    UI["ui.* (Compose, ViewModel)"] --> Domain["core.domain"]
    UI --> Models["core.model"]
    UI --> Repos["data.*Repository"]
    UI --> Mgr["feature.*Manager"]
    Mgr --> Domain
    Mgr --> Repos
    Mgr --> Adapters["data.source.* / adapters"]
    Svc["feature services"] --> Mgr
    Svc --> Repos
    Repos --> Adapters
    Repos --> Models
    Adapters --> Models
    Domain --> Models
    Domain --> Bridge["data.rust.RustBridge"]
    Bridge --> Rust["Rust core (UniFFI)"]
    Adapters --> Android["Android SDK"]
    Graph["AppGraph"] --> UI
    Graph --> Mgr
    Graph --> Svc
    Graph --> Repos
```

**Aturan:** panah hanya ke kanan/bawah pada diagram; `core.model` tidak mengimpor apa pun dari paket lain (kecuali Kotlin stdlib); `feature` tidak saling mengimpor layar; UI fitur A tidak memanggil adapter fitur B.

## 7. Data Flow Diagram

```mermaid
flowchart LR
    subgraph Sources
        S1["NLS: notifications + RemoteInput"]
        S2["MediaController callbacks"]
        S3["AudioManager + ContentObserver"]
        S4["Battery / Connectivity / AudioDevice / Display"]
        S5["UsageStatsManager poll"]
        S6["User actions (overlay + app)"]
    end
    S1 -->|"RawNotification"| P["NotificationParser"]
    P -->|"RawGroup"| R1["Rust: condense_notification"]
    R1 --> NR["NotificationRepository (in-memory)"]
    S2 --> MR["MediaRepository"]
    S3 --> VR["VolumeRepository"]
    S4 --> SR["SystemStatusRepository"]
    S5 --> GR["GameAppsRepository + GamePolicy"]
    NR --> EV["IslandEvent"]
    MR --> EV
    VR --> EV
    SR --> EV
    GR --> EV
    S6 --> EV
    EV --> ST["IslandStateStore reducer"]
    ST -->|"resolveActiveMode (Rust)"| ST
    ST --> UI1["Overlay Compose (IslandScreen)"]
    ST --> UI2["Dashboard / Settings Compose"]
    UI1 -->|"tap / reply text / media controls"| S6
    UI2 -->|"toggle / permission / game list"| S6
```

## 8. Sequence Diagram

### 8.1 Notifikasi masuk → tampil

```mermaid
sequenceDiagram
    participant Sys as Android NMS
    participant NLS as IslandNotificationListenerService
    participant Parser as NotificationParser
    participant Rust as Rust Core
    participant Repo as NotificationRepository
    participant Store as IslandStateStore
    participant Win as OverlayWindowController
    NLS->>Sys: callback onNotificationPosted(sbn)
    NLS->>Parser: parse(sbn) di Main.immediate
    Parser->>Rust: condense_notification(raw) di Default
    Rust-->>Parser: CondensedNotification
    Parser->>Repo: upsert(view)
    Parser->>Store: onEvent(NotificationPosted(view))
    Store->>Store: reduce + resolveActiveMode
    Store-->>Win: StateFlow emit (mode=NOTIFICATION, visible)
    Win->>Win: addView jika belum ada; update state Compose
```

### 8.2 Quick Reply

```mermaid
sequenceDiagram
    participant U as User
    participant UI as QuickReplyIsland
    participant Mgr as QuickReplyManager
    participant Repo as NotificationRepository
    participant App as App sumber (via PendingIntent)
    participant Store as IslandStateStore
    U->>UI: tap Balas, ketik teks, tap Kirim
    UI->>Mgr: send(key, text)
    Mgr->>Repo: cek key masih aktif + remoteInput masih ada
    alt valid
        Mgr->>Mgr: RemoteInput.addResultsToIntent(inputs, intent, bundle)
        Mgr->>App: actionIntent.send(context, 0, intent)
        alt tidak ada exception
            Mgr->>Store: QuickReplyState.Delivered("Diteruskan ke app")
        else CanceledException / SecurityException
            Mgr->>Store: QuickReplyState.Failed(pesan)
        end
    else notifikasi kedaluwarsa / tanpa RemoteInput
        Mgr->>Store: QuickReplyState.Expired(fallback buka app)
    end
```

### 8.3 Game Mode Hide → Restore

```mermaid
sequenceDiagram
    participant Tracker as ForegroundAppTracker
    participant Usage as UsageStatsManager
    participant Rust as Rust: evaluate_game_mode
    participant Store as IslandStateStore
    participant Win as OverlayWindowController
    loop setiap 2 dtk saat layar nyala
        Tracker->>Usage: queryEvents(lastPoll, now)
        Usage-->>Tracker: event ACTIVITY_RESUMED terbaru
        Tracker->>Rust: evaluate(input: foreground, mode, list, now)
        Rust-->>Tracker: decision(visible, debounce)
    end
    Note over Tracker: game foreground stabil
    Tracker->>Store: ForegroundChanged(gamePkg)
    Store->>Store: overlayVisible=false, mode=HIDDEN
    Store-->>Win: visible=false
    Win->>Win: removeView + hentikan ticker
    Note over Tracker: user keluar game, non-game stabil 700 ms
    Tracker->>Store: ForegroundChanged(launcherPkg)
    Store->>Store: overlayVisible=true, restore mode dari state
    Store-->>Win: visible=true
    Win->>Win: addView sekali (tanpa duplikasi)
```

### 8.4 Media & Volume (ringkas)

```mermaid
sequenceDiagram
    participant NLS as NLS
    participant Media as MediaSessionAdapter
    participant Ctl as MediaController
    participant Store as IslandStateStore
    participant Vol as VolumeManager
    participant Audio as AudioManager
    NLS->>Media: onListenerConnected / notif media berubah
    Media->>Ctl: getActiveSessions(componentNLS)
    Ctl-->>Media: List<MediaController>
    Media->>Ctl: registerCallback
    Ctl-->>Media: onMetadataChanged / onPlaybackStateChanged
    Media->>Store: MediaChanged(MediaView)
    Audio-->>Vol: ContentObserver volume_music berubah
    Vol->>Store: VolumeChanged(stream,index,max)
    Note over Store: Volume menang 1.5 dtk, lalu kembali ke Music/Compact
```

## 9. Lifecycle management

### 9.1 Proses & service

| Komponen | Dibuat | Dihancurkan | Catatan |
|---|---|---|---|
| `IcanIslandApp` | Proses start | Proses mati | Membuat `AppGraph`; tidak start service otomatis |
| `IslandOverlayService` | Aksi pengguna (tombol Dashboard / quick settings tile opsional / `BOOT_COMPLETED`) | User stop atau sistem | `startForeground` ≤ 5 dtk; `START_STICKY`; `onTaskRemoved` tidak menghentikan service; `onDestroy` melepas window & semua collector |
| `IslandNotificationListenerService` | Sistem bind saat Notification Access aktif | Sistem unbind / user cabut | `onListenerConnected` → resync; `onListenerDisconnected` → bersihkan callback media; jangan `startForeground` di sini |
| `MediaController.Callback` | Saat sesi dipilih | Saat sesi hilang / NLS disconnect / service stop | Simpan referensi controller; unregister di ketiga titik |
| `OverlayWindowController` | Oleh service | Saat service destroy / user matikan island | Semua operasi window di main thread; idempoten |
| Compose overlay lifecycle | Saat view attach | Saat view remove | `OverlayLifecycleOwner` destroy di `onViewDetachedFromWindow` |
| DataStore | Lazy saat pertama baca | — | Read sekali → `StateFlow` di `SettingsRepository` |

### 9.2 Layar mati / game / reboot

- `ACTION_SCREEN_OFF` → hentikan polling UsageStats & ticker progress; `ACTION_SCREEN_ON` → lanjutkan + evaluasi ulang.
- Game Mode Hide → window di-remove; collector ringan tetap ada; ticker berhenti.
- Rotasi layar → kalkulasi ulang `y` offset & lebar maksimum; window tidak di-add ulang.
- Reboot → `BootReceiver` (exported=false, `RECEIVE_BOOT_COMPLETED`) memeriksa setting `islandEnabled` dan permission overlay; jika diizinkan → `startForegroundService` (dikecualikan Android 12) lalu `startForeground` segera.

## 10. Error handling strategy

| Kategori | Strategi | Contoh |
|---|---|---|
| Permission belum ada | State `PermissionStatus` di UI; tombol ke Settings; fitur terkait nonaktif dengan penjelasan | Overlay belum diizinkan → service tidak start, tampilkan kartu izin |
| Exception Android API | `runCatching` di adapter, log ringkas tanpa data sensitif, kembalikan fallback/netral | `SecurityException` MediaSession → media null |
| Notifikasi gagal di-parse | Skip item, jangan crash; hitung metrik debug | extras kosong → tampilkan "Notifikasi baru dari <app>" |
| PendingIntent gagal | `QuickReplyState.Failed` + tombol buka app | `CanceledException` |
| Rust/FFI gagal | Fallback `rustAvailable=false`; log sekali; jalankan jalur Kotlin minimal | `UnsatisfiedLinkError`, panic → exception UniFFI |
| Service dibunuh sistem | `START_STICKY` + resync saat onCreate; banner status di Dashboard | MIUI battery saver |
| Window conflict | Tangkap `WindowManager.BadTokenException`/`IllegalStateException` → hapus & coba sekali | addView saat service mati |
| ANR | Tidak ada operasi berat di main thread; NLS parsing offload; batas ukuran payload | Grup 50 pesan → potong di Rust |
| OOM bitmap | Downscale artwork; LRU kecil; recycle | Artwork 4K |
| IME gagal di overlay | Timeout 500 ms → fallback `QuickReplyActivity` | MIUI 13 |

**Prinsip:** gagal dengan tenang (degradasi), jangan pernah crash karena notifikasi pihak ketiga; jangan pernah swallow error yang membuat UI bohong (mis. tetap tampilkan status "terkirim" saat gagal).

## 11. Interface utama (kontrak konseptual)

```kotlin
interface NotificationSource { fun events(): Flow<RawNotificationEvent> }
interface NotificationRepository {
    fun snapshot(): List<NotificationView>
    fun upsert(raw: RawNotification): NotificationView
    fun remove(key: String)
    fun isReplyTargetValid(key: String): Boolean
}
interface MediaRepository {
    val media: StateFlow<MediaView?>
    fun refreshSessions()
    fun registerController(controller: MediaController)
    fun clear()
}
interface VolumeGateway {
    fun getIndex(stream: Int): Int
    fun getMax(stream: Int): Int
    fun getMin(stream: Int): Int
    fun setIndex(stream: Int, index: Int)
    fun adjust(stream: Int, direction: Int)
}
interface GamePolicy {
    fun evaluate(input: GamePolicyInput): GamePolicyDecision
}
interface RustCore {
    fun condenseNotification(input: RawNotificationInput): CondensedNotification
    fun resolveActiveMode(input: ModeResolutionInput): ModeDecision
    fun evaluateGameMode(input: GamePolicyInput): GamePolicyDecision
}
```

Semua interface di atas dapat di-fake di unit test tanpa Android framework.
