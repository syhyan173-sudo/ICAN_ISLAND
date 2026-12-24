package com.icansoft.island

import com.icansoft.island.core.domain.KotlinFallbackPolicy
import com.icansoft.island.core.model.ActivityKind
import com.icansoft.island.core.model.GameMode
import com.icansoft.island.core.model.GamePolicyInput
import com.icansoft.island.core.model.ModeCandidate
import com.icansoft.island.core.model.ModeResolutionInput
import com.icansoft.island.core.model.RawMessage
import com.icansoft.island.core.model.RawNotificationInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinFallbackPolicyTest {

    private val policy = KotlinFallbackPolicy

    @Test
    fun condense_usesLastMessageAndTruncatesToCodePoints() {
        val input = RawNotificationInput(
            key = "k1",
            packageName = "com.whatsapp",
            appLabel = "WhatsApp",
            title = "",
            body = "",
            messages = listOf(
                RawMessage("A", "halo", 1L),
                RawMessage("A", "pesan   terakhir yang sangat panjang", 2L)
            ),
            groupKey = null,
            isGroupSummary = false,
            isSensitive = false,
            timestampMs = 10L,
            maxPreviewChars = 8
        )
        val out = policy.condenseNotification(input)
        assertEquals("WhatsApp", out.displayTitle)
        // maxPreviewChars dibatasi minimum 16 oleh policy (Kotlin & Rust).
        assertEquals("pesan terakhir y", out.preview)
        assertEquals(2, out.messageCount)
        assertTrue(out.truncated)
        assertEquals(out, policy.condenseNotification(input))
    }

    @Test
    fun condense_handlesEmptyContent() {
        val input = RawNotificationInput(
            key = "k2",
            packageName = "p",
            appLabel = "App",
            title = "Judul",
            body = "   ",
            messages = emptyList(),
            groupKey = null,
            isGroupSummary = false,
            isSensitive = true,
            timestampMs = 1L
        )
        val out = policy.condenseNotification(input)
        assertEquals("Judul", out.displayTitle)
        assertEquals("", out.preview)
        assertEquals(0, out.messageCount)
        assertFalse(out.truncated)
        assertTrue(out.isSensitive)
    }

    @Test
    fun resolveActiveMode_picksHighestPriorityValidCandidate() {
        val input = ModeResolutionInput(
            candidates = listOf(
                ModeCandidate(ActivityKind.VOLUME, 80, 1_000L, 1_800L, false),
                ModeCandidate(ActivityKind.NOTIFICATION, 60, 2_000L, 6_000L, false)
            ),
            nowMs = 2_500L,
            gameHidden = false,
            overlayVisible = true,
            expanded = false
        )
        val decision = policy.resolveActiveMode(input)
        assertEquals(ActivityKind.VOLUME, decision.mode)
        assertEquals(ActivityKind.VOLUME, decision.activeCandidateKind)
        assertEquals(300L, decision.ttlRemainingMs)
    }

    @Test
    fun resolveActiveMode_dropsExpiredCandidatesAndFallsBackToCompact() {
        val expired = ModeResolutionInput(
            candidates = listOf(ModeCandidate(ActivityKind.VOLUME, 80, 1_000L, 1_800L, false)),
            nowMs = 2_801L,
            gameHidden = false,
            overlayVisible = true,
            expanded = false
        )
        assertEquals(ActivityKind.COMPACT, policy.resolveActiveMode(expired).mode)

        val stuckNotification = ModeResolutionInput(
            candidates = listOf(ModeCandidate(ActivityKind.NOTIFICATION, 60, 1_000L, 6_000L, false)),
            nowMs = 4_000L,
            gameHidden = false,
            overlayVisible = true,
            expanded = false
        )
        val decision = policy.resolveActiveMode(stuckNotification)
        assertEquals(ActivityKind.NOTIFICATION, decision.mode)
        assertEquals(3_000L, decision.ttlRemainingMs)
    }

    @Test
    fun resolveActiveMode_hiddenWhenGameOrOverlayInvisible() {
        val candidates = listOf(ModeCandidate(ActivityKind.QUICK_REPLY, 100, 0L, 0L, true))
        val hiddenByGame = ModeResolutionInput(candidates, 100L, gameHidden = true, overlayVisible = true, expanded = false)
        assertNull(policy.resolveActiveMode(hiddenByGame).mode)
        val invisible = ModeResolutionInput(candidates, 100L, gameHidden = false, overlayVisible = false, expanded = false)
        assertNull(policy.resolveActiveMode(invisible).mode)
    }

    @Test
    fun evaluateGameMode_hidesDuringGameAndDebouncesExit() {
        val inGame = GamePolicyInput(
            foregroundPkg = "com.game",
            screenOn = true,
            mode = GameMode.HIDE_AUTO,
            gamePackages = listOf("com.game"),
            manualVisible = true,
            candidatePkg = null,
            candidateSinceMs = 0L,
            nowMs = 2_000L,
            currentlyHiddenByGame = false
        )
        val hidden = policy.evaluateGameMode(inGame)
        assertTrue(hidden.hideIsland)
        assertTrue(hidden.shouldPoll)
        assertNull(hidden.candidatePkg)
        assertTrue(hidden.currentlyHiddenByGame)

        val exitTooEarly = inGame.copy(
            foregroundPkg = "com.chat",
            candidatePkg = "com.chat",
            candidateSinceMs = 2_100L,
            nowMs = 2_500L,
            currentlyHiddenByGame = true
        )
        val stillHidden = policy.evaluateGameMode(exitTooEarly)
        assertTrue(stillHidden.hideIsland)
        assertEquals("com.chat", stillHidden.candidatePkg)
        assertEquals(2_100L, stillHidden.candidateSinceMs)

        val exitAfterDebounce = exitTooEarly.copy(nowMs = 2_800L)
        val shown = policy.evaluateGameMode(exitAfterDebounce)
        assertFalse(shown.hideIsland)
        assertNull(shown.candidatePkg)
        assertFalse(shown.currentlyHiddenByGame)
    }

    @Test
    fun evaluateGameMode_otherModesNeverHideOrPoll() {
        val base = GamePolicyInput(
            foregroundPkg = "com.game",
            screenOn = true,
            mode = GameMode.ALWAYS_SHOW,
            gamePackages = listOf("com.game"),
            manualVisible = true,
            candidatePkg = null,
            candidateSinceMs = 0L,
            nowMs = 1_000L,
            currentlyHiddenByGame = false
        )
        val always = policy.evaluateGameMode(base)
        assertFalse(always.hideIsland)
        assertFalse(always.shouldPoll)
        val manual = policy.evaluateGameMode(base.copy(mode = GameMode.MANUAL))
        assertFalse(manual.hideIsland)
        assertFalse(manual.shouldPoll)
    }
}
