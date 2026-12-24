package com.icansoft.island.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.icansoft.island.CrashLog
import com.icansoft.island.core.model.AppSettings
import com.icansoft.island.core.model.IslandAlignment
import com.icansoft.island.core.model.IslandUiState
import com.icansoft.island.di.AppGraph
import com.icansoft.island.ui.AppScreen
import com.icansoft.island.ui.components.NeoBadge
import com.icansoft.island.ui.components.NeoButton
import com.icansoft.island.ui.components.NeoCard
import com.icansoft.island.ui.components.NeoNotice
import com.icansoft.island.ui.components.NeoOptionRow
import com.icansoft.island.ui.components.NeoPage
import com.icansoft.island.ui.components.NeoSlider
import com.icansoft.island.ui.components.NeoSwitchRow
import com.icansoft.island.ui.theme.Neo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SettingsScreen(state: IslandUiState, onNavigate: (AppScreen) -> Unit) {
    NeoPage(title = "Pengaturan", subtitle = "Tampilan, izin, dan informasi aplikasi") {
        NeoCard(onClick = { onNavigate(AppScreen.PERMISSION) }) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Izin & latar belakang", fontSize = 15.sp, fontWeight = FontWeight.Black)
                    Text(
                        text = "Overlay, akses notifikasi, penggunaan, Autostart MIUI",
                        fontSize = 12.sp,
                        color = Neo.Muted
                    )
                }
                NeoBadge(
                    text = if (state.permission.coreGranted) "Siap" else "Perlu",
                    background = if (state.permission.coreGranted) Neo.Lime else Neo.Warning
                )
            }
        }
        NeoCard(onClick = { onNavigate(AppScreen.APPEARANCE) }) {
            Text(text = "Tampilan", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(
                text = "Posisi island, pill compact, dan privasi pratinjau",
                fontSize = 12.sp,
                color = Neo.Muted
            )
        }
        NeoCard(onClick = { onNavigate(AppScreen.ANIMATION) }) {
            Text(text = "Animasi", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(
                text = "Aktif/nonaktif, Reduce Motion, dan kecepatan transisi",
                fontSize = 12.sp,
                color = Neo.Muted
            )
        }
        NeoCard(onClick = { onNavigate(AppScreen.ABOUT) }) {
            Text(text = "Tentang", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(
                text = "Versi, arsitektur, privasi, dan keterbatasan",
                fontSize = 12.sp,
                color = Neo.Muted
            )
        }
        NeoCard(background = Neo.OffWhite) {
            Text(text = "Ringkasan status", fontSize = 14.sp, fontWeight = FontWeight.Black)
            Text(text = "Mode aktif: ${state.mode}", fontSize = 12.sp)
            Text(text = "Game Mode: ${state.settings.gameMode}", fontSize = 12.sp)
            Text(text = "Rust core: ${if (state.rustAvailable) "aktif" else "fallback Kotlin"}", fontSize = 12.sp)
            Text(
                text = "Izin: overlay=${state.permission.overlay}, notifikasi=${state.permission.notificationAccess}, penggunaan=${state.permission.usageAccess}",
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun AppearanceScreen(state: IslandUiState, graph: AppGraph, scope: CoroutineScope) {
    val settings = state.settings
    val updateSettings: ((AppSettings) -> AppSettings) -> Unit = { transform ->
        scope.launch { graph.settingsRepository.update(transform) }
    }
    NeoPage(title = "Tampilan", subtitle = "Posisi dan komponen island") {
        NeoCard {
            Text(text = "Posisi bebas (geser)", fontSize = 15.sp, fontWeight = FontWeight.Black)
            val custom = settings.offsetXDp != null && settings.offsetYDp != null
            Text(
                text = if (custom) {
                    "Posisi kustom aktif (${settings.offsetXDp} dp, ${settings.offsetYDp} dp). Geser pill island di layar untuk memindahkan; boleh nyempil di tepi layar."
                } else {
                    "Posisi default di bawah status bar. Geser pill island di layar untuk memindahkan; boleh nyempil di tepi layar (minimal 44 dp tetap terlihat)."
                },
                fontSize = 12.sp,
                color = Neo.Muted
            )
            if (custom) {
                NeoButton(
                    text = "Reset posisi",
                    onClick = { updateSettings { it.copy(offsetXDp = null, offsetYDp = null) } },
                    compact = true,
                    background = Neo.Surface
                )
            }
        }
        NeoCard {
            Text(text = "Posisi horizontal (default)", fontSize = 15.sp, fontWeight = FontWeight.Black)
            listOf(
                IslandAlignment.LEFT to "Kiri",
                IslandAlignment.CENTER to "Tengah",
                IslandAlignment.RIGHT to "Kanan"
            ).forEach { (alignment, label) ->
                NeoOptionRow(
                    label = label,
                    selected = settings.alignment == alignment,
                    onClick = { updateSettings { it.copy(alignment = alignment) } }
                )
            }
            Text(
                text = "Dipakai selama island belum pernah digeser (posisi bebas kosong). Setelah digeser, island tetap di posisi terakhir.",
                fontSize = 12.sp,
                color = Neo.Muted
            )
        }
        NeoCard {
            Text(text = "Komponen", fontSize = 15.sp, fontWeight = FontWeight.Black)
            NeoSwitchRow(
                title = "Compact hanya titik",
                subtitle = "Sembunyikan teks pada pill ringkas",
                checked = settings.compactIconOnly,
                onCheckedChange = { value -> updateSettings { it.copy(compactIconOnly = value) } }
            )
            NeoSwitchRow(
                title = "Garis tepi lime",
                subtitle = "Border lime pada pill compact",
                checked = settings.limeOutline,
                onCheckedChange = { value -> updateSettings { it.copy(limeOutline = value) } }
            )
            NeoSwitchRow(
                title = "Panel lebar penuh",
                subtitle = "Preferensi tampilan panel (dipakai untuk pengembangan berikutnya)",
                checked = settings.fullWidthExpanded,
                onCheckedChange = { value -> updateSettings { it.copy(fullWidthExpanded = value) } }
            )
        }
        NeoCard {
            Text(text = "Privasi tampilan", fontSize = 15.sp, fontWeight = FontWeight.Black)
            NeoSwitchRow(
                title = "Sembunyikan pratinjau pesan",
                subtitle = "Tampilkan hanya \u201CPesan baru dari <aplikasi>\u201D",
                checked = settings.hidePreview,
                onCheckedChange = { value -> updateSettings { it.copy(hidePreview = value) } }
            )
            NeoSwitchRow(
                title = "Samarkan notifikasi sensitif",
                subtitle = "Notifikasi VISIBILITY_SECRET disembunyikan",
                checked = settings.hideSensitive,
                onCheckedChange = { value -> updateSettings { it.copy(hideSensitive = value) } }
            )
        }
    }
}

@Composable
fun AnimationScreen(state: IslandUiState, graph: AppGraph, scope: CoroutineScope) {
    val settings = state.settings
    val updateSettings: ((AppSettings) -> AppSettings) -> Unit = { transform ->
        scope.launch { graph.settingsRepository.update(transform) }
    }
    var speed by remember(settings.animationSpeed) { mutableFloatStateOf(settings.animationSpeed) }
    NeoPage(title = "Animasi", subtitle = "Durasi dan gerakan") {
        NeoCard {
            NeoSwitchRow(
                title = "Aktifkan animasi",
                subtitle = "Animasi ukuran overlay sedang dimatikan agar tidak bergetar",
                checked = settings.animationsEnabled,
                onCheckedChange = { value -> updateSettings { it.copy(animationsEnabled = value) } }
            )
            NeoSwitchRow(
                title = "Kurangi gerakan (Reduce Motion)",
                subtitle = "Matikan animasi meski animasi aktif",
                checked = settings.reduceMotion,
                onCheckedChange = { value -> updateSettings { it.copy(reduceMotion = value) } }
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Kecepatan: ${String.format(Locale.US, "%.1f", speed)}x",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                NeoSlider(
                    value = speed,
                    onValueChange = { speed = it },
                    valueRange = 0.5f..2f,
                    enabled = settings.animationsEnabled && !settings.reduceMotion,
                    onValueChangeFinished = { updateSettings { it.copy(animationSpeed = speed) } }
                )
                Text(
                    text = "Nilai kecil = lebih cepat. Rentang 0,5x\u20132,0x memengaruhi durasi transisi 60\u2013400 ms.",
                    fontSize = 12.sp,
                    color = Neo.Muted
                )
            }
        }
        NeoNotice(
            text = "Bila animasi terasa tersendat di Redmi Note 9, matikan animasi atau gunakan Reduce Motion. PoC performa menentukan apakah Rencana A (animateContentSize) atau Rencana B dipakai.",
            background = Neo.OffWhite
        )
    }
}

@Composable
fun AboutScreen(state: IslandUiState) {
    val context = LocalContext.current
    var crashLog by remember { mutableStateOf(CrashLog.read(context)) }
    NeoPage(title = "Tentang", subtitle = "Ican Soft Island 1.0.1") {
        if (crashLog != null) {
            NeoCard(background = Neo.Warning) {
                Text(text = "Laporan masalah terakhir", fontSize = 15.sp, fontWeight = FontWeight.Black)
                Text(
                    text = "Aplikasi sempat berhenti atau service gagal dijalankan. Screenshot atau salin teks di bawah saat melapor; laporan dihapus dari perangkat setelah Anda menekan Hapus laporan.",
                    fontSize = 12.sp,
                    color = Neo.DarkGreen
                )
                Text(
                    text = crashLog.orEmpty(),
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = Neo.Ink,
                    fontFamily = FontFamily.Monospace
                )
                NeoButton(
                    text = "Hapus laporan",
                    onClick = {
                        CrashLog.clear(context)
                        crashLog = null
                    },
                    compact = true,
                    background = Neo.Surface
                )
            }
        }
        NeoCard(background = Neo.DarkGreen, borderColor = Neo.Ink) {
            Text(text = "Ican Soft Island", color = Neo.Lime, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Text(
                text = "Alternatif Dynamic Island untuk Android 12 / MIUI 13, tanpa root.",
                color = Neo.Surface,
                fontSize = 13.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NeoBadge(text = "Kotlin", background = Neo.Lime)
                NeoBadge(text = "Compose", background = Neo.Lime)
                NeoBadge(
                    text = if (state.rustAvailable) "Rust UniFFI" else "Fallback Kotlin",
                    background = Neo.Surface
                )
            }
        }
        NeoCard {
            Text(text = "Arsitektur", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(
                text = "Satu overlay TYPE_APPLICATION_OVERLAY yang bisa digeser bebas (boleh nyempil di tepi layar) dengan mode Compact, Notifikasi, Quick Reply, Musik, Volume, Event Sistem, dan panel Expanded. State mengalir satu arah: event \u2192 reducer \u2192 StateFlow \u2192 UI.",
                fontSize = 12.sp
            )
        }
        NeoCard {
            Text(text = "Privasi", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(
                text = "\u2022 Tanpa izin INTERNET.\n" +
                    "\u2022 Tanpa database; isi notifikasi hanya di memori dan hilang saat proses mati.\n" +
                    "\u2022 Teks balasan tidak pernah ditulis ke disk atau log.\n" +
                    "\u2022 Tidak ada AccessibilityService, lokasi, kontak, atau SMS.",
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
        NeoCard {
            Text(text = "Keterbatasan yang diketahui", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(
                text = "\u2022 Quick Reply hanya berfungsi pada aplikasi dengan RemoteInput yang valid.\n" +
                    "\u2022 Clipboard tidak dapat dipantau di background; tempel manual saat field balasan fokus.\n" +
                    "\u2022 Tombol volume fisik tidak dapat dicegat; hanya perubahan volume yang tercermin (best-effort).\n" +
                    "\u2022 MIUI 13 dapat menghentikan service; atur Autostart dan Battery saver.\n" +
                    "\u2022 Deteksi game memakai UsageStats dengan interval 2 detik + debounce 700 ms.",
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
        NeoCard {
            Text(text = "Dokumentasi", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(
                text = "Blueprint lengkap ada di folder docs/blueprint/ (15 dokumen, Bahasa Indonesia).",
                fontSize = 12.sp
            )
        }
    }
}
