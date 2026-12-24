# 10 — Rust–Kotlin Integration Specification

## 1. Batas Rust Core

**Rust Core melakukan (hanya):**

| # | Fungsi | Input | Output | Alasan di Rust |
|---|---|---|---|---|
| 1 | `condense_notification` | `RawNotificationInput` | `CondensedNotification` | Parsing/merge/dedup/truncate deterministik; diuji dengan proptest; dipanggil tiap notifikasi |
| 2 | `resolve_active_mode` | `ModeResolutionInput` | `ModeDecision` | State machine prioritas/TTL murni; keputusan yang paling sering diuji |
| 3 | `evaluate_game_mode` | `GamePolicyInput` | `GamePolicyDecision` | Debounce/visibilitas game; butuh test invarian (tidak flicker) |

**Rust Core TIDAK melakukan:** akses Android API, I/O file/network, membaca waktu sistem (`now_ms` selalu dikirim dari Kotlin), menyimpan state global/statis yang bisa berubah, logging isi notifikasi, atau membuat thread sendiri.

**Prinsip kode Rust:**
- `#![forbid(unsafe_code)]` di `lib.rs`.
- Fungsi sinkron murni (`fn(...) -> ...`); tanpa `async`, tanpa `tokio`.
- Input dibatasi (mis. `messages.len().min(50)`, `max_preview_chars.clamp(16, 2000)`), string diambil per `char`/grapheme sederhana agar tidak memotong UTF-8.
- Tidak ada `unwrap()` pada input eksternal; semua error input ditangani sebagai output netral.
- Panic tidak diekspektasikan; UniFFI mengubah panic menjadi exception Kotlin yang ditangkap `RustBridge`.

## 2. Antarmuka (proc-macro UniFFI)

Gunakan **proc-macro** (`#[derive(uniffi::Record)]`, `#[derive(uniffi::Enum)]`, `#[uniffi::export]`) — tidak perlu file `.udl`. (Alternatif UDL tetap valid; lihat `island_core.udl` opsional di struktur.)

```rust
// src/lib.rs
#![forbid(unsafe_code)]
uniffi::setup_scaffolding!();

pub mod notification;
pub mod island_mode;
pub mod game_mode;
```

```rust
// src/notification.rs
#[derive(uniffi::Record, Clone, Debug, PartialEq)]
pub struct RawMessage {
    pub sender: Option<String>,
    pub text: String,
    pub timestamp_ms: i64,
}

#[derive(uniffi::Record, Clone, Debug, PartialEq)]
pub struct RawNotificationInput {
    pub key: String,
    pub package_name: String,
    pub app_label: String,
    pub title: String,
    pub body: String,
    pub messages: Vec<RawMessage>,
    pub group_key: Option<String>,
    pub is_group_summary: bool,
    pub is_sensitive: bool,
    pub timestamp_ms: i64,
    pub max_preview_chars: u32,
    pub max_messages: u32,
}

#[derive(uniffi::Record, Clone, Debug, PartialEq)]
pub struct CondensedNotification {
    pub signature: String,        // FNV-1a 64-bit hex stabil dari key+timestamp+isi ringkas
    pub display_title: String,    // pengirim/judul yang sudah dirapikan
    pub preview: String,          // teks aman UTF-8, newline dirapikan, dibatasi
    pub message_count: u32,
    pub is_sensitive: bool,
    pub truncated: bool,
}

#[uniffi::export]
pub fn condense_notification(input: RawNotificationInput) -> CondensedNotification { /* ... */ }
```

```rust
// src/island_mode.rs
#[derive(uniffi::Enum, Clone, Copy, Debug, PartialEq)]
pub enum ActivityKind { Compact, Music, Notification, SystemEvent, Volume, Expanded, QuickReply }

#[derive(uniffi::Record, Clone, Debug, PartialEq)]
pub struct ModeCandidate {
    pub kind: ActivityKind,
    pub priority: i32,
    pub created_at_ms: i64,
    pub ttl_ms: i64,      // 0 = tanpa TTL
    pub sticky: bool,
}

#[derive(uniffi::Record, Clone, Debug, PartialEq)]
pub struct ModeResolutionInput {
    pub candidates: Vec<ModeCandidate>,
    pub now_ms: i64,
    pub game_hidden: bool,
    pub overlay_visible: bool,
    pub expanded: bool,
}

#[derive(uniffi::Record, Clone, Debug, PartialEq)]
pub struct ModeDecision {
    pub mode: Option<ActivityKind>, // None = HIDDEN
    pub active_candidate_kind: Option<ActivityKind>,
    pub ttl_remaining_ms: i64,
}

#[uniffi::export]
pub fn resolve_active_mode(input: ModeResolutionInput) -> ModeDecision { /* ... */ }
```

```rust
// src/game_mode.rs
#[derive(uniffi::Enum, Clone, Copy, Debug, PartialEq)]
pub enum GameMode { HideAuto, AlwaysShow, Manual }

#[derive(uniffi::Record, Clone, Debug, PartialEq)]
pub struct GamePolicyInput {
    pub foreground_pkg: Option<String>,   // None = tidak ada event baru pada poll ini
    pub screen_on: bool,
    pub mode: GameMode,
    pub game_packages: Vec<String>,
    pub manual_visible: bool,
    pub candidate_pkg: Option<String>,    // state debounce dari hasil sebelumnya
    pub candidate_since_ms: i64,          // 0 = tidak ada kandidat
    pub now_ms: i64,
    pub currently_hidden_by_game: bool,
    pub debounce_ms: i64,
}

#[derive(uniffi::Record, Clone, Debug, PartialEq)]
pub struct GamePolicyDecision {
    pub hide_island: bool,
    pub should_poll: bool,
    pub candidate_pkg: Option<String>,
    pub candidate_since_ms: i64,
    pub currently_hidden_by_game: bool,
}

#[uniffi::export]
pub fn evaluate_game_mode(input: GamePolicyInput) -> GamePolicyDecision { /* ... */ }
```

**Konfigurasi `uniffi.toml`:**

```toml
[bindings.kotlin]
package_name = "com.icansoft.island.rust.generated"
android = true
android_cleaner = true
kotlin_target_version = "2.0.0"   # samakan dengan versi Kotlin proyek saat Phase 0
```

## 3. Cargo & build chain

```toml
# rust/island-core/Cargo.toml
[package]
name = "island-core"
version = "0.1.0"
edition = "2021"

[lib]
crate-type = ["cdylib", "lib"]

[[bin]]
name = "uniffi-bindgen"
path = "src/bin/uniffi-bindgen.rs"

[dependencies]
uniffi = { version = "<PIN>", features = ["cli"] }   # pin versi di Cargo.lock

[build-dependencies]
uniffi = { version = "<PIN>", features = ["build"] }

[profile.release]
strip = true
lto = true
codegen-units = 1
opt-level = "z"      # utamakan ukuran; evaluasi "s" vs "z" di Phase 0
panic = "abort"      # tidak ada unwinding lintas FFI; panic ditangani UniFFI? lihat catatan
```

> **Catatan `panic = "abort"`:** dengan abort, panic tidak bisa diubah menjadi exception Kotlin dan akan menghentikan proses. Karena itu: (a) kode tidak boleh panic pada input valid; (b) jika menginginkan panic-safe, gunakan default `unwind` dan biarkan UniFFI menangkap panic sebagai exception. **Keputusan: gunakan default unwinding** (jangan `panic = "abort"`) agar kegagalan Rust tidak mematikan aplikasi. Ukuran tambahan kecil.

`src/bin/uniffi-bindgen.rs`:

```rust
fn main() {
    uniffi::uniffi_bindgen_main()
}
```

**Toolchain (di-pin di Phase 0):**
- `rustup target add aarch64-linux-android` (tambahkan `armv7-linux-androideabi` hanya untuk debug/emulator 32-bit).
- `cargo install cargo-ndk --locked` (v4+; output tidak di-strip default → kita set `strip = true` di profil).
- Android NDK versi yang di-pin di `app/build.gradle.kts` (`ndkVersion`), `ANDROID_NDK_HOME` atau NDK di SDK.
- `uniffi-bindgen` dijalankan dari crate sendiri (`cargo run --bin uniffi-bindgen`) agar versi crate & CLI sinkron.

**Alur build Gradle (Kotlin DSL, konseptual):**

```kotlin
// app/build.gradle.kts (ringkas)
val rustDir = rootProject.file("rust/island-core")
val rustJniOut = layout.buildDirectory.dir("generated/rustJniLibs")
val uniffiOut = layout.buildDirectory.dir("generated/uniffi/kotlin")

val buildRustRelease by tasks.registering(Exec::class) {
    workingDir = rustDir
    commandLine(
        "cargo", "ndk",
        "-t", "arm64-v8a",
        "-o", rustJniOut.get().asFile.absolutePath,
        "build", "--release"
    )
}

val generateUniffiBindings by tasks.registering(Exec::class) {
    dependsOn(buildRustRelease)
    workingDir = rustDir
    commandLine(
        "cargo", "run", "--bin", "uniffi-bindgen", "--",
        "generate", "--library",
        "target/aarch64-linux-android/release/libisland_core.so",
        "--language", "kotlin",
        "--out-dir", uniffiOut.get().asFile.absolutePath,
        "--no-format"
    )
}

android {
    ndkVersion = "<PIN, mis. 27.x>"
    sourceSets["main"].jniLibs.srcDir(rustJniOut)
    sourceSets["main"].kotlin.srcDir(uniffiOut)
    defaultConfig {
        ndk { abiFilters += "arm64-v8a" }   // release perangkat target
    }
    packaging { jniLibs { useLegacyPackaging = false } }
}

tasks.named("preBuild") { dependsOn(generateUniffiBindings) }

dependencies {
    implementation("net.java.dev.jna:jna:<PIN ≥ 5.12>@aar")
}
```

- Output generated (`app/build/generated/...`) tidak di-commit; `src/main` tetap bersih.
- Build debug di emulator x86_64/armeabi-v7a opsional: tambah task/varian yang menambah target dan ABI filter hanya untuk debug. Jangan masukkan x86 ke release.
- `Cargo.lock` di-commit untuk reproducibility.
- R8 keep rules: `-keep class com.icansoft.island.rust.generated.** { *; }`, `-keep class com.sun.jna.** { *; }`, `-keep class * implements com.sun.jna.** { *; }`, dan `-dontwarn java.awt.**` bila diperlukan JNA (verifikasi setelah R8 build di Phase 0/3).
- `SourceDirectorySet` generated Kotlin memerlukan plugin Kotlin Android terpasang; pastikan direktori ada saat config (task membuatnya).

## 4. `RustBridge` (sisi Kotlin)

```kotlin
// data/rust/RustBridge.kt — konseptual
class RustBridge(private val fallback: KotlinFallback) {
    @Volatile private var available: Boolean? = null

    private fun ensureLoaded(): Boolean {
        available?.let { return it }
        synchronized(this) {
            available?.let { return it }
            val ok = runCatching {
                warmUpRust() // panggil fungsi murah, mis. resolve_active_mode(input kosong)
            }.isSuccess
            if (!ok) Log.w("RustBridge", "Rust core tidak dapat dimuat; memakai fallback Kotlin")
            available = ok
            return ok
        }
    }

    fun condense(input: RawNotificationInput): CondensedNotification =
        if (ensureLoaded()) runCatching { rustCondense(input) }
            .getOrElse { fallback.condense(input) }
        else fallback.condense(input)

    fun resolveMode(input: ModeResolutionInput): ModeDecision = /* pola sama */
    fun evaluateGame(input: GamePolicyInput): GamePolicyDecision = /* pola sama */
}
```

Aturan:
- **Mapping eksplisit** antara `core.model` (Kotlin murni) dan tipe generated UniFFI di `RustBridge`; tipe generated tidak bocor ke UI/domain.
- **Fallback Kotlin** (`KotlinFallback`) mengimplementasikan kontrak yang sama sederhana; wajib ada agar aplikasi tetap berfungsi bila `.so` gagal dimuat (ABI salah, build rusak, emulator ABI berbeda).
- **Threading:** `condense` dengan banyak pesan dipanggil dari `Dispatchers.Default`; `resolve_mode` & `evaluate_game` kecil dan dipanggil dari main reducer (< 0,1 ms). Jika pengukuran menunjukkan sebaliknya, pindahkan ke Default.
- **No native handles:** semua tipe adalah record/enum by-value; tidak ada objek stateful yang perlu di-`destroy`.
- **Warm-up:** opsional setelah Dashboard tampil pertama, panggil `RustBridge.warmUp()` di `Dispatchers.Default` agar notifikasi pertama tidak menanggung load latency.

## 5. Error handling & keamanan

| Kondisi | Perilaku |
|---|---|
| `UnsatisfiedLinkError` | `available=false`, log sekali (tanpa data pengguna), fallback Kotlin |
| Exception dari generated binding (panic → exception) | `runCatching` → fallback; log nama fungsi + tipe exception saja |
| Panic Rust | Dengan profil unwind, UniFFI menangkap & melempar ke Kotlin; dengan `abort` tidak — karena itu **tidak** memakai `abort` |
| Input sangat besar | Rust membatasi `max_messages`, panjang string; Kotlin juga memotong sebelum FFI |
| String tidak valid UTF-8 | Tidak mungkin dari Kotlin `String`; Rust tetap memakai `chars()` untuk slicing aman |
| Memory | Record by-value; payload notifikasi dibatasi (< 64 KB); tidak ada cache native |
| Keamanan | Safe Rust (`forbid(unsafe_code)`), tanpa I/O, tanpa network, tanpa logging; input dianggap untrusted (dari notifikasi pihak ketiga) |

## 6. Lifecycle

1. `AppGraph` membuat `RustBridge` (tidak memuat native library).
2. Panggilan pertama (notifikasi masuk / reducer pertama / warm-up) → JNA memuat `libisland_core.so` → binding init check (checksum library dapat diaktifkan; biarkan default untuk keamanan).
3. Jika sukses, `available=true` permanen selama proses.
4. Tidak ada `close`/`unload` (library tetap di memori sampai proses mati).
5. Saat proses di-restart sistem, siklus berulang dari langkah 1.

## 7. Dampak ukuran & performa (anggaran, diukur Phase 0)

| Item | Perkiraan | Verifikasi |
|---|---|---|
| `libisland_core.so` (arm64, release, strip+LTO, opt-size) | 150–450 KB | `apkanalyzer` |
| JNA AAR native (`libjnidispatch.so` arm64) + classes | ~0,5–1,5 MB | `apkanalyzer` |
| Generated Kotlin bindings | ~50–150 KB dex | `apkanalyzer` |
| Startup | Tidak ada (lazy) | `am start -W` |
| Panggilan `resolve_active_mode` | < 0,1 ms | microbenchmark |
| Panggilan `condense_notification` (≤ 50 pesan) | < 1 ms | microbenchmark |

Jika ukuran APK melewati anggaran (≤ 15 MB) atau R8/JNA bermasalah, alternatif: (a) JNI manual tanpa JNA (ADR-001), atau (b) fallback penuh ke Kotlin. Arsitektur tidak berubah karena kontrak ada di `core.domain`.

## 8. Testing

| Level | Cakupan | Alat |
|---|---|---|
| Rust unit | Setiap fungsi: kasus normal, batas, kosong, UTF-8 multibyte, sensitif, summary | `cargo test` |
| Rust property | Invarian: `resolve_active_mode` maksimal satu mode; mode sticky tidak kedaluwarsa; hasil deterministik untuk input sama; `evaluate_game_mode` tidak restore sebelum debounce; `condense` idempoten pada pemanggilan ulang dengan input sama | `proptest` |
| Rust lint | Peringatan dianggap error | `cargo clippy -- -D warnings`, `cargo fmt --check` |
| Kotlin fallback vs Rust parity | Fixture yang sama menghasilkan output setara (untuk field yang ditentukan) | Instrumented test di perangkat/emulator; JVM test untuk fallback |
| Binding smoke | Semua 3 fungsi dapat dipanggil dari Kotlin; tipe record/enum ter-map | `androidTest` |

Contoh kasus uji wajib:
- `condense`: pesan kosong → preview ""; 100 pesan → dibatasi; emoji/CJK di batas potong tidak rusak; newline beruntun dirapikan; `is_sensitive=true` dipertahankan.
- `resolve_active_mode`: QuickReply mengalahkan Volume; Volume kedaluwarsa setelah TTL; `game_hidden=true` → None; `overlay_visible=false` → None; kandidat TTL 0 + sticky=false → dianggap kedaluwarsa? (definisikan: `ttl_ms == 0` berarti tanpa TTL hanya bila sticky, selain itu kedaluwarsa segera — tulis di kode & test).
- `evaluate_game_mode`: game foreground → hide; ganti game→game tetap hide tanpa restore; keluar game → restore setelah ≥ debounce; screen off → `should_poll=false`; mode Always → `should_poll=false`, hide=false; manual → hide=false.
