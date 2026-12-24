package com.icansoft.island.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.icansoft.island.CrashLog
import com.icansoft.island.core.model.GameMode
import com.icansoft.island.core.model.IslandUiState
import com.icansoft.island.di.AppGraph
import com.icansoft.island.ui.AppScreen
import com.icansoft.island.ui.components.NeoBadge
import com.icansoft.island.ui.components.NeoButton
import com.icansoft.island.ui.components.NeoCard
import com.icansoft.island.ui.components.NeoNotice
import com.icansoft.island.ui.components.NeoPage
import com.icansoft.island.ui.components.NeoSwitchRow
import com.icansoft.island.ui.theme.Neo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(
    state: IslandUiState,
    graph: AppGraph,
    scope: CoroutineScope,
    onNavigate: (AppScreen) -> Unit
) {
    val context = LocalContext.current
    val crashLog = remember { CrashLog.read(context) }
    NeoPage(
        title = "Ican Soft Island",
        subtitle = "Dynamic Island untuk Redmi Note 9 \u00B7 Android 12 / MIUI 13"
    ) {
        if (crashLog != null) {
            NeoNotice(
                text = "Aplikasi sempat berhenti atau service gagal. Buka Atur \u2192 Tentang untuk melihat laporan terakhir.",
                background = Neo.Warning
            )
        }
        StatusHeroCard(state = state, graph = graph, scope = scope, onNavigate = onNavigate)
        PermissionsCard(state = state, onNavigate = onNavigate)
        GameStatusCard(state = state, graph = graph, scope = scope, onNavigate = onNavigate)
        RustCoreCard(state = state)
        NeoNotice(
            text = "Semua data diproses lokal di perangkat. Tidak ada izin INTERNET, tidak ada database, dan isi notifikasi tidak pernah disimpan ke disk.",
            background = Neo.OffWhite
        )
    }
}

@Composable
private fun StatusHeroCard(
    state: IslandUiState,
    graph: AppGraph,
    scope: CoroutineScope,
    onNavigate: (AppScreen) -> Unit
) {
    NeoCard(background = Neo.DarkGreen, borderColor = Neo.Ink) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "STATUS ISLAND", color = Neo.Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = when {
                        state.serviceRunning && state.overlayVisible -> "Island aktif"
                        state.serviceRunning -> "Service jalan, island tersembunyi"
                        else -> "Tidak aktif"
                    },
                    color = Neo.Surface,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Black
                )
            }
            NeoBadge(
                text = if (state.serviceRunning) "FGS" else "OFF",
                background = if (state.serviceRunning) Neo.Lime else Neo.Surface
            )
        }
        Text(
            text = "Saat diam island mengecil jadi garis tipis di dekat tepi layar; membesar otomatis saat ada notifikasi, volume, event sistem, atau musik. Ketuk garis untuk membuka panel, tahan lalu geser untuk memindahkannya (boleh menempel di tepi layar). Izin overlay wajib aktif sebelum service dinyalakan.",
            color = Neo.Surface.copy(alpha = 0.82f),
            fontSize = 12.sp
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!state.serviceRunning) {
                NeoButton(
                    text = "Aktifkan Island",
                    onClick = {
                        if (!state.permission.overlay) {
                            onNavigate(AppScreen.PERMISSION)
                        } else {
                            scope.launch {
                                graph.settingsRepository.update { it.copy(islandEnabled = true) }
                                graph.refreshPermissions()
                                graph.startIslandService()
                            }
                        }
                    },
                    background = Neo.Lime
                )
            } else {
                NeoButton(
                    text = "Hentikan",
                    onClick = {
                        scope.launch {
                            graph.settingsRepository.update { it.copy(islandEnabled = false) }
                            graph.stopIslandService()
                        }
                    },
                    background = Neo.Surface
                )
            }
            if (!state.permission.overlay) {
                NeoBadge(text = "Izin overlay belum ada", background = Neo.Warning)
            }
        }
        if (state.serviceRunning && !state.overlayVisible) {
            Text(
                text = if (state.game.hiddenByGame) {
                    "Disembunyikan otomatis karena game sedang berjalan."
                } else {
                    "Island tidak tampil: periksa izin overlay atau setting Game Mode Manual."
                },
                color = Neo.Warning,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun PermissionsCard(state: IslandUiState, onNavigate: (AppScreen) -> Unit) {
    NeoCard {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text = "Langkah persiapan", fontSize = 15.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            if (state.permission.coreGranted) {
                NeoBadge(text = "Siap", background = Neo.Lime)
            } else {
                NeoBadge(text = "Perlu izin", background = Neo.Warning)
            }
        }
        PermissionLine(label = "Izin overlay (tampil di atas aplikasi)", granted = state.permission.overlay)
        PermissionLine(label = "Akses notifikasi (notifikasi, balas cepat, musik)", granted = state.permission.notificationAccess)
        PermissionLine(label = "Akses penggunaan (Game Mode)", granted = state.permission.usageAccess)
        NeoButton(
            text = "Kelola izin",
            onClick = { onNavigate(AppScreen.PERMISSION) },
            background = Neo.Lime,
            compact = true
        )
    }
}

@Composable
private fun PermissionLine(label: String, granted: Boolean) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .size(10.dp)
                .background(if (granted) Neo.Teal else Neo.Warning, CircleShape)
        )
        Text(text = label, fontSize = 13.sp, color = Neo.DarkGreen, modifier = Modifier.weight(1f))
        Text(
            text = if (granted) "Siap" else "Belum",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (granted) Neo.Teal else Neo.Danger
        )
    }
}

@Composable
private fun GameStatusCard(
    state: IslandUiState,
    graph: AppGraph,
    scope: CoroutineScope,
    onNavigate: (AppScreen) -> Unit
) {
    val game = state.game
    val settings = state.settings
    val modeLabel = when (settings.gameMode) {
        GameMode.HIDE_AUTO -> "Hide otomatis"
        GameMode.ALWAYS_SHOW -> "Selalu tampil"
        GameMode.MANUAL -> "Manual"
    }
    NeoCard {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text = "Game Mode", fontSize = 15.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            NeoBadge(text = modeLabel, background = Neo.OffWhite)
        }
        if (!state.permission.usageAccess) {
            Text(text = "Akses penggunaan belum diberikan. Deteksi game otomatis tidak berjalan.", fontSize = 12.sp, color = Neo.Danger)
        } else {
            Text(
                text = game.foregroundLabel?.let { label ->
                    "Aplikasi terdeteksi: $label" + if (game.isGame) " (game)" else ""
                } ?: "Menunggu deteksi aplikasi\u2026",
                fontSize = 13.sp,
                color = Neo.DarkGreen
            )
        }
        if (game.hiddenByGame) {
            NeoBadge(text = "Island disembunyikan", background = Neo.Warning)
        }
        if (settings.gameMode == GameMode.MANUAL) {
            NeoSwitchRow(
                title = "Tampilkan island",
                subtitle = "Kontrol manual saat mode Manual",
                checked = settings.manualVisible,
                onCheckedChange = { visible ->
                    scope.launch { graph.settingsRepository.update { it.copy(manualVisible = visible) } }
                }
            )
        }
        if (state.media != null) {
            Text(
                text = "Media: ${state.media.title}${if (state.media.artist.isNotBlank()) " \u00B7 ${state.media.artist}" else ""}",
                fontSize = 12.sp,
                color = Neo.Muted
            )
        }
        NeoButton(text = "Atur Game Mode", onClick = { onNavigate(AppScreen.GAME) }, compact = true, background = Neo.Lime)
    }
}

@Composable
private fun RustCoreCard(state: IslandUiState) {
    NeoCard(background = if (state.rustAvailable) Neo.Lime else Neo.Surface) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Logika inti", fontSize = 15.sp, fontWeight = FontWeight.Black)
                Text(
                    text = if (state.rustAvailable) "Rust Core aktif via UniFFI" else "Fallback Kotlin (Rust core tidak dimuat)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Neo.DarkGreen
                )
            }
            NeoBadge(text = if (state.rustAvailable) "RUST" else "KOTLIN", background = Neo.Surface)
        }
        Text(
            text = "Tiga fungsi murni: kondensasi notifikasi, arbitrase prioritas mode, dan state machine Game Mode. Kontrak yang sama diimplementasikan di Rust dan Kotlin.",
            fontSize = 12.sp,
            color = Neo.DarkGreen
        )
    }
}
