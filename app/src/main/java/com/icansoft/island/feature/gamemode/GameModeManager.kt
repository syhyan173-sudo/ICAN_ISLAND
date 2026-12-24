package com.icansoft.island.feature.gamemode

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.icansoft.island.core.domain.IslandPolicy
import com.icansoft.island.core.model.GameMode
import com.icansoft.island.core.model.GamePolicyInput
import com.icansoft.island.core.model.GameState
import com.icansoft.island.feature.permissions.PermissionManager
import com.icansoft.island.state.IslandEvent
import com.icansoft.island.state.IslandStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Mendeteksi aplikasi game di foreground memakai UsageStatsManager (polling
 * 2 detik hanya saat layar nyala & mode Hide Auto) lalu mengevaluasi state
 * machine debounce di Rust core (fallback Kotlin).
 */
class GameModeManager(
    private val context: Context,
    private val store: IslandStateStore,
    private val policy: IslandPolicy
) {
    private val packageManager = context.packageManager
    private var job: Job? = null

    private var lastPollElapsedMs = 0L
    private var lastQueryEndMs = 0L
    private var lastForeground: String? = null
    private var candidatePkg: String? = null
    private var candidateSinceMs: Long = 0L
    private var currentlyHidden = false
    private var lastReported: GameState? = null
    private var lastMode: GameMode? = null

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        lastPollElapsedMs = SystemClock.elapsedRealtime()
        job = scope.launch(Dispatchers.Default) { loop() }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun loop() {
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            try {
                evaluateOnce()
            } catch (e: Exception) {
                Log.w(TAG, "Evaluasi game mode gagal: ${e.javaClass.simpleName}")
            }
            delay(POLL_TICK_MS)
        }
    }

    private fun evaluateOnce() {
        val state = store.current()
        if (!state.serviceRunning) return
        val settings = state.settings

        if (!state.permission.usageAccess) {
            if (currentlyHidden) {
                currentlyHidden = false
                candidatePkg = null
                candidateSinceMs = 0L
                report(GameState(
                    foregroundPackage = lastForeground,
                    foregroundLabel = lastForeground?.let { labelOf(it) },
                    hiddenByGame = false,
                    shouldPoll = false,
                    screenOn = state.game.screenOn
                ))
            }
            return
        }

        if (settings.gameMode != lastMode) {
            lastMode = settings.gameMode
            candidatePkg = null
            candidateSinceMs = 0L
            lastPollElapsedMs = 0L
        }

        val now = SystemClock.elapsedRealtime()
        val screenOn = state.game.screenOn
        val shouldQuery = settings.gameMode == GameMode.HIDE_AUTO && screenOn && now - lastPollElapsedMs >= POLL_INTERVAL_MS
        if (shouldQuery) {
            lastPollElapsedMs = now
            queryForeground(now)
        }

        val decision = policy.evaluateGameMode(
            GamePolicyInput(
                foregroundPkg = lastForeground,
                screenOn = screenOn,
                mode = settings.gameMode,
                gamePackages = settings.gamePackages.toList(),
                manualVisible = settings.manualVisible,
                candidatePkg = candidatePkg,
                candidateSinceMs = candidateSinceMs,
                nowMs = now,
                currentlyHiddenByGame = currentlyHidden,
                debounceMs = DEBOUNCE_MS
            )
        )
        candidatePkg = decision.candidatePkg
        candidateSinceMs = decision.candidateSinceMs
        currentlyHidden = decision.currentlyHiddenByGame
        lastPollElapsedMs = if (decision.shouldPoll) lastPollElapsedMs else 0L

        val fg = lastForeground
        val next = GameState(
            foregroundPackage = fg,
            foregroundLabel = fg?.let { labelOf(it) },
            isGame = fg != null && fg in settings.gamePackages,
            hiddenByGame = decision.hideIsland,
            shouldPoll = decision.shouldPoll,
            screenOn = screenOn
        )
        report(next)
    }

    private fun report(game: GameState) {
        if (game != lastReported) {
            lastReported = game
            store.dispatch(IslandEvent.GameStateChanged(game))
        }
    }

    private fun queryForeground(now: Long) {
        val usm = runCatching { context.getSystemService(UsageStatsManager::class.java) }.getOrNull() ?: return
        val begin = if (lastQueryEndMs == 0L) now - 60_000L else lastQueryEndMs
        val events = runCatching { usm.queryEvents(begin, now) }.getOrNull() ?: return
        lastQueryEndMs = now
        val usageEvent = UsageEvents.Event()
        var resumedPackage: String? = null
        while (events.hasNextEvent()) {
            if (!events.getNextEvent(usageEvent)) break
            if (usageEvent.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                val pkg = usageEvent.packageName
                if (!pkg.isNullOrBlank()) resumedPackage = pkg
            }
        }
        if (resumedPackage != null) lastForeground = resumedPackage
    }

    private fun labelOf(pkg: String): String = runCatching {
        val info = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(pkg)

    companion object {
        private const val TAG = "GameModeManager"
        private const val POLL_INTERVAL_MS = 2_000L
        private const val POLL_TICK_MS = 300L
        private const val DEBOUNCE_MS = 700L
    }
}
