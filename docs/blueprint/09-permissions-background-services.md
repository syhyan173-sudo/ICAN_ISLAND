# 09 — Permission & Background Service Specification

## 1. Prinsip permission

- **Minimal:** hanya yang dibutuhkan fitur; tidak ada permission "untuk jaga-jaga".
- **Transparan:** setiap izin dijelaskan di Permission Manager (alasan + dampak bila ditolak + tombol ke Settings).
- **Tanpa root, tanpa INTERNET.** Aplikasi sepenuhnya lokal.
- **Tanpa izin sensitif non-esensial:** tidak ada lokasi, kontak, SMS, mikrofon, kamera, log, atau `QUERY_ALL_PACKAGES`.

## 2. Klasifikasi & daftar permission

### 2.1 Ringkasan manifest

```xml
<!-- Normal / install-time -->
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.VIBRATE" />            <!-- opsional: timer selesai -->

<!-- Special app access (dideklarasikan, diberikan lewat Settings) -->
<uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
<uses-permission
    android:name="android.permission.PACKAGE_USAGE_STATS"
    tools:ignore="ProtectedPermissions" />

<!-- Runtime, opsional, hanya untuk nama perangkat Bluetooth -->
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />
<!-- Catatan: BLUETOOTH (tanpa _CONNECT) hanya perlu bila minSdk <= 30; kita minSdk 31, jadi tidak -->

<!-- Tidak dipakai: INTERNET, READ_SMS, READ_CONTACTS, READ_PHONE_STATE,
     ACCESS_FINE_LOCATION, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, QUERY_ALL_PACKAGES,
     SCHEDULE_EXACT_ALARM, POST_NOTIFICATIONS (target 31; tambah jika migrasi target 33+) -->

<queries>
    <intent>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent>
</queries>
```

**Notification Access bukan `uses-permission`:** dideklarasikan pada service:

```xml
<service
    android:name=".feature.notification.IslandNotificationListenerService"
    android:exported="false"
    android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">
    <intent-filter>
        <action android:name="android.service.notification.NotificationListenerService" />
    </intent-filter>
</service>
```

> `exported="false"` aman karena sistem mengikat lewat komponen eksplisit dengan permission `BIND_NOTIFICATION_LISTENER_SERVICE`. (Beberapa contoh memakai `exported="true"`; keduanya bekerja, namun `false` lebih ketat dan tetap dapat di-bind sistem.)

### 2.2 Matriks permission vs fitur

| Permission / Access | Tipe | Fitur | Wajib? | Bila ditolak | Cara minta |
|---|---|---|---|---|---|
| `SYSTEM_ALERT_WINDOW` | Special App Access (Overlay) | Seluruh island | **Wajib** | Service tidak start; Dashboard menampilkan kartu izin | `Settings.ACTION_MANAGE_OVERLAY_PERMISSION` dengan `Uri.parse("package:$pkg")`; cek `Settings.canDrawOverlays` |
| Notification Access | Special Access (service) | Notifikasi, Quick Reply, Media, Download progress | **Wajib** (untuk fitur tersebut) | Island tetap jalan mode Compact/Volume/Status; notif/musik mati; banner | `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`; cek via `NotificationManagerCompat.getEnabledListenerPackages` atau `Settings.Secure.getString("enabled_notification_listeners")` |
| `PACKAGE_USAGE_STATS` | Special App Access (Usage) | Game Mode | Wajib untuk Game Mode | Tracker tidak jalan; mode Hide tidak efektif; UI menjelaskan | `Settings.ACTION_USAGE_ACCESS_SETTINGS`; cek `AppOpsManager.checkOpNoThrow(OPSTR_GET_USAGE_STATS, uid, pkg)` == MODE_ALLOWED |
| `FOREGROUND_SERVICE` | Normal | Overlay service | **Wajib** | Tidak terpasang | Manifest |
| `RECEIVE_BOOT_COMPLETED` | Normal | Auto-start setelah reboot | Opsional (disarankan) | Tidak restart otomatis setelah reboot | Manifest + receiver `exported="false"` |
| `ACCESS_NETWORK_STATE` | Normal | Status Wi-Fi/seluler | Opsional untuk fitur | Status jaringan "Tidak diketahui" | Manifest |
| `BLUETOOTH_CONNECT` | Runtime (API 31+) | Nama perangkat Bluetooth di status | Opsional | Tampilkan "Bluetooth aktif/nonaktif" tanpa nama | `ActivityResultContracts.RequestPermission()` saat pengguna menyalakan fitur / membuka Permission Manager; jangan diminta saat start |
| `VIBRATE` | Normal | Getar saat timer selesai | Opsional | Timer tanpa getar | Manifest |
| `POST_NOTIFICATIONS` | Runtime (API 33+) | Notifikasi FGS & notif sendiri di Android 13+ | **Tidak diminta pada target 31 / Android 12** | — | Tambah hanya jika migrasi target 33+ (ADR-009) |

**Fitur yang sengaja tidak meminta permission tambahan:**
- **Musik:** memakai NLS (tanpa `MEDIA_CONTENT_CONTROL`).
- **Volume:** `AudioManager` tanpa permission.
- **Panggilan masuk:** indikator via mode audio (tanpa `READ_PHONE_STATE`).
- **Battery, headphone, rotasi, Wi-Fi connected:** tanpa permission.
- **Clipboard:** tanpa pembacaan background (hanya tempel manual saat app/overlay fokus).
- **Daftar aplikasi:** launcher query via `<queries>` (tanpa `QUERY_ALL_PACKAGES`).

## 3. Permission Manager (UI + logic)

`PermissionManager` menyediakan:

```kotlin
data class PermissionStatus(
    val overlay: Boolean,
    val notificationAccess: Boolean,
    val usageAccess: Boolean,
    val bluetoothConnect: Boolean,     // true bila granted atau tidak relevan
    val notificationsRuntime: Boolean, // selalu true pada target 31/Android 12
)

fun status(context: Context): PermissionStatus
fun openOverlaySettings(context: Context)
fun openNotificationAccessSettings(context: Context)
fun openUsageAccessSettings(context: Context)
fun openAppDetails(context: Context)
fun openMiuiAutostart(context: Context): Boolean   // try MIUI intent, fallback app details
fun isIgnoringBatteryOptimizations(context: Context): Boolean // info saja, tanpa REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
```

- Status dibaca ulang di `onResume` setiap layar terkait (`Dashboard`, `PermissionManager`, `GameModeScreen`, `NotificationSettings`).
- Permintaan izin tidak otomatis berulang; pengguna menekan tombol.
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` **tidak digunakan** (kebijakan Play & tidak diperlukan; cukup tautan ke setelan baterai: `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` atau `ACTION_APPLICATION_DETAILS_SETTINGS`).
- Deep link MIUI Autostart dicoba (`Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT).putExtra("packageName", pkg)` dan varian `miui.intent.action.APP_PERM_EDITOR`); selalu `try/catch` dan fallback ke `ACTION_APPLICATION_DETAILS_SETTINGS`.
- Deteksi pembatasan background: `ActivityManager.isBackgroundRestricted` (API 28+) ditampilkan sebagai info di Permission Manager; `PowerManager.isIgnoringBatteryOptimizations(pkg)` sebagai info (bukan syarat keras).

## 4. Background Service Specification

### 4.1 `IslandOverlayService` (Foreground Service)

```xml
<service
    android:name=".feature.overlay.IslandOverlayService"
    android:exported="false"
    android:foregroundServiceType="" /> <!-- target 31: tidak wajib; lihat ADR-009 -->
```

- **Dibuat oleh:** tombol Dashboard ("Aktifkan Island"), `BootReceiver` (bila `islandEnabled` + overlay granted).
- **`onCreate`:** buat channel `island_service` (importance LOW, tanpa suara, vibration off), `startForeground(NOTIF_ID, notifikasi)` segera; inisialisasi `OverlayWindowController`, daftarkan collector.
- **`onStartCommand`:** tangani action `ACTION_START`/`ACTION_STOP`; kembalikan `START_STICKY` kecuali stop → `START_NOT_STICKY`.
- **Notifikasi FGS:** judul "Ican Soft Island aktif", teks "Ketuk untuk membuka pengaturan", `contentIntent` ke `MainActivity` (immutable), action "Hentikan" (broadcast ke service, immutable). Tidak menampilkan isi notifikasi lain.
- **Restart setelah sistem bunuh:** `START_STICKY` → `onCreate` dengan intent null; service memulihkan state dari DataStore & permission check; jika overlay permission dicabut → stop diri dan tampilkan status di Dashboard.
- **`onTaskRemoved`:** jangan stop; jadwalkan restart ringan hanya bila perlu? (hindari `AlarmManager`; `START_STICKY` cukup).
- **`onDestroy`:** `removeView`, unregister receiver/observer/callback, batalkan coroutine, `stopForeground(STOP_FOREGROUND_REMOVE)`; jangan matikan NLS.

**Batasan Android 12 (target 31) yang berlaku:**
- Dilarang `startForegroundService` dari background kecuali pengecualian; kita selalu memulai dari aksi pengguna (Activity terlihat) atau `BOOT_COMPLETED` (pengecualian resmi). `[F]`
- Wajib `startForeground` dalam ~5 detik setelah start. `[F]`
- Tidak ada `foregroundServiceType` wajib pada target 31 (`[F]`; wajib mulai target 34). Lihat ADR-009 untuk jalur migrasi.

### 4.2 `IslandNotificationListenerService` (bound oleh sistem)

- Tidak pernah dipanggil `startForegroundService`; sistem yang bind/unbind berdasarkan Notification Access.
- `onListenerConnected`:
  - `MediaSessionAdapter.onListenerConnected()` → refresh sesi.
  - `NotificationParser.replay(getActiveNotifications())` → isi repo (terapkan filter; abaikan yang sudah ada by key).
  - Update status `notificationAccess=true` di store.
- `onListenerDisconnected`: `MediaSessionAdapter.clear()`; set flag; jangan hapus window.
- `onNotificationPosted/Removed`: teruskan ke parser → repo → store. Callback cepat; kerja berat di `Dispatchers.Default`.
- Tidak menyimpan state persisten.
- Jika pengguna mencabut akses → sistem unbind; Dashboard mendeteksi via `PermissionManager.status`.

### 4.3 `BootReceiver`

```xml
<receiver
    android:name=".feature.gamemode.BootReceiver"
    android:exported="false">
    <intent-filter>
        <action android:name="android.intent.action.BOOT_COMPLETED" />
        <action android:name="android.intent.action.LOCKED_BOOT_COMPLETED" />
    </intent-filter>
</receiver>
```

- `LOCKED_BOOT_COMPLETED` hanya relevan bila data direct-boot; aplikasi tidak `directBootAware` → cukup `BOOT_COMPLETED` (hapus `LOCKED_BOOT_COMPLETED` agar tidak menerima sebelum unlock). **Rekomendasi: hanya `BOOT_COMPLETED`.**
- Di `onReceive`: baca setting `islandEnabled` secara sinkron ringan via `goAsync()` + coroutine; cek `Settings.canDrawOverlays`; jika ya → `startForegroundService`.
- Android 12: `BOOT_COMPLETED` adalah pengecualian start FGS `[F]`. Pada target 34+ ada pembatasan tipe FGS tertentu; tipe service ini bukan `mediaPlayback`/`dataSync` (ADR-009).

### 4.4 Collector & lifecycle

| Komponen | Register | Unregister |
|---|---|---|
| `ACTION_BATTERY_CHANGED` receiver | service onCreate | onDestroy |
| `ACTION_SCREEN_ON/OFF` receiver | service onCreate | onDestroy |
| `NetworkCallback` | service onCreate | onDestroy |
| `AudioDeviceCallback` | service onCreate | onDestroy |
| `AudioManager.OnModeChangedListener` | service onCreate | onDestroy |
| `DisplayManager.DisplayListener` | service onCreate | onDestroy |
| `ContentObserver` volume | service onCreate | onDestroy |
| `MediaController.Callback` | NLS onListenerConnected / media refresh | sesi hilang / NLS disconnect / service destroy |
| Foreground polling coroutine | service onCreate (jika screenOn & mode butuh) | onDestroy / screen off / mode Always |
| Timer ticker | saat timer berjalan | timer selesai/reset/service destroy |

Tidak ada `WakeLock`, tidak ada `AlarmManager`, tidak ada `WorkManager` untuk fitur inti.

## 5. Battery Optimization & MIUI 13

Android 12 Doze/standby tetap berlaku. MIUI 13 menambah manajemen battery agresif. **Tidak bisa diatasi sepenuhnya dari kode**; karena itu aplikasi:

1. **Mendeteksi dan menjelaskan** status di Permission Manager (`isBackgroundRestricted`, `isIgnoringBatteryOptimizations`).
2. **Menyediakan panduan langkah demi langkah** (Bahasa Indonesia, sesuai lokasi umum MIUI 13):
   - **Autostart:** Settings → Apps → Manage Apps → Ican Soft Island → Autostart **ON** (atau Settings → Apps → Permissions → Autostart).
   - **Battery Saver:** Info Aplikasi → Battery saver → **No restrictions**.
   - **Lock di Recents:** buka Recents → tahan kartu Ican Soft Island → ikon gembok / Lock.
   - **Background activity:** pastikan "Restrict background activity" tidak aktif bila ada di ROM.
   - **Notifications** (jika tidak muncul): izinkan notifikasi aplikasi (meski Android 12 tidak butuh runtime permission, channel tetap bisa diblokir user).
3. **Deep link dicoba** ke halaman MIUI dengan fallback aman (tidak crash bila ROM tidak mendukung).
4. **Tidak menggunakan** `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (kebijakan Play) dan tidak memaksa whitelist Doze.
5. **UX jujur:** Dashboard menampilkan peringatan bila service tidak terdeteksi berjalan setelah diaktifkan.

**Pemulihan setelah dibunuh MIUI:**
- FGS `START_STICKY`: sistem dapat me-restart service; NLS ter-bind kembali oleh sistem dan mengirim `onListenerConnected` → resync notifikasi.
- `BOOT_COMPLETED`: start ulang setelah reboot.
- Tidak menjamin pemulihan instan setelah swipe Recents bila Autostart mati; pengguna diarahkan mengaktifkan Autostart + lock.

## 6. Justifikasi & risiko kebijakan (jika dipublikasikan)

| Izin | Alasan fungsional | Risiko kebijakan | Mitigasi |
|---|---|---|---|
| `SYSTEM_ALERT_WINDOW` | Dynamic Island adalah overlay | Play meninjau ketat overlay | Hanya overlay; jelaskan di listing; bisa sideload |
| Notification Access | Membaca notifikasi & RemoteInput | Sensitif; Play butuh justifikasi fitur inti | Fitur inti aplikasi; tanpa network; tidak menyimpan isi |
| Usage Access | Deteksi game foreground | Sensitif | Hanya untuk Game Mode; dijelaskan |
| `BLUETOOTH_CONNECT` | Nama perangkat Bluetooth | Rendah | Opsional, on-demand |

Karena target perangkat pribadi, distribusi utama adalah **sideload APK rilis sendiri** (tidak tergantung kebijakan Play). Jika publikasi Play diinginkan, perlu migrasi target SDK (ADR-009) + kebijakan disclosure.
