package com.icansoft.island.state

import android.os.SystemClock
import com.icansoft.island.core.domain.IslandPolicy
import com.icansoft.island.core.model.IslandUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Satu sumber kebenaran untuk seluruh tampilan island.
 * Semua event diserialisasi lewat lock agar update dari thread mana pun aman.
 */
class IslandStateStore(
    private val policy: IslandPolicy,
    private val timeSource: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private val lock = Any()
    private val _state = MutableStateFlow(IslandUiState())
    val state: StateFlow<IslandUiState> = _state.asStateFlow()

    fun dispatch(event: IslandEvent) {
        val now = timeSource()
        synchronized(lock) {
            _state.value = IslandReducer.reduce(_state.value, event, policy, now)
        }
    }

    fun dispatchAt(event: IslandEvent, nowElapsed: Long) {
        synchronized(lock) {
            _state.value = IslandReducer.reduce(_state.value, event, policy, nowElapsed)
        }
    }

    /** Dipanggil ticker periodik untuk mengevaluasi TTL kandidat mode. */
    fun tick() {
        val now = timeSource()
        synchronized(lock) {
            val current = _state.value
            val next = IslandReducer.reduce(current, IslandEvent.Tick(now), policy, now)
            if (next != current) _state.value = next
        }
    }

    fun current(): IslandUiState = _state.value

    fun updateGame(transform: (com.icansoft.island.core.model.GameState) -> com.icansoft.island.core.model.GameState) {
        synchronized(lock) {
            val now = timeSource()
            val cur = _state.value
            val next = cur.copy(game = transform(cur.game))
            _state.value = IslandReducer.reduce(next, IslandEvent.Tick(now), policy, now)
        }
    }
}
