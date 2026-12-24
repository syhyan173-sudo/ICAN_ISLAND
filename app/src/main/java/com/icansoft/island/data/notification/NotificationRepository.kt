package com.icansoft.island.data.notification

import android.app.PendingIntent
import android.app.RemoteInput
import com.icansoft.island.core.model.NotificationView
import java.util.LinkedHashMap

/** Data minimum untuk mengirim balasan cepat ke notifikasi sumber. */
data class ReplyTarget(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val sender: String,
    val quote: String,
    val actionIntent: PendingIntent,
    val remoteInputs: List<RemoteInput>
)

data class StoredNotification(
    val view: NotificationView,
    val target: ReplyTarget?
)

/**
 * Repositori notifikasi in-memory (maks 20 item, tanpa disk).
 * Isi pesan hilang saat proses dimatikan — sesuai kebijakan privasi blueprint.
 */
class NotificationRepository(private val maxItems: Int = 20) {

    data class Snapshot(
        val active: NotificationView?,
        val count: Int,
        val activeChanged: Boolean = true
    )

    private val items = LinkedHashMap<String, StoredNotification>()

    @Synchronized
    fun put(stored: StoredNotification): Snapshot {
        val view = stored.view
        val groupKey = view.groupKey
        if (view.isGroupSummary && groupKey != null && items.values.any { it.view.groupKey == groupKey && !it.view.isGroupSummary }) {
            // Ringkasan grup diabaikan bila anak-anak grup sudah dikelola.
            return snapshot(activeChanged = false)
        }
        if (!view.isGroupSummary && groupKey != null) {
            // Anak grup menggantikan ringkasan yang tersimpan untuk grup yang sama.
            val summaryKeys = items.values
                .filter { it.view.groupKey == groupKey && it.view.isGroupSummary }
                .map { it.view.key }
            summaryKeys.forEach { items.remove(it) }
        }
        items.remove(view.key)
        items[view.key] = stored
        while (items.size > maxItems) {
            val eldest = items.keys.firstOrNull() ?: break
            items.remove(eldest)
        }
        return snapshot(activeChanged = true)
    }

    @Synchronized
    fun remove(key: String): Snapshot? {
        val existed = items.remove(key) != null
        if (!existed) return null
        return snapshot(activeChanged = true)
    }

    @Synchronized
    fun get(key: String): StoredNotification? = items[key]

    @Synchronized
    fun clear(): Snapshot {
        items.clear()
        return Snapshot(active = null, count = 0, activeChanged = true)
    }

    @Synchronized
    fun currentSnapshot(): Snapshot = snapshot(activeChanged = false)

    private fun snapshot(activeChanged: Boolean): Snapshot {
        val active = items.values.lastOrNull()?.view
        return Snapshot(active = active, count = items.size, activeChanged = activeChanged)
    }
}
