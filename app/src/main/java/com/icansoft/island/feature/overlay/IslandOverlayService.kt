package com.icansoft.island.feature.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.icansoft.island.CrashLog
import com.icansoft.island.IcanIslandApp
import com.icansoft.island.MainActivity
import com.icansoft.island.R
import com.icansoft.island.core.model.IslandMode
import com.icansoft.island.di.AppGraph
import com.icansoft.island.state.IslandEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service pemilik overlay. Notifikasi FGS tidak berisi data pengguna;
 * kanal ber-importance LOW tanpa suara. START_STICKY agar sistem dapat memulihkan
 * service setelah dibunuh (kecuali pengguna menekan Hentikan).
 */
class IslandOverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var graph: AppGraph
    private var controller: OverlayWindowController? = null
    private var tickerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        graph = (application as IcanIslandApp).graph
        val foregroundOk = runStage("startForeground") {
            createChannel()
            startForeground(NOTIFICATION_ID, buildNotification())
        }
        if (!foregroundOk) {
            stopSelf()
            return
        }

        runStage("refreshPermissions") { graph.refreshPermissions() }
        graph.stateStore.dispatch(IslandEvent.ServiceRunningChanged(true))

        runStage("systemStatusCollector") { graph.systemStatusCollector.start() }
        runStage("volumeManager") { graph.volumeManager.register() }
        runStage("gameModeManager") { graph.gameModeManager.start(serviceScope) }

        val actions = OverlayActions(graph, serviceScope)
        val overlayController = OverlayWindowController(this, graph, actions)
        controller = overlayController
        serviceScope.launch { overlayController.collect(graph.stateStore.state) }
        startTicker()
    }

    /** Satu komponen gagal tidak boleh mematikan service; kegagalannya dicatat untuk laporan. */
    private fun runStage(stage: String, block: () -> Unit): Boolean {
        val result = runCatching(block)
        result.exceptionOrNull()?.let { error ->
            Log.w(TAG, "Tahap $stage gagal: ${error.javaClass.simpleName}")
            CrashLog.recordIssue(this, stage, error)
        }
        return result.isSuccess
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        runCatching { controller?.destroy() }
        controller = null
        runCatching { graph.gameModeManager.stop() }
        runCatching { graph.systemStatusCollector.stop() }
        runCatching { graph.volumeManager.unregister() }
        serviceScope.cancel()
        graph.stateStore.dispatch(IslandEvent.ServiceRunningChanged(false))
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                delay(TICK_MS)
                val state = graph.stateStore.current()
                if (state.overlayVisible) {
                    graph.stateStore.tick()
                }
                if (state.timer.timerRunning || state.timer.stopwatchRunning) {
                    graph.timerController.tick()
                }
                if (state.overlayVisible && state.mode == IslandMode.VOLUME) {
                    graph.volumeManager.pollIfVisible(true)
                }
            }
        }
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Layanan Island",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Menjaga overlay Ican Soft Island tetap berjalan"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, IslandOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_island_notification)
            .setContentTitle("Ican Soft Island aktif")
            .setContentText("Ketuk untuk membuka pengaturan")
            .setContentIntent(contentIntent)
            .addAction(0, "Hentikan", stopIntent)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        const val ACTION_START = "com.icansoft.island.action.START"
        const val ACTION_STOP = "com.icansoft.island.action.STOP"
        private const val CHANNEL_ID = "island_service"
        private const val NOTIFICATION_ID = 1001
        private const val TICK_MS = 250L
        private const val TAG = "IslandOverlay"
    }
}
