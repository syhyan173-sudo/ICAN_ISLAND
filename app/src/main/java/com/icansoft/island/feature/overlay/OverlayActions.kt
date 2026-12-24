package com.icansoft.island.feature.overlay

import android.content.Intent
import android.os.SystemClock
import android.media.AudioManager
import com.icansoft.island.core.model.NotificationView
import com.icansoft.island.core.model.VolumeChannel
import com.icansoft.island.di.AppGraph
import com.icansoft.island.ui.quickreply.QuickReplyActivity
import com.icansoft.island.state.IslandEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Menjembatani aksi UI overlay ke manager/domain tanpa membawa logika ke Composable. */
class OverlayActions(
    private val graph: AppGraph,
    private val scope: CoroutineScope
) {
    fun expand() = graph.stateStore.dispatch(IslandEvent.ExpandedChanged(true))

    fun collapse() = graph.stateStore.dispatch(IslandEvent.ExpandedChanged(false))

    fun startReply(view: NotificationView) = graph.quickReplyManager.startReply(view)

    fun sendReply(text: String) = graph.quickReplyManager.send(text)

    fun cancelReply() = graph.quickReplyManager.cancel()

    fun openNotificationApp(view: NotificationView) = openApp(view.packageName)

    fun openApp(packageName: String) {
        val context = graph.context
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { context.startActivity(intent) }
    }

    fun dismissNotification(key: String) {
        val snapshot = graph.notificationRepository.remove(key) ?: return
        val now = SystemClock.elapsedRealtime()
        graph.stateStore.dispatchAt(IslandEvent.NotificationsChanged(snapshot.active, snapshot.count, now), now)
        graph.quickReplyManager.onNotificationRemoved(key)
    }

    fun openDashboard() {
        val context = graph.context
        runCatching {
            context.startActivity(
                Intent(context, com.icansoft.island.MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }

    fun openQuickReplyActivity() {
        val context = graph.context
        runCatching {
            context.startActivity(Intent(context, QuickReplyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun mediaPlayPause() = graph.mediaAdapter.playPause()

    fun mediaNext() = graph.mediaAdapter.next()

    fun mediaPrevious() = graph.mediaAdapter.previous()

    fun volumeRaise() = graph.volumeManager.raise()

    fun volumeLower() = graph.volumeManager.lower()

    fun volumeToggleMute() = graph.volumeManager.toggleMute()

    fun volumeSetPercent(percent: Int) = graph.volumeManager.setPercent(percent)

    fun volumeChannels(): List<VolumeChannel> = graph.volumeManager.channels()

    fun volumeSetStream(stream: Int, percent: Int) {
        graph.volumeManager.setStreamPercent(stream, percent)
    }

    fun volumeAdjustStream(stream: Int, raise: Boolean) {
        graph.volumeManager.adjustStream(stream, raise)
    }

    fun volumeToggleStreamMute(stream: Int) {
        graph.volumeManager.toggleStreamMute(stream)
    }

    fun timerToggle() = graph.timerController.startOrPauseTimer()

    fun timerReset() = graph.timerController.resetTimer()

    fun timerSetDuration(ms: Long) = graph.timerController.setDuration(ms)

    fun stopwatchToggle() = graph.timerController.toggleStopwatch()

    fun stopwatchReset() = graph.timerController.resetStopwatch()

    fun setManualVisible(visible: Boolean) {
        scope.launch {
            graph.settingsRepository.update { it.copy(manualVisible = visible) }
        }
    }

    /** Menyimpan posisi bebas island (dp dari kiri/atas layar) setelah selesai digeser. */
    fun saveIslandPosition(xDp: Int, yDp: Int) {
        scope.launch {
            graph.settingsRepository.update { it.copy(offsetXDp = xDp, offsetYDp = yDp) }
        }
    }
}
