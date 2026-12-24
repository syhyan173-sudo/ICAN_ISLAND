package com.icansoft.island.feature.notification

import android.app.Notification
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.icansoft.island.IcanIslandApp
import com.icansoft.island.di.AppGraph
import com.icansoft.island.state.IslandEvent
import java.util.concurrent.ConcurrentHashMap

/**
 * Satu gateway untuk notifikasi, Quick Reply, dan sinkronisasi MediaSession.
 * Hanya menerima paket yang dipilih pengguna; isi notifikasi tidak pernah
 * ditulis ke disk.
 */
class IslandNotificationListenerService : NotificationListenerService() {

    private val graph: AppGraph
        get() = (application as IcanIslandApp).graph

    private val progressThrottle = ConcurrentHashMap<String, Long>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        val g = graph
        g.refreshPermissions()
        g.mediaAdapter.refresh()
        replayActive()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        val g = graph
        g.mediaAdapter.clear()
        g.refreshPermissions()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        val g = graph
        val now = SystemClock.elapsedRealtime()
        try {
            handleDownloadProgress(notification, g, now)
            val settings = g.settingsState.value
            val stored = g.parser.parse(notification, settings)
            if (stored != null) {
                val snapshot = g.notificationRepository.put(stored)
                val active = snapshot.active
                if (snapshot.activeChanged && active != null) {
                    g.stateStore.dispatchAt(IslandEvent.NotificationPosted(active, snapshot.count, now), now)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Notifikasi dilewati: ${e.javaClass.simpleName}")
        }
        runCatching { g.mediaAdapter.refresh() }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        val g = graph
        try {
            val snapshot = g.notificationRepository.remove(notification.key) ?: return
            val now = SystemClock.elapsedRealtime()
            g.stateStore.dispatchAt(IslandEvent.NotificationsChanged(snapshot.active, snapshot.count, now), now)
            g.quickReplyManager.onNotificationRemoved(notification.key)
        } catch (e: Exception) {
            Log.w(TAG, "Gagal memproses penghapusan notifikasi: ${e.javaClass.simpleName}")
        }
        runCatching { g.mediaAdapter.refresh() }
    }

    private fun replayActive() {
        val g = graph
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val settings = g.settingsState.value
        active.sortedBy { it.postTime }.forEach { sbn ->
            runCatching { g.parser.parse(sbn, settings)?.let { g.notificationRepository.put(it) } }
        }
        val snapshot = g.notificationRepository.currentSnapshot()
        val now = SystemClock.elapsedRealtime()
        g.stateStore.dispatchAt(IslandEvent.NotificationsChanged(snapshot.active, snapshot.count, now), now)
    }

    private fun handleDownloadProgress(sbn: StatusBarNotification, g: AppGraph, now: Long) {
        if (sbn.packageName == packageName) return
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return
        val extras = notification.extras ?: return
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progress = extras.getInt(Notification.EXTRA_PROGRESS, -1)
        if (max <= 0 || progress < 0) return
        val last = progressThrottle[sbn.packageName] ?: 0L
        if (now - last < 500L) return
        progressThrottle[sbn.packageName] = now
        val label = runCatching {
            val pm = packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
        val percent = (progress * 100 / max).coerceIn(0, 100)
        g.systemStatusCollector.emitDownload(label, percent)
    }

    companion object {
        private const val TAG = "IslandNls"
    }
}
