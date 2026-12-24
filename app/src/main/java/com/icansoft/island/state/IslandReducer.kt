package com.icansoft.island.state

import com.icansoft.island.core.domain.IslandPolicy
import com.icansoft.island.core.model.ActivityKind
import com.icansoft.island.core.model.GameMode
import com.icansoft.island.core.model.IslandMode
import com.icansoft.island.core.model.IslandUiState
import com.icansoft.island.core.model.ModeCandidate
import com.icansoft.island.core.model.ModeResolutionInput

/**
 * Reducer murni: (state, event) -> state baru. Tidak mengakses Android API.
 * Keputusan mode (prioritas + TTL) didelegasikan ke [IslandPolicy]
 * (Rust core bila tersedia, fallback Kotlin bila tidak).
 */
object IslandReducer {

    private const val TTL_VOLUME = 1_800L
    private const val TTL_SYSTEM_EVENT = 2_800L
    private const val TTL_NOTIFICATION = 6_000L
    private const val TTL_MEDIA_PAUSED = 2_500L

    fun reduce(state: IslandUiState, event: IslandEvent, policy: IslandPolicy, nowMs: Long): IslandUiState {
        var now = nowMs
        val updated: IslandUiState = when (event) {
            is IslandEvent.SettingsChanged -> state.copy(settings = event.settings)
            is IslandEvent.ServiceRunningChanged -> if (event.running) {
                state.copy(serviceRunning = true)
            } else {
                state.copy(
                    serviceRunning = false,
                    expanded = false,
                    quickReply = null,
                    overlayVisible = false,
                    mode = IslandMode.HIDDEN
                )
            }
            is IslandEvent.PermissionChanged -> state.copy(permission = event.status)
            is IslandEvent.NotificationPosted -> {
                now = event.nowElapsed
                state.copy(
                    activeNotification = event.view,
                    notificationCount = event.count,
                    notificationAtElapsedMs = now
                )
            }
            is IslandEvent.NotificationsChanged -> {
                now = event.nowElapsed
                val next = event.active
                state.copy(
                    activeNotification = next,
                    notificationCount = event.count,
                    notificationAtElapsedMs = if (next != null) now else state.notificationAtElapsedMs,
                    quickReply = state.quickReply?.let { qr ->
                        if (next == null || next.key != qr.key) qr else qr
                    }
                )
            }
            is IslandEvent.QuickReplyStarted -> {
                now = event.nowElapsed
                state.copy(quickReply = event.ui, quickReplyAtElapsedMs = now, expanded = false)
            }
            is IslandEvent.QuickReplyUpdated -> state.copy(quickReply = event.ui)
            IslandEvent.QuickReplyDismissed -> state.copy(quickReply = null)
            is IslandEvent.MediaChanged -> {
                now = event.nowElapsed
                state.copy(media = event.media, mediaAtElapsedMs = now)
            }
            is IslandEvent.VolumeChanged -> {
                now = event.nowElapsed
                state.copy(volume = event.volume, volumeAtElapsedMs = now)
            }
            is IslandEvent.SystemEventRaised -> {
                now = event.nowElapsed
                state.copy(systemEvent = event.event, systemEventAtElapsedMs = now)
            }
            is IslandEvent.SystemStatusChanged -> state.copy(status = event.status)
            is IslandEvent.TimerChanged -> state.copy(timer = event.timer)
            is IslandEvent.GameStateChanged -> state.copy(game = event.game)
            is IslandEvent.ScreenInteractiveChanged -> state.copy(game = state.game.copy(screenOn = event.screenOn))
            is IslandEvent.RustAvailabilityChanged -> state.copy(rustAvailable = event.available)
            is IslandEvent.ExpandedChanged -> state.copy(expanded = event.expanded)
            is IslandEvent.Tick -> {
                now = event.nowElapsed
                state
            }
        }
        return recomputeMode(updated, policy, now)
    }

    private fun recomputeMode(state: IslandUiState, policy: IslandPolicy, now: Long): IslandUiState {
        if (!state.serviceRunning) {
            return state.copy(overlayVisible = false, mode = IslandMode.HIDDEN)
        }
        val baseVisible = state.settings.islandEnabled && state.permission.overlay && !state.game.hiddenByGame
        val visible = if (state.settings.gameMode == GameMode.MANUAL) {
            baseVisible && state.settings.manualVisible
        } else {
            baseVisible
        }
        if (!visible) {
            return state.copy(overlayVisible = false, mode = IslandMode.HIDDEN)
        }

        val candidates = buildList {
            state.quickReply?.let {
                add(ModeCandidate(ActivityKind.QUICK_REPLY, 100, state.quickReplyAtElapsedMs, 0L, sticky = true))
            }
            if (state.expanded) {
                add(ModeCandidate(ActivityKind.EXPANDED, 90, now, 0L, sticky = true))
            }
            state.volume?.let {
                add(ModeCandidate(ActivityKind.VOLUME, 80, state.volumeAtElapsedMs, TTL_VOLUME, sticky = false))
            }
            state.systemEvent?.let {
                add(ModeCandidate(ActivityKind.SYSTEM_EVENT, 70, state.systemEventAtElapsedMs, TTL_SYSTEM_EVENT, sticky = false))
            }
            state.activeNotification?.let {
                add(ModeCandidate(ActivityKind.NOTIFICATION, 60, state.notificationAtElapsedMs, TTL_NOTIFICATION, sticky = false))
            }
            state.media?.let { media ->
                if (media.isPlaying) {
                    add(ModeCandidate(ActivityKind.MUSIC, 50, state.mediaAtElapsedMs, 0L, sticky = true))
                } else {
                    add(ModeCandidate(ActivityKind.MUSIC, 50, state.mediaAtElapsedMs, TTL_MEDIA_PAUSED, sticky = false))
                }
            }
        }

        val decision = policy.resolveActiveMode(
            ModeResolutionInput(
                candidates = candidates,
                nowMs = now,
                gameHidden = false,
                overlayVisible = true,
                expanded = state.expanded
            )
        )
        val mode = when (decision.mode ?: ActivityKind.COMPACT) {
            ActivityKind.COMPACT -> IslandMode.COMPACT
            ActivityKind.MUSIC -> IslandMode.MUSIC
            ActivityKind.NOTIFICATION -> IslandMode.NOTIFICATION
            ActivityKind.SYSTEM_EVENT -> IslandMode.SYSTEM_EVENT
            ActivityKind.VOLUME -> IslandMode.VOLUME
            ActivityKind.EXPANDED -> IslandMode.EXPANDED
            ActivityKind.QUICK_REPLY -> IslandMode.QUICK_REPLY
        }
        return state.copy(overlayVisible = true, mode = mode)
    }
}
