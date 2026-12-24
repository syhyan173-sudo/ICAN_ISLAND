package com.icansoft.island.ui.overlay

import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.icansoft.island.core.model.AppSettings
import com.icansoft.island.core.model.GameMode
import com.icansoft.island.core.model.IslandMode
import com.icansoft.island.core.model.IslandUiState
import com.icansoft.island.core.model.MediaView
import com.icansoft.island.core.model.NotificationView
import com.icansoft.island.core.model.QuickReplyStatus
import com.icansoft.island.core.model.QuickReplyUi
import com.icansoft.island.core.model.SystemEventKind
import com.icansoft.island.core.model.SystemEventView
import com.icansoft.island.core.model.TimerUiState
import com.icansoft.island.core.model.VolumeView
import com.icansoft.island.data.system.TimerController
import com.icansoft.island.feature.overlay.OverlayActions
import com.icansoft.island.feature.quickreply.QuickReplyManager
import com.icansoft.island.state.IslandStateStore
import com.icansoft.island.ui.components.NeoBadge
import com.icansoft.island.ui.components.NeoButton
import com.icansoft.island.ui.components.NeoCard
import com.icansoft.island.ui.components.NeoSlider
import com.icansoft.island.ui.theme.Neo
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Gesture geser island: delta px diteruskan ke controller, posisi disimpan saat jari lepas. */
@Composable
private fun rememberIslandDrag(
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit
): Modifier {
    val drag by rememberUpdatedState(onDrag)
    val dragEnd by rememberUpdatedState(onDragEnd)
    return Modifier.pointerInput(Unit) {
        detectDragGestures(
            onDragEnd = { dragEnd() },
            onDragCancel = { dragEnd() },
            onDrag = { change, amount ->
                change.consume()
                drag(amount.x, amount.y)
            }
        )
    }
}

@Composable
fun IslandOverlayHost(
    store: IslandStateStore,
    actions: OverlayActions,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val state by store.state.collectAsState()
    val settings = state.settings
    val maxWidth = (LocalConfiguration.current.screenWidthDp.dp - 16.dp).coerceAtLeast(240.dp)
    val cardWidth = minOf(300.dp, maxWidth)
    val dragModifier = rememberIslandDrag(onDrag, onDragEnd)

    // Sengaja tanpa animasi ukuran: window overlay bersifat WRAP_CONTENT, jadi
    // menganimasikan ukuran membuat window di-resize tiap frame dan terlihat bergetar.
    Box(modifier = Modifier.padding(2.dp), contentAlignment = Alignment.TopCenter) {
        when (state.mode) {
            IslandMode.HIDDEN -> Unit
            IslandMode.COMPACT -> CompactIsland(settings, actions::expand, dragModifier)
            IslandMode.NOTIFICATION -> {
                val view = state.activeNotification
                if (view != null) {
                    NotificationIsland(
                        view = view,
                        count = state.notificationCount,
                        settings = settings,
                        width = cardWidth,
                        dragModifier = dragModifier,
                        onReply = actions::startReply,
                        onOpen = actions::openNotificationApp,
                        onDismiss = { actions.dismissNotification(view.key) }
                    )
                } else {
                    CompactIsland(settings, actions::expand, dragModifier)
                }
            }
            IslandMode.QUICK_REPLY -> {
                val quick = state.quickReply
                if (quick != null) {
                    QuickReplyIsland(
                        ui = quick,
                        width = cardWidth,
                        onSend = actions::sendReply,
                        onCancel = actions::cancelReply,
                        onFallbackActivity = actions::openQuickReplyActivity,
                        onOpenApp = { actions.openApp(quick.packageName) }
                    )
                } else {
                    CompactIsland(settings, actions::expand, dragModifier)
                }
            }
            IslandMode.MUSIC -> {
                val media = state.media
                if (media != null) {
                    MusicIsland(
                        media = media,
                        width = cardWidth,
                        onPlayPause = actions::mediaPlayPause,
                        onNext = actions::mediaNext,
                        onPrevious = actions::mediaPrevious,
                        onCollapse = actions::collapse
                    )
                } else {
                    CompactIsland(settings, actions::expand, dragModifier)
                }
            }
            IslandMode.VOLUME -> {
                val volume = state.volume
                if (volume != null) {
                    VolumeIsland(
                        volume = volume,
                        width = cardWidth,
                        onRaise = actions::volumeRaise,
                        onLower = actions::volumeLower,
                        onToggleMute = actions::volumeToggleMute,
                        onSetPercent = actions::volumeSetPercent
                    )
                } else {
                    CompactIsland(settings, actions::expand, dragModifier)
                }
            }
            IslandMode.SYSTEM_EVENT -> {
                val event = state.systemEvent
                if (event != null) {
                    SystemEventIsland(event = event, width = cardWidth)
                } else {
                    CompactIsland(settings, actions::expand, dragModifier)
                }
            }
            IslandMode.EXPANDED, IslandMode.STATUS -> {
                ExpandedIsland(state = state, width = cardWidth, actions = actions, dragModifier = dragModifier)
            }
        }
    }
}

/** Saat diam island mengecil jadi garis tipis yang tidak menutupi layar; tetap bisa digeser dan diketuk. */
@Composable
private fun CompactIsland(settings: AppSettings, onExpand: () -> Unit, dragModifier: Modifier) {
    val lineShape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .size(width = 52.dp, height = 22.dp)
            .then(dragModifier)
            .clickable(onClick = onExpand),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(40.dp)
                .height(4.dp)
                .background(if (settings.limeOutline) Neo.Lime else Neo.DarkGreen, lineShape)
                .border(1.dp, Neo.Ink, lineShape)
        )
    }
}

@Composable
private fun AppBadge(appLabel: String) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .size(32.dp)
            .background(Neo.Lime, shape)
            .border(2.dp, Neo.Ink, shape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = appLabel.trim().take(1).uppercase().ifBlank { "?" },
            fontSize = 14.sp,
            fontWeight = FontWeight.Black,
            color = Neo.Ink
        )
    }
}

@Composable
private fun NotificationIsland(
    view: NotificationView,
    count: Int,
    settings: AppSettings,
    width: Dp,
    dragModifier: Modifier,
    onReply: (NotificationView) -> Unit,
    onOpen: (NotificationView) -> Unit,
    onDismiss: () -> Unit
) {
    val masked = settings.hidePreview || (view.isSensitive && settings.hideSensitive)
    val title = if (masked) view.appLabel else view.title
    val preview = if (masked) "Pesan baru dari ${view.appLabel}" else view.preview.ifBlank { "Notifikasi baru" }

    NeoCard(modifier = Modifier.width(width).then(dragModifier), contentPadding = PaddingValues(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppBadge(view.appLabel)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = view.appLabel.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Neo.Teal, maxLines = 1)
                Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (view.count > 1 || count > 1) {
                NeoBadge(text = "+${(count.coerceAtLeast(view.count) - 1).coerceAtLeast(1)}")
            }
        }
        Text(text = preview, fontSize = 13.sp, color = Neo.DarkGreen, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (view.canReply) {
                NeoButton(text = "Balas", onClick = { onReply(view) }, compact = true, background = Neo.Lime)
            }
            NeoButton(text = "Buka", onClick = { onOpen(view) }, compact = true, background = Neo.Surface)
            Spacer(Modifier.weight(1f))
            NeoButton(text = "Tutup", onClick = onDismiss, compact = true, background = Neo.OffWhite)
        }
    }
}

@Composable
private fun QuickReplyIsland(
    ui: QuickReplyUi,
    width: Dp,
    onSend: (String) -> Unit,
    onCancel: () -> Unit,
    onFallbackActivity: () -> Unit,
    onOpenApp: () -> Unit
) {
    var text by remember(ui.key) { mutableStateOf("") }
    var fallbackRequested by remember(ui.key) { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val view = LocalView.current
    val editing = ui.status == QuickReplyStatus.EDITING

    LaunchedEffect(ui.key, editing) {
        if (!editing) return@LaunchedEffect
        repeat(10) {
            runCatching { focusRequester.requestFocus() }
            delay(90)
            val imeVisible = ViewCompat.getRootWindowInsets(view)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            if (imeVisible) return@LaunchedEffect
        }
        if (!fallbackRequested) {
            fallbackRequested = true
            onFallbackActivity()
        }
    }

    NeoCard(modifier = Modifier.width(width), background = Neo.Lime, contentPadding = PaddingValues(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Balas ke ${ui.sender}", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(text = ui.appLabel, fontSize = 11.sp, color = Neo.DarkGreen, maxLines = 1)
            }
            NeoBadge(text = "Quick Reply", background = Neo.Surface)
        }
        if (ui.quote.isNotBlank()) {
            Text(
                text = "\u201C${ui.quote}\u201D",
                fontSize = 12.sp,
                color = Neo.DarkGreen.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        val fieldShape = RoundedCornerShape(12.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Neo.Surface, fieldShape)
                .border(2.dp, Neo.Ink, fieldShape)
                .padding(10.dp)
        ) {
            BasicTextField(
                value = text,
                onValueChange = { value ->
                    if (value.length <= QuickReplyManager.MAX_CHARS) text = value
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                enabled = editing,
                textStyle = TextStyle(color = Neo.DarkGreen, fontSize = 14.sp),
                cursorBrush = SolidColor(Neo.Ink),
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (editing && text.isNotBlank()) onSend(text)
                }),
                decorationBox = { inner ->
                    Box {
                        if (text.isEmpty()) {
                            Text(text = "Tulis balasan\u2026", color = Neo.Muted, fontSize = 14.sp)
                        }
                        inner()
                    }
                }
            )
        }

        when (ui.status) {
            QuickReplyStatus.EDITING -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeoButton(
                        text = if (text.length > 3600) "${text.length}/${QuickReplyManager.MAX_CHARS}" else "Kirim",
                        onClick = { onSend(text) },
                        compact = true,
                        background = Neo.Surface,
                        enabled = text.isNotBlank()
                    )
                    NeoButton(text = "Batal", onClick = onCancel, compact = true, background = Neo.Surface)
                    Spacer(Modifier.weight(1f))
                    NeoButton(text = "Keyboard", onClick = {
                        fallbackRequested = true
                        onFallbackActivity()
                    }, compact = true, background = Neo.OffWhite)
                }
            }
            QuickReplyStatus.SENDING -> Text(text = "Mengirim\u2026", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Neo.DarkGreen)
            QuickReplyStatus.DELIVERED -> Text(text = ui.message ?: "Diteruskan ke ${ui.appLabel}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Neo.DarkGreen)
            QuickReplyStatus.FAILED, QuickReplyStatus.EXPIRED -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = ui.message ?: QuickReplyManager.EXPIRED_MESSAGE, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Neo.DarkGreen)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NeoButton(text = "Buka aplikasi", onClick = onOpenApp, compact = true, background = Neo.Surface)
                        NeoButton(text = "Tutup", onClick = onCancel, compact = true, background = Neo.OffWhite)
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberTrackedNow(active: Boolean, intervalMs: Long = 1000L): Long {
    var now by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(active, intervalMs) {
        now = SystemClock.elapsedRealtime()
        while (active) {
            delay(intervalMs)
            now = SystemClock.elapsedRealtime()
        }
    }
    return now
}

@Composable
private fun MusicIsland(
    media: MediaView,
    width: Dp,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCollapse: () -> Unit = {}
) {
    val now = rememberTrackedNow(media.isPlaying, 1000L)
    val interpolated = if (media.isPlaying && media.speed > 0f && media.lastPositionUpdateElapsedMs > 0L) {
        media.positionMs + ((now - media.lastPositionUpdateElapsedMs).coerceAtLeast(0L) * media.speed).toLong()
    } else {
        media.positionMs
    }
    val position = if (media.durationMs > 0L) interpolated.coerceIn(0L, media.durationMs) else interpolated.coerceAtLeast(0L)
    val fraction = if (media.durationMs > 0L) (position.toFloat() / media.durationMs).coerceIn(0f, 1f) else 0f

    NeoCard(modifier = Modifier.width(width), contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val artShape = RoundedCornerShape(10.dp)
            if (media.artwork != null) {
                Image(
                    bitmap = media.artwork.asImageBitmap(),
                    contentDescription = "Sampul lagu",
                    modifier = Modifier
                        .size(46.dp)
                        .clip(artShape)
                        .border(2.dp, Neo.Ink, artShape),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .background(Neo.Teal, artShape)
                        .border(2.dp, Neo.Ink, artShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "\u266A", color = Neo.Lime, fontSize = 22.sp, fontWeight = FontWeight.Black)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = media.title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = listOf(media.artist, media.appLabel).filter { it.isNotBlank() }.joinToString(" \u00B7 "),
                    fontSize = 11.sp,
                    color = Neo.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onCollapse != null) {
                NeoButton(
                    text = "Tutup",
                    onClick = onCollapse,
                    compact = true,
                    background = Neo.OffWhite,
                    modifier = Modifier.align(Alignment.TopEnd)
                )
            }
        }
        ProgressBar(fraction = fraction)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text = formatTime(position), fontSize = 11.sp, color = Neo.Muted, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(text = if (media.durationMs > 0L) formatTime(media.durationMs) else "--:--", fontSize = 11.sp, color = Neo.Muted, fontWeight = FontWeight.Bold)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            NeoButton(text = "Prev", onClick = onPrevious, compact = true, background = Neo.Surface)
            NeoButton(text = if (media.isPlaying) "Pause" else "Play", onClick = onPlayPause, compact = true, background = Neo.Lime)
            NeoButton(text = "Next", onClick = onNext, compact = true, background = Neo.Surface)
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

@Composable
private fun ProgressBar(fraction: Float, height: Dp = 12.dp) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .background(Neo.OffWhite, shape)
            .border(2.dp, Neo.Ink, shape)
            .padding(2.dp)
    ) {
        val safe = fraction.coerceIn(0f, 1f)
        if (safe > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(safe)
                    .height(height - 4.dp)
                    .background(Neo.Teal, shape)
            )
        }
    }
}

@Composable
private fun VolumeIsland(
    volume: VolumeView,
    width: Dp,
    onRaise: () -> Unit,
    onLower: () -> Unit,
    onToggleMute: () -> Unit,
    onSetPercent: (Int) -> Unit
) {
    NeoCard(modifier = Modifier.width(width), contentPadding = PaddingValues(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Volume media", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Neo.Teal)
                Text(
                    text = "${volume.percent}%" + if (volume.isMuted) " \u00B7 Bisu" else "",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = Neo.DarkGreen
                )
            }
            if (!volume.isFixed) {
                NeoButton(
                    text = if (volume.isMuted) "Unmute" else "Bisu",
                    onClick = onToggleMute,
                    compact = true,
                    background = Neo.Surface
                )
            }
        }
        if (volume.isFixed) {
            Text(text = "Volume dikunci oleh sistem.", fontSize = 12.sp, color = Neo.Muted)
        } else {
            ProgressBar(fraction = volume.percent / 100f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NeoButton(text = "\u2212", onClick = onLower, compact = true, background = Neo.Surface)
                NeoSlider(
                    value = volume.percent / 100f,
                    onValueChange = { onSetPercent((it * 100f).roundToInt().coerceIn(0, 100)) },
                    modifier = Modifier.weight(1f)
                )
                NeoButton(text = "+", onClick = onRaise, compact = true, background = Neo.Surface)
            }
        }
    }
}

private fun eventLabel(kind: SystemEventKind): String = when (kind) {
    SystemEventKind.CHARGING -> "Daya"
    SystemEventKind.HEADPHONE_CONNECTED, SystemEventKind.HEADPHONE_DISCONNECTED -> "Audio"
    SystemEventKind.NETWORK_CHANGED -> "Jaringan"
    SystemEventKind.CALL_ACTIVE -> "Panggilan"
    SystemEventKind.ROTATION -> "Layar"
    SystemEventKind.DOWNLOAD -> "Unduh"
    SystemEventKind.TIMER_DONE -> "Timer"
    SystemEventKind.INFO -> "Info"
}

@Composable
private fun SystemEventIsland(event: SystemEventView, width: Dp) {
    NeoCard(modifier = Modifier.width(width), background = Neo.Surface, contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeoBadge(text = eventLabel(event.kind), background = Neo.Lime)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = event.title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (event.detail.isNotBlank()) {
                    Text(text = event.detail, fontSize = 12.sp, color = Neo.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (event.progressPercent != null) {
            ProgressBar(fraction = event.progressPercent / 100f)
        }
    }
}

@Composable
private fun ExpandedIsland(state: IslandUiState, width: Dp, actions: OverlayActions, dragModifier: Modifier) {
    val settings = state.settings
    val timer = state.timer
    val stopwatchNow = rememberTrackedNow(timer.stopwatchRunning, 100L)
    val active = state.activeNotification
    val blockShape = RoundedCornerShape(10.dp)

    NeoCard(modifier = Modifier.width(width).then(dragModifier), background = Neo.Surface, contentPadding = PaddingValues(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Ican Soft Island", fontSize = 14.sp, fontWeight = FontWeight.Black, color = Neo.DarkGreen)
                Text(
                    text = if (state.serviceRunning) {
                        "Aktif \u00B7 ${if (state.rustAvailable) "Rust core" else "Kotlin fallback"}"
                    } else {
                        "Nonaktif"
                    },
                    fontSize = 10.sp,
                    color = Neo.Muted
                )
            }
            NeoButton(text = "Tutup", onClick = actions::collapse, compact = true, background = Neo.OffWhite)
        }

        val battery = if (state.status.batteryPercent >= 0) {
            "${state.status.batteryPercent}%" + if (state.status.charging) " \u26A1" else ""
        } else {
            "Baterai \u2014"
        }
        val connection = when {
            state.status.inCall -> "Panggilan"
            state.status.headphonesConnected -> "Headphone"
            state.status.bluetoothOn -> "Bluetooth"
            else -> null
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NeoBadge(text = battery, background = Neo.OffWhite)
            NeoBadge(text = state.status.network, background = Neo.OffWhite)
            if (connection != null) NeoBadge(text = connection, background = Neo.OffWhite)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Neo.OffWhite, blockShape)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Timer", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Neo.Teal, modifier = Modifier.weight(1f))
                Text(text = TimerController.formatDuration(timer.timerRemainingMs), fontSize = 15.sp, fontWeight = FontWeight.Black, color = Neo.DarkGreen)
                Spacer(Modifier.width(6.dp))
                NeoButton(
                    text = if (timer.timerRunning) "Jeda" else "Mulai",
                    onClick = actions::timerToggle,
                    compact = true,
                    background = Neo.Lime
                )
                Spacer(Modifier.width(4.dp))
                NeoButton(text = "Reset", onClick = actions::timerReset, compact = true, background = Neo.Surface)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(1 to "1 mnt", 5 to "5 mnt", 10 to "10 mnt").forEach { (minutes, label) ->
                    val target = minutes * 60_000L
                    NeoButton(
                        text = label,
                        onClick = { actions.timerSetDuration(target) },
                        compact = true,
                        background = if (timer.timerDurationMs == target) Neo.Lime else Neo.Surface
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Neo.OffWhite, blockShape)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Stopwatch", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Neo.Teal, modifier = Modifier.weight(1f))
            Text(
                text = TimerController.formatStopwatch(TimerController.stopwatchElapsed(timer, stopwatchNow)),
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                color = Neo.DarkGreen
            )
            Spacer(Modifier.width(6.dp))
            NeoButton(
                text = if (timer.stopwatchRunning) "Jeda" else "Mulai",
                onClick = actions::stopwatchToggle,
                compact = true,
                background = Neo.Lime
            )
            Spacer(Modifier.width(4.dp))
            NeoButton(text = "Reset", onClick = actions::stopwatchReset, compact = true, background = Neo.Surface)
        }

        PanelVolumeBlock(actions = actions)

        if (active != null) {
            val masked = settings.hidePreview || (active.isSensitive && settings.hideSensitive)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Neo.Lime, blockShape)
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(text = active.appLabel.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Neo.Teal, maxLines = 1)
                    Text(
                        text = if (masked) "Pesan baru dari ${active.appLabel}" else "${active.title}: ${active.preview}",
                        fontSize = 12.sp,
                        color = Neo.DarkGreen,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (active.canReply) {
                    NeoButton(
                        text = "Balas",
                        onClick = { actions.startReply(active) },
                        compact = true,
                        background = Neo.Surface
                    )
                }
            }
        }

        if (settings.gameMode == GameMode.MANUAL) {
            NeoButton(
                text = if (settings.manualVisible) "Sembunyikan island (Manual)" else "Tampilkan island (Manual)",
                onClick = { actions.setManualVisible(!settings.manualVisible) },
                compact = true,
                background = Neo.OffWhite
            )
        }
    }
}


/** Kontrol volume semua kanal langsung dari panel island (pengganti tombol volume fisik). */
@Composable
private fun PanelVolumeBlock(actions: OverlayActions) {
    var selectedStream by remember { mutableStateOf(AudioManager.STREAM_MUSIC) }
    var channels by remember { mutableStateOf(actions.volumeChannels()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(700)
            val fresh = actions.volumeChannels()
            if (fresh != channels) channels = fresh
        }
    }

    val channel = channels.firstOrNull { it.stream == selectedStream } ?: channels.firstOrNull() ?: return
    val shapes = RoundedCornerShape(10.dp)
    val refresh = { channels = actions.volumeChannels() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Neo.OffWhite, shapes)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text = "Volume", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Neo.Teal, modifier = Modifier.weight(1f))
            Text(
                text = channel.label + " \u00B7 " + when {
                    channel.fixed -> "Terkunci"
                    channel.muted -> "Bisu"
                    else -> "${channel.percent}%"
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                color = Neo.DarkGreen,
                maxLines = 1
            )
            if (!channel.fixed) {
                Spacer(Modifier.width(6.dp))
                NeoButton(
                    text = if (channel.muted) "Unmute" else "Bisu",
                    onClick = {
                        actions.volumeToggleStreamMute(channel.stream)
                        refresh()
                    },
                    compact = true,
                    background = Neo.Surface
                )
            }
        }
        if (!channel.fixed) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NeoButton(
                    text = "\u2212",
                    onClick = {
                        actions.volumeAdjustStream(channel.stream, false)
                        refresh()
                    },
                    compact = true,
                    background = Neo.Surface
                )
                NeoSlider(
                    value = channel.percent / 100f,
                    onValueChange = { value ->
                        actions.volumeSetStream(channel.stream, (value * 100f).roundToInt().coerceIn(0, 100))
                        refresh()
                    },
                    modifier = Modifier.weight(1f)
                )
                NeoButton(
                    text = "+",
                    onClick = {
                        actions.volumeAdjustStream(channel.stream, true)
                        refresh()
                    },
                    compact = true,
                    background = Neo.Surface
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                AudioManager.STREAM_MUSIC to "Media",
                AudioManager.STREAM_VOICE_CALL to "Telp",
                AudioManager.STREAM_RING to "Dering",
                AudioManager.STREAM_NOTIFICATION to "Notif",
                AudioManager.STREAM_ALARM to "Alarm"
            ).forEach { (stream, label) ->
                NeoButton(
                    text = label,
                    onClick = { selectedStream = stream },
                    compact = true,
                    background = if (selectedStream == stream) Neo.Lime else Neo.Surface
                )
            }
        }
    }
}
