# 00 — Executive Summary

## 1. Konteks

**Ican Soft Island** adalah aplikasi Android Native yang menampilkan floating interface bergaya Dynamic Island untuk mengintegrasikan notifikasi, quick reply, kontrol musik, volume, status sistem, dan deteksi game di satu tempat.

| Item | Nilai |
|---|---|
| Perangkat target | Xiaomi Redmi Note 9 (MediaTek Helio G85, 3/4 GB RAM, layar 60 Hz, 1080×2340, arm64-v8a) |
| OS target | Android 12 (API 31), MIUI 13 |
| Root | Tidak diperlukan dan tidak boleh menjadi syarat |
| Package usulan | `com.icansoft.island` |
| Bahasa | Kotlin (UI, service, adapter Android API) + Rust (logika murni) |
| UI | Jetpack Compose (aplikasi & overlay) |

## 2. Jawaban atas 10 pertanyaan final goal

1. **Apakah seluruh fitur memungkinkan?** Tidak 100% apa adanya. Mayoritas fitur layak: overlay island, notifikasi real-time, quick reply untuk app yang menyediakan `RemoteInput`, kontrol musik via `MediaSessionManager`, kontrol/monitor volume, status sistem dasar, dan Smart Game Mode via `UsageStatsManager`. Tiga hal dibatasi platform: (a) **Quick Reply** hanya untuk app yang mengekspos `RemoteInput`, (b) **Clipboard Notification** tidak dapat dipantau di background (hanya tempel manual saat fokus), (c) **intersepsi tombol volume fisik** tidak bisa tanpa Accessibility Service — yang tersedia hanya mencerminkan dan mengubah volume. Detail di [03](03-feasibility-risk-security.md).
2. **Mekanisme teknis tiap fitur?** Lihat [02](02-technical-research.md) (riset) dan [08](08-feature-specifications.md) (spesifikasi).
3. **Teknologi paling tepat?** Kotlin + Compose untuk semua yang menyentuh Android API/UI; Rust hanya untuk 3 fungsi murni; UniFFI sebagai bridge; DataStore untuk setting; tanpa Room/DB.
4. **Komunikasi Kotlin–Rust?** UniFFI menghasilkan binding Kotlin; Rust berupa fungsi murni stateless (tanpa handle/objek hidup), dipanggil dari `Dispatchers.Default` bila payload besar, dengan fallback aman jika native gagal dimuat. Lihat [10](10-rust-kotlin-integration.md).
5. **Arsitektur modular?** Satu modul Gradle, package-by-feature dengan layer `core / data / feature / ui`. Unidirectional data flow: Event → Reducer → `StateFlow<IslandUiState>` → UI. Lihat [04](04-system-architecture.md) dan [05](05-folder-structure.md).
6. **Komunikasi antarmodul?** Lewat shared immutable model (`core.model`) dan event sealed interface; service adalah adapter tipis yang mem-publish event ke store; UI tidak pernah mereferensikan service secara langsung.
7. **UI Neobrutalism?** Palet tetap dari brief, border 2–3 dp hitam, hard shadow offset tanpa blur, tipografi tebal, radius terbatas, 14 layar/mode dirancang lengkap dengan state dan transisi. Lihat [06](06-uiux-neobrutalism.md).
8. **Tetap ringan dan stabil?** Satu overlay window, tanpa blur/glassmorphism, ticker hanya aktif saat terlihat, polling game 2 detik hanya saat layar menyala, seluruh data notifikasi in-memory, ABI `arm64-v8a` saja, tanpa INTERNET. Lihat [07](07-animation-performance.md).
9. **Keterbatasan Android 12/MIUI 13?** Untrusted touch overlay, `PendingIntent` wajib mutable/immutable eksplisit, FGS tidak boleh start dari background (kecuali pengecualian), clipboard dibatasi, MIUI Autostart/battery saver, dan variasi `RemoteInput` antar aplikasi. Lihat [03](03-feasibility-risk-security.md) dan [09](09-permissions-background-services.md).
10. **Cara AI Coding Agent mengimplementasikan?** Ikuti Phase 0 (PoC di perangkat) lalu roadmap 7 tahap di [12](12-roadmap-build-release.md); jangan mulai fitur sebelum kriteria lulus PoC terpenuhi.

## 3. Keputusan teknis utama (ringkas)

| Keputusan | Pilihan | Alasan singkat |
|---|---|---|
| UI framework | Compose untuk app + overlay | Satu design system, state-driven, animasi deklaratif; hindari duplikasi XML+Compose |
| Overlay | Satu window `TYPE_APPLICATION_OVERLAY`, `WRAP_CONTENT`, gravity top-center; Quick Reply mengaktifkan fokus+IME di window yang sama (fallback: Activity transparan) | Menghindari multi-window flicker & aturan opacity gabungan Android 12; satu pemilik tampilan |
| Sumber notifikasi | `NotificationListenerService` (NLS) | Satu-satunya API non-root untuk membaca notifikasi & `RemoteInput`, sekaligus kunci akses `MediaSessionManager.getActiveSessions` |
| State | `StateFlow` + reducer murni; Rust untuk arbitrase mode | Deterministik, mudah diuji, tanpa DB |
| Persistensi | DataStore Preferences (setting saja) | Tidak ada kebutuhan relasional; isi pesan tidak boleh disimpan permanen |
| Game detection | Polling `UsageStatsManager.queryEvents` tiap 2 dtk saat layar nyala | Tidak butuh Accessibility Service; event-based incremental query |
| Rust | `island-core` (kondensasi notifikasi, arbitrase aktivitas, state machine game) via UniFFI | Logika murni, testable di host; bukan untuk akses Android API |
| Permission minimal | Overlay, Notification Access, Usage Access, `BLUETOOTH_CONNECT` opsional | Tidak ada INTERNET, SMS, kontak, lokasi, atau root |
| Target SDK | `minSdk 31`, `targetSdk 31`, `compileSdk` stabil saat Phase 0 | Mengikuti perilaku Android 12 target device; migrasi ke 34+ didokumentasikan di ADR-009 |

## 4. Fitur: status kelayakan singkat

| Fitur | Status | Catatan |
|---|---|---|
| Dynamic Island overlay (compact/expanded/mode) | **Layak** | Butuh `SYSTEM_ALERT_WINDOW`; perilaku IME perlu PoC |
| Universal Notification System | **Layak** | Semua notifikasi yang di-posting NLS; konten sensitif dibatasi |
| Universal Quick Reply | **Layak bersyarat** | Hanya app dengan `RemoteInput`; fallback buka app |
| Music Player Integration | **Layak** | Syarat: NLS aktif; artwork bitmap berat → downscale |
| Volume Control | **Layak sebagian** | Kontrol penuh; deteksi perubahan via `ContentObserver` best-effort; tidak bisa menyembunyikan panel volume sistem |
| System Status Monitoring | **Campuran** | Battery/charging/network/headphone/rotation/download/call mode layak; clipboard terbatas; timer/stopwatch in-app |
| Smart Game Mode | **Layak** | `UsageStatsManager` tanpa Accessibility; akurasi dibatasi granularitas event & MIUI; PoC wajib |
| Neobrutalism UI | **Layak** | Token & 14 layar sudah dispesifikasikan |

## 5. Risiko terbesar

1. **MIUI 13 mematikan foreground service** saat layar mati / setelah swipe dari Recents → mitigasi: Autostart, battery no restrictions, lock recents, `BOOT_COMPLETED` + start FGS, `START_STICKY`; tidak ada jaminan absolut.
2. **IME pada overlay window** bisa tidak muncul di beberapa ROM → PoC Phase 0; fallback Activity transparan untuk Quick Reply.
3. **Kompatibilitas `RemoteInput` per aplikasi/versi** tidak bisa dijamin dari dokumentasi → PoC dengan akun uji nyata; UI harus jujur soal status.
4. **Overhead Rust + JNA** terhadap ukuran APK dan startup → ukur di Phase 0; hanya `arm64-v8a`; batas fungsi Rust ketat.
5. **Kebocoran data notifikasi** → in-memory only, tanpa log isi pesan, default sensor untuk notifikasi `VISIBILITY_SECRET`.

## 6. Langkah berikutnya

1. Jalankan **Phase 0 PoC** sesuai [11](11-testing-and-poc.md) di Redmi Note 9 fisik (8 eksperimen).
2. Catat hasil aktual ke tabel PoC; perbarui matriks kompatibilitas.
3. Mulai implementasi dari Tahap 1 roadmap: fondasi + overlay Compact/Expanded.
