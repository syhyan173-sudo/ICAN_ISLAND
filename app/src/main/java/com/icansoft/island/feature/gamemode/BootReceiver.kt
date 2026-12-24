package com.icansoft.island.feature.gamemode

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.icansoft.island.IcanIslandApp
import com.icansoft.island.feature.overlay.IslandOverlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Menyalakan ulang foreground service setelah BOOT_COMPLETED bila pengguna
 * mengaktifkan island dan izin overlay masih ada. Android 12 memberi
 * pengecualian startForegroundService untuk BOOT_COMPLETED.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        val app = context.applicationContext as? IcanIslandApp ?: run {
            pendingResult.finish()
            return
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val graph = app.graph
                val settings = graph.settingsRepository.settings.first()
                val canOverlay = Settings.canDrawOverlays(context)
                if (settings.islandEnabled && canOverlay) {
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, IslandOverlayService::class.java)
                            .setAction(IslandOverlayService.ACTION_START)
                    )
                }
            } catch (e: Exception) {
                // Tidak ada yang bisa dilakukan saat boot; Dashboard akan menampilkan status.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
