package com.icansoft.island.data.system

import android.os.SystemClock
import com.icansoft.island.core.model.SystemEventKind
import com.icansoft.island.core.model.SystemEventView
import com.icansoft.island.core.model.TimerUiState
import com.icansoft.island.state.IslandEvent
import com.icansoft.island.state.IslandStateStore

/**
 * Timer + stopwatch berbasis elapsedRealtime (monotonic). State hanya di memori
 * dan hilang bila proses dibunuh — batasan yang didokumentasikan blueprint.
 */
class TimerController(
    private val store: IslandStateStore,
    private val timeSource: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private var durationMs: Long = DEFAULT_DURATION_MS
    private var remainingMs: Long = DEFAULT_DURATION_MS
    private var timerRunning: Boolean = false
    private var timerEndElapsedMs: Long = 0L

    private var stopwatchRunning: Boolean = false
    private var stopwatchAccumMs: Long = 0L
    private var stopwatchStartElapsedMs: Long = 0L

    private var lastPublishedTimerSec: Long = -1L
    private var lastPublishedStopwatchMs: Long = -1L
    private var eventCounter: Long = 0L

    fun snapshot(): TimerUiState = TimerUiState(
        timerDurationMs = durationMs,
        timerRemainingMs = currentRemainingMs(timeSource()),
        timerRunning = timerRunning,
        stopwatchRunning = stopwatchRunning,
        stopwatchAccumMs = stopwatchAccumMs,
        stopwatchStartElapsedMs = stopwatchStartElapsedMs
    )

    fun startOrPauseTimer() {
        val now = timeSource()
        if (timerRunning) {
            remainingMs = (timerEndElapsedMs - now).coerceAtLeast(0L)
            timerRunning = false
        } else {
            if (remainingMs <= 0L) remainingMs = durationMs
            timerEndElapsedMs = now + remainingMs
            timerRunning = true
        }
        push(now)
    }

    fun resetTimer() {
        timerRunning = false
        remainingMs = durationMs
        push(timeSource())
    }

    fun setDuration(durationMs: Long) {
        val safe = durationMs.coerceIn(10_000L, 6 * 60 * 60_000L)
        this.durationMs = safe
        if (!timerRunning) remainingMs = safe
        push(timeSource())
    }

    fun toggleStopwatch() {
        val now = timeSource()
        if (stopwatchRunning) {
            stopwatchAccumMs += (now - stopwatchStartElapsedMs).coerceAtLeast(0L)
            stopwatchRunning = false
        } else {
            stopwatchStartElapsedMs = now
            stopwatchRunning = true
        }
        push(now)
    }

    fun resetStopwatch() {
        stopwatchRunning = false
        stopwatchAccumMs = 0L
        stopwatchStartElapsedMs = 0L
        push(timeSource())
    }

    /** Dipanggil ticker service; membaca waktu monotonic dan memperbarui state. */
    fun tick() {
        val now = timeSource()
        if (timerRunning) {
            val remaining = (timerEndElapsedMs - now).coerceAtLeast(0L)
            if (remaining <= 0L) {
                timerRunning = false
                remainingMs = 0L
                push(now)
                raiseEvent(
                    SystemEventView(
                        id = ++eventCounter,
                        kind = SystemEventKind.TIMER_DONE,
                        title = "Timer selesai",
                        detail = formatDuration(durationMs)
                    ),
                    now
                )
                return
            }
            remainingMs = remaining
            val sec = remaining / 1000L
            if (sec != lastPublishedTimerSec) push(now)
        }
        if (stopwatchRunning) {
            val elapsed = stopwatchAccumMs + (now - stopwatchStartElapsedMs)
            // Update UI ~4x/detik agar angka stopwatch halus tanpa recomposition tiap frame.
            if (elapsed - lastPublishedStopwatchMs >= 100L) push(now)
        }
    }

    private fun currentRemainingMs(now: Long): Long =
        if (timerRunning) (timerEndElapsedMs - now).coerceAtLeast(0L) else remainingMs

    private fun push(now: Long) {
        lastPublishedTimerSec = currentRemainingMs(now) / 1000L
        lastPublishedStopwatchMs = if (stopwatchRunning) {
            stopwatchAccumMs + (now - stopwatchStartElapsedMs)
        } else {
            0L
        }
        store.dispatchAt(IslandEvent.TimerChanged(snapshot()), now)
    }

    private fun raiseEvent(event: SystemEventView, now: Long) {
        store.dispatchAt(IslandEvent.SystemEventRaised(event, now), now)
    }

    companion object {
        const val DEFAULT_DURATION_MS = 5 * 60_000L

        fun formatDuration(ms: Long): String {
            val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            return if (hours > 0) {
                "%d:%02d:%02d".format(hours, minutes, seconds)
            } else {
                "%02d:%02d".format(minutes, seconds)
            }
        }

        fun stopwatchElapsed(timer: TimerUiState, nowElapsed: Long): Long {
            return if (timer.stopwatchRunning) {
                timer.stopwatchAccumMs + (nowElapsed - timer.stopwatchStartElapsedMs).coerceAtLeast(0L)
            } else {
                timer.stopwatchAccumMs
            }
        }

        fun formatStopwatch(ms: Long): String {
            val total = (ms.coerceAtLeast(0L) / 10L)
            val centis = total % 100
            val totalSeconds = total / 100
            val seconds = totalSeconds % 60
            val minutes = (totalSeconds / 60) % 60
            val hours = totalSeconds / 3600
            return if (hours > 0) {
                "%d:%02d:%02d.%02d".format(hours, minutes, seconds, centis)
            } else {
                "%02d:%02d.%02d".format(minutes, seconds, centis)
            }
        }
    }
}
