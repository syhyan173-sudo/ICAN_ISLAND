package com.icansoft.island.data.rust

import android.util.Log
import com.icansoft.island.core.domain.IslandPolicy
import com.icansoft.island.core.domain.KotlinFallbackPolicy
import com.icansoft.island.core.model.CondensedNotification
import com.icansoft.island.core.model.GamePolicyDecision
import com.icansoft.island.core.model.GamePolicyInput
import com.icansoft.island.core.model.ModeDecision
import com.icansoft.island.core.model.ModeResolutionInput
import com.icansoft.island.core.model.RawNotificationInput
import org.json.JSONArray
import org.json.JSONObject

/**
 * Jembatan opsional ke Rust core (UniFFI, generated di
 * `com.icansoft.island.rust.generated`). Karena binding hanya ada bila build Rust
 * dijalankan, pemanggilan dilakukan via refleksi dan selalu fallback ke Kotlin.
 *
 * Rust function contract (JSON in / JSON out):
 *  - condenseNotificationJson(String): String
 *  - resolveActiveModeJson(String): String
 *  - evaluateGameModeJson(String): String
 */
class RustBridge(private val fallback: IslandPolicy = KotlinFallbackPolicy) : IslandPolicy {

    @Volatile private var nativeReady: Boolean? = null
    @Volatile private var nativeClass: Class<*>? = null

    private fun ensureLoaded(): Class<*>? {
        nativeClass?.let { return it }
        synchronized(this) {
            nativeClass?.let { return it }
            if (nativeReady == false) return null
            val candidates = listOf(
                // Candidate 1: Paket dari uniffi.toml package_name
                "com.icansoft.island.rust.generated.Island_coreKt",
                // Candidate 2: Alias tanpa suf Kt (beberapa UniFFI generate tanpa Kt)
                "com.icansoft.island.rust.generated.IslandCore",
                // Candidate 3: Package dengan underscore
                "com.icansoft.island.rust_generated.Island_coreKt",
                // Candidate 4: Package uniffi standar
                "uniffi.island_core.Island_coreKt",
                // Candidate 5: island_core sebagai package utama
                "island_core.Island_coreKt",
                // Candidate 6: Nama paket lengkap dari cargo project
                "com.icansoft.island.rust.Island_coreKt"
            )
            for (name in candidates) {
                val cls = runCatching { Class.forName(name) }.getOrNull()
                if (cls != null) {
                    try {
                        val method = cls.getMethod("condenseNotificationJson", String::class.java)
                        if (method.isSuccess) {
                            nativeClass = cls
                            nativeReady = true
                            Log.i(TAG, "Rust core berhasil di-load dari: $name")
                            return cls
                        }
                    } catch (_: NoSuchMethodException) {
                        // method tidak ada, coba kandidat selanjutnya
                    }
                }
            }
            nativeReady = false
            Log.i(TAG, "Rust core tidak tersedia; memakai fallback Kotlin")
            return null
        }
    }

    override val usingRust: Boolean get() = ensureLoaded() != null

    private fun invoke(function: String, payload: JSONObject): JSONObject? {
        val cls = ensureLoaded() ?: return null
        return runCatching {
            val method = cls.getMethod(function, String::class.java)
            val result = method.invoke(null, payload.toString()) as? String ?: return null
            JSONObject(result)
        }.onFailure {
            Log.w(TAG, "Rust call $function gagal: ${it.javaClass.simpleName}")
        }.getOrNull()
    }

    override fun condenseNotification(input: RawNotificationInput): CondensedNotification {
        val payload = JSONObject().apply {
            put("key", input.key)
            put("package_name", input.packageName)
            put("app_label", input.appLabel)
            put("title", input.title)
            put("body", input.body)
            put("messages", JSONArray().apply {
                input.messages.forEach { m ->
                    put(JSONObject().apply {
                        put("sender", m.sender ?: JSONObject.NULL)
                        put("text", m.text)
                        put("timestamp_ms", m.timestampMs)
                    })
                }
            })
            put("group_key", input.groupKey ?: JSONObject.NULL)
            put("is_group_summary", input.isGroupSummary)
            put("is_sensitive", input.isSensitive)
            put("timestamp_ms", input.timestampMs)
            put("max_preview_chars", input.maxPreviewChars)
            put("max_messages", input.maxMessages)
        }
        val out = invoke("condenseNotificationJson", payload)
            ?: return fallback.condenseNotification(input)
        return runCatching {
            CondensedNotification(
                signature = out.getString("signature"),
                displayTitle = out.getString("display_title"),
                preview = out.getString("preview"),
                messageCount = out.getInt("message_count"),
                isSensitive = out.getBoolean("is_sensitive"),
                truncated = out.getBoolean("truncated")
            )
        }.getOrElse { fallback.condenseNotification(input) }
    }

    override fun resolveActiveMode(input: ModeResolutionInput): ModeDecision {
        val payload = JSONObject().apply {
            put("candidates", JSONArray().apply {
                input.candidates.forEach { c ->
                    put(JSONObject().apply {
                        put("kind", c.kind.name)
                        put("priority", c.priority)
                        put("created_at_ms", c.createdAtMs)
                        put("ttl_ms", c.ttlMs)
                        put("sticky", c.sticky)
                    })
                }
            })
            put("now_ms", input.nowMs)
            put("game_hidden", input.gameHidden)
            put("overlay_visible", input.overlayVisible)
            put("expanded", input.expanded)
        }
        val out = invoke("resolveActiveModeJson", payload)
            ?: return fallback.resolveActiveMode(input)
        return runCatching {
            val modeStr = out.optString("mode", "").takeIf { it.isNotBlank() && it != "null" }
            val activeStr = out.optString("active_candidate_kind", "").takeIf { it.isNotBlank() && it != "null" }
            ModeDecision(
                mode = modeStr?.let { runCatching { com.icansoft.island.core.model.ActivityKind.valueOf(it) }.getOrNull() },
                activeCandidateKind = activeStr?.let { runCatching { com.icansoft.island.core.model.ActivityKind.valueOf(it) }.getOrNull() },
                ttlRemainingMs = out.optLong("ttl_remaining_ms", 0L)
            )
        }.getOrElse { fallback.resolveActiveMode(input) }
    }

    override fun evaluateGameMode(input: GamePolicyInput): GamePolicyDecision {
        val payload = JSONObject().apply {
            put("foreground_pkg", input.foregroundPkg ?: JSONObject.NULL)
            put("screen_on", input.screenOn)
            put("mode", when (input.mode) {
                com.icansoft.island.core.model.GameMode.HIDE_AUTO -> "HIDE_AUTO"
                com.icansoft.island.core.model.GameMode.ALWAYS_SHOW -> "ALWAYS_SHOW"
                com.icansoft.island.core.model.GameMode.MANUAL -> "MANUAL"
            })
            put("game_packages", JSONArray(input.gamePackages))
            put("manual_visible", input.manualVisible)
            put("candidate_pkg", input.candidatePkg ?: JSONObject.NULL)
            put("candidate_since_ms", input.candidateSinceMs)
            put("now_ms", input.nowMs)
            put("currently_hidden_by_game", input.currentlyHiddenByGame)
            put("debounce_ms", input.debounceMs)
        }
        val out = invoke("evaluateGameModeJson", payload)
            ?: return fallback.evaluateGameMode(input)
        return runCatching {
            GamePolicyDecision(
                hideIsland = out.getBoolean("hide_island"),
                shouldPoll = out.getBoolean("should_poll"),
                candidatePkg = out.optString("candidate_pkg").takeIf { it.isNotBlank() && it != "null" },
                candidateSinceMs = out.optLong("candidate_since_ms", 0L),
                currentlyHiddenByGame = out.getBoolean("currently_hidden_by_game")
            )
        }.getOrElse { fallback.evaluateGameMode(input) }
    }

    companion object {
        private const val TAG = "RustBridge"
    }
}
