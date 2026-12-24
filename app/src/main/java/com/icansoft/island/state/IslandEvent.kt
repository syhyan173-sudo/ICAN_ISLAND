package com.icansoft.island.state

import com.icansoft.island.core.model.AppSettings
import com.icansoft.island.core.model.GameState
import com.icansoft.island.core.model.MediaView
import com.icansoft.island.core.model.NotificationView
import com.icansoft.island.core.model.PermissionStatus
import com.icansoft.island.core.model.QuickReplyUi
import com.icansoft.island.core.model.SystemEventView
import com.icansoft.island.core.model.SystemStatus
import com.icansoft.island.core.model.TimerUiState
import com.icansoft.island.core.model.VolumeView

sealed interface IslandEvent {
    data class SettingsChanged(val settings: AppSettings) : IslandEvent
    data class ServiceRunningChanged(val running: Boolean) : IslandEvent
    data class PermissionChanged(val status: PermissionStatus) : IslandEvent
    data class NotificationPosted(val view: NotificationView, val count: Int, val nowElapsed: Long) : IslandEvent
    data class NotificationsChanged(val active: NotificationView?, val count: Int, val nowElapsed: Long) : IslandEvent
    data class QuickReplyStarted(val ui: QuickReplyUi, val nowElapsed: Long) : IslandEvent
    data class QuickReplyUpdated(val ui: QuickReplyUi) : IslandEvent
    data object QuickReplyDismissed : IslandEvent
    data class MediaChanged(val media: MediaView?, val nowElapsed: Long) : IslandEvent
    data class VolumeChanged(val volume: VolumeView?, val nowElapsed: Long) : IslandEvent
    data class SystemEventRaised(val event: SystemEventView?, val nowElapsed: Long) : IslandEvent
    data class SystemStatusChanged(val status: SystemStatus) : IslandEvent
    data class TimerChanged(val timer: TimerUiState) : IslandEvent
    data class GameStateChanged(val game: GameState) : IslandEvent
    data class ScreenInteractiveChanged(val screenOn: Boolean) : IslandEvent
    data class RustAvailabilityChanged(val available: Boolean) : IslandEvent
    data class ExpandedChanged(val expanded: Boolean) : IslandEvent
    data class Tick(val nowElapsed: Long) : IslandEvent
}
