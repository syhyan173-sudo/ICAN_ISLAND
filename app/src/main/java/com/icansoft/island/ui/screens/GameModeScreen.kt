package com.icansoft.island.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.icansoft.island.core.model.GameMode
import com.icansoft.island.core.model.IslandUiState
import com.icansoft.island.di.AppGraph
import com.icansoft.island.feature.permissions.InstalledApps
import com.icansoft.island.feature.permissions.PermissionManager
import com.icansoft.island.ui.components.NeoBadge
import com.icansoft.island.ui.components.NeoButton
import com.icansoft.island.ui.components.NeoCard
import com.icansoft.island.ui.components.NeoNotice
import com.icansoft.island.ui.components.NeoOptionRow
import com.icansoft.island.ui.components.NeoPage
import com.icansoft.island.ui.components.NeoSwitchRow
import com.icansoft.island.ui.theme.Neo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun GameModeScreen(
    state: IslandUiState,
    graph: AppGraph,
    scope: CoroutineScope,
    context: Context
) {
    val settings = state.settings
    val installed = remember { InstalledApps.launcherApps(context) }
    val games = remember(installed) { installed.filter { it.isGame } }
    val others = remember(installed) { installed.filter { !it.isGame } }
    var showAll by remember { mutableStateOf(false) }

    val updateSettings: ((com.icansoft.island.core.model.AppSettings) -> com.icansoft.island.core.model.AppSettings) -> Unit = { transform ->
        scope.launch { graph.settingsRepository.update(transform) }
    }
    val toggleGame: (String, Boolean) -> Unit = { pkg, checked ->
        updateSettings { current ->
            current.copy(
                gamePackages = if (checked) current.gamePackages + pkg else current.gamePackages - pkg
            )
        }
    }

    NeoPage(title = "Game Mode", subtitle = "Sembunyikan island otomatis saat bermain game") {
        if (!state.permission.usageAccess) {
            NeoCard(background = Neo.Warning) {
                Text(text = "Akses penggunaan belum aktif", fontSize = 15.sp, fontWeight = FontWeight.Black)
                Text(
                    text = "Game Mode membutuhkan Usage Access untuk mengetahui aplikasi yang sedang tampil. Tanpa izin ini hanya mode Selalu tampil dan Manual yang efektif.",
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeoButton(
                        text = "Buka akses penggunaan",
                        onClick = { PermissionManager.openUsageAccessSettings(context) },
                        compact = true,
                        background = Neo.Surface
                    )
                    NeoButton(
                        text = "Coba lagi",
                        onClick = { graph.refreshPermissions() },
                        compact = true,
                        background = Neo.OffWhite
                    )
                }
            }
        }

        NeoCard {
            Text(text = "Mode", fontSize = 15.sp, fontWeight = FontWeight.Black)
            NeoOptionRow(
                label = "Hide otomatis",
                selected = settings.gameMode == GameMode.HIDE_AUTO,
                onClick = { updateSettings { it.copy(gameMode = GameMode.HIDE_AUTO) } }
            )
            Text(
                text = "Island disembunyikan saat game di daftar terdeteksi di foreground, lalu kembali 700 ms setelah keluar game.",
                fontSize = 12.sp,
                color = Neo.Muted
            )
            NeoOptionRow(
                label = "Selalu tampil",
                selected = settings.gameMode == GameMode.ALWAYS_SHOW,
                onClick = { updateSettings { it.copy(gameMode = GameMode.ALWAYS_SHOW) } }
            )
            Text(text = "Deteksi game tidak berjalan (hemat baterai).", fontSize = 12.sp, color = Neo.Muted)
            NeoOptionRow(
                label = "Manual",
                selected = settings.gameMode == GameMode.MANUAL,
                onClick = { updateSettings { it.copy(gameMode = GameMode.MANUAL) } }
            )
            if (settings.gameMode == GameMode.MANUAL) {
                NeoSwitchRow(
                    title = "Tampilkan island",
                    subtitle = "Kontrol manual tanpa deteksi otomatis",
                    checked = settings.manualVisible,
                    onCheckedChange = { visible -> updateSettings { it.copy(manualVisible = visible) } }
                )
            }
        }

        NeoCard(background = Neo.OffWhite) {
            Text(text = "Status deteksi", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(
                text = "Foreground: ${state.game.foregroundLabel ?: "\u2014"}",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NeoBadge(
                    text = if (state.game.isGame) "Game terdeteksi" else "Bukan game",
                    background = if (state.game.isGame) Neo.Lime else Neo.Surface
                )
                if (state.game.hiddenByGame) {
                    NeoBadge(text = "Island disembunyikan", background = Neo.Warning)
                }
                NeoBadge(
                    text = if (state.game.shouldPoll) "Memantau" else "Tidak memantau",
                    background = Neo.Surface
                )
            }
            Text(
                text = "Layar ${if (state.game.screenOn) "nyala" else "mati"} \u00B7 polling 2 detik hanya saat layar nyala",
                fontSize = 12.sp,
                color = Neo.Muted
            )
        }

        NeoCard {
            Text(text = "Daftar game", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeoBadge(text = "${settings.gamePackages.size} dipilih")
                if (settings.gamePackages.isNotEmpty()) {
                    NeoButton(
                        text = "Kosongkan daftar",
                        onClick = { updateSettings { it.copy(gamePackages = emptySet()) } },
                        compact = true,
                        background = Neo.Surface
                    )
                }
            }
            if (installed.isEmpty()) {
                Text(text = "Tidak dapat membaca daftar aplikasi.", fontSize = 12.sp, color = Neo.Muted)
            }
            if (games.isNotEmpty()) {
                Text(text = "Disarankan (kategori Game)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Neo.Teal)
                games.forEach { app ->
                    AppToggleRow(
                        label = app.label,
                        checked = app.packageName in settings.gamePackages,
                        badge = "Game"
                    ) { checked -> toggleGame(app.packageName, checked) }
                }
            }
            NeoButton(
                text = if (showAll) "Sembunyikan aplikasi lain" else "Tambah dari aplikasi lain (${others.size})",
                onClick = { showAll = !showAll },
                compact = true,
                background = Neo.Surface
            )
            if (showAll) {
                others.forEach { app ->
                    AppToggleRow(
                        label = app.label,
                        checked = app.packageName in settings.gamePackages
                    ) { checked -> toggleGame(app.packageName, checked) }
                }
            }
            val installedPackages = installed.map { it.packageName }.toSet()
            val missingSelected = settings.gamePackages.filter { it !in installedPackages }
            if (missingSelected.isNotEmpty()) {
                Text(text = "Paket terpilih lain", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Neo.Teal)
                missingSelected.forEach { pkg ->
                    AppToggleRow(
                        label = InstalledApps.labelFor(context, pkg),
                        checked = true
                    ) { checked -> toggleGame(pkg, checked) }
                }
            }
        }

        NeoCard {
            Text(text = "Agar tidak dimatikan MIUI 13", fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(
                text = "1. Autostart ON untuk Ican Soft Island.\n" +
                    "2. Battery saver: No restrictions.\n" +
                    "3. Kunci kartu aplikasi di Recent apps.\n" +
                    "4. Matikan \u201CRestrict background activity\u201D bila tersedia.",
                fontSize = 12.sp,
                lineHeight = 18.sp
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
        }

        NeoNotice(
            text = "Deteksi memakai UsageStatsManager (bukan AccessibilityService). Hasil dapat tertunda 2\u20133 detik dan bergantung pada ROM. Bila tidak bekerja, gunakan mode Manual.",
            background = Neo.OffWhite
        )
    }
}
