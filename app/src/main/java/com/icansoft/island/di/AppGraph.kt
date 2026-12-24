package com.icansoft.island.di

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.icansoft.island.core.domain.IslandPolicy
import com.icansoft.island.core.domain.KotlinFallbackPolicy
import com.icansoft.island.core.model.AppSettings
import com.icansoft.island.data.media.MediaSessionAdapter
import com.icansoft.island.data.notification.NotificationParser
import com.icansoft.island.data.notification.NotificationRepository
import com.icansoft.island.data.rust.RustBridge
import com.icansoft.island.data.settings.SettingsRepository
import com.icansoft.island.data.system.SystemStatusCollector
import com.icansoft.island.data.system.TimerController
import com.icansoft.island.data.volume.VolumeManager
import com.icansoft.island.feature.gamemode.GameModeManager
import com.icansoft.island.feature.overlay.IslandOverlayService
import com.icansoft.island.feature.permissions.PermissionManager
import com.icansoft.island.feature.quickreply.QuickReplyManager
import com.icansoft.island.state.IslandEvent
import com.icansoft.island.state.IslandStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Wiring manual (ADR-008). Seluruh komponen berumur proses dan dibuat malas
 * saat pertama diakses. Tidak ada Hilt/Koin.
 */
class AppGraph(val context: Context) {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(context) }

    private val _settingsState = MutableStateFlow(AppSettings())
    val settingsState: StateFlow<AppSettings> = _settingsState.asStateFlow()

    val policy: IslandPolicy = RustBridge(KotlinFallbackPolicy)
    val stateStore: IslandStateStore by lazy { IslandStateStore(policy) }
    val notificationRepository: NotificationRepository by lazy { NotificationRepository() }
    val parser: NotificationParser by lazy { NotificationParser(context, policy) }
    val mediaAdapter: MediaSessionAdapter by lazy {
        MediaSessionAdapter(context) { view, elapsed ->
            stateStore.dispatchAt(IslandEvent.MediaChanged(view, elapsed), elapsed)
        }
    }
    val volumeManager: VolumeManager by lazy {
        VolumeManager(context) { view, elapsed ->
            stateStore.dispatchAt(IslandEvent.VolumeChanged(view, elapsed), elapsed)
        }
    }
    val timerController: TimerController by lazy { TimerController(stateStore) }
    val systemStatusCollector: SystemStatusCollector by lazy { SystemStatusCollector(context, stateStore) }
    val quickReplyManager: QuickReplyManager by lazy {
        QuickReplyManager(context, stateStore, notificationRepository)
    }
    val gameModeManager: GameModeManager by lazy { GameModeManager(context, stateStore, policy) }

    init {
        appScope.launch {
            settingsRepository.settings.collect { settings ->
                _settingsState.value = settings
                stateStore.dispatch(IslandEvent.SettingsChanged(settings))
            }
        }
        appScope.launch(Dispatchers.Default) {
            val available = policy.usingRust
            stateStore.dispatch(IslandEvent.RustAvailabilityChanged(available))
        }
        refreshPermissions()
    }

    fun refreshPermissions() {
        stateStore.dispatch(IslandEvent.PermissionChanged(PermissionManager.status(context)))
    }

    fun startIslandService() {
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, IslandOverlayService::class.java).setAction(IslandOverlayService.ACTION_START)
            )
        }
    }

    fun stopIslandService() {
        runCatching {
            context.stopService(Intent(context, IslandOverlayService::class.java))
        }
    }
}
