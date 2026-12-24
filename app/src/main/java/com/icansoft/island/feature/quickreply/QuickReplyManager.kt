package com.icansoft.island.feature.quickreply

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import com.icansoft.island.core.model.NotificationView
import com.icansoft.island.core.model.QuickReplyStatus
import com.icansoft.island.core.model.QuickReplyUi
import com.icansoft.island.data.notification.NotificationRepository
import com.icansoft.island.data.notification.ReplyTarget
import com.icansoft.island.state.IslandEvent
import com.icansoft.island.state.IslandStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Mengirim balasan cepat memakai RemoteInput + PendingIntent milik notifikasi
 * sumber. Status hanya "Diteruskan" saat PendingIntent.send tidak melempar
 * exception — Android tidak menyediakan konfirmasi pengiriman yang sebenarnya.
 * Teks balasan tidak pernah ditulis ke disk atau log.
 */
class QuickReplyManager(
    private val context: Context,
    private val store: IslandStateStore,
    private val repository: NotificationRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var dismissJob: Job? = null

    fun startReply(view: NotificationView) {
        val stored = repository.get(view.key) ?: return
        if (stored.target == null) return
        dismissJob?.cancel()
        val ui = QuickReplyUi(
            key = view.key,
            packageName = view.packageName,
            appLabel = view.appLabel,
            sender = view.title,
            quote = view.preview
        )
        store.dispatchAt(IslandEvent.QuickReplyStarted(ui, SystemClock.elapsedRealtime()), SystemClock.elapsedRealtime())
    }

    fun send(text: String) {
        val current = store.current().quickReply ?: return
        if (current.status != QuickReplyStatus.EDITING) return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val limited = if (trimmed.length > MAX_CHARS) trimmed.substring(0, MAX_CHARS) else trimmed

        val target = repository.get(current.key)?.target
        if (target == null) {
            update(current.copy(status = QuickReplyStatus.EXPIRED, message = EXPIRED_MESSAGE))
            scheduleDismiss(current.key, 2200L)
            return
        }
        val sending = current.copy(status = QuickReplyStatus.SENDING, message = null)
        update(sending)

        scope.launch {
            val result = withContext(Dispatchers.Default) { sendInternal(target, limited) }
            val latest = store.current().quickReply
            if (latest == null || latest.key != current.key) return@launch
            result.fold(
                onSuccess = {
                    update(latest.copy(status = QuickReplyStatus.DELIVERED, message = "Diteruskan ke ${target.appLabel}"))
                    scheduleDismiss(current.key, 1400L)
                },
                onFailure = { error ->
                    Log.w(TAG, "Pengiriman balasan gagal: ${error.javaClass.simpleName}")
                    update(latest.copy(status = QuickReplyStatus.FAILED, message = FAILED_MESSAGE))
                }
            )
        }
    }

    fun cancel() {
        dismissJob?.cancel()
        store.dispatch(IslandEvent.QuickReplyDismissed)
    }

    fun onNotificationRemoved(key: String) {
        val current = store.current().quickReply ?: return
        if (current.key != key) return
        if (current.status == QuickReplyStatus.EDITING) {
            update(current.copy(status = QuickReplyStatus.EXPIRED, message = EXPIRED_MESSAGE))
            scheduleDismiss(key, 2200L)
        }
    }

    private fun sendInternal(target: ReplyTarget, text: String): Result<Unit> = runCatching {
        val results = Bundle().apply {
            target.remoteInputs.forEach { input ->
                putCharSequence(input.resultKey, text)
            }
        }
        val resultIntent = Intent()
        RemoteInput.addResultsToIntent(target.remoteInputs.toTypedArray(), resultIntent, results)
        target.actionIntent.send(context, 0, resultIntent)
    }.recoverCatching { error ->
        if (error is PendingIntent.CanceledException) throw error
        throw error
    }

    private fun update(ui: QuickReplyUi) {
        store.dispatch(IslandEvent.QuickReplyUpdated(ui))
    }

    private fun scheduleDismiss(key: String, delayMs: Long) {
        dismissJob?.cancel()
        dismissJob = scope.launch {
            delay(delayMs)
            val latest = store.current().quickReply
            if (latest != null && latest.key == key && latest.status != QuickReplyStatus.EDITING && latest.status != QuickReplyStatus.SENDING) {
                store.dispatch(IslandEvent.QuickReplyDismissed)
            }
        }
    }

    companion object {
        private const val TAG = "QuickReplyManager"
        const val MAX_CHARS = 4000
        const val EXPIRED_MESSAGE = "Notifikasi sudah tidak berlaku."
        const val FAILED_MESSAGE = "Gagal diteruskan. Coba buka aplikasi."
    }
}
