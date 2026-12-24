package com.icansoft.island.core.domain

import com.icansoft.island.core.model.ActivityKind
import com.icansoft.island.core.model.CondensedNotification
import com.icansoft.island.core.model.GameMode
import com.icansoft.island.core.model.GamePolicyDecision
import com.icansoft.island.core.model.GamePolicyInput
import com.icansoft.island.core.model.ModeCandidate
import com.icansoft.island.core.model.ModeDecision
import com.icansoft.island.core.model.ModeResolutionInput
import com.icansoft.island.core.model.RawNotificationInput
import kotlin.math.min

/** Kontrak logika murni. Implementasi utama: RustBridge (UniFFI), fallback: KotlinFallbackPolicy. */
interface IslandPolicy {
    fun condenseNotification(input: RawNotificationInput): CondensedNotification
    fun resolveActiveMode(input: ModeResolutionInput): ModeDecision
    fun evaluateGameMode(input: GamePolicyInput): GamePolicyDecision
    val usingRust: Boolean
}

object KotlinFallbackPolicy : IslandPolicy {
    override val usingRust: Boolean = false

    override fun condenseNotification(input: RawNotificationInput): CondensedNotification {
        val title = input.title.ifBlank { input.appLabel }.trim()
        val lastMessage = input.messages.lastOrNull()?.text
        val raw = lastMessage?.takeIf { it.isNotBlank() }
            ?: input.body.takeIf { it.isNotBlank() }
            ?: input.messages.lastOrNull()?.text
            ?: ""
        val normalized = raw.replace(Regex("\\s+"), " ").trim()
        val max = input.maxPreviewChars.coerceIn(16, 2000)
        val preview = safeTakeCodePoints(normalized, max)
        val truncated = preview.length < normalized.length
        val count = when {
            input.messages.isNotEmpty() -> input.messages.size
            normalized.isNotBlank() -> 1
            else -> 0
        }
        val signature = fnv1a64("${input.key}|${input.timestampMs}|$title|$preview")
        return CondensedNotification(
            signature = signature,
            displayTitle = title,
            preview = preview,
            messageCount = count,
            isSensitive = input.isSensitive,
            truncated = truncated
        )
    }

    override fun resolveActiveMode(input: ModeResolutionInput): ModeDecision {
        if (input.gameHidden || !input.overlayVisible) {
            return ModeDecision(mode = null, activeCandidateKind = null, ttlRemainingMs = 0L)
        }
        val now = input.nowMs
        val valid = input.candidates.filter { c ->
            c.sticky || (c.ttlMs > 0 && now - c.createdAtMs <= c.ttlMs)
        }
        val best = valid.sortedWith(
            compareByDescending<ModeCandidate> { it.priority }
                .thenByDescending { it.createdAtMs }
        ).firstOrNull() ?: return ModeDecision(ActivityKind.COMPACT, ActivityKind.COMPACT, 0L)
        val remaining = if (best.sticky) 0L else (best.createdAtMs + best.ttlMs - now).coerceAtLeast(0L)
        return ModeDecision(best.kind, best.kind, remaining)
    }

    override fun evaluateGameMode(input: GamePolicyInput): GamePolicyDecision {
        if (input.mode == GameMode.ALWAYS_SHOW || input.mode == GameMode.MANUAL) {
            return GamePolicyDecision(
                hideIsland = false,
                shouldPoll = false,
                candidatePkg = null,
                candidateSinceMs = 0L,
                currentlyHiddenByGame = false
            )
        }
        if (!input.screenOn) {
            return GamePolicyDecision(
                hideIsland = input.currentlyHiddenByGame,
                shouldPoll = false,
                candidatePkg = input.candidatePkg,
                candidateSinceMs = input.candidateSinceMs,
                currentlyHiddenByGame = input.currentlyHiddenByGame
            )
        }

        val fg = input.foregroundPkg
        if (fg == null) {
            return GamePolicyDecision(
                hideIsland = input.currentlyHiddenByGame,
                shouldPoll = true,
                candidatePkg = input.candidatePkg,
                candidateSinceMs = input.candidateSinceMs,
                currentlyHiddenByGame = input.currentlyHiddenByGame
            )
        }

        val isGame = fg in input.gamePackages
        if (isGame) {
            return GamePolicyDecision(
                hideIsland = true,
                shouldPoll = true,
                candidatePkg = null,
                candidateSinceMs = 0L,
                currentlyHiddenByGame = true
            )
        }

        if (input.currentlyHiddenByGame) {
            val elapsed = if (input.candidatePkg == fg && input.candidateSinceMs > 0L) {
                input.nowMs - input.candidateSinceMs
            } else {
                -1L
            }
            return if (elapsed >= input.debounceMs) {
                GamePolicyDecision(false, true, null, 0L, false)
            } else if (elapsed >= 0L) {
                GamePolicyDecision(true, true, fg, input.candidateSinceMs, true)
            } else {
                GamePolicyDecision(true, true, fg, input.nowMs, true)
            }
        }

        // Tidak sedang hidden: lacak kandidat non-game agar transisi game -> game tidak flicker.
        return if (input.candidatePkg == fg && input.candidateSinceMs > 0L) {
            if (input.nowMs - input.candidateSinceMs >= input.debounceMs) {
                GamePolicyDecision(false, true, null, 0L, false)
            } else {
                GamePolicyDecision(false, true, fg, input.candidateSinceMs, false)
            }
        } else {
            GamePolicyDecision(false, true, fg, input.nowMs, false)
        }
    }

    private fun safeTakeCodePoints(text: String, maxCodePoints: Int): String {
        if (text.isEmpty()) return text
        val total = text.codePointCount(0, text.length)
        if (total <= maxCodePoints) return text
        val end = text.offsetByCodePoints(0, maxCodePoints)
        return text.substring(0, end)
    }

    private fun fnv1a64(value: String): String {
        var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
        val prime = 0x100000001b3L
        for (b in value.toByteArray(Charsets.UTF_8)) {
            hash = hash xor (b.toLong() and 0xff)
            hash *= prime
        }
        return java.lang.Long.toHexString(hash)
    }
}

fun minInt(a: Int, b: Int): Int = min(a, b)
