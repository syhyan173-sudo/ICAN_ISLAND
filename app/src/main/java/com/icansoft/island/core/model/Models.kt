package com.icansoft.island.core.model

import android.graphics.Bitmap

enum class IslandMode { HIDDEN, COMPACT, NOTIFICATION, QUICK_REPLY, MUSIC, VOLUME, SYSTEM_EVENT, EXPANDED, STATUS }

enum class IslandAlignment { LEFT, CENTER, RIGHT }

enum class GameMode { HIDE_AUTO, ALWAYS_SHOW, MANUAL }

enum class ActivityKind { COMPACT, MUSIC, NOTIFICATION, SYSTEM_EVENT, VOLUME, EXPANDED, QUICK_REPLY }

enum class SystemEventKind {
    CHARGING, HEADPHONE_CONNECTED, HEADPHONE_DISCONNECTED, NETWORK_CHANGED,
    CALL_ACTIVE, ROTATION, DOWNLOAD, TIMER_DONE, INFO
}

enum class QuickReplyStatus { EDITING, SENDING, DELIVERED, FAILED, EXPIRED }

val DEFAULT_MONITORED_PACKAGES: Set<String> = setOf(
    "com.whatsapp",
    "org.telegram.messenger",
    "com.google.android.apps.messaging",
    "com.discord",
    "com.instagram.android",
    "com.facebook.orca",
    "jp.naver.line.android"
)

data class AppSettings(
    val islandEnabled: Boolean = false,
    val gameMode: GameMode = GameMode.HIDE_AUTO,
    val gamePackages: Set<String> = emptySet(),
    val monitoredPackages: Set<String> = DEFAULT_MONITORED_PACKAGES,
    val hidePreview: Boolean = false,
    val hideSensitive: Boolean = true,
    val alignment: IslandAlignment = IslandAlignment.CENTER,
    val limeOutline: Boolean = true,
    val fullWidthExpanded: Boolean = false,
    val animationsEnabled: Boolean = true,
    val reduceMotion: Boolean = false,
    val animationSpeed: Float = 1f,
    val manualVisible: Boolean = true,
    /** Posisi bebas hasil geser (dp dari kiri/atas layar); null = posisi default. */
    val offsetXDp: Int? = null,
    val offsetYDp: Int? = null
)

// ---- Rust-Kotlin shared contracts (JSON boundary) ----

data class RawMessage(val sender: String?, val text: String, val timestampMs: Long)

data class RawNotificationInput(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val body: String,
    val messages: List<RawMessage>,
    val groupKey: String?,
    val isGroupSummary: Boolean,
    val isSensitive: Boolean,
    val timestampMs: Long,
    val maxPreviewChars: Int = 280,
    val maxMessages: Int = 8
)

data class CondensedNotification(
    val signature: String,
    val displayTitle: String,
    val preview: String,
    val messageCount: Int,
    val isSensitive: Boolean,
    val truncated: Boolean
)

data class ModeCandidate(
    val kind: ActivityKind,
    val priority: Int,
    val createdAtMs: Long,
    val ttlMs: Long,
    val sticky: Boolean
)

data class ModeResolutionInput(
    val candidates: List<ModeCandidate>,
    val nowMs: Long,
    val gameHidden: Boolean,
    val overlayVisible: Boolean,
    val expanded: Boolean
)

data class ModeDecision(
    val mode: ActivityKind?,
    val activeCandidateKind: ActivityKind?,
    val ttlRemainingMs: Long
)

data class GamePolicyInput(
    val foregroundPkg: String?,
    val screenOn: Boolean,
    val mode: GameMode,
    val gamePackages: List<String>,
    val manualVisible: Boolean,
    val candidatePkg: String?,
    val candidateSinceMs: Long,
    val nowMs: Long,
    val currentlyHiddenByGame: Boolean,
    val debounceMs: Long = 700
)

data class GamePolicyDecision(
    val hideIsland: Boolean,
    val shouldPoll: Boolean,
    val candidatePkg: String?,
    val candidateSinceMs: Long,
    val currentlyHiddenByGame: Boolean
)

// ---- UI / domain models ----

data class NotificationView(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val preview: String,
    val messages: List<RawMessage>,
    val timestampMs: Long,
    val count: Int,
    val isSensitive: Boolean,
    val canReply: Boolean,
    val groupKey: String?,
    val isGroupSummary: Boolean
)

data class QuickReplyUi(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val sender: String,
    val quote: String,
    val status: QuickReplyStatus = QuickReplyStatus.EDITING,
    val message: String? = null
)

data class MediaView(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val artist: String,
    val album: String,
    val artwork: Bitmap?,
    val isPlaying: Boolean,
    val playbackState: Int,
    val positionMs: Long,
    val durationMs: Long,
    val speed: Float,
    val lastPositionUpdateElapsedMs: Long
)

data class VolumeChannel(
    val stream: Int,
    val label: String,
    val percent: Int,
    val muted: Boolean,
    val fixed: Boolean
)

data class VolumeView(
    val index: Int,
    val min: Int,
    val max: Int,
    val percent: Int,
    val isMuted: Boolean,
    val isFixed: Boolean
)

data class SystemEventView(
    val id: Long,
    val kind: SystemEventKind,
    val title: String,
    val detail: String = "",
    val progressPercent: Int? = null
)

data class TimerUiState(
    val timerDurationMs: Long = 5 * 60_000L,
    val timerRemainingMs: Long = 5 * 60_000L,
    val timerRunning: Boolean = false,
    val stopwatchRunning: Boolean = false,
    val stopwatchAccumMs: Long = 0L,
    val stopwatchStartElapsedMs: Long = 0L
)

data class SystemStatus(
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    val network: String = "Tidak diketahui",
    val bluetoothOn: Boolean = false,
    val bluetoothName: String? = null,
    val headphonesConnected: Boolean = false,
    val inCall: Boolean = false,
    val rotation: String = "Potret"
)

data class GameState(
    val foregroundPackage: String? = null,
    val foregroundLabel: String? = null,
    val isGame: Boolean = false,
    val hiddenByGame: Boolean = false,
    val shouldPoll: Boolean = false,
    val screenOn: Boolean = true
)

data class PermissionStatus(
    val overlay: Boolean = false,
    val notificationAccess: Boolean = false,
    val usageAccess: Boolean = false,
    val bluetoothConnect: Boolean = false
) {
    val coreGranted: Boolean get() = overlay && notificationAccess
}

data class IslandUiState(
    val settings: AppSettings = AppSettings(),
    val serviceRunning: Boolean = false,
    val overlayVisible: Boolean = false,
    val mode: IslandMode = IslandMode.HIDDEN,
    val expanded: Boolean = false,
    val activeNotification: NotificationView? = null,
    val notificationCount: Int = 0,
    val quickReply: QuickReplyUi? = null,
    val media: MediaView? = null,
    val volume: VolumeView? = null,
    val systemEvent: SystemEventView? = null,
    val status: SystemStatus = SystemStatus(),
    val timer: TimerUiState = TimerUiState(),
    val game: GameState = GameState(),
    val permission: PermissionStatus = PermissionStatus(),
    val rustAvailable: Boolean = false,
    val notificationAtElapsedMs: Long = 0L,
    val quickReplyAtElapsedMs: Long = 0L,
    val volumeAtElapsedMs: Long = 0L,
    val systemEventAtElapsedMs: Long = 0L,
    val mediaAtElapsedMs: Long = 0L
)
