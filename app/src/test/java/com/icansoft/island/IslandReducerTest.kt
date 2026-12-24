package com.icansoft.island

import com.icansoft.island.core.domain.KotlinFallbackPolicy
import com.icansoft.island.core.model.AppSettings
import com.icansoft.island.core.model.GameMode
import com.icansoft.island.core.model.GameState
import com.icansoft.island.core.model.IslandMode
import com.icansoft.island.core.model.IslandUiState
import com.icansoft.island.core.model.NotificationView
import com.icansoft.island.core.model.PermissionStatus
import com.icansoft.island.core.model.QuickReplyStatus
import com.icansoft.island.core.model.QuickReplyUi
import com.icansoft.island.core.model.VolumeView
import com.icansoft.island.state.IslandEvent
import com.icansoft.island.state.IslandReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandReducerTest {

    private val policy = KotlinFallbackPolicy

    private fun runningState(): IslandUiState {
        var state = IslandUiState(
            settings = AppSettings(islandEnabled = true),
            permission = PermissionStatus(overlay = true, notificationAccess = true)
        )
        state = IslandReducer.reduce(state, IslandEvent.ServiceRunningChanged(true), policy, 0L)
        return state
    }

    private fun notification(key: String = "n1") = NotificationView(
        key = key,
        packageName = "com.whatsapp",
        appLabel = "WhatsApp",
        title = "Budi",
        preview = "Halo",
        messages = emptyList(),
        timestampMs = 1L,
        count = 1,
        isSensitive = false,
        canReply = true,
        groupKey = null,
        isGroupSummary = false
    )

    @Test
    fun serviceWithoutSettingsOrPermissionStaysHidden() {
        val initial = IslandUiState()
        val running = IslandReducer.reduce(initial, IslandEvent.ServiceRunningChanged(true), policy, 0L)
        assertFalse(running.overlayVisible)
        assertEquals(IslandMode.HIDDEN, running.mode)

        val enabled = IslandReducer.reduce(running, IslandEvent.SettingsChanged(AppSettings(islandEnabled = true)), policy, 0L)
        assertFalse(enabled.overlayVisible)

        val granted = IslandReducer.reduce(
            enabled,
            IslandEvent.PermissionChanged(PermissionStatus(overlay = true)),
            policy,
            0L
        )
        assertTrue(granted.overlayVisible)
        assertEquals(IslandMode.COMPACT, granted.mode)
    }

    @Test
    fun notificationAppearsThenExpiresAfterTtl() {
        var state = runningState()
        state = IslandReducer.reduce(state, IslandEvent.NotificationPosted(notification(), 1, 1_000L), policy, 1_000L)
        assertEquals(IslandMode.NOTIFICATION, state.mode)

        state = IslandReducer.reduce(state, IslandEvent.Tick(7_001L), policy, 7_001L)
        assertEquals(IslandMode.COMPACT, state.mode)
        assertTrue(state.overlayVisible)
        // Isi notifikasi tetap di memori untuk panel, hanya kandidat mode yang kedaluwarsa.
        assertEquals("n1", state.activeNotification?.key)
    }

    @Test
    fun quickReplyOutranksExpandedAndNotifications() {
        var state = runningState()
        state = IslandReducer.reduce(state, IslandEvent.NotificationPosted(notification(), 1, 1_000L), policy, 1_000L)
        state = IslandReducer.reduce(state, IslandEvent.ExpandedChanged(true), policy, 1_100L)
        assertEquals(IslandMode.EXPANDED, state.mode)

        val quick = QuickReplyUi(
            key = "n1",
            packageName = "com.whatsapp",
            appLabel = "WhatsApp",
            sender = "Budi",
            quote = "Halo"
        )
        state = IslandReducer.reduce(state, IslandEvent.QuickReplyStarted(quick, 1_200L), policy, 1_200L)
        assertEquals(IslandMode.QUICK_REPLY, state.mode)
        assertFalse(state.expanded)

        state = IslandReducer.reduce(
            state,
            IslandEvent.QuickReplyUpdated(quick.copy(status = QuickReplyStatus.DELIVERED)),
            policy,
            1_300L
        )
        assertEquals(IslandMode.QUICK_REPLY, state.mode)

        state = IslandReducer.reduce(state, IslandEvent.QuickReplyDismissed, policy, 1_400L)
        assertEquals(IslandMode.NOTIFICATION, state.mode)
        assertNull(state.quickReply)
    }

    @Test
    fun volumeOutranksSystemEventAndNotificationUntilTtl() {
        var state = runningState()
        state = IslandReducer.reduce(state, IslandEvent.NotificationPosted(notification(), 1, 1_000L), policy, 1_000L)
        state = IslandReducer.reduce(
            state,
            IslandEvent.VolumeChanged(VolumeView(3, 0, 15, 60, false, false), 1_500L),
            policy,
            1_500L
        )
        assertEquals(IslandMode.VOLUME, state.mode)

        state = IslandReducer.reduce(state, IslandEvent.Tick(3_301L), policy, 3_301L)
        assertEquals(IslandMode.NOTIFICATION, state.mode)

        state = IslandReducer.reduce(state, IslandEvent.Tick(7_001L), policy, 7_001L)
        assertEquals(IslandMode.COMPACT, state.mode)
    }

    @Test
    fun gameHiddenHidesOverlayAndRestoresIt() {
        var state = runningState()
        state = IslandReducer.reduce(
            state,
            IslandEvent.GameStateChanged(GameState(hiddenByGame = true, foregroundPackage = "com.game")),
            policy,
            500L
        )
        assertFalse(state.overlayVisible)
        assertEquals(IslandMode.HIDDEN, state.mode)

        state = IslandReducer.reduce(
            state,
            IslandEvent.GameStateChanged(GameState(hiddenByGame = false)),
            policy,
            900L
        )
        assertTrue(state.overlayVisible)
        assertEquals(IslandMode.COMPACT, state.mode)
    }

    @Test
    fun manualGameModeHonorsManualVisibleToggle() {
        var state = runningState()
        state = IslandReducer.reduce(
            state,
            IslandEvent.SettingsChanged(AppSettings(islandEnabled = true, gameMode = GameMode.MANUAL, manualVisible = false)),
            policy,
            500L
        )
        assertFalse(state.overlayVisible)

        state = IslandReducer.reduce(
            state,
            IslandEvent.SettingsChanged(AppSettings(islandEnabled = true, gameMode = GameMode.MANUAL, manualVisible = true)),
            policy,
            600L
        )
        assertTrue(state.overlayVisible)
    }

    @Test
    fun stoppingServiceClearsTransientUi() {
        var state = runningState()
        state = IslandReducer.reduce(state, IslandEvent.ExpandedChanged(true), policy, 100L)
        state = IslandReducer.reduce(state, IslandEvent.ServiceRunningChanged(false), policy, 200L)
        assertFalse(state.serviceRunning)
        assertFalse(state.overlayVisible)
        assertFalse(state.expanded)
        assertEquals(IslandMode.HIDDEN, state.mode)
        assertNull(state.quickReply)
    }
}
