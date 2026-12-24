package com.icansoft.island.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.icansoft.island.core.model.IslandUiState
import com.icansoft.island.di.AppGraph
import com.icansoft.island.feature.permissions.PermissionManager
import com.icansoft.island.ui.components.NeoBadge
import com.icansoft.island.ui.components.NeoButton
import com.icansoft.island.ui.components.NeoCard
import com.icansoft.island.ui.components.NeoNotice
import com.icansoft.island.ui.components.NeoPage
import com.icansoft.island.ui.theme.Neo
import kotlinx.coroutines.launch

@Composable
fun PermissionScreen(
    state: IslandUiState,
    graph: AppGraph,
    context: Context
) {
    val permission = state.permission
    val scope = rememberCoroutineScope()
    var batteryUnrestricted by remember { mutableStateOf(PermissionManager.isIgnoringBatteryOptimizations(context)) }
    var backgroundRestricted by remember { mutableStateOf(PermissionManager.isBackgroundRestricted(context)) }
    val refresh = {
        graph.refreshPermissions()
        batteryUnrestricted = PermissionManager.isIgnoringBatteryOptimizations(context)
        backgroundRestricted = PermissionManager.isBackgroundRestricted(context)
    }

    NeoPage(title = "Izin & latar belakang", subtitle = "Hanya izin yang benar-benar dipakai aplikasi") {
        if (permission.coreGranted) {
            NeoNotice(
                text = "Izin inti sudah lengkap. Anda bisa mengaktifkan island dari Beranda.",
                background = Neo.Lime
            )
        } else {
            NeoNotice(
                text = "Izin inti belum lengkap. Overlay dan akses notifikasi wajib diberikan sebelum island dapat berjalan.",
                background = Neo.Warning
            )
        }

        NeoCard {
            Text(text = "Izin inti", fontSize = 15.sp, fontWeight = FontWeight.Black)
            PermissionRow(
                title = "Tampil di atas aplikasi lain (Overlay)",
                detail = "Wajib. Tanpa ini island tidak bisa digambar. Jika tombol tidak membuka halaman izin, buka manual: Setelan > Aplikasi > Ican Soft Island > Tampilkan di atas aplikasi lain.",
                granted = permission.overlay,
                actionLabel = "Buka",
                onAction = { PermissionManager.openOverlaySettings(context) }
            )
            PermissionRow(
                title = "Akses notifikasi (Notification Listener)",
                detail = "Wajib untuk notifikasi, balasan cepat, dan kontrol musik. Hanya notifikasi aplikasi yang Anda pilih yang dibaca.",
                granted = permission.notificationAccess,
                actionLabel = "Buka",
                onAction = { PermissionManager.openNotificationAccessSettings(context) }
            )
            PermissionRow(
                title = "Akses penggunaan (Usage Access)",
                detail = "Opsional, untuk Game Mode Hide otomatis. Tanpa ini pemindaian aplikasi foreground tidak berjalan.",
                granted = permission.usageAccess,
                actionLabel = "Buka",
                onAction = { PermissionManager.openUsageAccessSettings(context) }
            )
            PermissionRow(
                title = "Bluetooth Connect (Android 12+)",
                detail = "Opsional. Dipakai untuk membaca nama perangkat Bluetooth pada panel status. Bila ditolak, nama tidak ditampilkan.",
                granted = permission.bluetoothConnect,
                actionLabel = null,
                onAction = null
            )
            NeoButton(text = "Periksa ulang izin", onClick = refresh, compact = true, background = Neo.Lime)
        }

        NeoCard {
            Text(text = "Agar service tidak dimatikan MIUI 13", fontSize = 15.sp, fontWeight = FontWeight.Black)
            InfoLine(
                text = "Autostart: aktifkan untuk Ican Soft Island agar service dan listener bisa hidup lagi setelah reboot."
            )
            InfoLine(
                text = "Penghemat baterai: pilih No restrictions / Tanpa batasan untuk aplikasi ini."
            )
            InfoLine(
                text = if (batteryUnrestricted) {
                    "Optimasi baterai: aplikasi ini sudah dikecualikan."
                } else {
                    "Optimasi baterai: aplikasi ini masih dibatasi sistem. Buka Setelan baterai lalu izinkan tanpa batasan."
                }
            )
            InfoLine(
                text = if (backgroundRestricted) {
                    "Pembatasan latar belakang: AKTIF. Matikan Restrict background activity di Info Aplikasi."
                } else {
                    "Pembatasan latar belakang: tidak aktif."
                }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeoButton(
                    text = "Buka Autostart",
                    onClick = { PermissionManager.openAutostart(context) },
                    compact = true,
                    background = Neo.Lime
                )
                NeoButton(
                    text = "Setelan baterai",
                    onClick = { PermissionManager.openBatterySettings(context) },
                    compact = true,
                    background = Neo.Surface
                )
            }
            NeoButton(
                text = "Info aplikasi",
                onClick = { PermissionManager.openAppDetails(context) },
                compact = true,
                background = Neo.Surface
            )
        }

        NeoCard {
            Text(text = "Kontrol service", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(
                text = "Status service: ${if (state.serviceRunning) "berjalan" else "berhenti"}. " +
                    "Service berjalan sebagai foreground service dengan notifikasi senyap.",
                fontSize = 12.sp,
                color = Neo.Muted
            )
            if (state.serviceRunning) {
                NeoButton(
                    text = "Hentikan service",
                    onClick = {
                        scope.launch {
                            graph.settingsRepository.update { it.copy(islandEnabled = false) }
                            graph.stopIslandService()
                        }
                    },
                    compact = true,
                    background = Neo.Surface
                )
            } else {
                NeoButton(
                    text = "Mulai service",
                    onClick = {
                        if (permission.overlay) {
                            scope.launch {
                                graph.settingsRepository.update { it.copy(islandEnabled = true) }
                                graph.refreshPermissions()
                                graph.startIslandService()
                            }
                        }
                    },
                    compact = true,
                    background = Neo.Lime,
                    enabled = permission.overlay
                )
            }
        }

        NeoNotice(
            text = "Aplikasi ini tidak meminta izin INTERNET. Semua pemrosesan terjadi di perangkat dan tidak ada data yang dikirim keluar.",
            background = Neo.OffWhite
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    detail: String,
    granted: Boolean,
    actionLabel: String?,
    onAction: (() -> Unit)?
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Neo.DarkGreen, modifier = Modifier.weight(1f))
            NeoBadge(
                text = if (granted) "Diberikan" else "Belum",
                background = if (granted) Neo.Lime else Neo.Warning
            )
        }
        Text(text = detail, fontSize = 12.sp, color = Neo.Muted)
        if (!granted && actionLabel != null && onAction != null) {
            NeoButton(text = actionLabel, onClick = onAction, compact = true, background = Neo.Surface)
        }
    }
}

@Composable
private fun InfoLine(text: String) {
    Text(text = text, fontSize = 12.sp, color = Neo.DarkGreen)
}
